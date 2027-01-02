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
println(artifact.binary())
println(artifact.availableTargets())
println(artifact.verifiedTargets())
println(artifact.advertisedTargets())
```

`TargetEvidence` records the metadata claim for the selected slice.
`availableTargets()` is a complete set of platform, variant and architecture
combinations only when the actual binaries of all advertised slices agree with
that inventory. Xcode `lipo` and `otool` verify Mach-O objects, including
members of static archives. A missing or unsupported alternate slice leaves
the set unknown and supplies a warning, while an invalid selected binary
prevents extraction. The resolver retains independently validated targets in
`verifiedTargets()` and the complete parsed metadata inventory in
`advertisedTargets()` even when an unrelated slice cannot be inspected.
An absent advertisement for a previously verified target establishes a loss
of distributed support. A target that is still advertised but lacks binary
evidence remains unresolved and requires review. The selected executable is
resolved using `CFBundleExecutable` and `BinaryPath` when provided, with a
framework-name fallback only when those fields are absent. A bundle with
an unidentified Mach-O or archive must supply executable metadata before
analysis. A binary-backed standalone framework records its verified architectures. Header-only inputs retain an unknown target set.
Only iOS Simulator ARM64 is supported for declaration extraction.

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
