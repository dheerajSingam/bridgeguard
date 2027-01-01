# KMP export compatibility evaluation

BridgeGuard's measurements come from distinct experimental cohorts. The authored cases and captured compiler output test specific rules. Real framework contracts establish whether unchanged Swift usage compiles. External library evaluations cover pinned published dependencies exported through umbrella frameworks. These cohorts have different scopes and should be interpreted separately.

| Cohort | Measured result | Evidence |
| --- | --- | --- |
| Normalized model and captured importer | 42/42 expected labels matched (40 authored model fixtures, two captured compiler fixtures) | [Current model results](hardening/model-results.json) |
| Authored Kotlin/Native framework matrix | 25 selected compiler/contract outcomes agree, including 19 confirmed source regressions | [Current replay](hardening/current-bridgeguard-results.json) |
| Authored Objective-C importer control | An additional overload caused real Swift ambiguity; the typed call continued to compile | [Overload control](hardening/objc-overload-results.json) |
| Original KMP feasibility cohort | Five source regressions and three passing-use controls | [Regressions](results/kmp-real-variants.json), [controls](results/kmp-native-controls.json) |
| Report-derived reproduction fixtures | Three old Swift source failures and one generated-module import failure | [Measurements](real-world/evidence/release-hardening.json) |
| Published external KMP dependency pairs | Six measured version pairs across five libraries; one confirmed Swift compiler regression and five passing selected usages | [Historical CI observations](external-projects/ci-results.json) |

## v0.2.1 release measurements

The [v0.2.1 model replay](results/model-benchmark-0.2.1.json) returned exit 0 with 42/42 authored or captured expected classifications: **18 breaking, 9 compatible, 8 potential, 7 inconclusive**. The known superclass-change model expectation was updated to potential based on documented Swift subtype impact and the real compiler regression. The finite authored model results are rule checks. They do not estimate independent downstream classification accuracy.

The [mixed native evaluation](../docs/hardening/v0.2.1-validation.md) separates actual compiler-confirmed regressions from passing usage sites, structural verdicts and review outcomes. It includes 31 source mutations in a realistic Kotlin/Native module, including cases initially missed in v0.2.0. The subsequent normal-host and hosted expanded evaluations completed all eight external pairs and 14 additional usage probes. See the [final external evidence](external-projects/v0.2.1-hosted-summary.json). Historical cohorts below retain their recorded measurements.

## Authored model and captured-importer benchmark

The cases specify baseline/candidate observations, an expected classification and rationale before invoking the engine. They are authored by the project and are not an independently labeled population. The two captured-compiler cases use real Objective-C and Kotlin/Native importer outputs from source regressions with genuine failing Swift type-checks.

Run with Gradle's embedded Kotlin compiler and JDK 17+:

```sh
./benchmarks/run.sh
```

The 0.2.0 [model replay](hardening/model-results.json) on macOS ARM64/JBR 21.0.5 matched all 42 expected labels, with 18 breaking, nine compatible, seven potential and eight inconclusive results. In the finite breaking/compatible subset there were 18 true positives, nine true negatives, zero false positives, zero false negatives and zero abstentions. Precision and recall within that subset were 1.0. These measurements characterize the stated fixtures. The eight inconclusive results are included in the 42-case exact-label count. Total measured comparison-engine time was about 15.08 ms and excludes compiler extraction and build time.

The [0.1.0-era model results](results/model-benchmark.json) retain their original 17 breaking, nine compatible, eight potential and eight inconclusive labels, all 42 matched, and approximately 17.75 ms measured engine time. One directional nullability rule changed the expected classification in the current suite.

## Historical 0.2.0 real Kotlin/Native framework matrix

The [authored hardening fixture](hardening/README.md) builds 25 actual candidate frameworks with Kotlin/Native 2.3.21 targeting the ARM64 iOS simulator. Several cases include alternative passing and failing unchanged Swift usage patterns. The [complete compatibility matrix](../docs/hardening/compatibility-matrix.md) records the measured structural and compiler outcomes.

The [0.2.0-dev CLI replay](hardening/current-bridgeguard-results.json) checked all 25 pairs from commit `b8178c2`. For each pair it used one directly measured unchanged Swift pattern, preferring an observed failure where present. The 19 observed failures all yielded confirmed consumer incompatibility and exit 1. Six patterns compiled against both frameworks; four passed with accepted structural observations (exit 0) and two had potential findings (exit 3). The structural engine identified 12 breaking, nine potential and four inconclusive results. The scoped consumer results agreed with direct Swift type-checks for all 25 selected patterns.

On Xcode 26.3, Swift 6.2.4, iOS Simulator SDK 26.2 and JBR 21.0.5, individual live checks took 48.292–64.127 seconds and the four-worker replay took 393.4 seconds. These measurements include live structural extraction and contract compilation. Digester-only timings in the raw framework experiment used warmed per-artifact caches, so they are a different workload. The [coverage and provenance experiments](hardening/provenance-results.json) also demonstrate inconclusive results for graph-only removals and deployment/compiler metadata mismatches. The older Swift compiler's actual SDK extraction failed; same-SDK compiler-version migration remains unverified.

The historical 0.2.0 matrix records standalone Kotlin/Native `klib dump-abi` observations and separate Swift API Digester diagnostics. Its initial local Gradle ABI-validator [attempt](hardening/abi-attempt.json) failed before project configuration, leaving those checks unexecuted in that attempt. Actual hosted ABI validation and newer v0.2.1 measurements are preserved in the qualification reports. An Objective-C framework [ambiguity control](hardening/objc-overload-results.json) additionally demonstrates BG010 potential findings and a compiler-confirmed ambiguous call despite a no-change Digester diagnostic report.

## Historical feasibility cohort (0.1.0)

The original real Kotlin/Native 2.3.21 experiment produced five independent framework mutation pairs. All five unchanged Swift consumers failed only on the candidate. BridgeGuard returned exit 1 for each. Three variants had identical JVM and KLib ABI dumps and passed actual Kotlin Gradle ABI validation. The other two produced Kotlin ABI changes.

| Scenario | Kotlin ABI check | Swift contract | Historical BridgeGuard structural result |
| --- | --- | --- | --- |
| Exported Swift name | Pass, identical dump | Confirmed break | BREAKING (BG002) |
| Exported argument label | Pass, identical dump | Confirmed break | INCONCLUSIVE |
| HiddenFromObjC | Pass, identical dump | Confirmed break | INCONCLUSIVE |
| Non-null return to nullable | Fail, ABI difference | Confirmed break | POTENTIAL_BREAKING (BG005) |
| Collision with added same-name class | Fail, ABI difference | Confirmed break | POTENTIAL_BREAKING |

Raw header comparisons changed in all five cases and the Digester emitted diagnostics for all five. Read the [measured results](results/kmp-real-variants.json) and [individual export rename experiment](results/kmp-export-verification.json).

Three additional native controls changed a method body, added an unrelated public class or varied source formatting. All selected unchanged Swift usages passed. The Digester emitted no change diagnostics and the raw header changed for the added class. The original BridgeGuard checks had inconclusive structural coverage and exited 3. A later [0.1.0 control recheck](results/release-controls.json) accepted unchanged normalized observations for the body and formatting changes (exit 0) while the added class still exited 3. The [original controls](results/kmp-native-controls.json) were direct compiler experiments and did not run Gradle ABI validation.

```sh
python3 benchmarks/run-native-controls.py --konanc /path/to/konanc --output benchmarks/build/native-controls
python3 benchmarks/compare-control-digests.py --run benchmarks/build/native-controls
```

## Public report-derived fixtures

The [report-derived benchmark](real-world/README.md) contains four project-authored minimal analogues of public Kotlin/Swift export issue reports and release notes. The observed compiler outcomes were three source regressions and one malformed module import, plus a separate passing workaround control. After fixes to async identity projection, diagnostic attribution and import classification, all four primary outcomes agreed with the direct compiler measurements. The records preserve initial and updated outcomes. They test authored reproducers, rather than the original historical SDK builds or an independent external user cohort.

## Published external KMP library evaluation

The [0.1.0-era external CI evaluation](external-projects/ci-results.json) built twelve real Kotlin/Native umbrella frameworks for six pinned version pairs across five published libraries on an ARM64 macOS runner. Each pair checked one unchanged Swift usage expression. BridgeGuard's contracts agreed with all six direct compiler results. One usage failed (Okio 3.17.0 → 3.18.0 `ByteString.base64()` required a new `includePadding` argument); five passed. Three of the passing cases still had potential or inconclusive structural results. These are comparisons of the exported umbrella-module surfaces and specific Swift usages.

The [expanded runner](external-projects/README.md) adds twelve proposed alternative usage probes and an optional Ktor client-core pair. The [fresh local attempt](external-projects/hardening-attempt.json) made fourteen Gradle link attempts, which all failed before configuration because a Gradle socket was denied. Maven Central and Plugin Portal DNS probes also failed. Zero new external pairs or additional usages were observed. A separate local authored-framework smoke test verified the runner's aggregate usage logic. Ktor support remains unverified.

Read the [methodology](../docs/benchmark-methodology.md) for labeling, scope and measurement details.

## v0.2.2 release measurements

All 42 model/captured labels matched (18 breaking, 9 compatible, 8 potential, 7 inconclusive). The hosted 31 mixed and 17 audit native cohorts completed 194 and 104 policy checks respectively, zero violations. The 25 prior native scenarios matched measured compiler results, with 19 FAIL, 2 REVIEW and 4 PASS. Eight external version pairs returned 3 FAIL, 4 REVIEW, 1 PASS. See [qualification evidence](../docs/hardening/v0.2.2-hosted-qualification.md) and the [expanded external summary](external-projects/v0.2.2-hosted-summary.json). These are separate measured cohorts.
