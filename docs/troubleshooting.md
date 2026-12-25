# Troubleshooting

## Swift or SDK missing

Run `bridgeguard doctor`. Use `xcode-select -p`, `xcodebuild -version`, `xcodebuild -checkFirstLaunchStatus`, and `xcrun --sdk iphonesimulator --show-sdk-path` to verify Xcode. Review and accept the Xcode license in Terminal if prompted. Complete Xcode first-launch setup with `sudo xcodebuild -runFirstLaunch` if installer components are missing.

A simulator device/runtime launch is unnecessary for source type-checking; the target SDK is required.

## Gradle socket error

The agent sandbox denied Gradle `FileLockContentionHandler` initialization with `java.net.SocketException: Operation not permitted`. On a normal host, install Gradle 8.14.3 and JDK 21, then run the real KMP fixture from a normal Terminal. The development CLI's offline build works using Gradle's bundled compiler without starting Gradle services.

## KGP ABI DSL script compilation

The sample pins Kotlin 2.3.21. Use its version-specific ABI configuration (direct `enabled`, `klib` and `legacyDump` configuration; the `variants` container was removed). The simplified top-level `keepLocallyUnsupportedTargets` and `referenceDumpDir` are Kotlin 2.4 DSL changes. Current documentation cannot be copied unmodified into the earlier fixture. The first Terminal attempt found this mismatch and the second rejected the variants container. The corrected direct DSL block has been compiled against the cached KGP 2.3.21 API with Gradle’s Kotlin SAM-with-receiver compiler plugin. The fixture is in `fixtures/feasibility/project`.

## Cannot import a module or resolve dependencies

Supply existing framework and module search directories using the CLI's repeatable path options. Check that the required XCFramework slice and module name are present. Candidate import failures, missing standard libraries, compiler errors and extraction failures cannot constitute a successful check.

## No changes but exit code 3

The default observed-coverage policy accepts an identical nonempty normalized snapshot with matching extraction metadata. An exit 3 can still indicate a changed or uncertain observation, toolchain mismatch, baseline consumer failure, or strict coverage mode. A report with `acceptedUnchangedObservations: true` records a successful observed-coverage check. Inspect the coverage limitations and compiler diagnostics in the report. Avoid substituting a passing consumer fixture for proof that all exported APIs are compatible.

## Baseline fixture compilation failure

Correct the baseline artifact or fixture independently. Only unchanged source that succeeds against the baseline provides evidence of a newly introduced failure in the candidate.

## First Kotlin/Native build appears quiet

The corrected run reached `downloadKotlinNativeDistribution` and started downloading the LLVM dependency; it was interrupted before linking. The initial dependency download is a one-time operation and can take a while, depending on network speed. The runner now shows Gradle output and reports elapsed time plus any visible partial download sizes every 15 seconds of silence. Resume a new run without `--output` to select a unique evidence directory and reuse caches. An interrupted or reused directory is preserved for investigation.
