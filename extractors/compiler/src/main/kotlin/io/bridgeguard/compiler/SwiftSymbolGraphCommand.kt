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
            val inventoryDiagnostic = if (!Files.isRegularFile(framework.framework().resolve(framework.moduleName()))) {
                "Framework binary unavailable; declaration inventory was not corroborated."
            } else if (result.stderr.isNotBlank()) {
                "Symbol graph extraction emitted diagnostics; declaration inventory was not corroborated."
            } else if (includePaths.isNotEmpty() || compilerArguments.isNotEmpty()) {
                "Swift API Digester does not support the configured compiler/include arguments; declaration inventory was not corroborated."
            } else {
                val digester = listOf("xcrun", "swift-api-digester", "-dump-sdk", "-abort-on-module-fail", "-module", framework.moduleName(),
                    "-target", "arm64-apple-ios$deploymentTarget-simulator", "-sdk", sdk,
                    "-module-cache-path", cache.toString(), "-o", digest.toString()) + frameworkArgs + moduleArgs
                try {
                    val dump = successful(digester, temporary, "digester", timeoutSeconds)
                    if (dump.stderr.isBlank() && digest.isRegularFile()) {
                        digesterFile = digest
                        null
                    } else "Swift API Digester emitted diagnostics or did not produce an inventory."
                } catch (_: ExtractionException) {
                    "Swift API Digester could not corroborate the declaration inventory."
                }
            }
            return Output(temporary, outputs, (version.stdout + version.stderr).trim(), sdk, sdkVersion, xcode, result, digesterFile, inventoryDiagnostic)
        } catch (error: Exception) {
            deleteDirectory(temporary)
            throw error
        }
    }

    private fun successful(command: List<String>, directory: Path, name: String, timeout: Long): Evidence {
        val stdout = directory.resolve("$name.stdout")
        val stderr = directory.resolve("$name.stderr")
        fun read(path: Path) = if (Files.exists(path)) path.readText() else ""
        val result = try {
            val process = ProcessBuilder(command).directory(directory.toFile()).redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start()
            if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
                process.descendants().forEach { it.destroyForcibly() }
                process.destroyForcibly()
                Evidence(command, null, read(stdout), read(stderr), "Timed out after $timeout seconds")
            } else Evidence(command, process.exitValue(), read(stdout), read(stderr))
        } catch (error: IOException) {
            Evidence(command, null, read(stdout), read(stderr), error.message)
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            Evidence(command, null, read(stdout), read(stderr), "Interrupted")
        }
        if (result.exitCode != 0) throw ExtractionException("Compiler command failed: ${result.error ?: result.stderr.trim()}", result)
        return result
    }

    companion object {
        private fun deleteDirectory(directory: Path) {
            Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }
    }
}
