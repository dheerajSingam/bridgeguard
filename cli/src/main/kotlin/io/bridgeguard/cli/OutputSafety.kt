package io.bridgeguard.cli

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.io.Closeable
import java.nio.channels.OverlappingFileLockException
import java.nio.file.StandardOpenOption
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Shared by the CLI and Gradle tasks before any output is created or invalidated. */
object OutputSafety {
    @JvmStatic
    fun validate(output: Path, vararg protectedPaths: Path): Path {
        val destination = output.toAbsolutePath().normalize()
        require(!Files.isSymbolicLink(destination)) { "BridgeGuard output must not be a symbolic link: $output" }
        require(!Files.exists(destination, LinkOption.NOFOLLOW_LINKS) || Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS)) {
            "BridgeGuard output must be a regular file: $output"
        }
        val resolved = canonical(destination)
        for (input in protectedPaths) {
            val protected = canonical(input.toAbsolutePath())
            val sameFile = Files.exists(destination) && Files.exists(input) && Files.isSameFile(destination, input)
            require(!sameFile && !resolved.startsWith(protected) && !protected.startsWith(resolved)) {
                "BridgeGuard output overlaps a protected input: $output and $input. Choose a separate output file."
            }
        }
        // A hard link may refer to an input nested inside a protected directory.
        // Refuse all multiply linked output files on filesystems that expose link counts.
        if (Files.exists(destination) && destination.fileSystem.supportedFileAttributeViews().contains("unix")) {
            val links = Files.getAttribute(destination, "unix:nlink") as Number
            require(links.toLong() == 1L) { "BridgeGuard output must not be a hard link: $output" }
        }
        return resolved
    }

    private fun canonical(path: Path): Path {
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return path.toRealPath()
        val parent = path.parent ?: return path.normalize()
        return canonical(parent).resolve(path.fileName).normalize()
    }

    /**
     * Serialize CLI writers of the same canonical report destination. Keep the
     * sidecar in place so a waiting process cannot accidentally lock a different inode.
     */
    @JvmStatic
    fun lease(destination: Path, protectedPaths: Array<Path>): ReportLease {
        val sidecar = destination.resolveSibling("." + destination.fileName + ".bridgeguard.lock")
        val lockPath = validate(sidecar, *protectedPaths)
        Files.createDirectories(lockPath.parent)
        val channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
        try {
            while (true) {
                try {
                    val lock = channel.tryLock()
                    if (lock != null) return ReportLease(channel, lock)
                } catch (_: OverlappingFileLockException) {
                    // Another invocation in this JVM owns the same report.
                }
                Thread.sleep(50)
            }
        } catch (error: Throwable) {
            channel.close()
            throw error
        }
    }

    class ReportLease(private val channel: FileChannel, private val lock: FileLock) : Closeable {
        override fun close() {
            try {
                lock.release()
            } finally {
                channel.close()
            }
        }
    }

    @JvmStatic
    fun write(destination: Path, text: String) {
        val path = destination.toAbsolutePath().normalize()
        Files.createDirectories(path.parent)
        val temporary = Files.createTempFile(path.parent, ".bridgeguard-", ".tmp")
        try {
            Files.writeString(temporary, text)
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
