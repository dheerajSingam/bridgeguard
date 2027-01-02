# Gradle plugin

Use BridgeGuard in the KMP module producing an Objective-C framework for ARM64 iOS simulator. Installation examples use the published `0.2.2` release. Review the updated verification policy and migration instructions below.

## Install the published release

Use [Plugin Portal version 0.2.2](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.2.2). The [public sample and verification script](../examples/public-kmp/README.md) exercise the published version with an isolated Gradle user home.

Use JDK 21, Gradle 8.14.3 and Kotlin 2.3.21 for the documented project. An ARM64 Mac with Xcode and the iOS simulator SDK is required for live extraction and Swift consumer checks. See [supported platforms](supported-platforms.md) for measured toolchain combinations.

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts in your KMP module
plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.github.dheerajsingam.bridgeguard") version "0.2.2"
}

kotlin {
    iosSimulatorArm64 {
        binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
}

bridgeGuard {
    moduleName.set("Shared")
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
}
```

On the Apple build host, create the baseline from the release you intend to approve. Review and commit the snapshot.

```sh
./gradlew bridgeGuardUpdateBaseline
./gradlew bridgeGuardCheck
```

The default producer is `linkReleaseFrameworkIosSimulatorArm64`, with the conventional KMP path `build/bin/iosSimulatorArm64/releaseFramework/Shared.framework`. For custom binaries, set `frameworkBuildTask` to the actual producer and point `framework` to that task's declared output. Set an empty producer task name only for a supplied, already-built artifact. Keep the approved snapshot in source control. CI should run `bridgeGuardCheck` against it and upload `build/reports/bridgeguard/check.json`.

Configure `baselineFramework` and `consumerFixtures`, and retain the framework corresponding to the approved snapshot. The main check verifies the configured Swift contract.

```kotlin
bridgeGuard {
    baselineFramework.set(layout.projectDirectory.dir("approved/Shared.framework"))
    consumerFixtures.set(layout.projectDirectory.dir("swift-contract-tests"))
}
```

```sh
./gradlew bridgeGuardCheck
```

## Swift consumer contracts

For the integrated workflow, configure the approved historical artifact and unchanged Swift fixtures. In 0.1.0, consumer verification required the separate `bridgeGuardConsumerCheck` task.

```kotlin
bridgeGuard {
    moduleName.set("Shared")
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
    consumerFixtures.set(layout.projectDirectory.dir("swift-contract-tests"))
    baselineFramework.set(layout.projectDirectory.dir("approved/Shared.framework"))
    kotlinCompilerVersion.set("2.3.21")
    baselineKotlinCompilerVersion.set("2.3.21")
    failOnInconclusive.set(true)
}
```

Set the compiler versions only when you know the versions that produced the corresponding artifacts. `kotlinCompilerVersion` is recorded in the candidate snapshot. `baselineKotlinCompilerVersion` is used when the separate consumer task extracts the historical framework. The integrated check uses the provenance already captured in the approved snapshot.

When fixtures are configured, `bridgeGuardCheck` compares the approved snapshot and type-checks the same Swift source against both frameworks in one report. Keep the exact historical artifact used to approve the baseline. If the historical artifact is unavailable, BridgeGuard attempts candidate-only compilation and reports an inconclusive contract. A passing standalone candidate compile verifies the supplied usage on that candidate. It cannot establish a regression-free upgrade. Projects without fixtures can continue to run structural checks.

### Dependencies and compiler options

Configure the dependency options for frameworks that expose external types. Use search directories that exist on the build host. File collections accept Gradle file providers and paths with spaces. Compiler arguments are individual tokens.

```kotlin
bridgeGuard {
    candidateFrameworkSearchPaths.from(layout.projectDirectory.dir("dependencies/current"))
    baselineFrameworkSearchPaths.from(layout.projectDirectory.dir("dependencies/approved"))
    candidateDependencyArtifacts.from(layout.projectDirectory.dir("dependencies/current/DependencyKit.xcframework"))
    baselineDependencyArtifacts.from(layout.projectDirectory.dir("dependencies/approved/DependencyKit.xcframework"))
    candidateModuleSearchPaths.from(layout.projectDirectory.dir("modules/current"))
    baselineModuleSearchPaths.from(layout.projectDirectory.dir("modules/approved"))
    candidateIncludePaths.from(layout.projectDirectory.dir("include/current"))
    baselineIncludePaths.from(layout.projectDirectory.dir("include/approved"))
    candidateCompilerArguments.addAll("-Xcc", "-DFEATURE_ENABLED=1")
    baselineCompilerArguments.addAll("-Xcc", "-DFEATURE_ENABLED=1")
}
```

The framework and module paths become `-F` and `-I`. Include directories reach the Clang importer with `-Xcc`. A dependency artifact can be a supported `.framework` or `.xcframework`. BridgeGuard selects its simulator slice and adds the search path. The candidate configuration also applies to the structural snapshot. On the measured Swift toolchain, Digester cannot accept arbitrary include and compiler arguments, so these produce graph-only structural coverage with an explicit limitation. Missing dependencies and import failures are execution errors with compiler diagnostics. The published 0.1.0 Gradle extension has no dependency-search settings. Its CLI supports framework and module search paths for manual checks.

### Tasks and policies

| Task | Purpose |
| --- | --- |
| `bridgeGuardDump` | Build the candidate and write `build/bridgeguard/candidate.json`. |
| `bridgeGuardCheck` | Compare candidate and approved snapshot. Runs configured Swift contracts. Writes `build/reports/bridgeguard/check.json`. |
| `bridgeGuardConsumerCheck` | Compare actual artifacts and type-check Swift fixtures. Requires historical framework and fixtures. Writes `consumer.json`. |
| `bridgeGuardReport` | Produce a structural report without failing on compatibility findings. Execution errors still fail. Writes `report.json`. |
| `bridgeGuardUpdateBaseline` | Explicitly replace the approved API snapshot with the reviewed candidate. |

### 0.2.1 policy history

`failOnInconclusive=true` is the default. Confirmed breaks and execution errors always fail verification, including when the deprecated `failOnBreakingChanges=false` is configured. Exit 3 means REVIEW. The `failOnInconclusive=false` setting only permits review outcomes with positive evidence of unchanged observations or corroborated ordinary additions, with no unresolved findings and passing configured contracts. Suspected removals, overload risks, changed signatures, incomplete contract verification and other unresolved compatibility risks still fail both policy settings. With `strictCoverage=true` and `failOnInconclusive=true`, missing coverage remains REVIEW even when observations match. `failOnInconclusive=false` allows only the harmless-coverage cases. Use `bridgeGuardReport` for non-gating inspection; it preserves the underlying policy outcome in its report. Older 0.2.0 accepted all exit-3 outcomes with the relaxed flag. When upgrading, inspect the stricter 0.2.1 verdict and migrate the existing baseline after review.

The normal Gradle check prints a bounded human-readable summary, including PASS, FAIL or REVIEW, declaration findings, coverage, Swift errors and the report location. Full JSON is written to the existing `build/reports/bridgeguard/` paths. Passing unrelated fixtures cannot override structural findings. A live binary-backed snapshot without corroborated direct inventory requires review even if normalized observations match. Stored legacy live snapshots without corroborated coverage also require migration. Snapshots with v0.2.0 provenance can require a reviewed migration using the historical framework.

A failed dump stops the Gradle invocation before the comparison task produces a new report. Inspect the extraction error. The standalone CLI full check can collect compiler contract evidence even when live extraction fails.

If the baseline and candidate toolchain provenance differ, review the mismatch in the report. Re-extract the approved release artifact in the intended comparison environment to a separate file. Retain the original baseline and review the new observations before explicitly approving a migrated reference. See [troubleshooting](troubleshooting.md#toolchain-or-extraction-provenance-mismatch).

## Staged installation for contributors

Build the current source version into an isolated local publication:

```sh
export BRIDGEGUARD_LOCAL_REPOSITORY="$PWD/gradle-plugin/build/verification-repository"
./gradlew -PbridgeguardVerificationRepository="$BRIDGEGUARD_LOCAL_REPOSITORY" \
  :gradle-plugin:publishAllPublicationsToLocalVerificationRepository
./gradlew -p examples/kmp bridgeGuardUpdateBaseline
```

The example uses the local Maven repository exclusively for the BridgeGuard coordinate while public repositories resolve other dependencies. To consume the development artifact elsewhere, add the staged repository for the BridgeGuard group and pin the version in `VERSION` (currently the 0.2.3 candidate).

```kotlin
// settings.gradle.kts for the staged development build
pluginManagement {
    repositories {
        val stagedRepository = providers.environmentVariable("BRIDGEGUARD_LOCAL_REPOSITORY").get()
        exclusiveContent {
            forRepository { maven { url = uri(stagedRepository) } }
            filter { includeGroup("io.github.dheerajsingam.bridgeguard") }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}
```

```kotlin
plugins {
    id("io.github.dheerajsingam.bridgeguard") version "0.2.3"
}
```

Run `gradle-plugin/verify-publication.sh` to validate metadata, JARs, notices and a fresh isolated Gradle consumer. Artifacts and logs are retained under `gradle-plugin/build/publication-verification.*`. Set `BRIDGEGUARD_GRADLE_BIN` to an existing Gradle 8.14.3 executable if needed. The fresh Gradle home requires public dependency resolution and access to local Gradle sockets. The smoke test also checks extraction against captured Kotlin export headers on macOS. The bundled implementation includes BridgeGuard's internal JVM modules, and resolves Kotlin stdlib and serialization through Maven repositories.

In historical release testing, three TestKit tests passed on macOS. TestKit and staged-publication CI jobs succeeded on Linux and macOS within their host-specific test scope. All five plugin tasks passed against a real ARM64 iOS simulator framework on release commit `4039331`, with passing Swift contracts and baseline preservation. See the [earlier verification evidence](../fixtures/feasibility/evidence/gradle-plugin-verification/README.md) and [release CI](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770). The [0.2.0 integration workflow](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090220) passed on Linux and macOS, including actual KMP integration, configured contracts and configuration-cache reuse.

## Maintainer release workflow

Portal [validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52081442929/attempts/2) and [submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083788480) succeeded for 0.1.0 in December 2026. The [0.2.0 validate-only run](https://github.com/dheerajSingam/bridgeguard/actions/runs/52618415722/attempts/3) and [submission run](https://github.com/dheerajSingam/bridgeguard/actions/runs/52721539791) also succeeded. Future publication uses the version in `VERSION`, the [release checklist](release-checklist.md) and the separate manually dispatched [Plugin Portal workflow](../.github/workflows/publish-gradle-plugin.yml). Validation and submission require the owner's configured `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET` credentials. Complete qualification and obtain approval before enabling submission. See [Gradle’s publication instructions](https://plugins.gradle.org/docs/publish-plugin).

The published 0.2.1 release passed [Portal validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52849294692/attempts/2), [submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52906871208) and a fresh isolated public installation. See [publication evidence](hardening/v0.2.1-publication.json).

## Current 0.2.2 policy

Both supported verification policies require positive evidence that previous declarations and verified targets are retained. `failOnInconclusive=false` cannot accept unresolved independent signature or coverage differences, a potential Digester break, or compiler-confirmed failure. A legacy live baseline may require [explicit migration](baseline-migration.md). The public sample pins 0.2.2; the staged sample follows the development VERSION. [Portal validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/53158451929), [submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/53188080970) and clean public installation succeeded. See [publication evidence](hardening/v0.2.2-publication.json).

## 0.2.3 candidate safety changes

The main check validates the candidate artifact against its freshly generated snapshot, even when no Swift fixtures are configured. Its pre-verification task invalidates the previous report before same-project framework build and extraction tasks. A failure before Gradle schedules verification (such as settings or configuration failure) cannot produce a current verification report; use the Gradle exit status as well as the report. Do not run concurrent verifications into the same report path.

The distinct ERROR report verdict indicates an execution or configuration failure. Report and snapshot outputs cannot alias protected inputs. Custom compiler arguments now accept only supported definition, warning and Swift language-version settings; configure paths and dependency artifacts through the existing typed properties. Neither verification policy can waive missing or conflicting required evidence or a confirmed break. See [migration](baseline-migration.md).
