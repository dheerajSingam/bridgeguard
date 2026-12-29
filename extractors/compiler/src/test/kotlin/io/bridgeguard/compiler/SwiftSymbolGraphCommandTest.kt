package io.bridgeguard.compiler

import io.bridgeguard.artifact.ArtifactResolver
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText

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
        check(runCatching { command.extract(resolved, deploymentTarget = "invalid") }.exceptionOrNull() is SwiftSymbolGraphCommand.ExtractionException)
        if (!System.getProperty("os.name").startsWith("Mac")) {
            check(runCatching { command.extract(resolved) }.exceptionOrNull() is SwiftSymbolGraphCommand.ExtractionException)
            println("PASS unsupported non-macOS compiler invocation; integration skipped")
            return
        }
        command.extract(resolved).use { output ->
            check(output.evidence.exitCode == 0)
            check(output.graphFiles.size == 1)
            check(Files.readString(output.graphFiles.single()).contains("lookup(id:)"))
            check(output.xcodeVersion.isNotBlank())
            check(output.digesterFile == null && output.inventoryDiagnostic != null)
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
