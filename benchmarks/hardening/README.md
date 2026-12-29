# Real Kotlin/Native framework compatibility matrix

This is an authored experiment with genuine Kotlin/Native outputs. `Baseline.kt` and `cases.json` specify the baseline, exact independent candidate mutations, unchanged Swift usage patterns, and predeclared usage hypotheses. Every candidate has the same module name and target as the baseline. Kotlin code is compiled to a KLib and linked into a static framework. Each framework has its own Swift module cache. Every usage pattern is compiled separately with its original source against both versions, after a successful import probe.

Run on an ARM64 macOS host with Xcode, an iOS simulator SDK, Python 3 and Kotlin/Native 2.3.21 with its native dependencies already installed. Set `JAVA_HOME` and, where necessary, `KONAN_DATA_DIR` for that installation.

```sh
python3 benchmarks/hardening/run.py \
  --konanc /path/to/kotlin-native/bin/konanc \
  --output build/hardening-matrix --jobs 2
```

The output directory must be new. `results.json` includes commands and elapsed seconds; `observations.json` summarizes timings and compiler diagnostics portably. The actual Kotlin sources, KLibs, generated frameworks, digests, symbol graphs, Swift fixture source and full logs are retained in the output directory. Use `--case` repeatedly to select cases. The script returns 1 when an observed usage disproves a predeclared hypothesis, or 2 when a usage cannot be measured. A hypothesis mismatch is a research finding and remains in the evidence.

To run the CLI against frameworks already produced by this experiment:

```sh
python3 benchmarks/hardening/compare.py \
  --matrix build/hardening-matrix \
  --cli /path/to/bridgeguard \
  --output build/hardening-replay --jobs 2
```

The CLI checks the same baseline and candidate artifacts and one directly measured Swift pattern per scenario, selecting a failing usage where one was observed. Raw reports and the selected Swift files are retained. The direct compiler experiment covers all listed patterns separately, including alternate passing usages in breaking scenarios.

## Measured compiler results

[Compiler results](compiler-results.json) cover 20 candidates and one shared baseline. A separate [explicit overload experiment](explicit-overload-results.json) built a second baseline and one additional candidate; [additional rename/protocol cases](additional-results.json) built a third baseline and four additional candidates. Kotlin/Native 2.3.21, JBR 21.0.5, Xcode 26.3, Swift 6.2.4, iOS Simulator SDK 26.2, target ARM64 iOS simulator. All frameworks were linked and imported successfully. Sixteen of the first twenty cases had at least one failing unchanged usage; four had all tested usages pass. Nineteen of the twenty usage hypotheses matched. The additional overload candidate passed both tested usages and disproved its ambiguity hypothesis. The four additional rename and protocol cases had three breaking usage outcomes and one passing outcome, all matching their hypotheses. Passing usages provide evidence only for those source expressions.

| Scenario | Direct Swift compilation of unchanged usage |
| --- | --- |
| Unchanged | Pass |
| Ordinary non-overlapping method added | Pass |
| Method/class/property removed | Fail |
| Ordinary Kotlin function/class/property rename | Fail |
| Kotlin rename retaining both Objective-C and Swift name | Pass |
| `@ObjCName` Swift rename | Fail |
| Return, parameter, property type change | Fail |
| Non-null return becomes nullable | Direct member access fails; optional assignment passes |
| Nullable return becomes non-null | Optional chaining fails; optional assignment passes |
| Nullable parameter becomes non-null | `nil` argument fails; non-null argument passes |
| Non-null parameter becomes nullable | Existing non-null argument passes |
| Required protocol member added | Existing conformer fails; existing caller passes |
| Required protocol member removed | Existing caller fails; existing conformer passes |
| Kotlin interface member with a default implementation added | Existing Swift conformer fails; Kotlin exports the member as a required Swift protocol requirement |
| Kotlin extension function on protocol added | Existing conformer and caller pass |
| Ordinary overload added | Old typed String call fails; `nil` call passes |
| Explicitly named overload added | Old String and `nil` calls both pass |
| Generic argument and collection element type changes | Existing explicitly typed return assignment fails |

The ordinary overload unexpectedly changed the existing `choose(value:)` method to `choose(value_:)` in the generated header. The new overload acquired `choose(value:)`. The Swift compiler therefore rejected a typed String argument instead of reporting an ambiguity. The explicitly named overload retained the old method and exported the additional method as `choose(value_:)`. Both results show why exact imported names and a Swift usage check matter; this experiment did not establish an actual ambiguous Swift expression.

In the initial 20-case run the Swift API Digester reported diagnostics for the 16 breaking cases and the non-null-to-nullable parameter change, even though that unchanged usage passed. It gave no change diagnostics for the other passing cases in that run. The diagnostic command exited zero in all three runs, including those with regressions. Timings use warmed per-artifact caches after the Swift import probe, so they cannot be directly compared to cold-cache CLI extraction timings.

The standalone Kotlin/Native `klib dump-abi` command succeeded on every framework's corresponding KLib. Its output differed for every candidate except the unchanged and `@ObjCName` cases in the first run. That is a comparison of Native ABI dump text; this matrix did not execute the Gradle `checkKotlinAbi` task. The separate [historical feasibility cohort](../results/kmp-real-variants.json) contains actual Gradle Kotlin ABI validation measurements for five KMP mutation scenarios.

These are controlled author-designed cases. Full framework coverage, toolchain migration, linkage and runtime compatibility are not established by this experiment.

## Live BridgeGuard checks and targeted fixes

The [live comparison results](bridgeguard-results.json) retain exact development CLI JAR SHA256 identifiers, structural and contract statuses, report rule IDs, diagnostics, and elapsed wall time for all 25 scenarios. The first build predates two Phase 2 compiler-diagnostic fixes. All 19 observed breaking usage scenarios returned exit 1. Four passing scenarios returned exit 0 under observed coverage and two passing scenarios returned exit 3 with potential findings. The separate structural verdicts were 12 breaking, nine potential and four inconclusive. The CLI contract runner matched 23 of 25 independently compiled selected usages.

Two confirmed breaks initially produced inconclusive contract results despite exit 1 from the structural comparison. Swift supplied a rename diagnostic in one case and the `nil` argument incompatibility diagnostic in the other. Both cases were rechecked against the Phase 2 development CLI and returned BREAKING structural status, CONFIRMED_INCOMPATIBILITY contract status, and exit 1. The initial outcomes and targeted rechecks are retained separately, as the entire matrix was not rerun against that second CLI build. These controlled compiler outcomes are not an estimate of accuracy on unrelated KMP projects. The live checks use independent compiler caches and include extraction and contract compilation time.

## Incomplete extraction and provenance checks

```sh
python3 benchmarks/hardening/provenance.py \
  --matrix build/hardening-matrix \
  --cli /path/to/bridgeguard \
  --output build/hardening-provenance \
  --legacy-swift /Library/Developer/CommandLineTools/usr/bin/swift-symbolgraph-extract
```

[Measured results](provenance-results.json) record actual development CLI checks. Comparing graph-only snapshots captured from the genuine baseline and method-removal candidate produces BG001 UNKNOWN and exit 3 because those saved inventories are not corroborated. The same result holds when one method and its relationships are intentionally omitted from a copy of the baseline graph, a controlled incomplete-capture fixture using an unchanged framework. Both results retain inconclusive status and are never accepted as unchanged. The live checked framework pair confirms the actual method removal separately.

The same genuine framework was extracted at deployment targets iOS 15.0 and 16.0. The comparison returns exit 3 and explicitly reports the deployment-target provenance mismatch with baseline re-extraction and manual migration guidance. The installed Command Line Tools Swift 6.1 was also invoked against the identical ARM64 iOS simulator framework and actual iOS 26.2 SDK; it could not build SDK Foundation and the imported Objective-C module. Its failed extraction is recorded. A controlled metadata-only mismatch using the observed Swift 6.1 version and actual Swift 6.2.4 graph declarations verifies the version-specific inconclusive diagnostic and migration guidance. Two independently working Swift versions for the same Apple SDK and a full Kotlin compiler upgrade remain unverified.

## Actual overload ambiguity from the Objective-C importer

The Kotlin exporter experiments above produced selector disambiguation and, in one case, a name collision. A separate actual [Objective-C framework importer control](objc-overload-results.json) builds two Clang frameworks and tests the distinct ambiguity case. Both old Swift usage patterns passed. The candidate's nil-argument call failed with `ambiguous use of 'choose(value:)'` while its typed String call passed. BridgeGuard identified a potential overload change (BG010), confirmed the failing candidate contract (exit 1), and retained potential status for the passing typed call (exit 3). Swift API Digester returned no change diagnostics for this scenario. This is importer-level evidence, separate from the authored Kotlin producer matrix.

```sh
python3 benchmarks/hardening/objc-overload.py \
  --cli /path/to/bridgeguard \
  --output build/hardening-objc-overload
```

## Kotlin Gradle ABI validator replay

The [ABI replay](abi.py) uses the real `updateKotlinAbi` and `checkKotlinAbi` tasks with each exact authored Kotlin mutation, preserving the approved dump. The [local attempt](abi-attempt.json) could not establish the baseline because Gradle failed at startup with a denied socket. All 25 candidate ABI validator checks remain unexecuted. Standalone Native `klib dump-abi` results above are separately observed.

```sh
python3 benchmarks/hardening/abi.py --output build/hardening-gradle-abi
```

## Model and captured-importer checks

The [hardening model benchmark results](model-results.json) preserve the actual 42-case execution of the authored normalized-model and captured compiler fixtures. All 42 expected labels matched (18 true positives, nine true negatives, seven potential, eight inconclusive, zero false positives and false negatives within the finite binary subset). Engine comparison time was about 15.08 ms for the whole suite; framework generation and compiler extraction are excluded. This is a controlled rule and captured-importer suite, separate from the real-framework experiment and the external library cohort.

## Current development replay (29 December 2026)

The entire 25-case matrix was rerun with a pinned `0.2.0-dev` CLI from commit `b8178c2`. All 25 selected source usages matched their direct compiler observations. All 19 failing usages had `CONFIRMED_INCOMPATIBILITY` and exit 1. The six passing usages yielded four accepted observed results and two potential exit-3 results. The 4-worker replay took 393.4 seconds; per-case elapsed time was 48.292–64.127 seconds. See [current results](current-bridgeguard-results.json) and the [full compatibility detection matrix](../../docs/hardening/compatibility-matrix.md). Keep the earlier replay and targeted fix evidence separate from these current-build results.
