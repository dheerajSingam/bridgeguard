# Gradle plugin

The plugin id is `io.github.dheerajsingam.bridgeguard`. The Java 17 implementation and TestKit tests compile and pass against Gradle 8.14.3. The implementation calls BridgeGuard's Kotlin CLI API from task actions. No external compiler is invoked during configuration.

The [sample KMP project](../examples/kmp/README.md) uses a local staged Maven publication before the public release. The public plugin ID follows the GitHub author's namespace, as required by the Portal's [plugin approval guidelines](https://plugins.gradle.org/docs/publish-plugin). Official Portal validation and submission succeeded on December 27, 2026. Public installation remains pending registry approval.

The [successful validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52081442929/attempts/2) and [submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083788480) used the same source commit as the GitHub v0.1.0 release. Public registry availability and final ownership approval remain unverified.

Before public publication, build a staged Maven repository from the BridgeGuard checkout:

```sh
export BRIDGEGUARD_LOCAL_REPOSITORY="$PWD/gradle-plugin/build/verification-repository"
./gradlew :gradle-plugin:publishAllPublicationsToLocalVerificationRepository
```

Configure the consuming project's settings to resolve BridgeGuard from that repository:

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        val localRepository = providers.environmentVariable("BRIDGEGUARD_LOCAL_REPOSITORY").orNull
        if (localRepository != null) {
            exclusiveContent {
                forRepository { maven { url = uri(localRepository) } }
                filter { includeGroup("io.github.dheerajsingam.bridgeguard") }
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}
```

```kotlin
plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.github.dheerajsingam.bridgeguard") version "0.1.0"
}

bridgeGuard {
    moduleName.set("Shared")
    baseline.set(layout.projectDirectory.file("api/baseline.json"))
    consumerFixtures.set(layout.projectDirectory.dir("swift-contract-tests"))
    baselineFramework.set(layout.projectDirectory.dir("approved/Shared.framework"))
    failOnBreakingChanges.set(true)
    failOnInconclusive.set(true)
}
```

The default build dependency is `linkReleaseFrameworkIosSimulatorArm64`, and the default candidate path uses the conventional KMP release ARM64 simulator output. For custom framework binaries configure `frameworkBuildTask` and `framework` together, or wire `framework` directly to the producing task's output provider. An empty build task name is intended for an explicitly supplied, already-built artifact. The extraction tasks are macOS-only and deliberately rerun against the current compiler/toolchain. Report comparison consumes the lazy candidate snapshot provider so the producer and dump execute before comparison.

| Task | Purpose |
| --- | --- |
| `bridgeGuardDump` | Build the candidate and write `build/bridgeguard/candidate.json` without modifying the approved baseline. |
| `bridgeGuardCheck` | Compare candidate and approved snapshot; write `build/reports/bridgeguard/check.json`. |
| `bridgeGuardConsumerCheck` | Compare actual baseline and candidate frameworks and type-check the Swift fixtures. Requires `baselineFramework` and `consumerFixtures`; writes `consumer.json`. |
| `bridgeGuardReport` | Generate `build/reports/bridgeguard/report.json` without failing on structural findings. Execution errors still fail. |
| `bridgeGuardUpdateBaseline` | Explicitly replace the approved snapshot with the current candidate. |

### Verification

```sh
./gradle-plugin/compile-check.sh
./gradle-8.14.3/bin/gradle :gradle-plugin:test
```

Both commands succeeded on the normal macOS host during the development checkpoint, before publication hardening. Three TestKit tests passed with no failures or skips, including configuration-cache reuse, lazy task registration, producer wiring, stale-artifact rejection, explicit baseline update and baseline protection. The included KMP example linked an actual ARM64 simulator framework and dumped 83 supported declarations, then updated the baseline explicitly. See the [verification evidence](../fixtures/feasibility/evidence/gradle-plugin-verification/README.md). On commit `bc85cad`, TestKit and fresh staged publication passed on Ubuntu and macOS, including real extraction from captured Kotlin-generated headers on macOS. The included-build KMP example failed during project configuration with a Gradle project state-lock error. The example now resolves the staged published plugin. All five plugin tasks passed on release commit `4039331` against a real ARM64 iOS simulator framework, with unchanged Swift contracts passing and the approved baseline preserved. See the [successful integration run](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770).

Plugin tasks support the provisional snapshot/contract scope. The default accepts identical, nonempty normalized observations with matching provenance when requested consumer contracts pass, even when structural coverage remains incomplete. Set `strictCoverage.set(true)` to preserve strict incomplete-coverage failure. Changed or otherwise inconclusive comparisons still fail by default. Gradle plugin dependency-search extension configuration and automated semantic version policy remain future work.


### Publication and clean installation

The Gradle build produces a Maven marker with ID `io.github.dheerajsingam.bridgeguard` and implementation artifact `io.github.dheerajsingam.bridgeguard:gradle-plugin:0.1.0`. The plugin JAR contains BridgeGuard's six internal JVM modules and their source JAR contains those sources. Kotlin stdlib and kotlinx.serialization are declared as ordinary Maven dependencies and resolved through Maven Central. The JARs include the Apache 2.0 license and dependency notices.

To create a local Maven publication, verify its marker and metadata, and resolve the plugin from a separate Gradle home with no included source build, run:

```sh
./gradle-plugin/verify-publication.sh
```

This smoke test also runs real Swift extraction against captured Kotlin-generated export headers on macOS. It records its artifacts and logs under `gradle-plugin/build/publication-verification.*`. Set `BRIDGEGUARD_GRADLE_BIN` to an existing Gradle 8.14.3 executable to avoid downloading the wrapper distribution again. A fresh consumer Gradle home still needs access to Maven Central and the Plugin Portal. The smoke test must complete before publishing.

After validation, a maintainer who owns the corresponding GitHub account can create a [Gradle Plugin Portal account](https://plugins.gradle.org/user/login), link their GitHub identity, and generate an API key. Store `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET` as locally provided environment variables or CI secrets. Publishing credentials must be absent from the repository and build logs.

Check the public ID and marker first. A missing marker version should return HTTP 404 before initial publication, and ownership still requires Portal review.

```sh
curl -sS -o /dev/null -w '%{http_code}\n'   https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard
curl -L -sS -o /dev/null -w '%{http_code}\n'   https://plugins.gradle.org/m2/io/github/dheerajsingam/bridgeguard/io.github.dheerajsingam.bridgeguard.gradle.plugin/0.1.0/io.github.dheerajsingam.bridgeguard.gradle.plugin-0.1.0.pom
```

The separate publication build loads the official Portal client only when requested. Run the non-uploading validation first, then submit the same version after review of the release checks.

```sh
./gradlew -PbridgeguardPublishPortal=true :gradle-plugin:publishPlugins --validate-only
./gradlew -PbridgeguardPublishPortal=true :gradle-plugin:publishPlugins
```

The initial submission is manually reviewed by Gradle. The release becomes publicly installable only after acceptance. See the [Gradle publishing guide](https://docs.gradle.org/current/userguide/publishing_gradle_plugins.html).

When the Portal lists version 0.1.0, unset `BRIDGEGUARD_LOCAL_REPOSITORY` and use the published plugin:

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
// build.gradle.kts
plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.github.dheerajsingam.bridgeguard") version "0.1.0"
}
```

Alternatively, configure the two Portal credentials as repository Actions secrets and run the manual [Publish Gradle plugin workflow](../.github/workflows/publish-gradle-plugin.yml) with submission disabled for validation. Enable submission after the corresponding GitHub release is published.
