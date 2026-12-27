# KMP example (development)

This project applies the BridgeGuard Gradle plugin from a Maven publication (the local staging repository or Plugin Portal). See [plugin configuration](../../docs/gradle-plugin.md). It pins KGP 2.3.21, and builds a release framework named `Shared` for ARM64 iOS simulator. It requires JDK 21, Gradle 8.14.3 and a compatible, installed Xcode (documented tuple Xcode 26.0).

```sh
# From the BridgeGuard repository root, before public publication:
export BRIDGEGUARD_LOCAL_REPOSITORY="$PWD/gradle-plugin/build/verification-repository"
./gradlew :gradle-plugin:publishAllPublicationsToLocalVerificationRepository
./gradlew -p examples/kmp bridgeGuardDump bridgeGuardUpdateBaseline
mkdir -p examples/kmp/approved
cp -R examples/kmp/build/bin/iosSimulatorArm64/releaseFramework/Shared.framework examples/kmp/approved/
./gradlew -p examples/kmp bridgeGuardCheck bridgeGuardReport bridgeGuardConsumerCheck
```

`bridgeGuardUpdateBaseline` explicitly creates the approved baseline. Retain the approved framework at `approved/Shared.framework` to run `bridgeGuardConsumerCheck`. Identical nonempty normalized observations from the same extractor and toolchain pass the default check, with incomplete coverage retained in the report. Set `strictCoverage.set(true)` to require complete coverage. Other inconclusive comparisons fail by default. Generate your approved baseline from the actual linked framework.

The earlier included-build example was built on macOS ARM64 with Gradle 8.14.3, Kotlin 2.3.21, JDK 21 and Xcode 26.3. The actual framework yielded 83 declarations; dump and explicit baseline update both succeeded. Three TestKit tests passed. The current example consumes the packaged plugin to exercise the same resolution path used by external projects. All five plugin tasks passed on release commit `4039331` in [macOS CI](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770), including successful unchanged Swift contracts and baseline preservation. After public publication, unset `BRIDGEGUARD_LOCAL_REPOSITORY` to resolve the Portal release.
