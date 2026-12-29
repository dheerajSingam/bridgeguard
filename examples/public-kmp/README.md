# Published BridgeGuard 0.1.0 KMP sample

This sample uses the public Gradle Plugin Portal and pins `io.github.dheerajsingam.bridgeguard:0.1.0`. It has no included build or local Maven repository. Use JDK 21, Gradle 8.14.3 and ARM64 macOS with Xcode for the full experiment.

From the repository root run `scripts/verify-public-plugin.sh`. It copies this sample into a new temporary project, uses a new Gradle user home, tries public resolution and exercises the actual KMP build and checks. It preserves logs and reports for review. In v0.1.0, Swift contract verification is the separate `bridgeGuardConsumerCheck` task, and additions with provisional coverage can return inconclusive. The script verifies those published-version behaviors explicitly.

On 28 December 2026 the clean public resolution attempt was blocked before plugin download by Gradle's local socket initialization (`Operation not permitted`). Direct registry DNS was also blocked on the host. The published version's approval was reported by the maintainer; successful fresh installation remains a release gate. The [manual CI workflow](../../.github/workflows/prelaunch.yml) can execute the same script on a fresh macOS runner.
