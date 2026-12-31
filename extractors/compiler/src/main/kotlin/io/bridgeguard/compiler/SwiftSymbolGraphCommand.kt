package io.bridgeguard.compiler

import io.bridgeguard.artifact.ArtifactResolver
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/** Compiler invocation for a resolved iOS simulator framework. Parsing is a separate operation. */
class SwiftSymbolGraphCommand {
    data class Evidence(val command: List<String>, val exitCode: Int?, val stdout: String, val stderr: String, val error: String? = null)

    class ExtractionException(message: String, val evidence: Evidence? = null) : IOException(message)

    class Output internal constructor(
        private val directory: Path,
        val graphFiles: List<Path>,
        val swiftVersion: String,
        val sdk: String,
        val sdkVersion: String,
        val xcodeVersion: String,
        val evidence: Evidence,
        val digesterFile: Path?,
        val inventoryDiagnostic: String?
    ) : AutoCloseable {
        override fun close() {
            deleteDirectory(directory)
        }
    }

    fun extract(
        framework: ArtifactResolver.ResolvedFramework,
        deploymentTarget: String = "15.0",
        frameworkSearchPaths: List<Path> = emptyList(),
        moduleSearchPaths: List<Path> = emptyList(),
        timeoutSeconds: Long = 120,
        includePaths: List<Path> = emptyList(),
        compilerArguments: List<String> = emptyList()
    ): Output {
        if (!System.getProperty("os.name").startsWith("Mac")) throw ExtractionException("An Apple Swift toolchain is required")
        if (framework.target() != ArtifactResolver.Target.IOS_SIMULATOR_ARM64) throw ExtractionException("Unsupported target: ${framework.target()}")
        if (!deploymentTarget.matches(Regex("[0-9]+(?:\\.[0-9]+){1,2}"))) throw ExtractionException("Invalid iOS deployment target: $deploymentTarget")
        if (timeoutSeconds !in 1..3600) throw ExtractionException("Invalid compiler timeout: $timeoutSeconds")
        (frameworkSearchPaths + moduleSearchPaths + includePaths).firstOrNull { !it.isDirectory() }?.let {
            throw ExtractionException("Search directory does not exist: $it")
        }
        val temporary = Files.createTempDirectory("bridgeguard-symbolgraph-")
        try {
            val sdk = successful(listOf("xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"), temporary, "sdk", timeoutSeconds).stdout.trim()
            if (sdk.isEmpty() || !Path.of(sdk).isDirectory()) throw ExtractionException("iOS simulator SDK path is invalid: $sdk")
            val sdkVersion = successful(listOf("xcrun", "--sdk", "iphonesimulator", "--show-sdk-version"), temporary, "sdk-version", timeoutSeconds).stdout.trim()
            val version = successful(listOf("xcrun", "swiftc", "--version"), temporary, "swift-version", timeoutSeconds)
            val xcode = successful(listOf("xcodebuild", "-version"), temporary, "xcode-version", timeoutSeconds).stdout.trim()
            val cache = Files.createDirectory(temporary.resolve("cache"))
            val graphs = Files.createDirectory(temporary.resolve("graphs"))
            val frameworkArgs = (listOf(framework.frameworkSearchPath()) + frameworkSearchPaths).flatMap { listOf("-F", it.toAbsolutePath().toString()) }
            val moduleArgs = moduleSearchPaths.flatMap { listOf("-I", it.toAbsolutePath().toString()) }
            val includeArgs = includePaths.flatMap { listOf("-Xcc", "-I${it.toAbsolutePath()}") }
            val cmd = listOf("xcrun", "swift-symbolgraph-extract") + frameworkArgs + moduleArgs + includeArgs + compilerArguments + listOf("-module-name", framework.moduleName(),
                "-target", "arm64-apple-ios$deploymentTarget-simulator", "-sdk", sdk, "-minimum-access-level", "public",
                "-module-cache-path", cache.toString(), "-output-dir", graphs.toString())
            val result = successful(cmd, temporary, "extract", timeoutSeconds)
            val outputs = Files.list(graphs).use { files -> files.filter { it.isRegularFile() && it.fileName.toString().endsWith(".symbols.json") }.sorted().toList() }
            if (outputs.isEmpty()) throw ExtractionException("Symbol graph extraction returned no graph files", result)
            val digest = temporary.resolve("digester.json")
            var digesterFile: Path? = null
            val inventoryDiagnostic = if (result.stderr.isNotBlank()) {
                "Symbol graph extraction emitted diagnostics; declaration inventory was not corroborated."
            } else if (includePaths.isNotEmpty() || compilerArguments.isNotEmpty()) {
                "Swift API Digester does not support the configured compiler/include arguments; declaration inventory was not corroborated."
            } else {
                val digester = listOf("xcrun", "swift-api-digester", "-dump-sdk", "-abort-on-module-fail", "-avoid-tool-args", "-module", framework.moduleName(),
                    "-target", "arm64-apple-ios$deploymentTarget-simulator", "-sdk", sdk,
                    "-module-cache-path", cache.toString(), "-o", digest.toString()) + frameworkArgs + moduleArgs
                try {
                    val dump = successful(digester, temporary, "digester", timeoutSeconds)
                    if (dump.stderr.isBlank() && digest.isRegularFile()) {
                        digesterFile = digest
                        null
                    } else "Swift API Digester emitted diagnostics or did not produce an inventory. " +
                        dump.stderr.trim().lineSequence().take(4).joinToString("\n").replace(temporary.toString(), "<working-directory>")
                } catch (error: ExtractionException) {
                    val detail = error.evidence?.error ?: error.evidence?.stderr?.trim()?.lineSequence()?.take(4)?.joinToString("\n")
                    "Swift API Digester could not corroborate the declaration inventory (exit ${error.evidence?.exitCode ?: "unavailable"}). ${detail.orEmpty()}"
                        .replace(temporary.toString(), "<working-directory>")
                }
            }
            return Output(temporary, outputs, (version.stdout + version.stderr).trim(), sdk, sdkVersion, xcode, result, digesterFile, inventoryDiagnostic)
        } catch (error: Exception) {
            deleteDirectory(temporary)
            throw error
        }
    }

    /** Diagnose two saved compiler dumps. Diagnostic exit status alone is not a source-compatibility verdict. */
    fun diagnose(baselineDump: String, candidateDump: String, timeoutSeconds: Long = 120): DigestComparison {
        if (!System.getProperty("os.name").startsWith("Mac")) {
            return DigestComparison(DigestStatus.UNAVAILABLE, null, null, null,
                "Apple API Digester is unavailable on this host; compare preserved evidence or run on a supported macOS toolchain.")
        }
        val directory = Files.createTempDirectory("bridgeguard-digester-")
        try {
            val old = directory.resolve("baseline.json")
            val new = directory.resolve("candidate.json")
            Files.writeString(old, baselineDump)
            Files.writeString(new, candidateDump)
            val swift = invoke(listOf("xcrun", "swiftc", "--version"), directory, "version", timeoutSeconds)
            val xcode = invoke(listOf("xcodebuild", "-version"), directory, "xcode", timeoutSeconds)
            val tool = invoke(listOf("xcrun", "--find", "swift-api-digester"), directory, "digester-path", timeoutSeconds)
            if (swift.exitCode != 0 || xcode.exitCode != 0 || tool.exitCode != 0) {
                val failed = listOf(swift, xcode, tool).first { it.exitCode != 0 }
                return DigestComparison(DigestStatus.UNAVAILABLE, failed,
                    swift.takeIf { it.exitCode == 0 }?.let { (it.stdout + it.stderr).trim() },
                    xcode.takeIf { it.exitCode == 0 }?.stdout?.trim(),
                    "Apple API Digester toolchain is unavailable; saved independent evidence will determine whether comparison can proceed. Select a supported Xcode to diagnose changed dumps.")
            }
            val result = invoke(listOf("xcrun", "swift-api-digester", "-diagnose-sdk", "-input-paths", old.toString(),
                "-input-paths", new.toString(), "-compiler-style-diags", "-error-on-abi-breakage"), directory, "diagnose", timeoutSeconds)
            return interpretDigester(result, swift.takeIf { it.exitCode == 0 }?.let { (it.stdout + it.stderr).trim() },
                xcode.takeIf { it.exitCode == 0 }?.stdout?.trim())
        } finally {
            deleteDirectory(directory)
        }
    }

    enum class DigestStatus { CLEAN, DIAGNOSTICS, FAILED, UNAVAILABLE }

    data class DigestComparison(val status: DigestStatus, val invocation: Evidence?, val swiftVersion: String?,
        val xcodeVersion: String?, val explanation: String)

    private fun successful(command: List<String>, directory: Path, name: String, timeout: Long): Evidence {
        val result = invoke(command, directory, name, timeout)
        if (result.exitCode != 0) throw ExtractionException("Compiler command failed: ${result.error ?: result.stderr.trim()}", result)
        return result
    }

    private fun invoke(command: List<String>, directory: Path, name: String, timeout: Long): Evidence {
        val stdout = directory.resolve("$name.stdout")
        val stderr = directory.resolve("$name.stderr")
        fun read(path: Path) = if (Files.exists(path)) path.readText() else ""
        val result = try {
            val process = ProcessBuilder(command).directory(directory.toFile()).redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start()
            if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
                // Process enumeration can itself be prohibited by a managed macOS environment.
                // Preserve the original timeout diagnostic and still terminate the direct child.
                runCatching { process.descendants().use { descendants -> descendants.forEach { it.destroyForcibly() } } }
                runCatching { process.destroyForcibly() }
                Evidence(command, null, read(stdout), read(stderr), "Timed out after $timeout seconds")
            } else Evidence(command, process.exitValue(), read(stdout), read(stderr))
        } catch (error: IOException) {
            Evidence(command, null, read(stdout), read(stderr), error.message)
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            Evidence(command, null, read(stdout), read(stderr), "Interrupted")
        }
        return result
    }

    companion object {
        internal fun interpretDigester(result: Evidence, swift: String?, xcode: String?): DigestComparison {
            val lines = (result.stdout.lineSequence() + result.stderr.lineSequence()).filter { it.isNotBlank() }.toList()
            val apiDiagnostic = Regex(".*\\[#api-digester-[^]]+].*")
            val status = when {
                result.error != null || result.exitCode !in setOf(0, 1) || swift == null || xcode == null -> DigestStatus.FAILED
                result.exitCode == 0 && lines.isEmpty() -> DigestStatus.CLEAN
                lines.isNotEmpty() && lines.all { apiDiagnostic.matches(it) } -> DigestStatus.DIAGNOSTICS
                else -> DigestStatus.FAILED
            }
            val explanation = when (status) {
                DigestStatus.CLEAN -> "API Digester emitted no compatibility diagnostics."
                DigestStatus.DIAGNOSTICS -> "API Digester reported potentially incompatible API changes; Swift source impact requires reconciliation."
                DigestStatus.FAILED -> "API Digester comparison could not establish a result: ${result.error ?: "exit ${result.exitCode}"}."
                DigestStatus.UNAVAILABLE -> "API Digester is unavailable."
            }
            return DigestComparison(status, result, swift, xcode, explanation)
        }

        private fun deleteDirectory(directory: Path) {
            Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }
    }
}
