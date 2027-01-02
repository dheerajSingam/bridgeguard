# KMP example (development)

This example uses the locally staged `0.2.3` candidate Gradle plugin and builds a real release `Shared` framework for ARM64 iOS simulator. Use JDK 21, Gradle 8.14.3, KGP 2.3.21 and ARM64 macOS with Xcode and the iOS simulator SDK. The [published 0.2.2 sample](../public-kmp/README.md) uses the public Plugin Portal separately.

## Stage and approve the initial API

From the BridgeGuard repository root, publish the development plugin into a local Maven repository. This sample restricts the BridgeGuard group to that repository while public repositories resolve the other dependencies.

```sh
export BRIDGEGUARD_LOCAL_REPOSITORY="$PWD/gradle-plugin/build/verification-repository"
./gradlew -PbridgeguardVerificationRepository="$BRIDGEGUARD_LOCAL_REPOSITORY" \
  :gradle-plugin:publishAllPublicationsToLocalVerificationRepository
```

From a fresh example project, explicitly approve the initial snapshot and retain its matching historical framework. Review `api/baseline.json` before treating it as the approved reference.

```sh
./gradlew -p examples/kmp bridgeGuardUpdateBaseline
mkdir -p examples/kmp/approved
cp -R examples/kmp/build/bin/iosSimulatorArm64/releaseFramework/Shared.framework examples/kmp/approved/
```

Keep this historical framework and the approved snapshot when changing the Kotlin source. Run the configured structural and Swift consumer checks together through the main task.

```sh
./gradlew -p examples/kmp --configuration-cache bridgeGuardCheck
./gradlew -p examples/kmp --configuration-cache bridgeGuardCheck
```

The second invocation should reuse the configuration cache. The check writes `build/reports/bridgeguard/check.json` within the example. An unchanged framework and passing Swift contracts should pass the observed-coverage policy. The report retains incomplete structural coverage. New required protocol requirements, confirmed removals and confirmed Swift source regressions fail verification even when `-PallowInconclusive=true` relaxes the example's fail-on-inconclusive policy. Ordinary corroborated additions may pass under observed coverage.

The optional `bridgeGuardReport` task produces a structural report without failing on compatibility findings. The separate `bridgeGuardConsumerCheck` compares both live frameworks and Swift fixtures. It remains useful for artifact-specific evidence. See [Gradle settings and dependencies](../../docs/gradle-plugin.md).

## Verification evidence

Historical 0.1.0 macOS testing linked a real framework, extracted 83 declarations, ran the explicit baseline update and passed three TestKit tests. All five plugin tasks passed on release commit `4039331` in [macOS CI](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770), including unchanged Swift contracts and preservation of the approved snapshot. The hardened CLI's framework and contract behavior has been verified locally. The 0.2.0 staged Gradle runtime, real KMP integration and configuration-cache verification passed on [hosted CI](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090220). See [CI qualification](../../docs/hardening/ci-verification.md).
