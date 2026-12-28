# BridgeGuard

[![Core CI](https://github.com/dheerajSingam/bridgeguard/actions/workflows/core.yml/badge.svg?branch=main)](https://github.com/dheerajSingam/bridgeguard/actions/workflows/core.yml)
[![KMP integration](https://github.com/dheerajSingam/bridgeguard/actions/workflows/gradle-plugin.yml/badge.svg?branch=main)](https://github.com/dheerajSingam/bridgeguard/actions/workflows/gradle-plugin.yml)
[![Release](https://img.shields.io/github/v/release/dheerajSingam/bridgeguard)](https://github.com/dheerajSingam/bridgeguard/releases/latest)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![Gradle 8.14.3](https://img.shields.io/badge/Gradle-8.14.3-02303A?logo=gradle)](gradle/wrapper/gradle-wrapper.properties)

BridgeGuard is a local-first developer tool for detecting breaking changes in the Swift-facing public API of Kotlin Multiplatform libraries.

## Quick start

### Try a real regression in under five minutes

Start in an empty directory with JDK 17 or newer, `curl`, `unzip` and `shasum` (available on macOS and typical Linux installations). Download the [released CLI and sample](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) directly from GitHub:

```sh
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.1.0/bridgeguard-0.1.0.zip
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.1.0/SHA256SUMS
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.1.0/bridgeguard-sample.zip
curl -fLsSO https://github.com/dheerajSingam/bridgeguard/releases/download/v0.1.0/bridgeguard-sample.zip.sha256
shasum -a 256 -c SHA256SUMS
shasum -a 256 -c bridgeguard-sample.zip.sha256
unzip -q bridgeguard-0.1.0.zip
unzip -q bridgeguard-sample.zip
export PATH="$PWD/bridgeguard-0.1.0/bin:$PATH"
bridgeguard --version
bridgeguard compare --baseline bridgeguard-sample/baseline.json --candidate bridgeguard-sample/baseline.json
status=0
bridgeguard compare --baseline bridgeguard-sample/baseline.json \
  --candidate bridgeguard-sample/candidate.json --report comparison.txt || status=$?
test "$status" -eq 1
```

The first comparison passes (exit 0). The second reports `BG002 [BREAKING]`, an exported method rename from `getUser` to `lookupUser`, and returns exit 1. See `comparison.txt` for details. The sample uses compiler-derived snapshots from an actual Kotlin/Native build and runs without Xcode or Gradle.

[Sample sources and reproduction](examples/quick-start/README.md).

### Check your own Apple frameworks

On an ARM64 Mac with Xcode and its iOS simulator SDK, keep two framework versions and unchanged Swift source fixtures:

```sh
bridgeguard check --old old/Shared.xcframework --new new/Shared.xcframework \
  --fixtures swift-contract-tests
```

**Gradle plugin.** Version 0.1.0 has been submitted successfully to the Gradle Plugin Portal. Once the [public listing](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.1.0) is available, add the versioned plugin to your KMP module:

```kotlin
plugins {
    id("io.github.dheerajsingam.bridgeguard") version "0.1.0"
}

bridgeGuard {
    moduleName.set("Shared")
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
}
```

Create the initial approved snapshot with `./gradlew bridgeGuardUpdateBaseline`, then run `./gradlew bridgeGuardCheck` in CI. Until public approval, follow the [staged Maven installation guide](docs/gradle-plugin.md).

## Real demonstration: Kotlin ABI passes, Swift API breaks

![Terminal recording of BridgeGuard detecting an exported Kotlin method rename and an unchanged Swift consumer compilation failure](docs/media/bridgeguard-demo.gif)

[Replay the terminal recording](docs/media/bridgeguard-demo.cast) · [Demo reproduction](docs/media/README.md). The terminal recording uses a real check against two Kotlin/Native frameworks. Compiler waiting time is condensed for readability.

On Kotlin/Native 2.3.21, changing only the exported name of an existing Kotlin method produced a real Swift compatibility regression in an ARM64 iOS simulator framework:

```diff
+ @ObjCName(swiftName = "lookupUser")
  fun getUser(id: String): User = User(id, null)
```

The two versions' JVM and KLib ABI dumps were identical, and `checkKotlinAbi` succeeded. The generated Objective-C selector `getUserId:` stayed the same. The unchanged Swift caller compiled against the baseline and failed against the candidate:

```text
error: value of type 'UserService' has no member 'getUser'
```

BridgeGuard's full check returned exit 1 with `BG002 BREAKING` (`getUser` → `lookupUser`) and `CONFIRMED_INCOMPATIBILITY`. Swift API Digester also reported the rename. The test used actual generated Kotlin frameworks and Swift 6.2.4 / iOS SDK 26.2. Both artifacts yielded 83 supported symbol graph declarations.

[Full actual compatibility report](fixtures/feasibility/evidence/kmp-exported-name/bridgeguard-full-report.json) · [Technical feasibility evidence](docs/feasibility-report.md).

The initial functionality is verified against five real KMP Swift-regressing changes, with three changes invisible to Kotlin ABI validation. The full CLI confirmed all five consumer failures. The Gradle plugin and conventional CLI distribution have been tested. The benchmark contains 42 independently labeled model/importer cases, plus eight actual KMP usage scenarios (five regressions and three compatible-use controls). The 0.1.0 release includes source, tests, CLI distributions and CI workflows. Additional report-derived tests exposed three confirmed Swift source regressions and a malformed module; the hardened CLI identified all four. All seven CI verification workflows passed on the release commit `4039331`. Five external library projects were evaluated successfully on macOS across six version pairs, including one compiler-confirmed Swift regression. The GitHub v0.1.0 release is published and the Gradle Plugin Portal submission succeeded; public plugin availability remains subject to registry review. See the [release checklist](docs/release-checklist.md).

## Reproduce the experiments

From this directory, with Xcode and its iOS simulator SDK configured on an ARM64 Mac:

```sh
python3 fixtures/importer-probe/run.py --platform ios-simulator --output fixtures/importer-probe/out/reproduction
python3 fixtures/importer-probe/analyze.py fixtures/importer-probe/out/reproduction/baseline/graphs fixtures/importer-probe/out/reproduction/candidate/graphs
```

For the KMP experiment, install JDK 21, Gradle 8.14.3 and Xcode 26.0 with the simulator SDK. The project pins Kotlin 2.3.21 and downloads its dependencies through Gradle:

```sh
python3 fixtures/feasibility/run.py --gradle ./gradle-8.14.3/bin/gradle --scenario exported-name
```

The runner compares Native/JVM Kotlin ABI dumps, invokes the Kotlin ABI validator, type-checks unchanged Swift source and probes four extraction methods. It records all actual command outcomes and returns a distinct inconclusive exit code when setup or analysis fails. An omitted `--output` creates a unique directory automatically. Run all fixture variants with the command above, omitting `--scenario`.

## Install and try the CLI

For installation from the published archive, see the quick start above. To build and install from source using the included Gradle 8.14.3 wrapper:

```sh
./gradlew :cli:installDist
export PATH="$PWD/cli/build/install/bridgeguard/bin:$PATH"
bridgeguard --version
```

For an offline build with the extracted Gradle 8.14.3 distribution, use the following commands:

```sh
./cli/build.sh
./bridgeguard --help
./bridgeguard snapshot --graphs fixtures/feasibility/evidence/kmp-exported-name/extraction/baseline/symbolgraph --module Shared --output /tmp/bridgeguard-baseline.json
./bridgeguard snapshot --graphs fixtures/feasibility/evidence/kmp-exported-name/extraction/exported-name/symbolgraph --module Shared --output /tmp/bridgeguard-candidate.json
./bridgeguard compare --baseline /tmp/bridgeguard-baseline.json --candidate /tmp/bridgeguard-candidate.json
```

The actual result is `BG002 BREAKING` and exit 1. On a configured ARM64 Mac, `snapshot --framework ARTIFACT --output FILE` extracts live Swift symbol graphs; `check --old ARTIFACT --new ARTIFACT --fixtures DIRECTORY` adds real Swift consumer compilation. Incomplete changed observations yield an inconclusive exit status. Equal nonempty normalized observations with matching extraction provenance pass the default policy while keeping coverage warnings; use `--coverage strict` to require complete coverage. See the [CLI reference](docs/cli-reference.md) for formats and exit codes, and the [actual comparison report](fixtures/feasibility/evidence/kmp-exported-name/bridgeguard-compare.json).

## Gradle plugin

Apply `io.github.dheerajsingam.bridgeguard` from a staged Maven publication as described in the [Gradle plugin guide](docs/gradle-plugin.md). The default link task is `linkReleaseFrameworkIosSimulatorArm64`.

```kotlin
bridgeGuard {
    moduleName.set("Shared")
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
    consumerFixtures.set(layout.projectDirectory.dir("swift-contract-tests"))
}
```

Run `bridgeGuardDump` to extract a candidate, `bridgeGuardUpdateBaseline` to explicitly approve it, and `bridgeGuardCheck` for later checks. The default policy fails on confirmed breaks, potential changes, and other inconclusive results. Equal nonempty normalized observations pass with coverage warnings; set `strictCoverage.set(true)` to require complete coverage. The local KMP example linked a real framework and generated 83 declarations. All three Gradle TestKit tests passed, including configuration-cache reuse. See [actual verification evidence](fixtures/feasibility/evidence/gradle-plugin-verification/README.md).

## Benchmark and tool scope

| Measured cohort | Outcome |
| --- | --- |
| Authored model and captured importer scenarios | 42/42 expected classifications |
| Real KMP Swift-regressing variants | 5/5 confirmed by unchanged Swift consumer |
| Real KMP compatible-use controls | 3/3 passed Swift consumer, structural coverage inconclusive |
| Kotlin ABI validation on five regressions | 2/5 changed ABI, 3 identical dumps |
| Swift API Digester | Changes on five regressions, no change diagnostics on three controls |
| Raw header comparison | Changes on five regressions and one compatible addition |
| Report-derived KMP export cases | Three confirmed incompatibilities and one invalid module import; all four correctly classified after hardening |
| Five external library projects | Six independently built version pairs observed; six compiler agreements, one confirmed Swift regression |

These are the measured finite cases. Kotlin ABI validation covers Kotlin public ABI, Digester diagnoses the imported Swift API, and BridgeGuard provides stable snapshots, explicit rule findings and downstream source contracts. See [benchmark results](benchmarks/README.md) for exact scope, timing and reproduction.

## Supported platforms and toolchains

| Capability | Verified environment |
| --- | --- |
| Saved snapshot comparison and symbol graphs | Linux and macOS, JDK 17+ (Windows unverified) |
| Live extraction and Swift contracts | Apple silicon macOS, Xcode 26.0.1 in release CI and Xcode 26.3 locally |
| Apple artifact target | ARM64 iOS simulator |
| KMP Gradle integration | Kotlin/Native 2.3.21, Gradle 8.14.3, JDK 21; staged Maven publication verified |

[Full support and compatibility matrix](docs/supported-platforms.md).

## Known limitations

Only ARM64 iOS simulator artifacts are supported for live extraction. Swift-only interfaces, direct Swift export, SKIE wrappers, complete declaration inventory, binary/link/runtime validation, and comprehensive compiler/dependency upgrade matrices are outside the verified scope. For unchanged live snapshots the default check exits 0 only when observations and extraction provenance are identical. Its structural result and coverage warnings still describe unknown inventory completeness. Source contract successes establish only the selected usage sites. The Gradle plugin was submitted successfully; public registry approval and installation remain pending.

## Tested foundation

The [Kotlin/JVM Swift consumer contract runner](consumer-testing/README.md) verifies unchanged Swift fixtures with separate caches, using actual import and type-check invocations. It distinguishes confirmed source incompatibility from dependency, toolchain and baseline failures.

The dependency-free JVM [artifact resolver](artifact-resolver/README.md) supports selecting the iOS simulator ARM64 framework slice and discovering its public Objective-C module and headers. It is callable from Kotlin and can be tested using a local JDK 17 or later:

```sh
./artifact-resolver/test.sh
python3 -m unittest discover -s scripts -p 'test_*.py' -v
python3 -m unittest discover -s fixtures/importer-probe -p 'test_*.py' -v
python3 -m unittest discover -s fixtures/feasibility -p 'test_*.py' -v
```

## Project documents

- [Getting started](docs/getting-started.md), [CLI](docs/cli-reference.md), [Gradle plugin](docs/gradle-plugin.md) and [troubleshooting](docs/troubleshooting.md).
- [Architecture](docs/architecture.md), [extractor design](docs/extractor-design.md) and [compatibility rules](docs/compatibility-rules.md).
- [Benchmark methodology and measured model results](docs/benchmark-methodology.md), [real-world regression fixtures](benchmarks/real-world/README.md), [external project evaluation](benchmarks/external-projects/README.md) and [roadmap](docs/roadmap.md).
- [Technical feasibility report](docs/feasibility-report.md), including actual commands, diagnostics, measured extraction outputs and outstanding limitations.
- [Reference and tool research](docs/research-notes.md), including the existing Kotlin/Swift tools and historical issue hypotheses.
- [KMP experiment](fixtures/feasibility/README.md) and [Swift importer experiment](fixtures/importer-probe/README.md), with reproducible fixtures.
- [Progress and implementation plan](PROGRESS.md).
- [Phase 0 CI workflow](.github/workflows/feasibility.yml).

## License

Apache License 2.0. See [CONTRIBUTING.md](CONTRIBUTING.md) to contribute.
