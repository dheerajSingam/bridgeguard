package io.bridgeguard.core

import java.io.DataOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.HexFormat

/** A relocatable content fingerprint for an artifact and its explicit compiler inputs.
 * This is an integrity check for accidental stale/mismatched snapshots, not a signature. */
data class ArtifactIdentity(
    val artifactSha256: String,
    val compilerInputsSha256: String,
    val format: String = "sha256-tree-v1",
) {
    init {
        require(format == "sha256-tree-v1") { "Unsupported artifact identity format: $format" }
        require(listOf(artifactSha256, compilerInputsSha256).all { it.matches(Regex("[a-f0-9]{64}")) }) {
            "Invalid artifact identity digest"
        }
    }

    companion object {
        /** Hash all distributed files, including unselected XCFramework slices and metadata.
         * Search roots are hashed in compiler precedence order; copying the same contents to
         * a different absolute path preserves the identity. Unreadable entries or cycles fail.
         */
        fun capture(
            artifact: Path,
            deploymentTarget: String,
            frameworkPaths: List<Path> = emptyList(),
            modulePaths: List<Path> = emptyList(),
            includePaths: List<Path> = emptyList(),
            compilerArguments: List<String> = emptyList(),
        ): ArtifactIdentity {
            val artifactHash = treeHash(artifact)
            val compilerHash = digest { out ->
                // The target is also recorded in the snapshot. Normalize equivalent deployment
                // versions (the graph may spell a deployment target such as 15.0 as 15.0.0).
                val parts = deploymentTarget.split('.').toMutableList()
                while (parts.size > 1 && parts.last() == "0") parts.removeAt(parts.lastIndex)
                out.text(parts.joinToString("."))
                out.writeInt(frameworkPaths.size)
                for (path in frameworkPaths) {
                    // A -F root can be a large build directory. Its immediate framework
                    // children are the inputs; unrelated outputs must not affect identity.
                    val frameworks = Files.list(path).use { stream -> stream.filter {
                        it.fileName.toString().endsWith(".framework") ||
                            it.fileName.toString().endsWith(".xcframework")
                    }.sorted().toList() }
                    out.writeInt(frameworks.size)
                    for (framework in frameworks) {
                        out.text(framework.fileName.toString())
                        out.text(treeHash(framework))
                    }
                }
                for (paths in listOf(modulePaths, includePaths)) {
                    out.writeInt(paths.size)
                    for (path in paths) out.text(treeHash(path))
                }
                out.writeInt(compilerArguments.size)
                for (argument in compilerArguments) out.text(argument)
            }
            return ArtifactIdentity(artifactHash, compilerHash)
        }

        private fun treeHash(root: Path): String = digest { out ->
            val ancestors = mutableSetOf<Path>()
            fun visit(path: Path, relative: String) {
                val real = path.toRealPath()
                out.text(relative)
                when {
                    Files.isDirectory(real) -> {
                        require(ancestors.add(real)) { "Artifact or compiler input contains a symlink cycle: $path" }
                        out.writeByte(1)
                        try {
                            val children = Files.list(path).use { it.sorted().toList() }
                            out.writeInt(children.size)
                            for (child in children) {
                                visit(child, if (relative.isEmpty()) child.fileName.toString() else "$relative/${child.fileName}")
                            }
                        } finally {
                            ancestors.remove(real)
                        }
                    }
                    Files.isRegularFile(real) -> {
                        out.writeByte(2)
                        val content = MessageDigest.getInstance("SHA-256")
                        Files.newInputStream(real).use { input ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                content.update(buffer, 0, size)
                            }
                        }
                        out.write(content.digest())
                    }
                    else -> throw IllegalArgumentException("Unsupported artifact or compiler input entry: $path")
                }
            }
            visit(root, "")
        }

        private fun digest(write: (DataOutputStream) -> Unit): String {
            val digest = MessageDigest.getInstance("SHA-256")
            DataOutputStream(DigestOutputStream(OutputStream.nullOutputStream(), digest)).use(write)
            return HexFormat.of().formatHex(digest.digest())
        }

        private fun DataOutputStream.text(value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            writeInt(bytes.size)
            write(bytes)
        }
    }
}
