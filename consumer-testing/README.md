# Swift consumer contract testing foundation

`ConsumerContractRunner` uses resolved framework artifacts and an unchanged directory of `.swift` files. A temporary source copy prevents changes to original files between compiler invocations. The runner locates the selected Xcode simulator SDK, checks that both modules can be imported, then invokes `swiftc -typecheck` on the same sources against each artifact with separate module caches. Additional framework and module search directories can be set independently for each version.

The initial target is ARM64 iOS simulator and the deployment target defaults to iOS 15.0. The result contains actual commands, exit codes, diagnostics, SDK and Swift version. It distinguishes confirmed fixture API errors, baseline failure, missing dependencies, invalid configuration, toolchain failure and inconclusive diagnostics. Only recognized API errors attributed to fixture source after a passing baseline and candidate import confirm incompatibility. A passing check establishes type-checking of the selected fixtures. Linking, runtime behavior and binary compatibility are outside this implementation.

## Verification

The tests use real Swift compiler calls against controlled Objective-C header modules and exercise expected rename regression, identical artifacts, missing dependencies, baseline failure and paths with spaces. On non-macOS hosts, configuration tests run and Apple compiler integration is explicitly skipped.

For the local offline compilation harness, extract Gradle 8.14.3 into the repository root and set `JAVA_HOME` to a JDK 17 or newer. The Gradle distribution includes Kotlin compiler 2.0.21 and its runtime, which the script invokes directly without starting the Gradle daemon or downloading dependencies.

```sh
./consumer-testing/test.sh
```

Use `BRIDGEGUARD_KOTLIN_LIB` to point at a different location of the matching Gradle `lib` directory. This is a local verification harness while the full Gradle project is being prepared.

A failed import with explicit missing-module or missing-header diagnostics produces `MISSING_DEPENDENCIES`. A generic or malformed-module compiler failure produces `MODULE_IMPORT_FAILED`; both fail validation and preserve the actual diagnostics.
