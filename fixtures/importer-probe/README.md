# Swift importer feasibility probe (macOS and iOS simulator)

This independent experiment uses hand-authored Objective-C headers shaped like Kotlin/Native export declarations. Both variants have identical selectors and ObjC type signatures. The only mutation is the method's explicit `swift_name` attribute. It changes `lookup(id:)` to `find(id:)`.

The same Swift fixture imports each header-only framework and calls `lookup(id:)`. The probe runs the real Swift compiler, Swift API Digester, symbol graph extractor and Clang AST dump. It records commands, exit codes, diagnostics and structured summaries in `out/results.json` as well as raw extractor output. Frameworks in this probe are header-only, so the compiler type-checks source without linking or executing a binary.

This isolates the Swift import mechanism using either macOS or the iOS simulator SDK. It does not test Kotlin's generator or its ABI validator. Actual results from both targets are in `evidence/`.

Requires an ARM64 Mac, Python 3, Swift, Clang and a usable macOS or iOS simulator SDK. To select the independently installed Command Line Tools for this macOS experiment:

```sh
DEVELOPER_DIR=/Library/Developer/CommandLineTools python3 fixtures/importer-probe/run.py --output fixtures/importer-probe/out/macos-run
```

To run against the ARM64 iOS simulator SDK with a configured full Xcode installation:

```sh
python3 fixtures/importer-probe/run.py --platform ios-simulator --output fixtures/importer-probe/out/ios-run
python3 fixtures/importer-probe/analyze.py fixtures/importer-probe/out/ios-run/baseline/graphs fixtures/importer-probe/out/ios-run/candidate/graphs
```

Use a new output directory per run. The identity analysis compares compiler-provided IDs across the two graphs; only matching identities can establish a rename. The expected exit status is 0 only if the baseline type-checks and the candidate fails with the intended missing-member diagnostic. Other outcomes exit 2. Each extractor's status is recorded independently.

## Real framework packaging smoke test

```sh
fixtures/importer-probe/build-xcframework.sh fixtures/importer-probe/out/xcframework-run
./artifact-resolver/test.sh fixtures/importer-probe/out/xcframework-run/BridgeSample.xcframework
```

The script compiles a real arm64 simulator object and static framework before asking Xcode to create an XCFramework. The standalone framework may be used with the resolver smoke test if packaging fails. The local static framework was built and resolved successfully. Initial `xcodebuild -create-xcframework` failed because a required Xcode first-launch component was absent; after first-launch setup, Xcode packaging succeeded and the actual XCFramework was resolved. See `evidence/real-artifact/`.
