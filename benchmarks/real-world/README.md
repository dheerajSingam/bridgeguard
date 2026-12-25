# Report-derived Kotlin/Native export benchmark

These fixtures are independently authored, minimal reproductions of export-change patterns reported in public issue trackers and release notes. They run without Gradle or external library downloads after installing the pinned Kotlin/Native compiler and its dependencies. The tests do not claim to have rebuilt the original historical library versions.

## Sources and initial measurements

| Scenario | Provenance and controlled change | Actual Kotlin/Native 2.3.21 outcome | Previous BridgeGuard 0.1.0 outcome |
| --- | --- | --- | --- |
| `kt-55770-protocol-selector` | Add unrelated protocol whose method would collide after Objective-C selector translation. [KT-55770](https://youtrack.jetbrains.com/issue/KT-55770) | Baseline imports and compiles. Existing method's argument label is mangled in the candidate and unchanged Swift fails to type-check. | Exit 1, confirmed contract regression. |
| `kt-83736-value-class-block` | Rename a value-class lambda's first parameter to `id` with explicit Objective-C block parameter names enabled. [KT-83736](https://youtrack.jetbrains.com/issue/KT-83736) and duplicate [KT-84972](https://youtrack.jetbrains.com/issue/KT-84972) | Baseline imports and compiles. Candidate emits malformed Objective-C block declaration and cannot be imported. Disabling explicit parameter names restores compilation. | Exit 2, dependency/import error. |
| `powersync-throws` | Independently model adding `@Throws` to a published callable. [PowerSync Kotlin BETA21 changelog](https://github.com/powersync-ja/powersync-kotlin/blob/main/CHANGELOG.md#100-beta21) | Swift now requires `try`. Existing source fails. | Exit 3, inconclusive contract result. |
| `powersync-suspend-to-sync` | Independently model asynchronous transaction operation becoming synchronous, retaining an unchanged completion callback caller. [PowerSync Swift Beta.3 changelog](https://github.com/powersync-ja/powersync-swift/blob/main/CHANGELOG.md#100-beta3) | Old Swift completion-handler call fails against candidate. | Exit 2, conflicting compiler graph identity and inconclusive contract result. |

The upstream KT-83736 issue reports a fix in the 2.3.20 line; the initial hypothesis was that the controlled case would pass with 2.3.21. Our new affected header and Swift import failure contradict that hypothesis, and the second run reproduced the result with an additional disabled-option control that passed. This is evidence about the minimal case on our toolchain, not proof that all original reported variants remained affected.

The suspend fixture exposed a real structured extractor defect. Swift emits two projections of the same Objective-C selector, one completion-handler method and one async method, with identical precise identifiers. The actual [captured baseline and candidate graphs](evidence/suspend-projection) preserve all compiler-emitted symbols and relationships, with only local source URI locations redacted. The two baseline methods have the common compiler precise identifier `c:objc(cs)SharedTransaction(im)commitCommand:completionHandler:` but distinct declarations:

- `func commit(command: String, completionHandler: @escaping (String?, (any Error)?) -> Void)`
- `func commit(command: String) async throws -> String`

The asynchronous Swift projection now retains the Objective-C selector and relationship ownership while receiving a distinct deterministic identity ending in `#swift-projection:async`. This applies even if the callback projection is absent. Conflicting observations sharing the same final identity still fail extraction.

The [initial measured results](evidence/initial-0.1.0.json) include exact commands, timings, diagnostics, exit codes, rules, header diffs, and the independent workaround control. Paths are normalized and the compiler's available-module inventory is omitted from one diagnostic. The expected contract outcomes were specified before the experiment, including the initial fixed-issue hypothesis. The two issue-reproduction cases now use probe labels because compiler updates may change their observed behavior.

## Release-hardening verification

The corrected CLI was freshly compiled and rerun against the same real generated frameworks and unchanged Swift sources. All four checks matched the independent compiler observations.

| Scenario | Structural result | Contract result | Exit |
| --- | --- | --- | ---: |
| KT-55770 protocol collision | INCONCLUSIVE | CONFIRMED_INCOMPATIBILITY | 1 |
| KT-83736 generated header failure | Extraction failed | MODULE_IMPORT_FAILED | 2 |
| PowerSync-style throws change | INCONCLUSIVE | CONFIRMED_INCOMPATIBILITY | 1 |
| PowerSync-style suspend to synchronous change | INCONCLUSIVE | CONFIRMED_INCOMPATIBILITY | 1 |

The original artifact-level extraction coverage remains incomplete, so structural results stay conservative. The two previously missed Swift diagnostics are now confirmed source regressions. The malformed header is correctly distinguished from missing dependencies. See [release-hardening measured results](evidence/release-hardening.json). Three source regressions and one import failure were observed in this small issue-derived suite; the compatible disabled-option control is recorded separately. This intentionally selected cohort does not support a general precision estimate.

## Reproduce

On macOS ARM64, install Kotlin/Native 2.3.21, JDK 21 and Xcode with an ARM64 iOS Simulator SDK. Supply the actual executable paths and a **new** output directory. The measurements above used Swift 6.2.4, Xcode 26.3, iOS simulator SDK 26.2, JRE 21.0.5, and target `arm64-apple-ios15.0-simulator`.

```sh
python3 benchmarks/real-world/run.py \
  --konanc /path/to/kotlin-native/bin/konanc \
  --cli /path/to/bridgeguard \
  --output benchmarks/build/real-world-run
```

Two independent compiler jobs run by default. Use `--jobs 1` to reduce memory use, or repeat `--scenario CASE_ID` to select cases. Every scenario constructs two static native frameworks with a common module name and isolates the Swift compiler module caches. The runner type-checks an import-only probe first, then an unchanged Swift fixture. Candidate import failure is a separate result from source contract failure. It writes direct compiler diagnostics and BridgeGuard JSON reports within the selected output directory. It returns nonzero for unexpected consumer outcomes or unconfirmed known contract regressions. The source probe and contract status must agree; a zero Swift exit alone does not establish binary or runtime compatibility.

## Cases beyond the verified scope

- [KT-91517](https://youtrack.jetbrains.com/issue/KT-91517) reports a Swift enum-case mangling problem in Kotlin 2.5.20. The cached compiler is 2.3.21 and cannot establish that report's version-specific behavior.
- [SKIE discussion #130](https://github.com/touchlab/SKIE/discussions/130) describes a missing bundled Swift type during the Kotlin 2.0.21 to 2.1.0 upgrade. SKIE and the historical compiler versions are required to reproduce the wrapper-generation issue. The discussion later records a successful run, so it is not marked as currently reproducible.
- [SKIE 0.5.0](https://skie.touchlab.co/changelog/0.5.0) documents a breaking change to generic suspend-wrapper call syntax. Actual SKIE-generated wrapper comparison and direct Swift export require different extraction coverage and are not claimed by these ObjC framework tests.

No original third-party SDK build, Kotlin ABI dump, linking, or runtime validation is claimed in this benchmark. External SDK builds are evaluated separately.
