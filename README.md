# BridgeGuard — Kotlin Multiplatform Swift API compatibility validator

BridgeGuard investigates and detects breaking changes in Swift-facing APIs exported by Kotlin Multiplatform libraries. The project includes a standalone development CLI, reproducible compiler experiments, and a platform-independent Kotlin compatibility engine.

## Verified problem

Kotlin/Native 2.3.21 exported the same Kotlin method under a different Swift name after adding an annotation:

```diff
+ @ObjCName(swiftName = "lookupUser")
  fun getUser(id: String): User = User(id, null)
```

Both ARM64 iOS simulator frameworks built, Kotlin ABI validation passed, and the JVM and KLib ABI dumps were byte-identical. The unchanged Swift source compiled against the baseline and failed against the candidate:

```text
error: value of type 'UserService' has no member 'getUser'
```

The five independently executed Kotlin mutations all caused real Swift consumer regressions. Three preserved the Kotlin ABI dumps and passed Kotlin ABI validation. Swift API Digester and raw header differences detected changes in these five positive cases. The local development BridgeGuard prototype confirmed all five consumer failures; its saved JSON reports are included as evidence. Full inventory coverage and generalized accuracy remain unestablished.

| Mutation | Kotlin ABI check | Unchanged Swift consumer |
| --- | --- | --- |
| Exported Swift name | Passed, identical dumps | Failed |
| Argument label | Passed, identical dumps | Failed |
| HiddenFromObjC | Passed, identical dumps | Failed |
| Return type nullability | ABI difference | Failed |
| Added conflicting public class name | ABI difference | Failed |

## Quick start

Build the development CLI from source with JDK 17+ and Gradle 8.14.3:

```sh
./gradlew :cli:installDist
cli/build/install/bridgeguard/bin/bridgeguard --help
```

The offline development build also supports `./cli/build.sh` followed by `./bridgeguard --help`. See the [CLI reference](docs/cli-reference.md) for prerequisites and usage.

```sh
bridgeguard snapshot --framework ./Shared.framework --output baseline.json
bridgeguard check --old ./old/Shared.xcframework --new ./new/Shared.xcframework --fixtures ./swift-contract-tests
```

Exit 1 means a detected break, 2 an execution error, and 3 potential or inconclusive analysis. Live extraction requires macOS and an ARM64 iOS simulator SDK.

## Gradle integration

Use the local included build to apply `io.bridgeguard` and configure the framework module and baseline. The real KMP example and three TestKit tests passed on macOS. See the [Gradle plugin guide](docs/gradle-plugin.md) and [KMP example](examples/kmp/README.md).

## Reproduce

Requires an ARM64 Mac, JDK 21, Gradle 8.14.3, Python 3, Xcode with its simulator SDK, and dependency download access. The measured tuple was Kotlin/Native 2.3.21, Xcode 26.3, Swift 6.2.4 and iOS simulator SDK 26.2. The CI configuration selects Xcode 26.0.1, consistent with Kotlin's documented matrix; remote CI execution is pending.

```sh
python3 fixtures/feasibility/run.py --gradle /path/to/gradle-8.14.3/bin/gradle --scenario exported-name
```

Omit `--scenario` to run all five mutations. The runner creates a fresh timestamped evidence directory. A first native compiler run can download LLVM and dependencies; progress is shown live. Building the frameworks and type-checking fixtures does not establish binary, runtime or behavioral compatibility.

Compare the independent Objective-C importer probe:

```sh
python3 fixtures/importer-probe/run.py --platform ios-simulator --output fixtures/importer-probe/out/reproduction
python3 fixtures/importer-probe/analyze.py fixtures/importer-probe/out/reproduction/baseline/graphs fixtures/importer-probe/out/reproduction/candidate/graphs
```

Portable checks (JDK 17+ for artifact resolution):

```sh
./artifact-resolver/test.sh
python3 -m unittest discover -s scripts -p 'test_*.py' -v
python3 -m unittest discover -s fixtures/feasibility -p 'test_*.py' -v
python3 -m unittest discover -s fixtures/importer-probe -p 'test_*.py' -v
```

## Evidence and design

- [Feasibility report](docs/feasibility-report.md)
- [Reference research](docs/research-notes.md)
- [KMP experiment fixtures and instructions](fixtures/feasibility/README.md)
- [Actual five-case KMP evaluation](benchmarks/results/kmp-real-variants.json)
- [Actual exported-name experiment](fixtures/feasibility/evidence/kmp-exported-name/results.json)
- [Actual additional KMP experiments](fixtures/feasibility/evidence/kmp-additional-variants/results.json)

Raw evidence is preserved with local home paths, temporary directory paths and the host name redacted for public sharing. Commands, compiler diagnostics, API dumps and actual exit codes are otherwise retained. This open-source repository progresses phase by phase; the production CLI and plugin are being qualified separately.

## License

Apache License 2.0. See [LICENSE](LICENSE).

## Phase 1 — Core engine

The Kotlin/JVM core provides versioned canonical API snapshots, deterministic serialization, supported rule classifications BG001–BG015, explicit unknown coverage and a semantic-version recommendation policy. It deliberately requires compiler evidence when an identity or signature cannot be classified reliably.

```sh
./gradlew :core:check
```

The official Gradle 8.14.3 wrapper embeds a verified distribution checksum. See [core usage and rule coverage](core/README.md) and [compatibility rules](docs/compatibility-rules.md). The compiler integration is included in Phase 2, with the standalone CLI following in Phase 3.

## Phase 2 — Swift extraction and consumer contracts

The structured Swift symbol graph extractor normalizes compiler-provided identities and public declarations. Live extraction uses the selected iOS simulator SDK. The consumer runner type-checks unchanged Swift fixtures against both artifacts using separate module caches, distinguishing actual regressions, existing baseline failures, missing dependencies and toolchain failures.

```sh
./gradlew :extractors:swift:check :extractors:compiler:check :consumer-testing:check
```

The real Kotlin/Native fixtures demonstrate exactly one stable rename and four additional source regressions (three annotation-only ABI gaps across the five cases). Structural inventory completeness remains unknown where not established. See [extractor design](docs/extractor-design.md). Apple-specific tests require macOS with a usable Xcode installation; portable parsing tests run on any supported JVM host.
