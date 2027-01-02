package io.bridgeguard.consumer

import io.bridgeguard.artifact.ArtifactResolver
import io.bridgeguard.artifact.CompilerArguments
import io.bridgeguard.artifact.ProcessLifecycle
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.writeText

fun main(args: Array<String>) {
    val root = Path.of(args.single())
    val probe = root.resolve("fixtures/importer-probe")
    val work = Files.createTempDirectory("bridgeguard consumer test ")
    val resolver = ArtifactResolver()
    val target = ArtifactResolver.Target.IOS_SIMULATOR_ARM64
    try {
        fun framework(variant: String): ArtifactResolver.ResolvedFramework {
            val dir = work.resolve(variant).resolve("BridgeSample.framework")
            val header = dir.resolve("Headers/BridgeSample.h")
            Files.createDirectories(header.parent)
            Files.copy(probe.resolve("$variant/BridgeSample.h"), header)
            val map = dir.resolve("Modules/module.modulemap")
            Files.createDirectories(map.parent)
            map.writeText("framework module BridgeSample { umbrella header \"BridgeSample.h\" export * }\n")
            return resolver.resolve(dir, target)
        }
        val baseline = framework("baseline")
        val candidate = framework("candidate")
        val runner = ConsumerContractRunner()
        val source = work.resolve("source fixtures")
        Files.createDirectories(source)
        Files.copy(probe.resolve("swift/Consumer.swift"), source.resolve("Consumer.swift"))
        val config = ContractConfiguration(baseline, candidate, source)
        check(runner.check(config.copy(fixtures = work.resolve("missing"))).status == ContractStatus.INVALID_CONFIGURATION)
        check(runner.check(config.copy(deploymentTarget = "abc")).status == ContractStatus.INVALID_CONFIGURATION)
        println("PASS invalid configuration and deployment target")
        testCompilerArgumentSafety(runner, config, work)
        testFixtureDiscovery(work)
        testProcessLifecycle(work)
        if (!System.getProperty("os.name").startsWith("Mac")) {
            check(runner.check(config).status == ContractStatus.TOOLCHAIN_FAILURE)
            println("PASS Apple toolchain requirement; Swift integration not run on this host")
            return
        }
        val regression = runner.check(config)
        check(regression.status == ContractStatus.CONFIRMED_INCOMPATIBILITY) { regression.toString() }
        check(regression.baselineCompile?.exitCode == 0 && regression.candidateCompile?.exitCode == 1)
        check(regression.candidateCompile?.stderr?.contains("has no member 'lookup'") == true)
        println("PASS real Swift baseline success / candidate exported-name regression (paths with spaces)")

        // A stable fixture in the configured directory cannot mask a regression fixture behind a directory link.
        val linkedRoot = Files.createDirectory(work.resolve("linked fixtures"))
        linkedRoot.resolve("Stable.swift").writeText("import BridgeSample\nfunc stable() {}\n")
        Files.createSymbolicLink(linkedRoot.resolve("Hidden"), source)
        val rejected = runner.check(config.copy(fixtures = linkedRoot))
        check(rejected.status == ContractStatus.INVALID_CONFIGURATION &&
            rejected.explanation.contains("escapes its source directory")) { rejected.toString() }
        Files.delete(linkedRoot.resolve("Hidden"))
        val linkedInside = Files.createDirectory(linkedRoot.resolve("ZActual"))
        Files.copy(source.resolve("Consumer.swift"), linkedInside.resolve("Consumer.swift"))
        Files.createSymbolicLink(linkedRoot.resolve("Alias"), Path.of("ZActual"))
        val followed = runner.check(config.copy(fixtures = linkedRoot))
        check(followed.status == ContractStatus.CONFIRMED_INCOMPATIBILITY &&
            followed.baselineCompile?.exitCode == 0 && followed.candidateCompile?.exitCode == 1 &&
            followed.candidateCompile.command.count { it.endsWith("Consumer.swift") } == 1 &&
            followed.candidateCompile.command.any { it.endsWith("/Alias/Consumer.swift") }) { followed.toString() }
        println("PASS linked fixture discovery, external link rejection, and one compilation per physical source")

        val same = runner.check(config.copy(candidate = baseline))
        check(same.status == ContractStatus.PASSED) { same.toString() }
        println("PASS unchanged Swift API against both artifacts")
        val noHistory = runner.check(config.copy(baseline = null, candidate = baseline))
        check(noHistory.status == ContractStatus.INCONCLUSIVE && noHistory.baselineCompile == null && noHistory.candidateCompile?.exitCode == 0)
        val noHistoryFailure = runner.check(config.copy(baseline = null))
        check(noHistoryFailure.status == ContractStatus.INCONCLUSIVE && noHistoryFailure.baselineCompile == null && noHistoryFailure.candidateCompile?.exitCode == 1)
        println("PASS candidate-only successful and failing fixtures remain inconclusive without historical artifact")
        // When the old Swift API matches the Objective-C selector, the importer can emit a
        // renamed-to diagnostic instead of the more common missing-member error.
        val renameHeader = candidate.publicHeaders().single()
        val oldHeader = baseline.publicHeaders().single()
        val oldText = Files.readString(oldHeader)
        val newText = Files.readString(renameHeader)
        val renameFixture = work.resolve("rename fixture")
        Files.createDirectories(renameFixture)
        renameFixture.resolve("Rename.swift").writeText("import BridgeSample\nfunc use(_ service: UserService) { _ = service.explicit() }\n")
        val nullabilityFixture = work.resolve("nullability fixture")
        Files.createDirectories(nullabilityFixture)
        nullabilityFixture.resolve("Nullable.swift").writeText("import BridgeSample\nfunc use(_ service: UserService) { service.accept(value: nil) }\n")
        try {
            oldHeader.writeText(oldText.replace("@end", "- (NSString *)explicit __attribute__((swift_name(\"explicit()\")));\n- (void)acceptValue:(NSString * _Nullable)value __attribute__((swift_name(\"accept(value:)\")));\n@end"))
            renameHeader.writeText(newText.replace("@end", "- (NSString *)explicit __attribute__((swift_name(\"revised()\")));\n- (void)acceptValue:(NSString *)value __attribute__((swift_name(\"accept(value:)\")));\n@end"))
            val renamed = runner.check(config.copy(fixtures = renameFixture))
            check(renamed.status == ContractStatus.CONFIRMED_INCOMPATIBILITY && renamed.candidateCompile?.stderr?.contains("has been renamed to") == true) { renamed.toString() }
            println("PASS attributable Swift renamed-to diagnostic")
            val nullability = runner.check(config.copy(fixtures = nullabilityFixture))
            check(nullability.status == ContractStatus.CONFIRMED_INCOMPATIBILITY && nullability.candidateCompile?.stderr?.contains("is not compatible with expected argument type") == true) { nullability.toString() }
            println("PASS attributable nil argument type diagnostic")
        } finally {
            oldHeader.writeText(oldText)
            renameHeader.writeText(newText)
        }
        val conformanceFixture = work.resolve("conformance fixture")
        Files.createDirectories(conformanceFixture)
        conformanceFixture.resolve("Conformance.swift").writeText(
            "import BridgeSample\nfunc use(_ service: UserService) { let _: any Marked = service }\n")
        try {
            val protocol = "@protocol Marked\n@end\n"
            oldHeader.writeText(oldText.replace("NS_ASSUME_NONNULL_BEGIN", "NS_ASSUME_NONNULL_BEGIN\n" + protocol)
                .replace("@interface BGUserService : NSObject", "@interface BGUserService : NSObject <Marked>"))
            renameHeader.writeText(newText.replace("NS_ASSUME_NONNULL_BEGIN", "NS_ASSUME_NONNULL_BEGIN\n" + protocol))
            val conformance = runner.check(config.copy(fixtures = conformanceFixture))
            check(conformance.status == ContractStatus.CONFIRMED_INCOMPATIBILITY &&
                conformance.baselineCompile?.exitCode == 0 && conformance.candidateCompile?.exitCode == 1 &&
                conformance.candidateCompile.stderr.contains("does not conform to specified type")) { conformance.toString() }
            println("PASS attributable Swift protocol conversion diagnostic")
            conformanceFixture.resolve("Conformance.swift").writeText(
                "import BridgeSample\nfunc use(_ service: UserService) -> any Marked { service }\n")
            val returned = runner.check(config.copy(fixtures = conformanceFixture))
            check(returned.status == ContractStatus.CONFIRMED_INCOMPATIBILITY &&
                returned.baselineCompile?.exitCode == 0 && returned.candidateCompile?.exitCode == 1 &&
                returned.candidateCompile.stderr.contains("return expression of type")) { returned.toString() }
            println("PASS attributable Swift return expression conformance diagnostic")
        } finally {
            oldHeader.writeText(oldText)
            renameHeader.writeText(newText)
        }
        val returnFixture = Files.createDirectories(work.resolve("return fixture"))
        returnFixture.resolve("Return.swift").writeText("import BridgeSample\nfunc use(_ service: UserService) -> String { service.hiddenValue() }\n")
        try {
            oldHeader.writeText(oldText.replace("@end", "- (NSString *)hiddenValue;\n@end"))
            renameHeader.writeText(newText.replace("@end", "- (int)hiddenValue;\n@end"))
            val returned = runner.check(config.copy(fixtures = returnFixture))
            check(returned.status == ContractStatus.CONFIRMED_INCOMPATIBILITY &&
                returned.baselineCompile?.exitCode == 0 && returned.candidateCompile?.exitCode == 1 &&
                returned.candidateCompile.stderr.contains("cannot convert return expression of type")) { returned.toString() }
            println("PASS attributable Swift return type conversion diagnostic")
        } finally {
            oldHeader.writeText(oldText)
            renameHeader.writeText(newText)
        }
        // Newly ambiguous type lookup and a method converted to a property are attributable source failures.
        val ambiguityFixture = Files.createDirectory(work.resolve("ambiguity fixture"))
        ambiguityFixture.resolve("Date.swift").writeText("import Foundation\nimport BridgeSample\nfunc use(_ date: Date) {}\n")
        val methodFixture = Files.createDirectory(work.resolve("method fixture"))
        methodFixture.resolve("Callable.swift").writeText("import BridgeSample\nfunc use(_ service: UserService) { _ = service.changeable() }\n")
        try {
            renameHeader.writeText(newText + "\n__attribute__((swift_name(\"Date\"))) @interface BGDate : NSObject\n@end\n")
            val ambiguity = runner.check(config.copy(fixtures = ambiguityFixture))
            check(ambiguity.status == ContractStatus.CONFIRMED_INCOMPATIBILITY &&
                ambiguity.baselineCompile?.exitCode == 0 && ambiguity.candidateCompile?.exitCode == 1 &&
                ambiguity.candidateCompile.stderr.contains("is ambiguous for type lookup in this context")) { ambiguity.toString() }
            println("PASS attributable Swift type lookup ambiguity")

            oldHeader.writeText(oldText.replace("@end", "- (NSString *)changeable;\n@end"))
            renameHeader.writeText(newText.replace("@end", "@property (readonly) NSString *changeable;\n@end"))
            val property = runner.check(config.copy(fixtures = methodFixture))
            check(property.status == ContractStatus.CONFIRMED_INCOMPATIBILITY &&
                property.baselineCompile?.exitCode == 0 && property.candidateCompile?.exitCode == 1 &&
                property.candidateCompile.stderr.contains("cannot call value of non-function type")) { property.toString() }
            println("PASS attributable method-to-property incompatibility")
        } finally {
            oldHeader.writeText(oldText)
            renameHeader.writeText(newText)
        }
        val missingImport = work.resolve("bad fixtures")
        Files.createDirectories(missingImport)
        missingImport.resolve("Bad.swift").writeText("import DefinitelyMissingBridgeGuardModule\n")
        val missing = runner.check(config.copy(fixtures = missingImport))
        check(missing.status == ContractStatus.MISSING_DEPENDENCIES) { missing.toString() }
        check(missing.candidateCompile == null)
        println("PASS missing dependencies are not classified as regression")
        // A malformed generated header may produce the generic "could not build Objective-C module"
        // diagnostic even when every dependency exists. Preserve that distinction.
        val brokenHeader = work.resolve("malformed/BridgeSample.framework/Headers/BridgeSample.h")
        Files.createDirectories(brokenHeader.parent)
        brokenHeader.writeText("#import <Foundation/Foundation.h>\n#error Malformed generated declaration\n")
        val brokenMap = brokenHeader.parent.parent.resolve("Modules/module.modulemap")
        Files.createDirectories(brokenMap.parent)
        brokenMap.writeText("framework module BridgeSample { umbrella header \"BridgeSample.h\" export * }\n")
        val brokenModule = resolver.resolve(brokenHeader.parent.parent, target)
        val malformed = runner.check(config.copy(candidate = brokenModule))
        check(malformed.status == ContractStatus.MODULE_IMPORT_FAILED) { malformed.toString() }
        check(malformed.candidateImport?.exitCode == 1 && malformed.candidateCompile == null)
        println("PASS malformed candidate module is distinguished from missing dependencies")

        missingImport.resolve("Bad.swift").writeText("import BridgeSample\nfunc example(_ service: UserService) { service.notInBaseline() }\n")
        val invalidBaseline = runner.check(config.copy(fixtures = missingImport))
        check(invalidBaseline.status == ContractStatus.BASELINE_COMPILATION_FAILED) { invalidBaseline.toString() }
        check(invalidBaseline.candidateCompile == null)
        println("PASS baseline compilation failure stops candidate comparison")
        // Compile the actual generated Kotlin/Native header surface captured in Phase 0.
        // These reconstructed modules intentionally need no binary because the contract is source type-checking.
        val captured = root.resolve("fixtures/feasibility/evidence/kmp-exported-name/extraction")
        fun capturedFramework(variant: String): ArtifactResolver.ResolvedFramework {
            val generated = captured.resolve(variant)
            val dir = work.resolve("kmp-$variant/Shared.framework")
            Files.createDirectories(dir.resolve("Headers"))
            Files.createDirectories(dir.resolve("Modules"))
            Files.copy(generated.resolve("Shared.h"), dir.resolve("Headers/Shared.h"))
            Files.copy(generated.resolve("module.modulemap"), dir.resolve("Modules/module.modulemap"))
            // Do not advertise a binary that is absent from this header-only source fixture.
            val metadata = Files.readString(generated.resolve("Info.plist"))
                .replace("    <key>CFBundleExecutable</key>\n    <string>Shared</string>\n", "")
            dir.resolve("Info.plist").writeText(metadata)
            return resolver.resolve(dir, target)
        }
        val kmpResult = runner.check(ContractConfiguration(capturedFramework("baseline"), capturedFramework("exported-name"),
            root.resolve("fixtures/feasibility/swift")))
        check(kmpResult.status == ContractStatus.CONFIRMED_INCOMPATIBILITY) { kmpResult.toString() }
        check(kmpResult.baselineCompile?.exitCode == 0 && kmpResult.candidateCompile?.exitCode == 1)
        check(kmpResult.candidateCompile.stderr.contains("has no member 'getUser'"))
        println("PASS real Swift compilation against captured Kotlin/Native generated headers and quoted module maps")

    } finally {
        Files.walk(work).use { it.sorted(Comparator.reverseOrder()).forEach { path -> Files.deleteIfExists(path) } }
    }
}

private fun testFixtureDiscovery(work: Path) {
    val root = Files.createDirectory(work.resolve("fixture discovery"))
    val physical = Files.createDirectory(root.resolve("ZActual"))
    physical.resolve("Consumer.swift").writeText("func consumer() {}\n")
    Files.createSymbolicLink(root.resolve("Alias"), Path.of("ZActual"))
    check(discoverFixtureSources(root).map { root.toRealPath().relativize(it).toString() } == listOf("Alias/Consumer.swift"))

    fun rejected(link: Path, target: Path, message: String) {
        Files.createSymbolicLink(link, target)
        try {
            val failure = runCatching { discoverFixtureSources(root) }.exceptionOrNull()
            check(failure is IOException && failure.message?.contains(message) == true) { failure.toString() }
        } finally {
            Files.delete(link)
        }
    }
    rejected(physical.resolve("Loop"), root, "Symlink cycle")
    rejected(root.resolve("Missing"), Path.of("does-not-exist"), "Cannot access linked fixture")
    rejected(root.resolve("Outside"), Files.createDirectory(work.resolve("outside fixture discovery")), "escapes its source directory")
    // A non-regular .swift entry is not a readable fixture and must not be silently skipped.
    val pipe = root.resolve("Unreadable.swift")
    if (System.getProperty("os.name").startsWith("Mac") || System.getProperty("os.name").startsWith("Linux")) {
        check(ProcessBuilder("mkfifo", pipe.toString()).start().waitFor() == 0)
        val failure = runCatching { discoverFixtureSources(root) }.exceptionOrNull()
        check(failure is IOException && failure.message?.contains("Cannot read Swift fixture") == true)
        Files.delete(pipe)
    }
    println("PASS fixture discovery detects cycles, dangling links, and external directory links")
}

private fun testProcessLifecycle(work: Path) {
    fun test(interrupt: Boolean): Boolean {
        val marker = work.resolve(if (interrupt) "interrupt.pid" else "timeout.pid")
        val compiler = ProcessBuilder("/bin/sh", "-c", "/bin/sleep 60 & echo \$! > \"\$1\"; wait", "compiler", marker.toString()).start()
        val result = AtomicReference<Any>()
        val worker = Thread {
            try {
                result.set(ProcessLifecycle.waitFor(compiler, if (interrupt) 60 else 2))
            } catch (error: InterruptedException) {
                result.set(error)
            }
        }
        var child: ProcessHandle? = null
        try {
            worker.start()
            val markerDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while ((!Files.exists(marker) || Files.size(marker) == 0L) && System.nanoTime() < markerDeadline) Thread.sleep(10)
            check(Files.exists(marker))
            child = ProcessHandle.of(Files.readString(marker).trim().toLong()).orElseThrow()
            val enumerationAvailable = try {
                check(compiler.descendants().use { it.anyMatch { descendant -> descendant.pid() == child.pid() } })
                true
            } catch (error: RuntimeException) {
                // Managed macOS can prohibit native process enumeration, even for a child we started.
                if (error.message != "Operation not permitted") throw error
                println("BLOCKED descendant cancellation assertion: OS denies process enumeration")
                false
            }
            if (interrupt) worker.interrupt()
            worker.join(5000)
            check(!worker.isAlive && if (interrupt) result.get() is InterruptedException else result.get() == false)
            check(!compiler.isAlive) { "Compiler process survived cancellation" }
            if (enumerationAvailable) {
                val childDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
                while (child.isAlive && System.nanoTime() < childDeadline) Thread.sleep(10)
                check(!child.isAlive) { "Compiler descendant survived cancellation: ${child.pid()}" }
            }
            return enumerationAvailable
        } finally {
            child?.destroyForcibly()
            compiler.destroyForcibly()
            if (worker.isAlive) worker.interrupt()
        }
    }

    if (System.getProperty("os.name").startsWith("Mac") || System.getProperty("os.name").startsWith("Linux")) {
        val interruptDescendants = test(interrupt = true)
        val timeoutDescendants = test(interrupt = false)
        println("PASS direct compiler process terminates on interruption and timeout")
        if (interruptDescendants && timeoutDescendants) println("PASS compiler descendants terminate on interruption and timeout")
    }
}

private fun testCompilerArgumentSafety(runner: ConsumerContractRunner, config: ContractConfiguration, work: Path) {
    val approved = work.resolve("approved.json")
    approved.writeText("approved baseline")
    val safe = listOf("-D", "FEATURE", "-DOTHER_FEATURE", "-Xcc", "-DFEATURE=1",
        "-Xcc", "-UOLD_FEATURE", "-warnings-as-errors", "-Xcc", "-Wno-deprecated-declarations",
        "-swift-version", "6")
    CompilerArguments.validate(safe)
    val dangerous = listOf(
        listOf("-Xfrontend", "-serialize-diagnostics-path", "-Xfrontend", approved.toString()),
        listOf("-o", approved.toString()),
        listOf("@${approved}"),
        listOf("-Xcc", "-fmodule-map-file=${approved}"),
        listOf("-Xcc", "-Wp,-MF,${approved}"),
        listOf("-Xcc", "@${approved}"),
        listOf("-D", "-serialize-diagnostics-path"),
        listOf("-swift-version", "@${approved}"),
        listOf("-Xcc"),
    )
    for (arguments in dangerous) {
        val old = runner.check(config.copy(baselineCompilerArguments = arguments))
        val new = runner.check(config.copy(candidateCompilerArguments = arguments))
        check(old.status == ContractStatus.INVALID_CONFIGURATION && new.status == ContractStatus.INVALID_CONFIGURATION) {
            "Unexpected result for ${arguments.first()}: ${old.status}, ${new.status}"
        }
        check(old.explanation.contains("Unsupported custom compiler argument") &&
            new.explanation.contains("Unsupported custom compiler argument"))
        check(Files.readString(approved) == "approved baseline")
        check(old.sdkProbe == null && new.sdkProbe == null)
    }
    println("PASS both consumer compiler argument lists reject output-writing and indirect arguments before any compiler invocation")
}
