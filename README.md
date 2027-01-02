# BridgeGuard

[![Core CI](https://github.com/dheerajSingam/bridgeguard/actions/workflows/core.yml/badge.svg?branch=main)](https://github.com/dheerajSingam/bridgeguard/actions/workflows/core.yml)
[![KMP integration](https://github.com/dheerajSingam/bridgeguard/actions/workflows/gradle-plugin.yml/badge.svg?branch=main)](https://github.com/dheerajSingam/bridgeguard/actions/workflows/gradle-plugin.yml)
[![Release](https://img.shields.io/github/v/release/dheerajSingam/bridgeguard)](https://github.com/dheerajSingam/bridgeguard/releases/latest)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![Gradle 8.14.3](https://img.shields.io/badge/Gradle-8.14.3-02303A?logo=gradle)](gradle/wrapper/gradle-wrapper.properties)

BridgeGuard brings Swift-facing API compatibility verification into the Kotlin Multiplatform release workflow. It combines compiler-derived API analysis with real Swift consumer tests, explicitly approved baselines and Gradle/CI integration.

If you distribute KMP Apple frameworks, BridgeGuard complements Kotlin ABI validation by examining what Swift callers actually import. It is intended for library maintainers who want to identify public API regressions before publishing a framework.

## Kotlin ABI passes, Swift API breaks

An existing Kotlin function can keep its Kotlin identity while its Swift name changes:

```diff
+ @ObjCName(swiftName = "lookupUser")
  fun getUser(id: String): User = User(id, null)
```

In an actual Kotlin/Native 2.3.21 experiment the Kotlin ABI check passed, but the unchanged Swift caller failed to compile:

```text
error: value of type 'UserService' has no member 'getUser'
```

BridgeGuard returned exit 1 with BG002 and confirmed the compiler failure. Swift API Digester also reported the rename.

![BridgeGuard 0.2.2 terminal demonstration of a Swift API regression](docs/media/bridgeguard-demo.gif)

[Recorded 0.2.2 report](docs/media/bridgeguard-demo-report.txt) · [Replay and reproduce the demo](docs/media/README.md)

## Quick start

The current published version is [**0.2.2**](docs/releases/v0.2.2.md). This experimental safety release addresses reported false negatives in 0.2.1. See the [qualification report](docs/hardening/v0.2.2-readiness.md). The subsequent audit found safety issues in v0.2.2. The v0.2.3 maintenance candidate is undergoing [release qualification](docs/hardening/v0.2.3-readiness.md). The installation commands below use the current public artifacts.

### Try a real regression in under five minutes

Start in an empty directory with JDK 17 or newer, `curl`, `unzip` and `shasum` (available on macOS and typical Linux installations). Download the [released 0.2.2 CLI](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.2.2) and the [compiler-derived sample](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) directly from GitHub:

```sh
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.2.2/bridgeguard-0.2.2.zip
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.2.2/SHA256SUMS
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.1.0/bridgeguard-sample.zip
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.1.0/bridgeguard-sample.zip.sha256
shasum -a 256 -c SHA256SUMS
shasum -a 256 -c bridgeguard-sample.zip.sha256
unzip -q bridgeguard-0.2.2.zip
unzip -q bridgeguard-sample.zip
export PATH="$PWD/bridgeguard-0.2.2/bin:$PATH"
bridgeguard --version
rc=0
bridgeguard compare --baseline bridgeguard-sample/baseline.json \
  --candidate bridgeguard-sample/candidate.json --report comparison.txt || rc=$?
test "$rc" -eq 1
```

The comparison reports `BG002 [BREAKING]`, an exported method rename from `getUser` to `lookupUser`, and returns exit 1. See `comparison.txt` for details. The sample uses compiler-derived snapshots from an actual Kotlin/Native build and runs without Xcode or Gradle.

[Sample sources and reproduction](examples/quick-start/README.md) · [Published installation evidence](docs/release-checklist.md).

## Check your own frameworks

On an Apple silicon Mac with Xcode and the iOS simulator SDK, compare two framework versions and unchanged Swift fixtures:

```sh
bridgeguard check --old old/Shared.xcframework --new new/Shared.xcframework \
  --fixtures swift-contract-tests
```

## Gradle Plugin Portal

Install the approved release [io.github.dheerajsingam.bridgeguard 0.2.2](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.2.2) in the module that produces your KMP framework:

```kotlin
plugins {
    id("io.github.dheerajsingam.bridgeguard") version "0.2.2"
}

bridgeGuard {
    moduleName.set("Shared")
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
}
```

Create the initial approved API snapshot and commit it after review:

```sh
./gradlew bridgeGuardUpdateBaseline
```

Run this on an Apple silicon CI runner with Xcode before a release:

```sh
./gradlew bridgeGuardCheck
```

Configure `consumerFixtures` and retain the approved `baselineFramework` to run Swift consumer contracts as part of `bridgeGuardCheck`. See the [Gradle guide](docs/gradle-plugin.md) for dependency configuration, failure policy and baseline migration when upgrading an existing baseline. The [release qualification checklist](docs/release-checklist.md) records installation verification.

## Supported platforms and limits

- Saved snapshot comparison: macOS and Linux, JDK 17 or newer.
- Live framework/XCFramework extraction and Swift consumer type-checking: Apple silicon macOS, ARM64 iOS simulator. Release tests used Kotlin 2.3.21, Gradle 8.14.3 and Xcode 26.0.1/26.3.
- Results can be breaking, potentially breaking, compatible or inconclusive. Compiler-backed confirmation applies to the supplied unchanged Swift usage. Positively established unchanged or ordinary additions can pass with coverage warnings. Unresolved removals and potential breaks require review under both Gradle policies.
- SKIE-generated extra Swift module layouts are unsupported. Direct Swift export is unverified. Other Apple targets, binary and runtime compatibility, and comprehensive downstream Swift compatibility are outside the verified scope.

[Supported configurations and toolchains](docs/supported-platforms.md) · [Compatibility rules](docs/compatibility-rules.md)

## Documentation and evidence

- [Getting started](docs/getting-started.md) · [CLI reference](docs/cli-reference.md) · [Gradle plugin](docs/gradle-plugin.md) · [Troubleshooting](docs/troubleshooting.md)
- [Tool comparison](docs/tool-comparison.md) · [Architecture](docs/architecture.md) · [Benchmark methodology](docs/benchmark-methodology.md)
- [Measured historical and current evaluation cohorts](benchmarks/README.md) · [Real framework matrix](benchmarks/hardening/README.md) · [External libraries](benchmarks/external-projects/README.md)
- [Release readiness](docs/release-checklist.md) · [Changelog](CHANGELOG.md) · [Implementation progress](PROGRESS.md)

## Feedback and contributions

Open an [issue](https://github.com/dheerajSingam/bridgeguard/issues/new/choose) with your Kotlin, Swift and Xcode versions, the affected exported API and a minimal unchanged Swift reproducer. Contributions are welcome, especially reproducible framework and consumer fixtures. See [CONTRIBUTING.md](CONTRIBUTING.md).

Licensed under [Apache 2.0](LICENSE).
