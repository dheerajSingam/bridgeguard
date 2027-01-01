# Getting started

BridgeGuard helps maintainers of Kotlin Multiplatform libraries identify Swift-facing API regressions before releasing an Apple framework. Use it alongside Kotlin ABI validation and unchanged Swift consumer fixtures. The published 0.2.2 safety release addresses reproduced false negatives in 0.2.1; see the [qualification report](hardening/v0.2.2-readiness.md). Existing live baselines may require [reviewed schema 2 migration](baseline-migration.md).

## 1. Try the published CLI

Use JDK 17 or newer. Follow the [README quick start](../README.md#quick-start) for the released `0.2.2` CLI and a compiler-derived sample. You can compare the snapshots on Linux or macOS without Xcode. The sample demonstrates a real Swift-facing rename that passed Kotlin ABI checking and returns BridgeGuard exit 1. The released CLI archive passed clean-install CI on JDK 17, and the [release qualification checklist](release-checklist.md) records public-download verification.

To extract your own frameworks, use an Apple silicon Mac with Xcode and the ARM64 iOS simulator SDK. Check your environment:

```sh
bridgeguard --version
bridgeguard doctor
```

## 2. Compare two frameworks

Build your previously approved and candidate framework using equivalent compiler settings and keep them in separate directories. Supply existing Swift usage fixtures that should continue to compile.

```sh
bridgeguard check --old approved/Shared.xcframework --new candidate/Shared.xcframework \
  --fixtures swift-contract-tests --format json --report compatibility.json
```

The report includes structural findings, coverage limitations and actual compiler diagnostics. A fixture that fails against the baseline cannot verify a newly introduced break.

## 3. Approve a structural snapshot

```sh
bridgeguard snapshot --framework approved/Shared.xcframework --output api/baseline.json
bridgeguard snapshot --framework candidate/Shared.xcframework --output candidate.json
bridgeguard compare --baseline api/baseline.json --candidate candidate.json
```

Review and commit `api/baseline.json` for the approved release. Preserve the exact approved framework if you intend to verify unchanged consumer code in future checks. When toolchain provenance differs, re-extract the approved historical artifact with the current Apple toolchain to a separate file, review imported API changes, and explicitly approve the migrated reference. A Kotlin compiler upgrade may require rebuilding the approved release's source with the intended Kotlin compiler version. The [migration steps](troubleshooting.md#toolchain-or-extraction-provenance-mismatch) explain how to preserve the existing reference during review.

## 4. Integrate Gradle

Install the approved [0.2.2 Gradle Plugin Portal release](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.2.2) in the project producing your KMP framework:

```kotlin
plugins {
    id("io.github.dheerajsingam.bridgeguard") version "0.2.2"
}

bridgeGuard {
    moduleName.set("Shared")
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
}
```

Run `./gradlew bridgeGuardUpdateBaseline` once for the approved release, review its output, and then run `./gradlew bridgeGuardCheck` on the candidate in CI. Configure `consumerFixtures` and `baselineFramework` to run integrated Swift contracts in the main check. The [version-specific Gradle guide](gradle-plugin.md) includes the complete KMP configuration.

## 5. Interpret results

| Result | Exit | What to do |
| --- | --- | --- |
| PASS | 0 | Review any bounded coverage warnings. The configured policy has enough evidence to accept the comparison. |
| FAIL | 1 | Inspect the affected declarations and compiler diagnostics, then restore compatibility or plan a breaking release. |
| REVIEW | 3 | Investigate missing or conflicting evidence and the affected APIs. Re-extract the historical framework or add relevant unchanged Swift fixtures before approving a new baseline. |
| Error | 2 | Correct artifact paths, dependency resolution, toolchain configuration or invalid inputs. Rerun the check. |

Observed coverage accepts unchanged or ordinary added API only where independent evidence preserves existing declarations and target information, without unresolved findings. `--coverage strict` can require further review for incomplete coverage. Both policies reject confirmed breaking changes.

The actual published 0.2.2 CLI and Plugin Portal plugin passed clean download and installation verification. The [public installation sample](../examples/public-kmp/README.md) provides a reproducible test, and [publication evidence](hardening/v0.2.2-publication.json) records the results.

## Development CLI from source

Contributors can install the CLI built from the current checkout.

```sh
./gradlew :cli:installDist
export PATH="$PWD/cli/build/install/bridgeguard/bin:$PATH"
bridgeguard --version
```

The current version is `0.2.2`. To build the local development distribution without a Gradle daemon, use the extracted Gradle 8.14.3 compiler libraries and a JDK to run `scripts/package-dev.sh`. Its archive and checksum are written to `dist/bridgeguard-0.2.2.zip` and `dist/bridgeguard-0.2.2.zip.sha256`. Configure `BRIDGEGUARD_GRADLE_LIB` if the distribution is outside the default `gradle-8.14.3/lib` path. The local development archive is distinct from the published v0.2.2 Gradle-built distribution.

For advanced options, see the [CLI reference](cli-reference.md), [Gradle guide](gradle-plugin.md), [supported platforms](supported-platforms.md) and [troubleshooting](troubleshooting.md).
