# Published BridgeGuard 0.2.2 KMP sample

This sample uses the [approved Gradle Plugin Portal version 0.2.2](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.2.2). It pins `io.github.dheerajsingam.bridgeguard` version `0.2.2`, resolves dependencies through public repositories and has no local Maven repository or included build. Use JDK 21, Gradle 8.14.3, KGP 2.3.21 and ARM64 macOS with Xcode and the iOS simulator SDK for the full experiment.

## Reproduce clean public installation

From the BridgeGuard repository root, run the public-only test.

```sh
scripts/verify-public-plugin.sh
```

The script copies the sample into a new temporary project and uses a new Gradle user home. It resolves the Portal plugin, builds the KMP framework, explicitly approves its snapshot, preserves the historical framework and checks reports. It exercises two unchanged checks and configuration-cache reuse, a method-body change, an ordinary compatible addition, and a Swift-exported rename. Logs and reports remain in the printed temporary evidence directory.

In v0.2.2, configured Swift consumer verification runs in `bridgeGuardCheck`. The script checks that the compatible addition passes under observed coverage, the Swift rename fails even with relaxed inconclusive policy, and the approved snapshot remains unchanged. See the [staged KMP example](../kmp/README.md) for additional dependency settings.

## Observed installation status

The public 0.2.2 marker and plugin resolved from an empty Gradle user home during release qualification. Actual framework generation, baseline approval, configuration-cache reuse, unchanged/compatible-addition checks and a compiler-confirmed breaking rename passed the expected exit-code assertions. See the [release qualification checklist](../../docs/release-checklist.md) for version and report evidence. The [manual CI workflow](../../.github/workflows/prelaunch.yml) executes this script on a fresh macOS runner. The [Gradle plugin guide](../../docs/gradle-plugin.md) provides version-specific configuration.
