# BridgeGuard terminal demonstration

The 47-second [animated terminal recording](bridgeguard-demo.gif) and [asciinema-compatible replay](bridgeguard-demo.cast) were produced from actual BridgeGuard 0.1.0 output on an ARM64 Mac. The baseline and candidate XCFrameworks came from the exported-name Kotlin/Native feasibility experiment. Kotlin/Native 2.3.21 generated both frameworks, and the live check used Xcode 26.3, Swift 6.2.4 and iOS Simulator SDK 26.2.

The check ran for 55.275 seconds and returned exit 1. It found BG002, a confirmed unchanged Swift consumer incompatibility, and a suggested minimum version of 2.0.0. The replay condenses compiler waiting time, adds reading pauses, and replaces the random temporary compiler fixture directory with the project-relative `swift-contract-tests/` path. The displayed command output and exit status come from the actual run.

To replay with asciinema installed:

```sh
asciinema play docs/media/bridgeguard-demo.cast
```

## Reproduce the check

On an ARM64 Mac with JDK 21, Gradle 8.14.3 and a compatible Xcode configured, run from the repository root. The experiment output directory must be new.

```sh
python3 fixtures/feasibility/run.py --gradle ./gradlew \
  --scenario exported-name --output fixtures/feasibility/build/demo
./gradlew :cli:installDist
mkdir -p build/demo/old build/demo/new
xcodebuild -create-xcframework \
  -framework fixtures/feasibility/build/demo/projects/baseline/build/bin/iosSimulatorArm64/releaseFramework/Shared.framework \
  -output build/demo/old/Shared.xcframework
xcodebuild -create-xcframework \
  -framework fixtures/feasibility/build/demo/projects/exported-name/build/bin/iosSimulatorArm64/releaseFramework/Shared.framework \
  -output build/demo/new/Shared.xcframework
export PATH="$PWD/cli/build/install/bridgeguard/bin:$PATH"
bridgeguard check --old build/demo/old/Shared.xcframework \
  --new build/demo/new/Shared.xcframework --fixtures fixtures/feasibility/swift \
  --current-version 1.4.0 --proposed-version 1.5.0 --color always
```

The expected demonstrated result is BG002 with exit 1 and a confirmed contract regression. Refer to the [feasibility evidence](../feasibility-report.md) for the original experiment and coverage details.

The recording demonstrates the published 0.1.0 behavior. The current development CLI preserves BG002, the confirmed compiler failure and exit 1; its reports additionally include overall status and expanded extraction provenance. This reproduction uses the CLI built from the checkout, so output formatting and compiler diagnostics may differ from the historical recording. The GIF remains a labeled 0.1.0 demonstration.
