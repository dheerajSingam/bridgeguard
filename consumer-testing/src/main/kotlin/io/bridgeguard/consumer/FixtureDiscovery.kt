package io.bridgeguard.consumer

import java.io.IOException
import java.nio.file.FileSystemLoopException
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Enumerate all reachable sources or fail explicitly. Directory links must remain within the configured root. */
internal fun discoverFixtureSources(root: Path): List<Path> {
    val realRoot = root.toRealPath()
    val sources = mutableListOf<Path>()

    fun verifyWithinRoot(path: Path) {
        if (!path.toRealPath().startsWith(realRoot)) {
            throw IOException("Fixture path escapes its source directory: $path")
        }
    }

    Files.walkFileTree(realRoot, setOf(FileVisitOption.FOLLOW_LINKS), Int.MAX_VALUE, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            verifyWithinRoot(dir)
            return FileVisitResult.CONTINUE
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            // A dangling or inaccessible symbolic link can be visited as a link even with FOLLOW_LINKS enabled.
            if (attrs.isSymbolicLink) {
                throw IOException("Cannot access linked fixture: $file")
            }
            if (file.fileName.toString().endsWith(".swift")) {
                verifyWithinRoot(file)
                if (!attrs.isRegularFile || !Files.isReadable(file)) {
                    throw IOException("Cannot read Swift fixture: $file")
                }
                sources.add(file)
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
            val problem = if (exc is FileSystemLoopException) "Symlink cycle in Swift fixture directory" else "Cannot access fixture path"
            throw IOException("$problem: $file", exc)
        }
    })
    // Compile a physical source only once when it is reachable through both a directory and its aliases.
    return sources.sorted().distinctBy { it.toRealPath() }
}
