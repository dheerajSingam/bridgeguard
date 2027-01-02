package io.bridgeguard.compiler

import io.bridgeguard.artifact.ArtifactResolver
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.io.path.isRegularFile

fun main(args: Array<String>) {
    val root = Path.of(args.single())
    val work = Files.createTempDirectory("bridgeguard extraction space ")
    try {
        val target = ArtifactResolver.Target.IOS_SIMULATOR_ARM64
        val framework = work.resolve("BridgeSample.framework")
        val header = framework.resolve("Headers/BridgeSample.h")
        Files.createDirectories(header.parent)
        Files.copy(root.resolve("fixtures/importer-probe/baseline/BridgeSample.h"), header)
        val moduleMap = framework.resolve("Modules/module.modulemap")
        Files.createDirectories(moduleMap.parent)
        moduleMap.writeText("framework module BridgeSample { umbrella header \"BridgeSample.h\" export * }\n")
        val resolved = ArtifactResolver().resolve(framework, target)
        val command = SwiftSymbolGraphCommand()
        val diagnostic = "<unknown>:0: warning: removed API [#api-digester-breaking-change]"
        val interpret = { exit: Int, stderr: String -> SwiftSymbolGraphCommand.interpretDigester(
            SwiftSymbolGraphCommand.Evidence(emptyList(), exit, "", stderr), "Swift test", "Xcode test") }
        check(interpret(0, diagnostic).status == SwiftSymbolGraphCommand.DigestStatus.DIAGNOSTICS)
        check(interpret(1, diagnostic).status == SwiftSymbolGraphCommand.DigestStatus.DIAGNOSTICS)
        check(interpret(1, "file does not exist").status == SwiftSymbolGraphCommand.DigestStatus.FAILED)
        check(interpret(0, "unexpected output").status == SwiftSymbolGraphCommand.DigestStatus.FAILED)
        check(interpret(0, "").status == SwiftSymbolGraphCommand.DigestStatus.CLEAN)
        check(runCatching { command.extract(resolved, deploymentTarget = "invalid") }.exceptionOrNull() is SwiftSymbolGraphCommand.ExtractionException)
        val approved = work.resolve("approved.json")
        approved.writeText("approved baseline")
        val unsafe = listOf("-Xfrontend", "-serialize-diagnostics-path", "-Xfrontend", approved.toString())
        val unsupported = runCatching { command.extract(resolved, compilerArguments = unsafe) }.exceptionOrNull()
        check(unsupported is SwiftSymbolGraphCommand.ExtractionException &&
            unsupported.message?.contains("Unsupported custom compiler argument") == true && unsupported.evidence == null)
        check(Files.readString(approved) == "approved baseline")
        println("PASS extraction rejects output-writing compiler arguments before invoking compiler")
        if (!System.getProperty("os.name").startsWith("Mac")) {
            check(runCatching { command.extract(resolved) }.exceptionOrNull() is SwiftSymbolGraphCommand.ExtractionException)
            println("PASS unsupported non-macOS compiler invocation; integration skipped")
            return
        }
        val captures = root.resolve("fixtures/importer-probe/evidence/ios-simulator")
        val oldDump = Files.readString(captures.resolve("baseline/digester.json"))
        val newDump = Files.readString(captures.resolve("candidate/digester.json"))
        check(command.diagnose(oldDump, oldDump).status == SwiftSymbolGraphCommand.DigestStatus.CLEAN)
        val changed = command.diagnose(oldDump, newDump)
        check(changed.status == SwiftSymbolGraphCommand.DigestStatus.DIAGNOSTICS) { changed.toString() }
        check(changed.invocation?.stderr?.contains("lookup") == true)
        check(command.diagnose(oldDump, "invalid json").status == SwiftSymbolGraphCommand.DigestStatus.FAILED)
        println("PASS actual API Digester clean, rename, and invalid-input diagnostics")
        command.extract(resolved).use { output ->
            check(output.evidence.exitCode == 0)
            check(output.graphFiles.size == 1)
            check(Files.readString(output.graphFiles.single()).contains("lookup(id:)"))
            check(output.xcodeVersion.isNotBlank())
            check(output.digesterFile?.isRegularFile() == true && output.inventoryDiagnostic == null)
            println("PASS actual Swift symbol graph extraction with spaces in artifact path")
        }
        val include = work.resolve("extra include path")
        Files.createDirectories(include)
        include.resolve("BridgeGuardExtra.h").writeText("#ifndef BRIDGEGUARD_TEST\n#error Compiler argument required\n#endif\n")
        header.writeText("#include \"BridgeGuardExtra.h\"\n" + Files.readString(header))
        command.extract(resolved, includePaths = listOf(include), compilerArguments = listOf("-Xcc", "-DBRIDGEGUARD_TEST")).use { output ->
            check(output.evidence.exitCode == 0)
            check(Files.readString(output.graphFiles.single()).contains("lookup(id:)"))
            println("PASS actual include path and compiler definition used in Swift extraction")
        }
        header.writeText("#error Invalid header\n")
        val error = runCatching { command.extract(resolved) }.exceptionOrNull()
        check(error is SwiftSymbolGraphCommand.ExtractionException && error.evidence?.exitCode != 0) { error.toString() }
        println("PASS actual missing/invalid Objective-C module yields extraction failure")
    } finally {
        Files.walk(work).use { it.sorted(Comparator.reverseOrder()).forEach { path -> Files.deleteIfExists(path) } }
    }
}
