# Troubleshooting

The public installation version is 0.2.2, a safety release addressing reported false negatives in 0.2.1. See the [release readiness report](hardening/v0.2.2-readiness.md) and [schema 2 migration guide](baseline-migration.md).

## Swift or SDK missing

Run `bridgeguard doctor`. Use `xcode-select -p`, `xcodebuild -version` and `xcrun --sdk iphonesimulator --show-sdk-path` to verify Xcode and its iOS simulator SDK. Complete Xcode first-launch setup if `xcodebuild -checkFirstLaunchStatus` reports it is incomplete. Source type-checking requires the SDK and does not launch a simulator device.

## Cannot resolve the Gradle plugin

For the published release, use `io.github.dheerajsingam.bridgeguard` version `0.2.2` and `gradlePluginPortal()` in the plugin-management repositories. The [public installation sample](../examples/public-kmp/README.md) exercises clean resolution without a local Maven publication. It needs access to the Portal and public dependency repositories. See the [release checklist](release-checklist.md) for public installation evidence.

The local development environment denied Gradle's lock communication socket (`FileLockContentionHandler`, `java.net.SocketException: Operation not permitted`) before plugin resolution. Direct DNS requests to the registry were also blocked. Run Gradle on a normal build host or hosted macOS CI with a working network, JDK 21 and Gradle 8.14.3. The development CLI can also be compiled using the extracted Gradle compiler libraries without starting Gradle services. See [getting started](getting-started.md#development-cli-from-source) for details. Staged local Maven resolution validates a different installation route from the public release.

## Missing dependency or module import failure

Start by checking the artifact path, the module name exported by `Modules/module.modulemap`, the public headers and the required ARM64 simulator slice. The compiler diagnostics in the JSON or console report identify missing modules and headers.

The CLI accepts repeatable `--old-framework-path`, `--new-framework-path`, `--old-module-path` and `--new-module-path` options. The `snapshot` command accepts `--framework-search-path` and `--module-search-path`.

Version 0.2.2 also accepts explicit dependency artifacts, include paths and compiler argument tokens. For example, a framework exposing a type from `DependencyKit` can use these inputs.

```sh
bridgeguard check --old approved/Shared.xcframework --new candidate/Shared.xcframework \
  --fixtures swift-contract-tests \
  --old-dependency-artifact approved/DependencyKit.xcframework \
  --new-dependency-artifact candidate/DependencyKit.xcframework \
  --old-include-path approved/include --new-include-path candidate/include
```

Configure the corresponding `baselineDependencyArtifacts`, `candidateDependencyArtifacts` and other per-side settings in the [Gradle guide](gradle-plugin.md#dependencies-and-compiler-options). Use directories that exist and dependency versions compatible with each artifact. Include paths or arbitrary compiler arguments limit structural corroboration to graph observations on the measured Swift toolchain. Missing dependencies, compiler execution errors and invalid artifacts return exit 2 unless other evidence already confirms a break.

The normal Gradle check requires a successful `bridgeGuardDump`. When extraction fails, the task logs contain the current failure and no fresh comparison report is produced. The standalone CLI `check` with both frameworks and fixtures can preserve useful compiler contract evidence even if extraction fails.

## No observed changes but exit code 3

In 0.2.2, equal incomplete inventories alone require REVIEW. Observed policy accepts unchanged or corroborated ordinary additions only when independent signatures, verified target evidence and sufficient comparable coverage are established, with no unresolved findings and passing configured contracts. The report records `acceptedConfirmedAdditions: true` in that case.

An exit code 3 indicates potential or inconclusive analysis, including unresolved disappearances, changed provenance, baseline consumer failure or strict structural coverage. Ordinary additions can be inconclusive in the published 0.1.0 release. Read the report's findings and coverage flags. `failOnInconclusive=false` in published 0.2.0 permits exit 3. Since 0.2.1 it permits only harmless coverage limitations. Version 0.2.2 further requires sufficient independent evidence, no unresolved changes and satisfied contracts. Both policy settings reject suspected removals and potential breaks. The 0.2.0 version always fails confirmed breaks, even if the legacy breaking policy is disabled. Keep `failOnBreakingChanges=true` when using 0.1.0.

## Toolchain or extraction provenance mismatch

Version 0.2.0 records and compares relevant Swift compiler, Xcode, SDK, deployment target, parser/extraction provenance and optional known Kotlin compiler version. A mismatch means the imported API observations may differ because of the extraction environment. The structural comparison can be inconclusive even when Kotlin source is unchanged.

To migrate an approved baseline after changing Swift or extraction tools, retain the existing reference and historical framework. Extract the approved framework in the intended new environment into a separate candidate reference.

```sh
bridgeguard snapshot --framework approved/Shared.xcframework --output api/baseline-migration.json
bridgeguard compare --baseline api/baseline.json --candidate api/baseline-migration.json \
  --format markdown --report baseline-migration.md
```

Review both snapshots, report warnings and any unchanged Swift consumer usage before explicitly replacing the baseline. Use matching known Kotlin compiler provenance. If the Kotlin compiler version changes, extracting the old binary with a newer Swift importer cannot change the Kotlin producer version. Rebuilding the approved release's source with the intended Kotlin compiler may be needed to review and approve the new reference. Update the baseline only after reviewing the migration. In Gradle, `bridgeGuardUpdateBaseline` deliberately writes the current candidate. Invoke it against the release or migrated artifact you intend to approve.

## Baseline fixture compilation failure or missing historical framework

Verify that the approved framework and its dependencies expose the expected module. Correct the baseline artifact or fixture independently of the candidate. Only unchanged source that succeeds against the baseline can establish a newly introduced candidate source failure.

The integrated `bridgeGuardCheck` can attempt candidate-only fixture compilation when the historical framework is unavailable. It retains the diagnostic and reports inconclusive contract coverage. Acquire or reproduce the actual approved artifact to verify a regression.

## KGP ABI DSL script compilation

The historical feasibility fixture pins Kotlin 2.3.21 and uses that version's direct `enabled`, `klib` and `legacyDump` ABI configuration. The `variants` container was removed in that DSL. Simplified top-level `keepLocallyUnsupportedTargets` and `referenceDumpDir` are Kotlin 2.4 changes. Earlier attempts found this mismatch, and the corrected direct DSL block was compiled against the cached KGP 2.3.21 API. See [the fixture](../fixtures/feasibility/project/build.gradle.kts) for reproducing actual `checkKotlinAbi` experiments.

## First Kotlin/Native build takes time

The first KMP build may download the Kotlin/Native distribution and its Apple/native dependencies, including LLVM components. The feasibility runner reports Gradle progress, elapsed time and visible partial downloads during long silences. Run the experiment with a new output directory and reuse the configured Gradle/Konan caches. Previous interrupted experiments and their logs are retained as evidence.

### Universal simulator and generated Swift modules (0.2.1)

BridgeGuard checks the actual binary architectures and Mach-O platform of universal simulator XCFramework slices. A disagreement requires validation of both architecture and platform evidence. Rebuild a malformed bundle with `xcodebuild -create-xcframework` and the correct simulator inputs. Additional top-level Swift modules generated by tools such as SKIE are unverified and may be rejected with an explanation. Use a plain Kotlin/Native Objective-C export for the supported workflow.

## Candidate snapshot does not match its framework (0.2.3 candidate)

Regenerate the candidate snapshot from the actual newly linked artifact. When a historical snapshot lacks schema 3 identity, re-extract the approved historical framework with the original declared compiler inputs and review migration before approving anything. An unrelated passing Swift fixture cannot resolve a mismatched artifact. For direct live comparisons use `check`.

## Report output is rejected or a previous report is absent

Use a separate file under the build reports directory. Output paths cannot alias a baseline, candidate, framework, dependency or fixture input. The current verification invalidates prior reports before extraction. Read the actual exit status and the current ERROR, FAIL or REVIEW report. If Gradle fails during configuration or the report path itself is inaccessible, there may be no current report.

## Linked fixtures or unsupported compiler settings

In-root symlink directories are enumerated deliberately; escaping links, cycles and unreadable fixtures are configuration errors. Correct paths and permissions rather than excluding the affected usage. Use the documented compiler search-path properties for dependencies; arbitrary compiler flags that can write output files or load response files are rejected in 0.2.3.
