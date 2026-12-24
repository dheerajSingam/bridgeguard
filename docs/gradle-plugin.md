# Gradle plugin (development)

The plugin id is `io.bridgeguard`. The Java 17 implementation and TestKit tests compile and pass against Gradle 8.14.3. The implementation calls BridgeGuard's Kotlin CLI API from task actions. No external compiler is invoked during configuration.

The plugin is available as a local included build for development. The [sample KMP project](../examples/kmp/README.md) demonstrates usage; a remote published plugin is not yet available. A preliminary public search found no indexed matching plugin or Maven coordinate, but direct registry queries could not be verified with the available web access. Confirm the Gradle Plugin Portal identifier and Maven namespace ownership before publication.

```kotlin
// settings.gradle.kts (adjust the local path)
pluginManagement { includeBuild("/path/to/bridgeguard") }
```

```kotlin
plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.bridgeguard")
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

Both commands succeeded on the normal macOS host. Three TestKit tests passed with no failures or skips, including configuration-cache reuse, lazy task registration, producer wiring, stale-artifact rejection, explicit baseline update and baseline protection. The included KMP example linked an actual ARM64 simulator framework and dumped 83 supported declarations, then updated the baseline explicitly. See the [verification evidence](../fixtures/feasibility/evidence/gradle-plugin-verification/README.md). Remote CI execution has not been verified.

Plugin tasks support the provisional snapshot/contract scope. Incomplete coverage can return inconclusive even if the snapshots are identical. Gradle plugin dependency-search extension configuration and automated semantic version policy remain future work.
