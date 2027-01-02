package io.bridgeguard.consumer

import io.bridgeguard.artifact.ArtifactResolver
import io.bridgeguard.artifact.CompilerArguments
import io.bridgeguard.artifact.ProcessLifecycle
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Results are scoped to the exact Swift source fixtures, target and toolchain. */
enum class ContractStatus {
    PASSED,
    CONFIRMED_INCOMPATIBILITY,
    BASELINE_COMPILATION_FAILED,
    MISSING_DEPENDENCIES,
    MODULE_IMPORT_FAILED,
    TOOLCHAIN_FAILURE,
    INVALID_CONFIGURATION,
    INCONCLUSIVE
}

data class CompilerEvidence(
    val command: List<String>,
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val executionError: String? = null
)

data class ContractResult(
    val status: ContractStatus,
    val explanation: String,
    val baselineImport: CompilerEvidence? = null,
    val baselineCompile: CompilerEvidence? = null,
    val candidateImport: CompilerEvidence? = null,
    val candidateCompile: CompilerEvidence? = null,
    val sdk: String? = null,
    val swiftVersion: String? = null,
    val sdkProbe: CompilerEvidence? = null,
    val versionProbe: CompilerEvidence? = null
)

data class ContractConfiguration(
    val baseline: ArtifactResolver.ResolvedFramework?,
    val candidate: ArtifactResolver.ResolvedFramework,
    val fixtures: Path,
    val deploymentTarget: String = "15.0",
    val baselineFrameworkSearchPaths: List<Path> = emptyList(),
    val candidateFrameworkSearchPaths: List<Path> = emptyList(),
    val baselineModuleSearchPaths: List<Path> = emptyList(),
    val candidateModuleSearchPaths: List<Path> = emptyList(),
    val timeoutSeconds: Long = 120,
    val baselineIncludePaths: List<Path> = emptyList(),
    val candidateIncludePaths: List<Path> = emptyList(),
    val baselineCompilerArguments: List<String> = emptyList(),
    val candidateCompilerArguments: List<String> = emptyList()
)

class ConsumerContractRunner {
    fun check(configuration: ContractConfiguration): ContractResult {
        val invalid = validate(configuration)
        if (invalid != null) return ContractResult(ContractStatus.INVALID_CONFIGURATION, invalid)
        if (!System.getProperty("os.name").startsWith("Mac")) {
            return ContractResult(ContractStatus.TOOLCHAIN_FAILURE, "An Apple Swift toolchain is required for this target")
        }
        var work: Path? = null
        return try {
            work = Files.createTempDirectory("bridgeguard-contract-")
            execute(configuration, work)
        } catch (error: IOException) {
            ContractResult(ContractStatus.INVALID_CONFIGURATION, "Could not prepare consumer fixtures: ${error.message}")
        } finally {
            work?.let { directory ->
                Files.walk(directory).use { paths ->
                    paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
        }
    }

    private fun validate(config: ContractConfiguration): String? {
        if (config.baseline?.target()?.let { it != ArtifactResolver.Target.IOS_SIMULATOR_ARM64 } == true ||
            config.candidate.target() != ArtifactResolver.Target.IOS_SIMULATOR_ARM64) {
            return "Only ios-simulator-arm64 is currently supported"
        }
        if (!config.deploymentTarget.matches(Regex("[0-9]+(?:\\.[0-9]+){1,2}"))) {
            return "Invalid iOS deployment target: ${config.deploymentTarget}"
        }
        if (config.timeoutSeconds !in 1..3600) return "Compiler timeout must be between 1 and 3600 seconds"
        try {
            CompilerArguments.validate(config.baselineCompilerArguments)
            CompilerArguments.validate(config.candidateCompilerArguments)
        } catch (error: IllegalArgumentException) {
            return error.message ?: "Invalid compiler arguments"
        }
        if (!config.fixtures.isDirectory()) return "Swift fixture directory does not exist: ${config.fixtures}"
        val searchPaths = config.baselineFrameworkSearchPaths + config.candidateFrameworkSearchPaths +
            config.baselineModuleSearchPaths + config.candidateModuleSearchPaths + config.baselineIncludePaths + config.candidateIncludePaths
        return searchPaths.firstOrNull { !it.isDirectory() }?.let { "Search directory does not exist: $it" }
    }

    private fun execute(config: ContractConfiguration, work: Path): ContractResult {
        val fixtureDirectory = work.resolve("fixtures")
        Files.createDirectories(fixtureDirectory)
        val originalRoot = config.fixtures.toRealPath()
        val sources = discoverFixtureSources(originalRoot)
        if (sources.isEmpty()) return ContractResult(ContractStatus.INVALID_CONFIGURATION, "No Swift source fixtures found")
        val copies = sources.map { source ->
            if (!source.toRealPath().startsWith(originalRoot)) {
                return ContractResult(ContractStatus.INVALID_CONFIGURATION, "Fixture escapes its source directory: $source")
            }
            val copy = fixtureDirectory.resolve(originalRoot.relativize(source))
            Files.createDirectories(copy.parent)
            Files.copy(source, copy)
            copy.toString()
        }
        val sdkEvidence = run(listOf("xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"), work, "sdk", config.timeoutSeconds)
        val sdk = sdkEvidence.stdout.trim()
        if (sdkEvidence.exitCode != 0 || sdk.isEmpty() || !Path.of(sdk).isDirectory()) {
            return ContractResult(ContractStatus.TOOLCHAIN_FAILURE, "Cannot locate iOS simulator SDK: ${sdkEvidence.stderr.trim()}", sdkProbe = sdkEvidence)
        }
        val versionEvidence = run(listOf("xcrun", "swiftc", "--version"), work, "version", config.timeoutSeconds)
        if (versionEvidence.exitCode != 0) {
            return ContractResult(ContractStatus.TOOLCHAIN_FAILURE, "Cannot invoke Swift compiler: ${versionEvidence.stderr.trim()}", sdk = sdk, sdkProbe = sdkEvidence, versionProbe = versionEvidence)
        }
        val version = (versionEvidence.stdout + versionEvidence.stderr).trim()
        val target = "arm64-apple-ios${config.deploymentTarget}-simulator"
        val baseline = config.baseline?.let {
            compileSide(it, config.baselineFrameworkSearchPaths, config.baselineModuleSearchPaths, config.baselineIncludePaths,
                config.baselineCompilerArguments, copies, sdk, target, work, "baseline", config.timeoutSeconds)
        }
        if (baseline != null) {
            val baselineStatus = classifyFailure(baseline.first, baseline.second, copies, baseline = true)
            if (baselineStatus != null) return ContractResult(baselineStatus, "Baseline contract did not compile successfully",
                baseline.first, baseline.second, sdk = sdk, swiftVersion = version, sdkProbe = sdkEvidence, versionProbe = versionEvidence)
        }
        val candidate = compileSide(config.candidate, config.candidateFrameworkSearchPaths, config.candidateModuleSearchPaths,
            config.candidateIncludePaths, config.candidateCompilerArguments, copies, sdk, target, work, "candidate", config.timeoutSeconds)
        val failure = classifyFailure(candidate.first, candidate.second, copies, baseline = false)
        val status = if (baseline == null && (failure == null || failure == ContractStatus.CONFIRMED_INCOMPATIBILITY)) {
            ContractStatus.INCONCLUSIVE
        } else failure ?: ContractStatus.PASSED
        val historyExplanation = if (baseline == null) "No historical framework was supplied. Candidate fixture type-check ${if (candidate.second?.exitCode == 0) "succeeded" else "did not succeed"}; regression status cannot be established." else null
        val explanation = when (status) {
            ContractStatus.PASSED -> "The same Swift fixtures type-checked against both frameworks"
            ContractStatus.CONFIRMED_INCOMPATIBILITY -> "The unchanged Swift fixtures compiled against the baseline and failed with a source API diagnostic against the candidate"
            ContractStatus.MISSING_DEPENDENCIES -> "Candidate dependency resolution failed"
            ContractStatus.MODULE_IMPORT_FAILED -> "Candidate module import failed; inspect compiler diagnostics"
            ContractStatus.TOOLCHAIN_FAILURE -> "Candidate compiler execution failed"
            else -> historyExplanation ?: "Candidate compilation failed without a supported, attributable source API diagnostic"
        }
        return ContractResult(status, explanation, baseline?.first, baseline?.second, candidate.first, candidate.second, sdk, version, sdkEvidence, versionEvidence)
    }

    private fun compileSide(
        framework: ArtifactResolver.ResolvedFramework,
        dependencies: List<Path>,
        modules: List<Path>,
        includes: List<Path>,
        compilerArguments: List<String>,
        sources: List<String>,
        sdk: String,
        target: String,
        work: Path,
        side: String,
        timeout: Long
    ): Pair<CompilerEvidence, CompilerEvidence?> {
        val cache = Files.createDirectory(work.resolve("$side-cache"))
        val importProbe = work.resolve("$side-import.swift")
        importProbe.writeText("import ${framework.moduleName()}\n")
        val search = (listOf(framework.frameworkSearchPath()) + dependencies).flatMap { listOf("-F", it.toAbsolutePath().toString()) } +
            modules.flatMap { listOf("-I", it.toAbsolutePath().toString()) } +
            includes.flatMap { listOf("-Xcc", "-I${it.toAbsolutePath()}") }
        val command = listOf("xcrun", "swiftc") + search + compilerArguments + listOf("-typecheck", "-target", target, "-sdk", sdk,
            "-module-cache-path", cache.toString())
        val imported = run(command + importProbe.toString(), work, "$side-import", timeout)
        val compiled = if (imported.exitCode == 0) run(command + sources, work, "$side-contract", timeout) else null
        return imported to compiled
    }

    private fun classifyFailure(imported: CompilerEvidence, compiled: CompilerEvidence?, sources: List<String>, baseline: Boolean): ContractStatus? {
        if (imported.executionError != null || imported.exitCode !in listOf(0, 1)) return ContractStatus.TOOLCHAIN_FAILURE
        if (imported.exitCode == 1) {
            if (toolchainDiagnostic(imported.stderr)) return ContractStatus.TOOLCHAIN_FAILURE
            return if (dependencyError(imported.stderr)) ContractStatus.MISSING_DEPENDENCIES else ContractStatus.MODULE_IMPORT_FAILED
        }
        if (compiled == null || compiled.executionError != null || compiled.exitCode !in listOf(0, 1)) return ContractStatus.TOOLCHAIN_FAILURE
        if (compiled.exitCode == 0) return null
        if (toolchainDiagnostic(compiled.stderr)) return ContractStatus.TOOLCHAIN_FAILURE
        if (dependencyError(compiled.stderr)) return ContractStatus.MISSING_DEPENDENCIES
        if (moduleImportError(compiled.stderr)) return ContractStatus.MODULE_IMPORT_FAILED
        if (baseline) return ContractStatus.BASELINE_COMPILATION_FAILED
        val sourceDiagnostics = compiled.stderr.lineSequence().filter { line ->
            sources.any { source -> line.startsWith("$source:") } && line.contains(": error:")
        }
        return if (sourceDiagnostics.any { sourceApiError(it) }) ContractStatus.CONFIRMED_INCOMPATIBILITY else ContractStatus.INCONCLUSIVE
    }

    private fun dependencyError(diagnostics: String): Boolean = listOf(
        "no such module", "missing required module", "could not find module", "file not found", "module not found"
    ).any { diagnostics.lowercase().contains(it) }

    private fun moduleImportError(diagnostics: String): Boolean = listOf(
        "could not build objective-c module", "failed to build module", "cannot load module"
    ).any { diagnostics.lowercase().contains(it) }

    private fun toolchainDiagnostic(diagnostics: String): Boolean = listOf(
        "unable to load standard library", "module compiled with", "invalid sdk", "failed to load module cache",
        "permission denied", "operation not permitted", "unable to execute command", "compiler crashed"
    ).any { diagnostics.lowercase().contains(it) }

    private fun sourceApiError(diagnostic: String): Boolean = listOf(
        "has no member", "incorrect argument label", "missing argument for parameter", "extra argument",
        "extra trailing closure passed in call", "call can throw, but it is not marked with 'try'",
        "cannot convert value of type", "cannot convert return expression of type", "cannot assign value of type", "get-only property", "is inaccessible due to",
        "ambiguous use of", "is ambiguous for type lookup in this context", "cannot call value of non-function type", "does not conform to protocol", "does not conform to specified type", "cannot find type", "cannot find '", "is unavailable",
        "value of optional type", "cannot use optional chaining", "requires that", "has been renamed to",
        "is not compatible with expected argument type"
    ).any { diagnostic.contains(it) } ||
        Regex("return expression of type .+ does not conform to .+").containsMatchIn(diagnostic)

    private fun run(command: List<String>, work: Path, name: String, timeout: Long): CompilerEvidence {
        val stdout = work.resolve("$name.stdout")
        val stderr = work.resolve("$name.stderr")
        return try {
            val process = ProcessBuilder(command).directory(work.toFile()).redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start()
            if (!ProcessLifecycle.waitFor(process, timeout)) {
                CompilerEvidence(command, null, read(stdout), read(stderr), "Compiler timed out after $timeout seconds")
            } else CompilerEvidence(command, process.exitValue(), read(stdout), read(stderr))
        } catch (error: IOException) {
            CompilerEvidence(command, null, read(stdout), read(stderr), error.message)
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            CompilerEvidence(command, null, read(stdout), read(stderr), "Interrupted")
        }
    }

    private fun read(path: Path): String = if (path.exists()) path.readText() else ""
}
