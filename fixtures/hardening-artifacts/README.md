# Real Apple artifact and dependency experiments

This authored fixture builds actual Kotlin/Native static and dynamic frameworks for iOS device and ARM64 simulator, then packages each linkage mode into a two-slice XCFramework. It also compiles a dynamic Objective-C dependency, creates Kotlin cinterop bindings, links a Kotlin framework exposing `DependencyRecord`, and type-checks unchanged Swift source with and without its external module.

```sh
# From the repository root, with JDK, Xcode and a cached Kotlin/Native 2.3.21 installation:
python3 fixtures/hardening-artifacts/build.py \
  --konanc "$KONAN_DATA_DIR/kotlin-native-prebuilt-macos-aarch64-2.3.21/bin/konanc" \
  --source examples/kmp/src/commonMain/kotlin/bridgeguard/sample/Api.kt \
  --output build/hardening-artifact-qualified
```

The script records each command, compiler output, timing and exit code under the chosen output directory. Run BridgeGuard on the resulting distributions and dependency with the development CLI:

```sh
out=build/hardening-artifact-qualified
./bridgeguard check --old "$out/static/Shared.xcframework" \
  --new "$out/dynamic/Shared.xcframework" --fixtures examples/kmp/swift-contract-tests
./bridgeguard check --old "$out/dependent/Shared.framework" \
  --new "$out/dependent/Shared.framework" --fixtures "$out/dependent/fixtures" \
  --old-dependency-artifact "$out/dependencies/DependencyKit.framework" \
  --new-dependency-artifact "$out/dependencies/DependencyKit.framework"
```

Omit the candidate dependency argument to reproduce the missing-module error. The direct Swift fixture imports the dependency and calls Kotlin methods with its actual foreign type.

[Measured observations](observations.json) record the successful two-slice build, ARM64 architectures, and configured/missing dependency compiler results. The CLI comparisons used a separate run with the authored Kotlin hardening matrix baseline, including a candidate XCFramework built from its method-removal framework. BridgeGuard returned 0 for static→dynamic with identical observed API and passing contracts, 1 for the actual method removal, 0 for configured dependency and 2 for missing candidate dependency. Both real XCFrameworks resolved the `ios-arm64-simulator` slice from metadata. Device slices were built for selection testing; live device compatibility checking is outside current supported scope.
