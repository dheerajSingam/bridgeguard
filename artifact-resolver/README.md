# Apple artifact resolver

This dependency-free Java 17 module resolves the Objective-C declaration entry
points of an Apple framework. It can be called from Kotlin/JVM.

## Supported input

- A directory ending in `.framework` with a conventional Clang module map
  at `Modules/module.modulemap` and referenced public headers under `Headers`.
- An `.xcframework` with `AvailableLibraries` metadata containing exactly one
  framework slice for iOS Simulator ARM64. Its slice directory and library
  path are resolved from `Info.plist`.
- XML property lists on any JVM platform. Binary property lists on macOS are
  converted to XML using `/usr/bin/plutil`.

The resolver checks the requested slice in XCFramework metadata, validates
framework paths, reads the public module name from its actual declaration,
and confirms that declared public header entry points exist. It supports
umbrella headers, explicit headers, and the conventional inferred
`module * { export * }` section. Ambiguous slices and module maps, unsafe paths,
missing metadata or headers, and unsupported module layouts produce categorized
`ResolutionException` errors.

## Calling from Kotlin

```kotlin
import io.bridgeguard.artifact.ArtifactResolver
import java.nio.file.Path

val artifact = ArtifactResolver().resolve(
    Path.of("build/Shared.xcframework"),
    ArtifactResolver.Target.IOS_SIMULATOR_ARM64
)

println(artifact.moduleName())
println(artifact.publicHeaders())
println(artifact.frameworkSearchPath())
println(artifact.targetEvidence())
```

`TargetEvidence` records what the metadata establishes. For standalone
frameworks the architecture is unverified. The platform is also unverified
if framework metadata does not identify it. Validation of Mach-O or static
archive contents, transitive dependencies, Swift-only interfaces, Clang
declaration semantics and the actual Swift import requires subsequent
compiler tooling. Header entry point discovery is a structural operation.

## Run tests

Install a JDK 17 or newer and invoke:

```sh
./artifact-resolver/test.sh
```

The script compiles Java 17-compatible classes into a temporary directory and
runs the dependency-free JVM test runner. It uses temporary framework
directory fixtures with representative module maps and real XML property
lists. On macOS it additionally converts a property list into genuine
binary format using `plutil` and resolves it. These tests exercise artifact
resolution and metadata parsing. Framework binaries and Swift compilation
are covered by the separate compiler-backed feasibility experiment when its
toolchain is available.
