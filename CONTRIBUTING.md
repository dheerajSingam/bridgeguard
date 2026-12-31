# Contributing to BridgeGuard

Contributions should preserve reproducibility, distinguish compiler observations from authored hypotheses, and record incomplete extraction or tooling failures. Keep all published release artifacts immutable. The `VERSION` file identifies the current development build.

## Local checks

JDK 21 and Gradle 8.14.3 are used for the conventional developer build. The standalone CLI targets JDK 17 or newer.

```sh
./gradlew check :cli:installDist :benchmarks:runBenchmark
python3 -m unittest discover -s scripts -p 'test_*.py' -v
python3 -m unittest discover -s fixtures/importer-probe -p 'test_*.py' -v
python3 -m unittest discover -s fixtures/feasibility -p 'test_*.py' -v
python3 -m unittest discover -s benchmarks/external-projects -p 'test_*.py' -v
```

On Apple silicon macOS with Xcode, also run the [native framework matrix](benchmarks/hardening/README.md), [dependency and XCFramework fixture](fixtures/hardening-artifacts/README.md) and [staged Gradle integration](examples/kmp/README.md). `scripts/verify-public-plugin.sh` tests the currently published 0.2.1 plugin with a clean Gradle home. `gradle-plugin/verify-publication.sh` publishes only to an isolated local staging repository and verifies a fresh consumer of the current development version.

For offline development, the shell tests can use the Kotlin compiler and libraries from an extracted Gradle 8.14.3 distribution with `BRIDGEGUARD_GRADLE_LIB`, `BRIDGEGUARD_KOTLIN_LIB` and `GRADLE_LIB_DIR` pointing to its `lib` directory. Read the relevant module test script for its inputs. Direct Java compilation of the plugin is available with `gradle-plugin/compile-check.sh`; running TestKit requires a functioning Gradle host.

## Compatibility evidence

Report the Kotlin, Swift, SDK, Xcode and platform versions used. Include baseline and candidate source and unchanged Swift usage whenever possible. Keep framework binaries, module caches and Gradle caches out of source control. Small compiler evidence may be committed together with its reproduction command. Distinguish a passing usage from a confirmed generally compatible API, and preserve potential or inconclusive outcomes in the report. Approved snapshots are replaced only after explicit review.

For vulnerabilities, follow the [security reporting policy](SECURITY.md). Submit ordinary bugs and feature requests using the [issue templates](https://github.com/dheerajSingam/bridgeguard/issues/new/choose). By submitting a contribution you agree to license it under Apache License 2.0.
