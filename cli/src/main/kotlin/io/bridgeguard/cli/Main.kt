package io.bridgeguard.cli

import io.bridgeguard.artifact.ArtifactResolver
import io.bridgeguard.artifact.CompilerArguments
import io.bridgeguard.artifact.ProcessLifecycle
import io.bridgeguard.compiler.SwiftSymbolGraphCommand
import io.bridgeguard.consumer.*
import io.bridgeguard.core.*
import io.bridgeguard.extractors.swift.SymbolGraphExtractor
import kotlinx.serialization.json.*
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

private const val VERSION = "0.2.3"
private val initialTarget = ApiTarget("ios", "simulator", "arm64")
private val artifactTarget = ArtifactResolver.Target.IOS_SIMULATOR_ARM64
private val snapshotInputs = setOf("framework-search-path", "module-search-path", "include-path", "compiler-arg", "dependency-artifact")
private val sideInputs = listOf("old", "new").flatMap { side ->
    listOf("framework-path", "module-path", "include-path", "compiler-arg", "dependency-artifact").map { "$side-$it" }
}.toSet()
private val comparisonOptions = setOf("format", "report", "color", "coverage", "current-version", "proposed-version", "zero-major-policy")
private val contractOptions = setOf("fixtures", "old", "new", "target", "deployment-target") + sideInputs
private val protectedInputOptions = setOf("baseline", "candidate", "old", "new", "fixtures", "framework", "header", "graphs") +
    (snapshotInputs + sideInputs).filterNot { it.endsWith("compiler-arg") }

fun main(args: Array<String>) {
    exitProcess(BridgeGuardCli().run(args.toList()))
}

class BridgeGuardCli(private val concise: Boolean = false, private val allowHarmlessCoverage: Boolean = false) {
    fun run(arguments: List<String>): Int {
        if (arguments.isEmpty() || arguments.singleOrNull() in setOf("--help", "-h", "help")) {
            println(help)
            return 0
        }
        if (arguments.singleOrNull() in setOf("--version", "version")) {
            println("BridgeGuard $VERSION")
            return 0
        }
        val helpCommand = when {
            arguments.size == 2 && arguments[1] in setOf("--help", "-h") -> arguments[0]
            arguments.size == 2 && arguments[0] == "help" -> arguments[1]
            else -> null
        }
        if (helpCommand in subcommandHelp) {
            println(subcommandHelp.getValue(helpCommand!!))
            return 0
        }
        val command = arguments.first()
        var options: Options? = null
        return try {
            when (command) {
                "snapshot" -> {
                    options = Options(arguments.drop(1), setOf("framework", "header", "graphs", "module", "output", "target", "deployment-target", "kotlin-compiler-version") + snapshotInputs, snapshotInputs)
                    options.validate()
                    snapshot(options)
                }
                "compare", "check" -> {
                    val inputs = if (command == "compare") setOf("baseline", "candidate") else setOf("old-kotlin-compiler-version", "new-kotlin-compiler-version")
                    options = Options(arguments.drop(1), inputs + comparisonOptions + contractOptions, sideInputs)
                    beginReport(options)
                    options.validate()
                    validateReportOptions(options)
                    if (command == "compare") compare(options) else check(options)
                }
                "doctor" -> {
                    require(arguments.size == 1) { "doctor does not accept options" }
                    doctor()
                }
                else -> throw IllegalArgumentException("Unknown command ${arguments.first()}; use --help")
            }
        } catch (error: Exception) {
            val message = error.message ?: error.javaClass.simpleName
            System.err.println("BridgeGuard: $message")
            if (arguments.contains("--verbose")) error.printStackTrace(System.err)
            if (command in setOf("compare", "check") && options != null) {
                // The initial ERROR marker already invalidated any earlier PASS. Replace
                // it with the current failure when possible, including option parsing errors.
                val failure = failureReport(options, message)
                try {
                    options.reportDestinations.forEach { OutputSafety.write(it, failure) }
                } catch (writeError: Exception) {
                    System.err.println("BridgeGuard: Could not save the failure report: ${writeError.message}")
                }
                if (concise) {
                    print(humanReport(null, null, message, null, null, markdown = false, compact = true))
                    options.reportDestinations.forEach { println("Detailed report: $it") }
                } else print(failure)
            }
            2
        } finally {
            options?.reportLeases?.asReversed()?.forEach { lease ->
                try {
                    lease.close()
                } catch (error: IOException) {
                    System.err.println("BridgeGuard: Could not release report lock: ${error.message}")
                }
            }
        }
    }

    private fun beginReport(options: Options) {
        val requested = options.paths("report")
        if (requested.isEmpty()) return
        // Validate every explicit destination before touching any of them.
        val destinations = mutableSetOf<Path>()
        var invalidOutput: Exception? = null
        val inputs = protectedPaths(options)
        for (path in requested) {
            try {
                destinations.add(OutputSafety.validate(path, *inputs))
            } catch (error: Exception) {
                if (invalidOutput == null) invalidOutput = error
            }
        }
        // Remove old results before any compilation or validation can fail. If
        // this process is interrupted, each destination will be absent or ERROR.
        // Ordered acquisition also prevents deadlock for malformed duplicate-output invocations.
        for (output in destinations.sorted()) {
            try {
                options.reportLeases += OutputSafety.lease(output, inputs + destinations)
                options.reportDestinations = options.reportDestinations + listOf(output)
            } catch (error: Exception) {
                if (invalidOutput == null) invalidOutput = error
            }
        }
        for (output in options.reportDestinations) {
            Files.deleteIfExists(output)
            OutputSafety.write(output, failureReport(options, "Verification started but has not completed. Rerun the check and inspect its exit code."))
        }
        invalidOutput?.let { throw it }
    }

    private fun protectedPaths(options: Options): Array<Path> =
        protectedInputOptions.flatMap { options.paths(it) }.toTypedArray()

    private fun validateReportOptions(options: Options) {
        require((options.optional("format") ?: "console") in setOf("console", "markdown", "json")) {
            "Unknown report format: ${options.optional("format")}"
        }
        require((options.optional("color") ?: "never") in setOf("never", "always", "auto")) {
            "Invalid --color: expected never, always or auto"
        }
    }

    private fun failureReport(options: Options, message: String): String =
        if ("json" in options.values("format")) jsonReport(null, null, message, null, null)
        else humanReport(null, null, message, null, null, markdown = options.optional("format") == "markdown")

    private fun snapshot(options: Options): Int {
        validateTarget(options.optional("target"))
        val graphs = options.optional("graphs")
        val framework = options.optional("framework")
        val header = options.optional("header")
        require(listOfNotNull(graphs, framework, header).size == 1) { "Specify exactly one of --framework, --header or --graphs" }
        val output = OutputSafety.validate(Path.of(options.required("output")), *protectedPaths(options))
        val result = if (graphs != null) {
            require(options.optional("deployment-target") == null) { "Deployment target comes from existing symbol graph metadata" }
            require(snapshotInputs.none { options.values(it).isNotEmpty() }) { "Compiler inputs only apply to live framework extraction" }
            SymbolGraphExtractor().extract(Path.of(graphs), options.required("module"), initialTarget)
        } else if (header != null) {
            extractHeader(Path.of(header), options.required("module"), options.optional("deployment-target") ?: "15.0",
                inputs(options))
        } else {
            require(options.optional("module") == null) { "Module name is resolved from the artifact" }
            extract(resolve(framework!!), options.optional("deployment-target") ?: "15.0", inputs(options))
        }
        OutputSafety.write(output, SnapshotJson.encode(withKotlinVersion(result, options.optional("kotlin-compiler-version"))))
        println("Snapshot saved (${result.declarations.size} supported declarations; coverage is provisional)")
        return 0
    }

    private fun compare(options: Options): Int {
        strictCoverage(options)
        versionOptions(options)
        validateTarget(options.optional("target"))
        val baseline = readSnapshot(Path.of(options.required("baseline")), true)
        val candidate = readSnapshot(Path.of(options.required("candidate")), false)
        val fixtures = options.optional("fixtures")
        val provenanceFindings = mutableListOf<Finding>()
        var artifactError: String? = null
        var contracts: ContractResult? = null
        try {
            val old = options.optional("old")?.let(::resolve)
            val new = options.optional("new")?.let(::resolve)
            require(fixtures == null || new != null) { "--fixtures requires --new ARTIFACT" }
            require(new != null || old != null || options.optional("deployment-target") == null) {
                "Deployment target requires a paired framework artifact"
            }
            require(old != null || sideInputs.filter { it.startsWith("old-") }.none { options.values(it).isNotEmpty() }) { "Old compiler inputs require --old ARTIFACT" }
            require(new != null || sideInputs.filter { it.startsWith("new-") }.none { options.values(it).isNotEmpty() }) { "New compiler inputs require --new ARTIFACT" }
            require(new == null || candidate.target == initialTarget) { "Candidate artifact must match the snapshot target" }
            require(old == null || baseline.target == initialTarget) { "Historical artifact must match the snapshot target" }
            require(old == null || old.moduleName() == baseline.module) { "Historical artifact module differs from the baseline snapshot" }
            require(new == null || new.moduleName() == candidate.module) { "Candidate artifact module differs from the candidate snapshot" }
            val deployment = deploymentForComparison(options, candidate)
            val oldInputs = inputs(options, "old")
            val newInputs = inputs(options, "new")
            val oldIdentity = old?.let { artifactIdentity(it, deployment, oldInputs) }
            val newIdentity = new?.let { artifactIdentity(it, deployment, newInputs) }
            fun validateIdentity(role: String, snapshot: ApiSnapshot, actual: ArtifactIdentity?) {
                if (actual == null) return
                val saved = snapshot.artifactIdentity
                if (saved != null && saved.artifactSha256 != actual.artifactSha256) {
                    throw IllegalArgumentException("$role artifact does not match its snapshot. Re-extract the actual artifact; review and explicitly migrate the approved baseline if necessary.")
                }
                val reason = when {
                    saved == null -> "$role snapshot has no artifact identity."
                    saved.compilerInputsSha256 != actual.compilerInputsSha256 -> "$role compiler inputs differ from those recorded in the snapshot."
                    else -> null
                }
                if (reason != null) provenanceFindings += Finding("BG018", Severity.UNKNOWN, null, null, null, reason,
                    listOf("Artifact/snapshot provenance is incomplete"), "Re-extract the framework with the same declared compiler inputs. Review and explicitly approve any baseline migration; use check for a live comparison.")
            }
            validateIdentity("Historical", baseline, oldIdentity)
            validateIdentity("Candidate", candidate, newIdentity)
            if (fixtures != null) {
                contracts = runContracts(old, requireNotNull(new), Path.of(fixtures), deployment, oldInputs, newInputs)
            }
            require(old == null || oldIdentity == artifactIdentity(old, deployment, oldInputs)) { "Historical artifact or compiler inputs changed during verification; rerun the check." }
            require(new == null || newIdentity == artifactIdentity(new, deployment, newInputs)) { "Candidate artifact or compiler inputs changed during verification; regenerate the snapshot and rerun." }
        } catch (error: Exception) {
            artifactError = error.message ?: "Invalid artifact or consumer contract configuration"
            if (fixtures != null && contracts == null) {
                contracts = ContractResult(ContractStatus.INVALID_CONFIGURATION, artifactError)
            }
        }
        val (comparison, digest) = compareEvidence(baseline, candidate, provenanceFindings)
        return report(comparison, contracts, options, digest, artifactError)
    }

    private fun artifactIdentity(framework: ArtifactResolver.ResolvedFramework, deployment: String, inputs: CompilerInputs): ArtifactIdentity {
        val frameworkPaths = (listOf(framework.frameworkSearchPath()) + inputs.frameworkPaths).distinct()
        val identity = ArtifactIdentity.capture(framework.artifact(), deployment, frameworkPaths, inputs.modulePaths,
            inputs.includePaths, inputs.compilerArguments)
        require(ArtifactResolver().resolve(framework.artifact(), artifactTarget) == framework) {
            "Framework metadata changed during verification. Finish building the artifact and rerun the check."
        }
        return identity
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
            val confirmed = baseline.verifiedTargets().contains(artifactTarget) &&
                error.advertisedTargets()?.contains(artifactTarget) == false
            val finding = ArtifactFinding("BG014", if (confirmed) Severity.BREAKING else Severity.UNKNOWN,
                "Candidate artifact is missing the requested iOS simulator ARM64 slice", error.message.orEmpty(), baseline.targetEvidence().name)
            emit(null, null, options, artifactFinding = finding)
            return if (confirmed) 1 else 3
        }
        val deployment = options.optional("deployment-target") ?: "15.0"
        val (oldInputs, newInputs) = try {
            inputs(options, "old") to inputs(options, "new")
        } catch (error: IllegalArgumentException) {
            val message = error.message ?: "Invalid compiler inputs"
            val contracts = options.optional("fixtures")?.let { ContractResult(ContractStatus.INVALID_CONFIGURATION, message) }
            emit(null, contracts, options, extractionError = message)
            return 2
        }
        // Capture the artifacts before compilation as well as during extraction so
        // evidence from two different versions of a framework cannot be combined.
        val initialIdentities = if (options.optional("fixtures") != null)
            artifactIdentity(baseline, deployment, oldInputs) to artifactIdentity(candidate, deployment, newInputs)
        else null
        // Contract checks remain meaningful even when structural extraction fails, but that failure is never a compatibility pass.
        val contracts = options.optional("fixtures")?.let {
            runContracts(baseline, candidate, Path.of(it), deployment, oldInputs, newInputs)
        }
        val (comparison, digest) = try {
            val oldSnapshot = withKotlinVersion(extract(baseline, deployment, oldInputs), options.optional("old-kotlin-compiler-version"))
            val newSnapshot = withKotlinVersion(extract(candidate, deployment, newInputs), options.optional("new-kotlin-compiler-version"))
            require(initialIdentities == null || initialIdentities == (oldSnapshot.artifactIdentity to newSnapshot.artifactIdentity)) {
                "Artifact or compiler inputs changed between Swift compilation and extraction. Rerun verification."
            }
            compareEvidence(oldSnapshot, newSnapshot)
        } catch (error: Exception) {
            emit(null, contracts, options, error.message ?: "Extraction failed")
            return if (contracts?.status == ContractStatus.CONFIRMED_INCOMPATIBILITY) 1 else 2
        }
        return report(comparison, contracts, options, digest)
    }

    private fun readSnapshot(path: Path, baseline: Boolean): ApiSnapshot {
        val role = if (baseline) "Approved baseline" else "Candidate snapshot"
        require(Files.isRegularFile(path) && Files.isReadable(path)) {
            "$role is missing or unreadable: $path. " + if (baseline) "Extract the approved historical framework, review its snapshot and explicitly approve it." else "Run snapshot to generate the candidate."
        }
        return try {
            SnapshotJson.decode(Files.readString(path))
        } catch (error: Exception) {
            val detail = error.message?.lineSequence()?.firstOrNull()?.take(400) ?: "Invalid snapshot JSON"
            throw IllegalArgumentException("$role is invalid: $path. $detail")
        }
    }

    private fun compareEvidence(baseline: ApiSnapshot, candidate: ApiSnapshot, additionalFindings: List<Finding> = emptyList()): Pair<ComparisonReport, SwiftSymbolGraphCommand.DigestComparison?> {
        val old = baseline.evidence?.digesterDump
        val new = candidate.evidence?.digesterDump
        val digest = if (old != null && new != null && baseline.module == candidate.module && baseline.target == candidate.target)
            SwiftSymbolGraphCommand().diagnose(old, new) else null
        val findings = when (digest?.status) {
            SwiftSymbolGraphCommand.DigestStatus.DIAGNOSTICS -> {
                val invocation = requireNotNull(digest.invocation)
                (invocation.stdout.lineSequence() + invocation.stderr.lineSequence()).filter { it.isNotBlank() }.map { diagnostic ->
                    Finding("BG017", Severity.POTENTIAL_BREAKING, null, null, null,
                        "API Digester: $diagnostic", listOf("Independent compiler API comparison"),
                        "Review the affected Swift interface and compile unchanged consumers against both artifacts.")
                }.distinct().toList()
            }
            SwiftSymbolGraphCommand.DigestStatus.FAILED -> listOf(Finding("BG017", Severity.UNKNOWN, null, null, null,
                digest.explanation, listOfNotNull(digest.invocation?.stdout, digest.invocation?.stderr).filter { it.isNotBlank() },
                "Verify the Apple toolchain and re-extract the approved historical artifact if the saved format is incompatible."))
            else -> emptyList()
        }
        return CompatibilityEngine.compare(baseline, candidate, findings + additionalFindings, digest?.status == SwiftSymbolGraphCommand.DigestStatus.CLEAN) to digest
    }

    private fun report(comparison: ComparisonReport, contracts: ContractResult?, options: Options, digest: SwiftSymbolGraphCommand.DigestComparison? = null, executionError: String? = null): Int {
        val versions = versionOptions(options)
        val recommendation = versions?.let { (current, proposed, policy) ->
            SemVerPolicy.recommend(comparison, current, proposed, policy, contracts?.status == ContractStatus.CONFIRMED_INCOMPATIBILITY)
        }
        val contractsSatisfied = executionError == null && (contracts == null || contracts.status == ContractStatus.PASSED)
        val mayAcceptCoverage = !strictCoverage(options) || allowHarmlessCoverage
        val acceptUnchanged = mayAcceptCoverage && comparison.status == ComparisonStatus.INCONCLUSIVE &&
            comparison.unchangedCoverageAcceptable && comparison.findings.isEmpty() && contractsSatisfied
        val acceptAdditions = mayAcceptCoverage && comparison.status == ComparisonStatus.INCONCLUSIVE &&
            comparison.onlyConfirmedAdditions && contractsSatisfied
        val acceptInformational = mayAcceptCoverage && comparison.status == ComparisonStatus.INCONCLUSIVE &&
            comparison.onlyInformationalChanges && contractsSatisfied
        emit(comparison, contracts, options, extractionError = executionError, recommendation = recommendation, acceptedUnchanged = acceptUnchanged,
            acceptedAdditions = acceptAdditions, acceptedInformational = acceptInformational, digest = digest)
        return policyDecision(overallStatus(comparison, contracts, executionError, null, digest),
            acceptUnchanged, acceptAdditions, acceptInformational).exitCode
    }

    private fun strictCoverage(options: Options): Boolean = when (options.optional("coverage") ?: "observed") {
        "observed" -> false
        "strict" -> true
        else -> throw IllegalArgumentException("Invalid --coverage: expected observed or strict")
    }

    private fun emit(comparison: ComparisonReport?, contracts: ContractResult?, options: Options, extractionError: String? = null, artifactFinding: ArtifactFinding? = null, recommendation: VersionRecommendation? = null, acceptedUnchanged: Boolean = false, acceptedAdditions: Boolean = false, acceptedInformational: Boolean = false, digest: SwiftSymbolGraphCommand.DigestComparison? = null) {
        val format = options.optional("format") ?: "console"
        val color = when (options.optional("color") ?: "never") {
            "never" -> false
            "always" -> true
            "auto" -> System.console() != null
            else -> throw IllegalArgumentException("Invalid --color: expected never, always or auto")
        }
        val output = when (format) {
            "console" -> humanReport(comparison, contracts, extractionError, artifactFinding, recommendation, markdown = false, acceptedUnchanged = acceptedUnchanged, acceptedAdditions = acceptedAdditions, acceptedInformational = acceptedInformational, digest = digest)
            "markdown" -> humanReport(comparison, contracts, extractionError, artifactFinding, recommendation, markdown = true, acceptedUnchanged = acceptedUnchanged, acceptedAdditions = acceptedAdditions, acceptedInformational = acceptedInformational, digest = digest)
            "json" -> jsonReport(comparison, contracts, extractionError, artifactFinding, recommendation, acceptedUnchanged, acceptedAdditions, digest, acceptedInformational)
            else -> throw IllegalArgumentException("Unknown report format: $format")
        }
        val reportPath = options.reportDestinations.singleOrNull()
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Verification was interrupted. Rerun the check.")
        reportPath?.let { OutputSafety.write(it, output) }
        val display = if (concise || format == "console") {
            humanReport(comparison, contracts, extractionError, artifactFinding, recommendation, markdown = false,
                acceptedUnchanged = acceptedUnchanged, acceptedAdditions = acceptedAdditions, acceptedInformational = acceptedInformational, compact = true, digest = digest) +
                (reportPath?.let { "Detailed report: ${it.toAbsolutePath().normalize()}\n" } ?: "")
        } else output
        print(if ((format == "console" || concise) && color) colorReport(display) else display)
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
            "BREAKING", "EXECUTION_ERROR" -> "31"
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

    private fun resolve(path: String): ArtifactResolver.ResolvedFramework = ArtifactResolver().resolve(Path.of(path), artifactTarget).also { framework ->
        framework.warnings().forEach { System.err.println("BridgeGuard artifact warning: $it") }
    }

    private data class CompilerInputs(val frameworkPaths: List<Path>, val modulePaths: List<Path>,
        val includePaths: List<Path>, val compilerArguments: List<String>)

    private fun inputs(options: Options, side: String? = null): CompilerInputs {
        fun flag(local: String, perSide: String = local): String = if (side == null) local else "$side-$perSide"
        val dependencies = options.paths(flag("dependency-artifact")).map { path ->
            try {
                resolve(path.toString())
            } catch (error: ArtifactResolver.ResolutionException) {
                throw IllegalArgumentException("Cannot resolve dependency artifact $path: ${error.message}", error)
            }
        }
        require(dependencies.map { it.moduleName() }.toSet().size == dependencies.size) { "Multiple configured dependencies expose the same module" }
        val frameworkPaths = options.paths(flag("framework-search-path", "framework-path")) + dependencies.map { it.frameworkSearchPath() }
        val modulePaths = options.paths(flag("module-search-path", "module-path"))
        val includePaths = options.paths(flag("include-path"))
        val compilerArgs = options.values(flag("compiler-arg"))
        CompilerArguments.validate(compilerArgs)
        (frameworkPaths + modulePaths + includePaths).forEach { require(Files.isDirectory(it)) { "Compiler search directory does not exist: $it" } }
        return CompilerInputs(frameworkPaths.distinct(), modulePaths, includePaths, compilerArgs)
    }

    private fun deploymentForComparison(options: Options, candidate: ApiSnapshot): String =
        options.optional("deployment-target") ?: candidate.extraction.toolchain["deploymentTarget"] ?: "15.0"

    private fun runContracts(baseline: ArtifactResolver.ResolvedFramework?, candidate: ArtifactResolver.ResolvedFramework, fixtures: Path,
        deployment: String, old: CompilerInputs, new: CompilerInputs): ContractResult =
        ConsumerContractRunner().check(ContractConfiguration(baseline, candidate, fixtures, deployment,
            baselineFrameworkSearchPaths = old.frameworkPaths, candidateFrameworkSearchPaths = new.frameworkPaths,
            baselineModuleSearchPaths = old.modulePaths, candidateModuleSearchPaths = new.modulePaths,
            baselineIncludePaths = old.includePaths, candidateIncludePaths = new.includePaths,
            baselineCompilerArguments = old.compilerArguments, candidateCompilerArguments = new.compilerArguments))

    private fun withKotlinVersion(snapshot: ApiSnapshot, version: String?): ApiSnapshot = if (version == null) snapshot else {
        require(version.isNotBlank()) { "Kotlin compiler version must be nonblank" }
        snapshot.copy(extraction = snapshot.extraction.copy(toolchain = snapshot.extraction.toolchain + ("kotlinCompilerVersion" to version)))
    }

    private fun extract(framework: ArtifactResolver.ResolvedFramework, deployment: String, inputs: CompilerInputs,
                        sourceHeader: Path? = null): ApiSnapshot {
        fun capture() = artifactIdentity(framework, deployment, inputs)
        val before = if (sourceHeader == null) capture() else null
        fun Set<ArtifactResolver.Target>.apiTargets() = map {
            ApiTarget(it.platform(), it.variant()?.takeIf(String::isNotBlank), it.architecture())
        }.toSet()
        return SwiftSymbolGraphCommand().extract(framework, deployment, inputs.frameworkPaths, inputs.modulePaths,
            includePaths = inputs.includePaths, compilerArguments = inputs.compilerArguments).use { generated ->
            val extractor = SymbolGraphExtractor()
            val graph = extractor.extractFiles(generated.graphFiles, framework.moduleName(), initialTarget)
            val snapshot = extractor.corroborateLiveInventory(graph, generated.digesterFile,
                sourceHeader?.let(::listOf) ?: framework.publicHeaders(),
                if (sourceHeader == null) framework.artifact() else null)
            require(before == null || before == capture()) { "Framework or compiler inputs changed during extraction. Rebuild and retry." }
            val metadata = snapshot.extraction.copy(toolchain = snapshot.extraction.toolchain + mapOf(
                "swiftVersion" to generated.swiftVersion, "sdkVersion" to generated.sdkVersion,
                "xcodeVersion" to generated.xcodeVersion, "targetEvidence" to framework.targetEvidence().name,
                "artifactObservation" to if (framework.binary() != null) "binary-backed" else "header-only"
            ) + (if (generated.digesterFile != null) mapOf("digesterVersion" to generated.swiftVersion) else emptyMap()),
                limitations = snapshot.extraction.limitations + listOfNotNull(generated.inventoryDiagnostic))
            snapshot.copy(extraction = metadata,
                availableTargets = framework.availableTargets()?.apiTargets(),
                advertisedTargets = framework.advertisedTargets()?.apiTargets(),
                verifiedTargets = framework.verifiedTargets().apiTargets().takeIf { it.isNotEmpty() || framework.advertisedTargets() != null },
                artifactIdentity = before)
        }
    }

    private fun extractHeader(header: Path, module: String, deployment: String, inputs: CompilerInputs): ApiSnapshot {
        require(Files.isRegularFile(header) && Files.isReadable(header) && header.fileName.toString().endsWith(".h")) { "Expected a readable Objective-C .h file: $header" }
        require(module.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) { "Invalid module name: $module" }
        val temp = Files.createTempDirectory("bridgeguard-header-")
        try {
            val framework = temp.resolve("$module.framework")
            val umbrella = framework.resolve("Headers/$module.h")
            Files.createDirectories(umbrella.parent)
            val original = header.toAbsolutePath().normalize()
            val source = original.toString()
            require(source.none { it == '\n' || it == '\r' || it == '"' || it == '\\' }) {
                "Objective-C header path contains characters unsupported by an import directive: $original"
            }
            // Keep the actual header at its original location. Clang resolves quoted
            // imports relative to that source, including nested or parent directories.
            Files.writeString(umbrella, "#import \"$source\"\n")
            val moduleMap = framework.resolve("Modules/module.modulemap")
            Files.createDirectories(moduleMap.parent)
            Files.writeString(moduleMap, "framework module $module { umbrella header \"$module.h\" export * }\n")
            val snapshot = extract(resolve(framework.toString()), deployment, inputs, original)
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
            val log = Files.createTempFile("bridgeguard-doctor-", ".log")
            try {
                val process = try {
                    ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start()
                } catch (error: IOException) {
                    println("ERROR ${command.joinToString(" ")}: ${error.message}")
                    failures++
                    continue
                }
                val completed = ProcessLifecycle.waitFor(process, 60)
                val status = if (completed) process.exitValue() else -1
                val output = Files.readString(log).trim()
                println("${if (status == 0) "PASS" else "ERROR"} ${command.joinToString(" ")}\n$output")
                if (status != 0) failures++
            } finally {
                Files.deleteIfExists(log)
            }
        }
        return if (failures == 0) 0 else 2
    }

    private val help = """
        BridgeGuard $VERSION — Swift API compatibility validator

        snapshot --framework ARTIFACT --output FILE [--target ios-simulator-arm64]
        snapshot --header HEADER --module NAME --output FILE
        snapshot --graphs DIRECTORY --module NAME --output FILE
        compare --baseline FILE --candidate FILE [--new ARTIFACT [--old ARTIFACT] [--fixtures DIRECTORY]]
        check --old ARTIFACT --new ARTIFACT [--fixtures DIRECTORY] [--format console|json|markdown] [--report FILE]
        Inputs: snapshot --framework-search-path PATH --module-search-path PATH --include-path PATH
          --dependency-artifact ARTIFACT --compiler-arg ARG --kotlin-compiler-version VERSION
        check/contract-enabled compare: --old-framework-path PATH --new-framework-path PATH
          --old-module-path PATH --new-module-path PATH --old-include-path PATH --new-include-path PATH
          --old-dependency-artifact ARTIFACT --new-dependency-artifact ARTIFACT
          --old-compiler-arg ARG --new-compiler-arg ARG
        Compiler input options may be repeated. Compiler arguments are passed as individual tokens.
        compare/check --color never|auto|always (console only)
        compare/check --coverage observed|strict (default observed)
        compare/check --current-version 1.4.0 --proposed-version 1.5.0 [--zero-major-policy minor|major]
        doctor
        --version
        --help

        Exit codes: 0 PASS (compatible or harmless observed coverage accepted), 1 FAIL (breaking change),
        2 ERROR (execution/configuration failure), 3 REVIEW (unresolved risk or strict coverage review).
        Use COMMAND --help for examples and options.
        Apple artifact extraction currently supports ios-simulator-arm64. Graph coverage remains provisional.
    """.trimIndent()

    private val subcommandHelp = mapOf(
        "snapshot" to """Create a normalized candidate snapshot (review before approving).
            |  snapshot --framework PATH --output candidate.json
            |  snapshot --header HEADER --module NAME --output candidate.json
            |  snapshot --graphs DIRECTORY --module NAME --output candidate.json
            |  Optional: --target ios-simulator-arm64 --deployment-target 15.0 --kotlin-compiler-version VERSION
            |  Live inputs (repeatable): --framework-search-path PATH --module-search-path PATH --include-path PATH
            |    --dependency-artifact ARTIFACT --compiler-arg ARG""".trimMargin(),
        "compare" to """Compare an approved baseline with a candidate snapshot.
            |  compare --baseline baseline.json --candidate candidate.json --format json --report report.json
            |  Optional: --coverage observed|strict --format console|json|markdown --color never|auto|always
            |  Validate snapshot provenance: --new ARTIFACT [--old ARTIFACT] [--deployment-target 15.0]
            |  To compile Swift contracts, add --fixtures DIRECTORY.
            |  Use check --help for compiler and version options. Exit codes: 0 PASS, 1 breaking, 2 error, 3 REVIEW.""".trimMargin(),
        "check" to """Extract and compare two frameworks or XCFrameworks.
            |  check --old OLD --new NEW --fixtures DIRECTORY --format json --report report.json
            |  Optional: --target ios-simulator-arm64 --deployment-target 15.0 --coverage observed|strict
            |    --format console|json|markdown --report FILE --color never|auto|always
            |    --current-version VERSION --proposed-version VERSION --zero-major-policy minor|major
            |  Per-artifact options use --old- or --new-: framework-path, module-path, include-path,
            |    dependency-artifact, compiler-arg (repeatable), and kotlin-compiler-version.
            |  Exit codes: 0 PASS, 1 breaking, 2 error, 3 REVIEW. Passing fixtures cover only their tested usages.""".trimMargin(),
        "doctor" to "Check the local Apple SDK and Swift compiler environment: doctor",
    )
}

private class Options(arguments: List<String>, allowed: Set<String>, repeatable: Set<String> = emptySet()) {
    private val values = mutableMapOf<String, MutableList<String>>()
    private var error: String? = null
    var reportDestinations: List<Path> = emptyList()
    val reportLeases = mutableListOf<OutputSafety.ReportLease>()
    init {
        var index = 0
        while (index < arguments.size) {
            val flag = arguments[index++]
            if (flag == "--verbose") continue
            val key = flag.removePrefix("--")
            if (!flag.startsWith("--") || key !in allowed) {
                invalid("Unknown option $flag")
                continue
            }
            if (index >= arguments.size || arguments[index].startsWith("--")) {
                invalid("Option $flag requires a value")
                continue
            }
            val optionValues = values.getOrPut(key) { mutableListOf() }
            if (optionValues.isNotEmpty() && key !in repeatable) invalid("Duplicate option $flag")
            optionValues.add(arguments[index++])
        }
    }
    private fun invalid(message: String) {
        if (error == null) error = message
    }
    fun validate() {
        require(error == null) { error.orEmpty() }
    }
    fun optional(key: String): String? = values[key]?.singleOrNull()
    fun values(key: String): List<String> = values[key].orEmpty()
    fun paths(key: String): List<Path> = values[key].orEmpty().map(Path::of)
    fun required(key: String): String = optional(key) ?: throw IllegalArgumentException("Missing --$key")
}
