package io.bridgeguard.cli

import io.bridgeguard.artifact.ArtifactResolver
import io.bridgeguard.compiler.SwiftSymbolGraphCommand
import io.bridgeguard.consumer.*
import io.bridgeguard.core.*
import io.bridgeguard.extractors.swift.SymbolGraphExtractor
import kotlinx.serialization.json.*
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.system.exitProcess

private const val VERSION = "0.1.0"
private val initialTarget = ApiTarget("ios", "simulator", "arm64")
private val artifactTarget = ArtifactResolver.Target.IOS_SIMULATOR_ARM64

fun main(args: Array<String>) {
    exitProcess(BridgeGuardCli().run(args.toList()))
}

class BridgeGuardCli {
    fun run(arguments: List<String>): Int {
        if (arguments.isEmpty() || arguments == listOf("--help")) {
            println(help)
            return 0
        }
        if (arguments == listOf("--version")) {
            println("BridgeGuard $VERSION")
            return 0
        }
        return try {
            when (arguments.first()) {
                "snapshot" -> snapshot(Options(arguments.drop(1), setOf("framework", "header", "graphs", "module", "output", "target", "deployment-target", "framework-search-path", "module-search-path"), setOf("framework-search-path", "module-search-path")))
                "compare" -> compare(Options(arguments.drop(1), setOf("baseline", "candidate", "format", "report", "color", "coverage", "current-version", "proposed-version", "zero-major-policy")))
                "check" -> check(Options(arguments.drop(1), setOf("old", "new", "target", "fixtures", "deployment-target", "format", "report", "color", "coverage", "current-version", "proposed-version", "zero-major-policy", "old-framework-path", "new-framework-path", "old-module-path", "new-module-path"), setOf("old-framework-path", "new-framework-path", "old-module-path", "new-module-path")))
                "doctor" -> {
                    require(arguments.size == 1) { "doctor does not accept options" }
                    doctor()
                }
                else -> throw IllegalArgumentException("Unknown command ${arguments.first()}; use --help")
            }
        } catch (error: Exception) {
            System.err.println("BridgeGuard: ${error.message ?: error.javaClass.simpleName}")
            if (arguments.contains("--verbose")) error.printStackTrace(System.err)
            2
        }
    }

    private fun snapshot(options: Options): Int {
        validateTarget(options.optional("target"))
        val graphs = options.optional("graphs")
        val framework = options.optional("framework")
        val header = options.optional("header")
        require(listOfNotNull(graphs, framework, header).size == 1) { "Specify exactly one of --framework, --header or --graphs" }
        val result = if (graphs != null) {
            require(options.optional("deployment-target") == null) { "Deployment target comes from existing symbol graph metadata" }
            require(options.paths("framework-search-path").isEmpty() && options.paths("module-search-path").isEmpty()) { "Search paths only apply to live framework extraction" }
            SymbolGraphExtractor().extract(Path.of(graphs), options.required("module"), initialTarget)
        } else if (header != null) {
            extractHeader(Path.of(header), options.required("module"), options.optional("deployment-target") ?: "15.0",
                options.paths("framework-search-path"), options.paths("module-search-path"))
        } else {
            require(options.optional("module") == null) { "Module name is resolved from the artifact" }
            extract(resolve(framework!!), options.optional("deployment-target") ?: "15.0", options.paths("framework-search-path"), options.paths("module-search-path"))
        }
        write(Path.of(options.required("output")), SnapshotJson.encode(result))
        println("Snapshot saved (${result.declarations.size} supported declarations; coverage is provisional)")
        return 0
    }

    private fun compare(options: Options): Int {
        strictCoverage(options)
        versionOptions(options)
        val baseline = SnapshotJson.decode(Files.readString(Path.of(options.required("baseline"))))
        val candidate = SnapshotJson.decode(Files.readString(Path.of(options.required("candidate"))))
        return report(CompatibilityEngine.compare(baseline, candidate), null, options)
    }

    private fun check(options: Options): Int {
        strictCoverage(options)
        versionOptions(options)
        validateTarget(options.optional("target"))
        val baseline = resolve(options.required("old"))
        val candidate = try {
            resolve(options.required("new"))
        } catch (error: ArtifactResolver.ResolutionException) {
            if (error.failure() != ArtifactResolver.Failure.MISSING_SLICE) throw error
            val confirmed = baseline.targetEvidence() == ArtifactResolver.TargetEvidence.XCFRAMEWORK_METADATA
            val finding = ArtifactFinding("BG014", if (confirmed) Severity.BREAKING else Severity.UNKNOWN,
                "Candidate artifact is missing the requested iOS simulator ARM64 slice", error.message.orEmpty(), baseline.targetEvidence().name)
            emit(null, null, options, artifactFinding = finding)
            return if (confirmed) 1 else 3
        }
        val deployment = options.optional("deployment-target") ?: "15.0"
        val oldFrameworkPaths = options.paths("old-framework-path")
        val newFrameworkPaths = options.paths("new-framework-path")
        val oldModulePaths = options.paths("old-module-path")
        val newModulePaths = options.paths("new-module-path")
        // Contract checks remain meaningful even when structural extraction fails, but that failure is never a compatibility pass.
        val contracts = options.optional("fixtures")?.let {
            ConsumerContractRunner().check(ContractConfiguration(baseline, candidate, Path.of(it), deployment,
                oldFrameworkPaths, newFrameworkPaths, oldModulePaths, newModulePaths))
        }
        val comparison = try {
            CompatibilityEngine.compare(extract(baseline, deployment, oldFrameworkPaths, oldModulePaths),
                extract(candidate, deployment, newFrameworkPaths, newModulePaths))
        } catch (error: Exception) {
            emit(null, contracts, options, error.message ?: "Extraction failed")
            return if (contracts?.status == ContractStatus.CONFIRMED_INCOMPATIBILITY) 1 else 2
        }
        return report(comparison, contracts, options)
    }

    private fun report(comparison: ComparisonReport, contracts: ContractResult?, options: Options): Int {
        val versions = versionOptions(options)
        val recommendation = versions?.let { (current, proposed, policy) ->
            SemVerPolicy.recommend(comparison, current, proposed, policy, contracts?.status == ContractStatus.CONFIRMED_INCOMPATIBILITY)
        }
        val contractsSatisfied = contracts == null || contracts.status == ContractStatus.PASSED
        val acceptUnchanged = !strictCoverage(options) && comparison.status == ComparisonStatus.INCONCLUSIVE &&
            comparison.observationsUnchanged && comparison.findings.isEmpty() && contractsSatisfied
        val acceptAdditions = !strictCoverage(options) && comparison.status == ComparisonStatus.INCONCLUSIVE &&
            comparison.onlyConfirmedAdditions && contractsSatisfied
        emit(comparison, contracts, options, recommendation = recommendation, acceptedUnchanged = acceptUnchanged,
            acceptedAdditions = acceptAdditions)
        return when {
            comparison.status == ComparisonStatus.BREAKING || contracts?.status == ContractStatus.CONFIRMED_INCOMPATIBILITY -> 1
            contracts?.status in setOf(ContractStatus.INVALID_CONFIGURATION, ContractStatus.TOOLCHAIN_FAILURE, ContractStatus.MISSING_DEPENDENCIES, ContractStatus.MODULE_IMPORT_FAILED) -> 2
            acceptUnchanged || acceptAdditions -> 0
            comparison.status != ComparisonStatus.COMPATIBLE || !contractsSatisfied -> 3
            else -> 0
        }
    }

    private fun strictCoverage(options: Options): Boolean = when (options.optional("coverage") ?: "observed") {
        "observed" -> false
        "strict" -> true
        else -> throw IllegalArgumentException("Invalid --coverage: expected observed or strict")
    }

    private fun emit(comparison: ComparisonReport?, contracts: ContractResult?, options: Options, extractionError: String? = null, artifactFinding: ArtifactFinding? = null, recommendation: VersionRecommendation? = null, acceptedUnchanged: Boolean = false, acceptedAdditions: Boolean = false) {
        val format = options.optional("format") ?: "console"
        val color = when (options.optional("color") ?: "never") {
            "never" -> false
            "always" -> true
            "auto" -> System.console() != null
            else -> throw IllegalArgumentException("Invalid --color: expected never, always or auto")
        }
        val output = when (format) {
            "console" -> humanReport(comparison, contracts, extractionError, artifactFinding, recommendation, markdown = false, acceptedUnchanged = acceptedUnchanged, acceptedAdditions = acceptedAdditions)
            "markdown" -> humanReport(comparison, contracts, extractionError, artifactFinding, recommendation, markdown = true, acceptedUnchanged = acceptedUnchanged, acceptedAdditions = acceptedAdditions)
            "json" -> jsonReport(comparison, contracts, extractionError, artifactFinding, recommendation, acceptedUnchanged, acceptedAdditions)
            else -> throw IllegalArgumentException("Unknown report format: $format")
        }
        options.optional("report")?.let { write(Path.of(it), output) }
        print(if (format == "console" && color) colorReport(output) else output)
    }

    private fun colorReport(report: String): String = report.lineSequence().joinToString("\n") { line ->
        val status = when {
            line.startsWith("Overall result: ") -> line.removePrefix("Overall result: ")
            line.startsWith("Structural result: ") -> line.removePrefix("Structural result: ")
            line.startsWith("BG") -> line.substringAfter('[', "").substringBefore(']')
            line.startsWith("CONFIRMED_INCOMPATIBILITY:") -> "BREAKING"
            line.startsWith("PASSED:") -> "COMPATIBLE"
            else -> ""
        }
        val code = when (status) {
            "BREAKING" -> "31"
            "POTENTIAL_BREAKING", "INCONCLUSIVE", "UNKNOWN" -> "33"
            "COMPATIBLE" -> "32"
            else -> null
        }
        if (code == null) line else "\u001b[${code}m$line\u001b[0m"
    }

    private fun versionOptions(options: Options): Triple<SemVer, SemVer, ZeroMajorPolicy>? {
        val current = options.optional("current-version")
        val proposed = options.optional("proposed-version")
        val policyName = options.optional("zero-major-policy")
        if (current == null && proposed == null && policyName == null) return null
        require(current != null && proposed != null) { "Version recommendations require both --current-version and --proposed-version" }
        val policy = when (policyName ?: "minor") {
            "minor" -> ZeroMajorPolicy.MINOR
            "major" -> ZeroMajorPolicy.MAJOR
            else -> throw IllegalArgumentException("Invalid --zero-major-policy: $policyName")
        }
        return Triple(SemVer.parse(current), SemVer.parse(proposed), policy)
    }

    private fun resolve(path: String): ArtifactResolver.ResolvedFramework = ArtifactResolver().resolve(Path.of(path), artifactTarget)

    private fun extract(framework: ArtifactResolver.ResolvedFramework, deployment: String, frameworkPaths: List<Path>, modulePaths: List<Path>): ApiSnapshot =
        SwiftSymbolGraphCommand().extract(framework, deployment, frameworkPaths, modulePaths).use { generated ->
            val extractor = SymbolGraphExtractor()
            val graph = extractor.extractFiles(generated.graphFiles, framework.moduleName(), initialTarget)
            val snapshot = generated.digesterFile?.let { extractor.corroborateLiveInventory(graph, it, framework.publicHeaders()) } ?: graph
            val metadata = snapshot.extraction.copy(toolchain = snapshot.extraction.toolchain + mapOf(
                "swiftVersion" to generated.swiftVersion, "sdkVersion" to generated.sdkVersion,
                "xcodeVersion" to generated.xcodeVersion, "targetEvidence" to framework.targetEvidence().name
            ), limitations = snapshot.extraction.limitations + listOfNotNull(generated.inventoryDiagnostic))
            snapshot.copy(extraction = metadata)
        }

    private fun extractHeader(header: Path, module: String, deployment: String, frameworkPaths: List<Path>, modulePaths: List<Path>): ApiSnapshot {
        require(Files.isRegularFile(header) && Files.isReadable(header) && header.fileName.toString().endsWith(".h")) { "Expected a readable Objective-C .h file: $header" }
        require(module.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) { "Invalid module name: $module" }
        val temp = Files.createTempDirectory("bridgeguard-header-")
        try {
            val framework = temp.resolve("$module.framework")
            val umbrella = framework.resolve("Headers/$module.h")
            Files.createDirectories(umbrella.parent)
            Files.copy(header, umbrella)
            val moduleMap = framework.resolve("Modules/module.modulemap")
            Files.createDirectories(moduleMap.parent)
            Files.writeString(moduleMap, "framework module $module { umbrella header \"$module.h\" export * }\n")
            val snapshot = extract(resolve(framework.toString()), deployment, frameworkPaths, modulePaths)
            return snapshot.copy(extraction = snapshot.extraction.copy(limitations = snapshot.extraction.limitations +
                "Header-only extraction does not establish framework binary or architecture availability."))
        } finally {
            Files.walk(temp).use { it.sorted(Comparator.reverseOrder()).forEach { path -> Files.deleteIfExists(path) } }
        }
    }

    private fun validateTarget(value: String?) = require(value == null || value == initialTarget.toString()) {
        "Unsupported target $value. Supported target: $initialTarget"
    }

    private fun doctor(): Int {
        if (!System.getProperty("os.name").startsWith("Mac")) {
            println("Apple compiler integration requires macOS; saved snapshot comparison is platform-independent.")
            return 2
        }
        val commands = listOf(listOf("xcodebuild", "-version"), listOf("xcodebuild", "-checkFirstLaunchStatus"), listOf("xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"),
            listOf("xcrun", "swiftc", "--version"), listOf("xcrun", "--find", "swift-symbolgraph-extract"),
            listOf("xcrun", "--find", "swift-api-digester"), listOf("xcrun", "--find", "clang"))
        var failures = 0
        for (command in commands) {
            val process = try { ProcessBuilder(command).redirectErrorStream(true).start() } catch (error: IOException) {
                println("FAIL ${command.joinToString(" ")}: ${error.message}"); failures++; continue
            }
            val output = process.inputStream.bufferedReader().readText().trim()
            val status = process.waitFor()
            println("${if (status == 0) "PASS" else "FAIL"} ${command.joinToString(" ")}\n$output")
            if (status != 0) failures++
        }
        return if (failures == 0) 0 else 2
    }

    private fun write(path: Path, text: String) {
        val destination = path.toAbsolutePath().normalize()
        Files.createDirectories(destination.parent)
        val temporary = Files.createTempFile(destination.parent, ".bridgeguard-", ".tmp")
        try {
            Files.writeString(temporary, text)
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private val help = """
        BridgeGuard $VERSION — Swift API compatibility validator

        snapshot --framework ARTIFACT --output FILE [--target ios-simulator-arm64]
        snapshot --header HEADER --module NAME --output FILE
        snapshot --graphs DIRECTORY --module NAME --output FILE
        compare --baseline FILE --candidate FILE [--format console|json|markdown] [--report FILE]
        check --old ARTIFACT --new ARTIFACT [--fixtures DIRECTORY] [--format console|json|markdown] [--report FILE]
        Search paths: snapshot --framework-search-path PATH --module-search-path PATH
        check --old-framework-path PATH --new-framework-path PATH --old-module-path PATH --new-module-path PATH
        Search path options may be repeated.
        compare/check --color never|auto|always (console only)
        compare/check --coverage observed|strict (default observed)
        compare/check --current-version 1.4.0 --proposed-version 1.5.0 [--zero-major-policy minor|major]
        doctor
        --version
        --help

        Exit codes for comparison: 0 compatible or observed coverage accepted, 1 breaking change,
        2 execution/configuration failure, 3 potential or inconclusive analysis.
        Apple artifact extraction currently supports ios-simulator-arm64. Graph coverage remains provisional.
    """.trimIndent()
}

private class Options(arguments: List<String>, allowed: Set<String>, repeatable: Set<String> = emptySet()) {
    private val values = mutableMapOf<String, MutableList<String>>()
    init {
        var index = 0
        while (index < arguments.size) {
            val flag = arguments[index++]
            if (flag == "--verbose") continue
            require(flag.startsWith("--") && flag.removePrefix("--") in allowed) { "Unknown option $flag" }
            require(index < arguments.size && !arguments[index].startsWith("--")) { "Option $flag requires a value" }
            val key = flag.removePrefix("--")
            val optionValues = values.getOrPut(key) { mutableListOf() }
            require(optionValues.isEmpty() || key in repeatable) { "Duplicate option $flag" }
            optionValues.add(arguments[index++])
        }
    }
    fun optional(key: String): String? = values[key]?.singleOrNull()
    fun paths(key: String): List<Path> = values[key].orEmpty().map(Path::of)
    fun required(key: String): String = optional(key) ?: throw IllegalArgumentException("Missing --$key")
}
