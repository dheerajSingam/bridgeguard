# BridgeGuard feasibility report

Original report, 2026-12-24. **Actual Kotlin/Native Swift-facing ABI gap reproduced on ARM64 iOS simulator.** The following initial experiments retain their measured toolchains and results. For subsequent development measurements and scope, see the [benchmark guide](../benchmarks/README.md).

Both real Kotlin/Native 2.3.21 iOS simulator frameworks built. Adding only `@ObjCName(swiftName = "lookupUser")` to `getUser` changed its imported Swift name while preserving JVM and KLib ABI dumps byte-for-byte. Kotlin ABI validation passed against the candidate. The same Swift consumer succeeded against the baseline and failed against the candidate. Swift API Digester and BridgeGuard both identified the rename; BridgeGuard's live full check returned exit 1 with BG002 and a confirmed consumer incompatibility. This establishes the primary feasibility hypothesis for the observed tuple. Four additional KMP variants have also been verified, confirming three annotation-only ABI gaps in total. Conventional Gradle plugin execution and broader coverage remain under test.

## 1. Toolchain

| Component | Local observation |
| --- | --- |
| Host | macOS 15.7.9 (24G830), ARM64 |
| JVM | JetBrains Runtime OpenJDK 21.0.5, bundled with PyCharm, successfully executed |
| Gradle | 8.14.3 copied into the workspace; version command succeeded (bundled JVM compiler Kotlin 2.0.21) |
| Kotlin | KGP 2.3.21 resolved and actual Kotlin/Native and JVM compilations succeeded; embedded CLI compiler 2.0.21 locally |
| Xcode | 26.3 (17C529), selected at `/Applications/Xcode.app/Contents/Developer` |
| Apple SDKs | iOS 26.2, iOS simulator 26.2, macOS 26.2, tvOS/visionOS/watchOS 26.2 and their simulators, DriverKit 25.2 |
| Swift | Apple Swift 6.2.4, `swiftlang-6.2.4.1.4` |
| Clang | Apple clang 17.0.0, `clang-1700.6.4.2` |
| Swift API Digester | Available; successful dump and diagnosis on the iOS simulator fixture |
| Swift symbol graph extractor | Available; successfully extracted public Swift-imported symbols from the fixture |
| Command Line Tools | Separately installed Swift 6.1, Clang 17.0.0, macOS SDK 15.4; importer probe also executed here |

Initial `xcodebuild -showsdks` and `xcrun` returned exit 69 with an unaccepted license diagnostic. After the developer accepted the license, these commands returned 0. Xcode emitted sandbox-related cache and FSEvents warnings during some metadata commands; compiler invocations in the importer probe worked with per-artifact module caches.

Actual command records are in [initial probe](../fixtures/feasibility/evidence/local-toolchain.json) and [post-license probe](../fixtures/feasibility/evidence/local-toolchain-after-xcode-license.json). The local shell also executed `curl -I --max-time 10 https://services.gradle.org/distributions/gradle-8.14.3-bin.zip` and `curl -I --max-time 10 https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-gradle-plugin/2.3.20/kotlin-gradle-plugin-2.3.20.pom`. Both returned exit 6 (`Could not resolve host`).

The reproducible KMP tuple is **KGP 2.3.21, Gradle 8.14.3, JDK 21, Xcode 26.0.1**. Kotlin documents Xcode 26.0 and Gradle 7.6.3–9.3.0 for KGP 2.3.20–2.3.21. The local Xcode 26.3 pairing successfully built both actual KMP frameworks in the measured rename scenario; the documented 26.0.1 tuple remains selected for CI. The configured `macos-15` GitHub Actions runner lists Xcode 26.0.1. [Kotlin compatibility guide](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) · [Runner inventory](https://github.com/actions/runner-images/blob/main/images/macos/macos-15-arm64-Readme.md)

## 2. Actual compiler-backed importer reproduction

The [importer probe](../fixtures/importer-probe/README.md) creates two header-only framework layouts. The hand-authored header follows the pattern of Objective-C export attributes used by Kotlin/Native. It includes a public class, initializer, method, nullable writable property and non-null read-only property. One line changes between baseline and candidate:

```diff
-- (NSString *)lookupId:(NSString *)identifier __attribute__((swift_name("lookup(id:)")));
+- (NSString *)lookupId:(NSString *)identifier __attribute__((swift_name("find(id:)")));
```

The exact same Swift fixture imports `BridgeSample` and calls `service.lookup(id: "123")` in both cases. The compiler checks source using the same SDK, target and deployment version, with isolated module caches. The fixture does not require a linked library.

Executed commands (full absolute arguments and output in the evidence files):

```sh
# First, using the independently installed macOS Command Line Tools
DEVELOPER_DIR=/Library/Developer/CommandLineTools python3 fixtures/importer-probe/run.py --output fixtures/importer-probe/out/verified
# Then after Xcode license acceptance, using the actual simulator SDK
python3 fixtures/importer-probe/run.py --platform ios-simulator --output fixtures/importer-probe/out/ios-simulator
python3 fixtures/importer-probe/analyze.py fixtures/importer-probe/evidence/ios-simulator/baseline/graphs fixtures/importer-probe/evidence/ios-simulator/candidate/graphs
```

For the simulator run the executed compiler flags included `-sdk /Applications/Xcode.app/Contents/Developer/Platforms/iPhoneSimulator.platform/Developer/SDKs/iPhoneSimulator26.2.sdk -target arm64-apple-ios15.0-simulator` along with individual `-F` and `-module-cache-path` arguments. The script records the full commands and elapsed time.

| Experiment | macOS Swift 6.1 | iOS simulator Swift 6.2.4 |
| --- | ---: | ---: |
| Baseline `swiftc -typecheck` | 0 | 0 |
| Candidate `swiftc -typecheck` | 1 | 1 |
| Baseline / candidate `swift-api-digester -dump-sdk` | 0 / 0 | 0 / 0 |
| Digester `-diagnose-sdk` | 0 | 0 |
| Baseline / candidate `swift-symbolgraph-extract` | 0 / 0 | 0 / 0 |
| Baseline / candidate Clang JSON AST | 0 / 0 | 0 / 0 |
| Symbol identity analysis: symbols matched; renames | 5; 1 | 5; 1 |

Observed candidate diagnostic on both targets:

```text
Consumer.swift:4:13: error: value of type 'UserService' has no member 'lookup'
4 |     service.lookup(id: "123")
  |             `- error: value of type 'UserService' has no member 'lookup'
```

Observed digester diagnostic (despite exit 0):

```text
/* Renamed Decls */
API breakage: func UserService.lookup(id:) has been renamed to func find(id:)
```

The generated symbol graphs contain the same five public declarations in each variant. The method has stable precise identifier `c:objc(cs)BGUserService(im)lookupId:`. The baseline declaration fragments yield `func lookup(id identifier: String) -> String`; the candidate yields `func find(id identifier: String) -> String`. The read-only property fragments include `{ get }`; the writable nullable property is `var nickname: String? { get set }`. Symbol order changed between dumps, so the comparison sorts by precise identity. There is sufficient identity evidence to identify this particular rename. An unrelated removal and addition would be reported separately by the probe.

Clang's filtered JSON AST retains the selector `lookupId:` and its `SwiftNameAttr`. The AST does not include the attribute value as a direct string in this toolchain. Recovering the header's exact bytes at the recorded source range yields `swift_name("lookup(id:)")` and `swift_name("find(id:)")`. Implicit getters and setters also appear as method nodes, requiring careful filtering. The unfiltered AST in the first macOS trial was roughly 190 MB for a small header due to imported SDK declarations. Targeted filtering reduced the fixture AST to about 7 KB. A production generic extractor must handle arbitrary declaration names, source locations and module ownership.

Measured wall times from one run per tuple (seconds, baseline / candidate):

| Command | macOS | iOS simulator |
| --- | ---: | ---: |
| Swift type-check | 36.335 / 36.524 | 1.328 / 0.966 |
| Swift API Digester dump | 0.201 / 0.178 | 0.111 / 0.066 |
| Swift symbol graph | 0.131 / 0.126 | 0.080 / 0.064 |
| Filtered Clang AST | 0.239 / 0.245 | 0.222 / 0.107 |

The extractor commands reused the per-variant module cache after type-checking. The platform/SDK/toolchain differ and the samples are tiny. These measurements are observations, not a general performance benchmark.

Evidence includes real raw JSON graphs, digester dumps, Clang ASTs, command records and identity comparisons for [macOS](../fixtures/importer-probe/evidence/macos-clt/) and [iOS simulator](../fixtures/importer-probe/evidence/ios-simulator/). The reproducible probe's four unit tests cover ordering, identity matching, duplicate conflict and empty extraction. Three toolchain-evidence collector tests cover nonzero exits, missing executables and paths with spaces.

## 3. Real KMP experiment

The [KMP feasibility fixture](../fixtures/feasibility/README.md) contains a pinned Gradle Kotlin Multiplatform project with JVM and ARM64 iOS simulator targets, public class, interface, enum, constructor, nullable and non-null properties and overloaded functions. Five independent source variants exercise explicit exported name, argument label, hidden export, nullability and name collision. Each uses the same module name, independent framework outputs and unchanged Swift consumer source. The runner checks the baseline ABI, runs candidate `checkKotlinAbi` against the baseline, independently dumps candidate Kotlin API and diffs the dumps. It also runs an import-only Swift fixture before interpreting a consumer diagnostic.

Executed local command:

```sh
JAVA_HOME=/Applications/PyCharm.app/Contents/jbr/Contents/Home python3 fixtures/feasibility/run.py --preflight-only --output fixtures/feasibility/build/after-license
```

The source preparation and existing-evidence protection tests both passed. The preflight returned exit 2 (inconclusive). Java, Xcode, SDK, Swift, Clang and extractor probes all returned 0. `gradle --version` could not start (`ENOENT`). After the Gradle distribution was downloaded and copied to the workspace, a second actual experiment (`--scenario exported-name --output fixtures/feasibility/build/with-gradle`) passed every preflight command but the framework build and ABI update both returned exit 1 before Gradle could initialize: `Could not create service of type FileLockContentionHandler ... java.net.SocketException: Operation not permitted`. The full experiment returned 2 (inconclusive). This is an agent execution sandbox restriction. The developer reran it in a normal Terminal: the plugin resolved successfully (build 36.837 s), but script compilation failed because `keepLocallyUnsupportedTargets` and direct `referenceDumpDir` are Kotlin 2.4 DSL additions and were not present in pinned KGP 2.3.21. The ABI update failed with the same compilation error. We preserved [the first Terminal run](../fixtures/feasibility/evidence/terminal-run/) and inspected the cached KGP API classes. A [second Terminal attempt](../fixtures/feasibility/evidence/terminal-run-2/) rejected `variants.named("main")` because the variants DSL was removed. The final configuration uses the directly inherited `enabled`, `klib.keepUnsupportedTargets` and `legacyDump.referenceDumpDir` methods on `AbiValidationMultiplatformExtension`. A direct Kotlin compilation of the exact configuration block against the cached KGP 2.3.21 API with Gradle’s SAM-with-receiver compiler plugin returned 0. The corrected [third Terminal attempt](../fixtures/feasibility/evidence/terminal-run-3-interrupted/) passed script compilation and reached `downloadKotlinNativeDistribution`. Its stdout shows Kotlin/Native downloading `llvm-19-aarch64-macos-essentials-81.tar.gz`. It was interrupted before linking the framework. The local native distribution was present and the partial LLVM download was 12 MiB at inspection time. The runner now streams Gradle output, prints a periodic heartbeat with visible partial download sizes, chooses unique output directories by default, and records interruption status. See [Kotlin 2.4 compatibility guide](https://kotlinlang.org/docs/compatibility-guide-24.html). The commands, output and exit codes are preserved in [the actual Gradle run evidence](../fixtures/feasibility/evidence/with-gradle/). ### Successful actual Kotlin/Native experiment

The final normal Terminal run completed with `ABI_GAP_REPRODUCED` and exit 0. Both the baseline and candidate were actual Kotlin/Native static frameworks compiled for the ARM64 iOS simulator using Kotlin 2.3.21, Gradle 8.14.3, JDK 21, Xcode 26.3 (17C529) and iOS simulator SDK 26.2. This establishes execution on the local tuple; the separately documented compatible Xcode 26.0 tuple remains configured for CI.

The candidate made only the controlled change `@ObjCName(swiftName = "lookupUser")` on the unchanged Kotlin method `getUser`. The generated `Shared.h` method changed precisely from `swift_name("getUser(id:)")` to `swift_name("lookupUser(id:)")` with the same `getUserId:` selector. No previous compiler bug was assumed.

| Operation | Baseline | Candidate |
| --- | ---: | ---: |
| `linkReleaseFrameworkIosSimulatorArm64` | 0 (69.515 s, includes final first-run dependency downloads) | 0 (21.240 s) |
| `updateKotlinAbi` | 0 | 0 |
| `checkKotlinAbi` | 0 | 0 |
| Independent Kotlin ABI dump diff | — | 0 (identical) |
| Swift import-only fixture | 0 | 0 |
| Same `Consumer.swift` type-check | 0 (0.971 s) | 1 (0.934 s) |
| Swift symbol graph | 0 (26.171 s) | 0 (25.740 s) |
| API Digester dump | 0 (26.054 s) | 0 (25.831 s) |
| Clang AST | 0 | 0 |

Actual candidate diagnostic: `Consumer.swift:4:30: error: value of type 'UserService' has no member 'getUser'`. The raw header diff exited 1, showing the annotation change. Digester comparison exited 0 and printed `(Shared.h): Func UserService.getUser(id:) has been renamed to Func lookupUser(id:)`.

The ordinary Kotlin validator did not detect this specific export-only breaking change. The two files in each ABI directory were independently re-dumped; SHA-256 digests match:

- JVM `bridgeguard-feasibility.api`: `a9df81211aba70c81e881018fbafe7de903e0b0307b05d55f8960cd032e8ab2d`.
- Native `bridgeguard-feasibility.klib.api`: `6b8c6249a90076a156f7ab20762e7e630536fb610f144f4e753c8fa7cde3c5d7`.

BridgeGuard normalized **83 supported declarations** in each variant. The single structural finding was `BG002 BREAKING` on precise identity `c:objc(cs)SharedUserService(im)getUserId:`, with name `getUser` → `lookupUser`. Its full framework check (after adding support for Kotlin/Native's quoted module map name) returned exit 1, `BREAKING`, `CONFIRMED_INCOMPATIBILITY`, baseline compile exit 0, candidate compile exit 1. The optional semantic version policy recommended 2.0.0 for current 1.4.0 and proposed 1.5.0. The saved report includes actual compiler commands and diagnostics. The two generated static frameworks were also packaged with `xcodebuild -create-xcframework`; `lipo` confirmed arm64, and BridgeGuard repeated the full comparison on both actual XCFramework bundles with exit 1, BG002, confirmed consumer incompatibility and authoritative XCFramework slice evidence. [XCFramework report](../fixtures/feasibility/evidence/kmp-exported-name/bridgeguard-xcframework-report.json).

Coverage on this artifact includes 22 classes, 27 initializers, 19 methods, 12 properties and 3 protocols. All 83 graph symbols from the two graph files were normalized; the Kotlin enum imports as a Swift class, and its cases import as static properties. The prototype also models the `UserRepository` required method, nullable result, property mutability and overload identities. This does not establish complete API inventory coverage for all KMP artifacts. Keep unsupported/unknown fields and absent declarations inconclusive.

[Preserved actual KMP evidence](../fixtures/feasibility/evidence/kmp-exported-name/) · [BridgeGuard full report](../fixtures/feasibility/evidence/kmp-exported-name/bridgeguard-full-report.json) · [Actual KMP benchmark measurements](../benchmarks/results/kmp-export-verification.json). No `.swiftinterface` files were present in either framework. The remaining four independent variants have also completed on the normal host. See the expanded evaluation below.

Reproduce after installing Gradle 8.14.3 and enabling dependency downloads:

```sh
export JAVA_HOME=/path/to/jdk-21
python3 fixtures/feasibility/run.py --gradle /path/to/gradle-8.14.3/bin/gradle --output fixtures/feasibility/build/full-run
```

Use a new output directory per run. The [CI workflow](../.github/workflows/feasibility.yml) sets up the documented compatible toolchain, runs the experiment, and uploads evidence even on failure. At the time of this feasibility experiment, CI had been configured locally and remote execution had not yet been measured. The later 0.1.0 release-commit workflows succeeded, as recorded in [PROGRESS.md](../PROGRESS.md).

### Additional real KMP scenarios

The remaining four independent Kotlin changes all built successfully and reproduced unchanged Swift consumer failures. `@ObjCName` on the parameter caused an incorrect label diagnostic (`id:` → `userId:`); `@HiddenFromObjC` removed `visibleFeature()` from the exported Swift API. Both had identical Kotlin ABI dumps and passed Kotlin ABI validation. The nullable return change changed the Kotlin ABI and produced a Swift optional-unwrapping diagnostic. Adding a duplicate-named Kotlin class changed generated name allocation (`User` → `User_` in the original class) and affected existing Swift source; its Kotlin ABI dump also differed.

BridgeGuard's live CLI checks confirmed all five source regressions (exit 1). The stable rename produced a structural BREAKING finding, the nullable and collision cases produced POTENTIAL_BREAKING findings, and the label/hidden cases were structurally INCONCLUSIVE due to unmatched identities and incomplete inventory. Swift contract evidence establishes the regression even where a structural rename or removal cannot be proven. No unrelated identities were linked as a rename.

[Actual additional artifacts and ABI/Swift diagnostics](../fixtures/feasibility/evidence/kmp-additional-variants/) · [Real KMP benchmark results](../benchmarks/results/kmp-real-variants.json).

## 4. Extraction recommendation

| Approach | Observed or expected coverage | Recommendation and limits |
| --- | --- | --- |
| Swift API Digester | Actual importer name, class, initializer, method and properties in the probe | Useful independent comparator and possible structured extraction fallback. Diagnosis exit 0 accompanied a real breakage diagnostic; require meaningful output and inspect structured/diagnostic findings. JSON evolves with Swift toolchains. |
| Swift symbol graph | Actual 5 imported symbols in the controlled probe and 83 in each genuine KMP graph, names, precise identities, fragments and relationships | Selected initial extraction strategy after successful KMP rename reproduction. Further protocol, enum, generic, availability and re-export fixtures are required before certifying complete inventories. Canonicalize order and exclude documentation and locations. |
| Clang AST | Objective-C declarations, selectors, type information and attribute kinds; attribute value recoverable from source offsets in the probe | Supplement Swift representation with source-side evidence. Use structured AST and precise source ranges when necessary. Module ownership, macros, implicit accessors, AST size and toolchain schema require care. |
| Generated Objective-C header analysis | Raw diff showed the exact export annotation mutation | Useful supporting evidence and simple baseline comparator. Formatting and order can create noisy textual changes; Swift import semantics demand the compiler. |
| Swift interface analysis | `.swiftinterface` not present in the probe or generated KMP frameworks | Evaluate when genuine Swift interfaces are present. Direct Kotlin Swift export and SKIE wrappers require dedicated fixtures. |
| Compiler-backed consumer tests | Actual expected Swift diagnostics on two toolchains and both targets | Primary confirmation for known source call sites. Separate baseline failure, import/dependency errors and toolchain failure. Cannot establish binary, linking, runtime or behavioral compatibility. |

See the [reference research](research-notes.md) for documentation, competing tools and historical issue analysis. The strongest provisional path is structured Swift symbol graphs paired with compiler-backed contracts, with Objective-C AST and digester as supporting evidence. Validate broader coverage across remaining actual KMP variants before establishing complete inventories. Unsupported declarations must be explicitly represented as unknown or inconclusive.

## 5. Independent foundation

The [artifact resolver](../artifact-resolver/README.md) is a dependency-free Java 17 JVM leaf module interoperable with Kotlin. Its test runner compiles and executes directly with the installed JDK, which allows portable work while the Gradle/Kotlin build is blocked. It resolves `.framework` module maps and public headers, and chooses the ARM64 iOS simulator slice in `.xcframework` metadata. XML plist parsing is cross-platform; binary plist conversion uses the macOS-native `plutil` and is explicit unsupported functionality off macOS. Standalone framework architecture is unverified unless a future binary inspection establishes it.

Executed `JAVA_HOME=/Applications/PyCharm.app/Contents/jbr/Contents/Home artifact-resolver/test.sh`: **24 scenarios passed**, including malformed metadata, missing and duplicate slices, unsafe paths, missing module/header declarations, and binary plist conversion. These structural fixtures test resolution only. `javac --release 17 -Xlint:all` was clean.

### Real Apple artifact smoke test

Executed `fixtures/importer-probe/build-xcframework.sh fixtures/importer-probe/out/real-artifact-verified`. Clang compiled the fixture implementation for `arm64-apple-ios15.0-simulator` and `libtool -static` generated a real static framework archive. `file` identified an ar archive and `xcrun lipo -info` reported architecture `arm64`. The Java resolver resolved the actual `BridgeSample` module and `Headers/BridgeSample.h` using framework-platform metadata (exit 0).

`xcodebuild -create-xcframework` returned 70: a required Xcode plugin could not load because `/Library/Developer/PrivateFrameworks/DVTDownloads.framework` was absent. Its diagnostic requested `xcodebuild -runFirstLaunch`; a subsequent `xcodebuild -checkFirstLaunchStatus` returned 69. After the developer completed `sudo xcodebuild -runFirstLaunch`, the first-launch check returned 0, and rerunning the packaging script returned 0. Xcode produced an actual `ios-arm64-simulator` XCFramework slice; its `Info.plist` lists platform `ios`, variant `simulator` and architecture `arm64`. The resolver successfully selected it with `XCFRAMEWORK_METADATA` evidence. Representative XCFramework metadata tests also passed independently. [Actual commands, binary inspection and resolver evidence](../fixtures/importer-probe/evidence/real-artifact/).

### Development CLI

The portable Kotlin/JVM foundation was compiled directly using Kotlin 2.0.21 bundled in the downloaded Gradle 8.14.3 distribution, Java 21 and bundled kotlinx.serialization JSON 1.6.2. Core 30 tests, real saved symbol graph normalization, compiler-based live extraction and five consumer contract test groups passed. In the actual simulator fixture, the core/CLI produced `BG002 BREAKING` on the same compiler-provided stable identifier. The [CLI comparison report](../fixtures/importer-probe/evidence/ios-simulator/cli-comparison.md) records the finding and limitations. The end-to-end CLI test also confirmed incomplete coverage exits 3, invalid artifact exits 2, and the live Swift regression exits 1. A conventional multi-module Gradle build later passed on the normal macOS host, including distribution and TestKit execution.

## 6. Conclusion and release gate

Confirmed: an annotation-only Kotlin/Native change can break a Swift consumer while preserving its Objective-C identity and the actual Kotlin JVM/KLib ABI dump. Both the complete BridgeGuard check and Swift API Digester detected the actual KMP Swift rename. The chosen Swift symbol graph plus consumer contract strategy is validated for this scenario.

Phase 4 verified the conventional Gradle build, three TestKit checks including configuration cache reuse, and real KMP framework linking and snapshot generation from the included example. [Actual logs and TestKit evidence](../fixtures/feasibility/evidence/gradle-plugin-verification/README.md).

Phase 5 added three separately built compatible-use controls to the five real Swift regressions. All controls passed unchanged source contracts while their structural results remained inconclusive. [Measured compiler cases](../benchmarks/README.md) and [evaluation methodology](benchmark-methodology.md) describe this historical cohort. At that milestone, CI execution and registry publication were still pending.

## 7. Subsequent pre-launch hardening

Version 0.1.0 was released after all seven release-commit CI verification workflows passed. Its Gradle Plugin Portal submission was subsequently approved. An initial local public installation attempt was blocked by Gradle startup and DNS. The later isolated public 0.1.0 installation passed in [hosted qualification](https://github.com/dheerajSingam/bridgeguard/actions/runs/52618410641/attempts/3).

The later [0.2.0-dev real-framework matrix](../benchmarks/hardening/current-bridgeguard-results.json) reproduced 25 project-authored mutation cases with genuine Kotlin/Native artifacts. All 19 failing selected usages were compiler-confirmed by BridgeGuard and exited 1. Six usages passed their contracts, with four accepted observed results and two potential findings. The current importer corroborates selected direct Objective-C declaration kinds with Swift API Digester and generated header evidence. Other inventory areas remain incomplete. The historical results in this report have been preserved as measured. See the [current compatibility matrix](hardening/compatibility-matrix.md) and [extraction decision](hardening/phase-1-detection.md) for the newer evidence.

The earlier external evaluation established six pinned version-pair observations across five published dependencies, with one tested Swift usage failure and five passing usages. The initial local expanded attempt was blocked before Gradle configuration. The later hosted expanded evaluation observed seven version pairs across six projects and all 12 additional selected Swift use sites. See the [external results](../benchmarks/external-projects/README.md) and [final release qualification](release-checklist.md). Full compiler upgrades, direct Swift export and unmeasured declaration kinds remain open research questions.
