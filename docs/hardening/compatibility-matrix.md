# Current compatibility detection matrix

Actual Kotlin/Native 2.3.21 static iOS simulator frameworks, Apple Swift 6.2.4, Xcode 26.3, SDK 26.2. The baseline Kotlin source and each precise candidate edit are in [Baseline.kt](../../benchmarks/hardening/Baseline.kt) and [cases.json](../../benchmarks/hardening/cases.json). The unchanged Swift source expressions, expected per-use hypotheses and alternate usage patterns are specified in the same case manifest. The [framework build harness](../../benchmarks/hardening/run.py) records generated frameworks, KLibs, digests, symbol graphs, commands, compiler output and per-pattern Swift outcomes. Full replay results were produced using the pinned 0.2.0-dev CLI from `b8178c2` and are recorded in [current-bridgeguard-results.json](../../benchmarks/hardening/current-bridgeguard-results.json).

Each row uses the selected observed Swift usage, preferring a failing usage when a case has multiple patterns. A passing usage establishes only that source expression's behavior. The KLib column describes the actual native `klib dump-abi` text comparison. The initial local Gradle `checkKotlinAbi` attempt could not run because the initial `updateKotlinAbi` failed on the host's restricted local socket. The later hosted full native ABI workflow ran all 25 Gradle cases: unchanged and `objcname-rename` passed the approved ABI check, the other 23 detected ABI changes, and the approved dump was preserved in every case. The statuses agreed with the Native ABI dump column. Hosted Xcode 26.0.1 / Swift 6.2 reproduced all 25 selected compiler-use outcomes (19 exit 1, four exit 0, two exit 3). [Hosted run](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570278394) · [Case-level results](hosted-qualification-79cbab7.json). [Gradle replay harness](../../benchmarks/hardening/abi.py) · [Actual blocked attempt](../../benchmarks/hardening/abi-attempt.json). Historical Gradle ABI results for five different authored KMP variants remain in [the earlier evidence](../../benchmarks/results/kmp-real-variants.json).

| Mutation | Selected Swift usage | Native ABI dump | Digester diagnostic | BridgeGuard structural | Consumer contract | Exit |
| --- | --- | --- | --- | --- | --- | --- |
| `unchanged` | Pass (usage) | Unchanged | None | INCONCLUSIVE | PASSED | 0 |
| `method-added` | Pass (usage) | Changed | None | INCONCLUSIVE | PASSED | 0 |
| `method-removed` | Fail (usage) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `class-removed` | Fail (usage) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `property-removed` | Fail (usage) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `ordinary-rename` | Fail (usage) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `objcname-rename` | Fail (usage) | Unchanged | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `return-type` | Fail (usage) | Changed | Change | POTENTIAL_BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `parameter-type` | Fail (usage) | Changed | Change | POTENTIAL_BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `property-type` | Fail (usage) | Changed | Change | POTENTIAL_BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `return-nonnull-to-nullable` | Fail (direct-member) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `return-nullable-to-nonnull` | Fail (optional-chaining) | Changed | Change | POTENTIAL_BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `parameter-nullable-to-nonnull` | Fail (nil-argument) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `parameter-nonnull-to-nullable` | Pass (non-null-argument) | Changed | Change | POTENTIAL_BREAKING | PASSED | 3 |
| `protocol-required` | Fail (conformer) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `protocol-default` | Fail (conformer) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `protocol-extension` | Pass (conformer) | Changed | None | INCONCLUSIVE | PASSED | 0 |
| `overload-added` | Fail (typed-argument) | Changed | Change | POTENTIAL_BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `generic-type` | Fail (usage) | Changed | Change | POTENTIAL_BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `collection-element-type` | Fail (usage) | Changed | Change | POTENTIAL_BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `overload-explicit-name` | Pass (nil-argument) | Changed | None | POTENTIAL_BREAKING | PASSED | 3 |
| `class-rename` | Fail (usage) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `property-rename` | Fail (usage) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `protocol-requirement-removed` | Fail (caller) | Changed | Change | BREAKING | CONFIRMED_INCOMPATIBILITY | 1 |
| `kotlin-rename-swift-stable` | Pass (usage) | Changed | None | INCONCLUSIVE | PASSED | 0 |

## Additional evidence

| Scenario | Actual outcome |
| --- | --- |
| Genuine Objective-C overload addition, nil argument | Baseline passes; candidate Swift compiler reports ambiguity. BG010 POTENTIAL structurally, compiler confirmed, exit 1. A typed String call passes and retains exit 3 POTENTIAL. Digester emitted no change diagnostic. This separate compiler fixture is authored Objective-C, not a Kotlin exporter example. [Evidence](../../benchmarks/hardening/objc-overload-results.json). |
| Missing Swift module from actual cinterop exposure | Configured dependency check exits 0; missing candidate dependency results in EXECUTION_ERROR / MISSING_DEPENDENCIES / exit 2. [Evidence](../../fixtures/hardening-artifacts/observations.json). |
| Incomplete extraction | Actual saved graph removal and a controlled omitted method both produce BG001 UNKNOWN / INCONCLUSIVE / exit 3. [Evidence](../../benchmarks/hardening/provenance-results.json). |
| Deployment provenance | Live snapshots from the same framework at iOS 15 and 16 differ in deployment target; comparison outputs migration advice and returns 3. |
| Swift toolchain version | A real Swift 6.1 command attempted to import the actual framework using the iOS 26.2 SDK; it could not import Foundation/Shared. Controlled version-mismatch metadata derived from the observed compiler versions produces explicit migration advice and exit 3. Successful two-version live import comparison remains unverified. |
| Failure policy combinations | Core/CLI and direct Gradle policy tests exercised strict and observed coverage and confirmed-break precedence. TestKit runtime remains blocked. |

## Measured outcomes

The 25-case current-build replay matched all selected compiler usages (19 failing, six passing). Structural findings were 12 BREAKING, nine POTENTIAL_BREAKING and four INCONCLUSIVE. All 19 failing usages had a confirmed incompatible contract and exit 1. Of the six passing usages, four were accepted under observed policy (exit 0) and two retained potential findings (exit 3). For this author-designed usage cohort, treating exit 1 as confirmed positive and exit 0 as accepted negative yields 19 true positives, four true negatives, zero false positives/false negatives and two abstentions. Conditional precision and recall on those observed positive/negative outcomes were 1.0; the selected Swift fixtures are also what the contract runner compiles, so these are regression-sensitivity measurements within this finite experiment, not independent accuracy estimates. No broad framework API recall can be inferred.

The 25 framework checks ran from 48.292 to 64.127 seconds each (median 56.214 seconds); four-worker wall time was 393.4 seconds including cold per-check caches. The model benchmark is separate: 42/42 authored and captured expected classifications matched, 18 TP, nine TN, zero FP/FN within the binary-labeled subset, seven potential and eight inconclusive. Total measured engine time was about 15.08 ms. [Current model results](../../benchmarks/hardening/model-results.json). The earlier source build and two diagnostic-fix retests remain in [historical replay evidence](../../benchmarks/hardening/bridgeguard-results.json).

The Native dump comparison observed changes for 23 pairs, and unchanged dumps for two. Digester reports structural change diagnostics for 19 failing usages and one passing usage (nullable parameter widening), with no diagnostics for the other five passing usages. Its diagnose command returned 0 even when diagnostics existed. These observations are scoped to the authored fixtures. The externally produced library cohort and report-derived issue reproductions are recorded separately.
