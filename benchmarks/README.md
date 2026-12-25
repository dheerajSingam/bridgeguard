# KMP Export Compatibility Benchmark — foundation

The development benchmark includes 40 explicitly labeled normalized-model scenarios, one real Swift importer scenario and one actual Kotlin/Native 2.3.21 scenario. Each case specifies a before/after API and a classification rationale before invoking the engine. It covers every initial rule, compatible changes, context-dependent changes, unknown evidence, and compiler/dependency-oriented hypotheses. The real importer scenario uses captured Swift compiler symbol graphs and an actual unchanged source compilation failure. The 40 model cases are authored fixtures, and cannot measure KMP compiler extraction coverage or external tool accuracy.

Run with the extracted Gradle 8.14.3 embedded Kotlin compiler and JDK 17+:

```sh
./benchmarks/run.sh
```

Machine-readable output is in [results/model-benchmark.json](results/model-benchmark.json). One execution on macOS ARM64/JDK 21.0.5 agreed with all 42 labels; 8 inconclusive, 8 potential, 17 confirmed breaking and 9 compatible. In the binary subset of expected breaking/compatible observations there were 17 true positives, 9 true negatives, zero false positives, zero false negatives and zero abstentions. Precision and recall in that deliberately finite subset were 1.0. Inconclusive rate in the entire suite was 8/42 (19.05%). Total measured engine comparison time was about 17.75 ms in that run; no compilation/extraction time is included. These are measurements of the stated fixture suite, not generalized accuracy estimates.

The real KMP rename experiment completed successfully. Kotlin ABI validation missed the Swift rename with byte-identical dumps, while Swift Digester, raw header diff and BridgeGuard detected it. See [actual measured KMP comparison](results/kmp-export-verification.json). The expanded KMP benchmark includes additional native mutations and controls. Upgrade/dependency matrices, Adyen Swift interface diff and objc-diff remain unexecuted. See [benchmark methodology](../docs/benchmark-methodology.md).

## Five actual KMP mutation scenarios

The real compiler benchmark now includes five independent Kotlin/Native 2.3.21 changes. The unchanged Swift consumer failed for every candidate after passing the baseline. BridgeGuard's full artifact checks confirmed all five source regressions (exit 1). Three variants had byte-identical JVM and KLib ABI dumps and passed Kotlin ABI validation. The other two produced Kotlin ABI differences.

| Scenario | Kotlin ABI check | Swift contract | BridgeGuard structural result |
| --- | --- | --- | --- |
| Exported Swift name | Pass, identical dump | Confirmed break | BREAKING (BG002) |
| Exported argument label | Pass, identical dump | Confirmed break | INCONCLUSIVE (identity changed) |
| HiddenFromObjC | Pass, identical dump | Confirmed break | INCONCLUSIVE (absent symbol with incomplete inventory) |
| Non-null return to nullable | Fail, ABI difference | Confirmed break | POTENTIAL_BREAKING (BG005) |
| Collision with added same-name class | Fail, ABI difference | Confirmed break | POTENTIAL_BREAKING (signature and identity changes) |

Raw generated-header diff showed changes in all five cases; Swift API Digester emitted change diagnostics for all five. The Kotlin validator detected a Kotlin ABI difference in two cases. These comparisons measure different tool scopes. These five mutations are positive source-regression scenarios. The controls below provide a separate negative-use subset. See [machine-readable actual KMP evaluation](results/kmp-real-variants.json), including output-supported diagnostics, timings, and coverage observations.


## Three compatible-use native controls

Direct compilation with Kotlin/Native 2.3.21 (KLib followed by framework, same Swift SDK) generated a baseline and independent method-body, unrelated-class and source-formatting variants. The unchanged Swift consumer passed all three. The raw header differed for the added class; the Digester emitted no change diagnostics for any control. BridgeGuard reported no confirmed breaks, passed the consumer contracts, and exited 3 because full inventory coverage remains unknown. The positive/negative usage results are 5/5 detected and 3/3 passing within these eight compiler-backed scenarios. They are small controlled samples and cannot estimate generalized accuracy or behavioral compatibility. Kotlin ABI validation was executed for the original five mutations only.

[Measured control results](results/kmp-native-controls.json) include build, Swift compile, BridgeGuard and Digester timing. Digester controls used warmed per-artifact caches, whereas the original positive cases used separate cold caches.

```sh
python3 benchmarks/run-native-controls.py --konanc /path/to/konanc --output benchmarks/build/native-controls
python3 benchmarks/compare-control-digests.py --run benchmarks/build/native-controls
```


## Release-hardening evaluation

The [report-derived KMP export benchmark](real-world/README.md) adds four independently authored framework pairs informed by upstream issue reports and release notes. Actual Swift compiler observations revealed three source regressions and one malformed module import. After fixes to async projection identities, error diagnostics, and import classification, BridgeGuard correctly reported each result. Earlier benchmark files preserve the initial measured behavior. The [release-control recheck](results/release-controls.json) confirms that body-only and formatting-only changes now exit 0 while retaining inconclusive structural status and passing Swift contracts. An unrelated public class addition still exits 3 because the observed inventory changed.

The [external dependency evaluation](external-projects/README.md) uses five upstream KMP library projects with six pinned release-pair scenarios. The initial local attempts failed at Gradle initialization. A subsequent macOS GitHub Actions run built all twelve frameworks, observed all six pairs, and produced six independent compiler agreements, including one confirmed Swift regression. See the [measured results](external-projects/ci-results.json) and the [external evaluation methodology](external-projects/README.md).
