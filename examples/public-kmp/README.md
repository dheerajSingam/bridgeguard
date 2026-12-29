# Published BridgeGuard 0.1.0 KMP sample

This sample uses the [approved Gradle Plugin Portal version 0.1.0](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.1.0). It pins `io.github.dheerajsingam.bridgeguard` version `0.1.0`, resolves dependencies through public repositories and has no local Maven repository or included build. Use JDK 21, Gradle 8.14.3, KGP 2.3.21 and ARM64 macOS with Xcode and the iOS simulator SDK for the full experiment.

## Reproduce clean public installation

From the BridgeGuard repository root, run the public-only test.

```sh
scripts/verify-public-plugin.sh
```

The script copies the sample into a new temporary project and uses a new Gradle user home. It resolves the Portal plugin, builds the KMP framework, explicitly approves its snapshot, preserves the historical framework and checks reports. It exercises two unchanged checks and configuration-cache reuse, a method-body change, an ordinary addition under default and relaxed policies, and a Swift-exported rename. Logs and reports remain in the printed temporary evidence directory.

In v0.1.0, Swift consumer verification is the separate `bridgeGuardConsumerCheck` task. Ordinary API additions can return inconclusive because the released extractor has provisional declaration coverage. The script checks the expected published-version behavior and verifies that the approved snapshot remains unchanged. The newer integrated contracts and dependency settings are in the [development KMP example](../kmp/README.md).

## Observed installation status

The maintainer reports Gradle Portal approval. On 28 December 2026 the fresh public resolution attempt was blocked before downloading the plugin because the Gradle file-lock socket could not be initialized (`Operation not permitted`). Direct registry DNS was also blocked on the host. Successful public download remains a release qualification gate. The [manual CI workflow](../../.github/workflows/prelaunch.yml) executes this script on a fresh macOS runner. The [Gradle plugin guide](../../docs/gradle-plugin.md) provides public and development version-specific configuration.
