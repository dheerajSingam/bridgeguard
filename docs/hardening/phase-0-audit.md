# Pre-launch audit — 28 December 2026

Audited checkout: `5929326` on `main`. The original Build BridgeGuard API validator conversation and repository progress record establish the release history. The sibling `bridgeguard` directory is an earlier working copy with cached toolchains and genuine generated frameworks; `bridgeguard-phase0` is the Git checkout used for this work.

## Current behavior and defects

| Case | 0.1.0 behavior and evidence | Required change |
| --- | --- | --- |
| Unchanged API | Existing observed policy returns 0 on equal, nonempty snapshots with equal provenance; strict coverage returns 3. The structural result remains inconclusive. | Retain transparent distinction. |
| Added method/class | Live symbol graph metadata always declares no complete kinds. The earlier real native unrelated-class control had a passing consumer and exit 3. | Establish evidence for specific inventory comparisons. Preserve overload caution. |
| Removal or ordinary rename | Disappearing precise identity gets UNKNOWN whenever kind completeness is absent. Hidden export historical mutation confirmed a compiler break but structural analysis was inconclusive. | Corroborate absence using compiler inventory, report old/new IDs independently. |
| `@ObjCName` rename | Existing real compiler graph with stable Objective-C ID detects BG002 and returns 1. | Preserve. |
| Type and nullability | Existing matched declaration comparisons flag different types and known nullability as potential. Historical nullability fixture confirmed a Swift compiler break. | Distinguish direction and variance; validate actual imported spelling. |
| Required protocol members | Core rule BG007 works with complete inventories; live graph relationship records requirement status but empty completeness blocks confirmation. | Establish absence and test conformers. |
| Missing dependencies | CLI supports per-side framework/module search paths; compiler failures are surfaced. Gradle does not expose those paths. | Wire existing support through Gradle and test actual dependency imports. |
| Different toolchains | Snapshot equality includes provenance, so changed metadata prevents unchanged acceptance. No actionable mismatch finding; extraction mechanism and Xcode version are not compared explicitly. | Diagnose mismatches and require reviewed baseline migration. |
| Incomplete graph | Saved graph extraction has no completeness guarantee. It rejects malformed files, conflicting precise IDs, empty supported exports and invalid targets. | Preserve conservative behavior for arbitrary saved graphs. |
| Failure policies | CLI already prioritizes confirmed breaks over coverage/contract errors. Gradle's `failOnBreakingChanges=false` overrides exit 1; `failOnInconclusive=false` permits exit 3 only. | Enforce failure for confirmed breaks in check tasks; retain explicit report-only task. |
| Gradle consumer tests | `bridgeGuardCheck` compares the approved snapshot; `bridgeGuardConsumerCheck` is separate. | Include configured contracts in the normal check and preserve structural reporting. |

## Architectural evidence

- Swift symbol graphs provide precise IDs, Swift names, type fragments and requirement/member relationships. They omit some declarations emitted by `swift-api-digester`. On a genuine baseline framework, the stored digester inventory has 106 unique USRs against 83 symbol graph identities. The additional IDs are inherited Foundation/NSObject initializers; the inventories agree for classes, protocols, methods and properties in that sample. This is evidence for bounded corroboration, not universal completeness. API Digester diagnostics have historically returned process exit 0 even when reporting breaks.
- Historical actual Kotlin 2.3.21 mutation cohort: five source regressions confirmed by Swift compilation; ABI check detected two, Digester reported all five, and BridgeGuard structurally confirmed one, with the others potential/inconclusive. Three compatible-use controls compiled; the unrelated-class addition remained structurally inconclusive. Four report-derived analogues tested separately (three compiler regressions and one malformed import).
- Artifact resolver already verifies iOS simulator ARM64 XCFramework metadata, module maps and public headers, with explicit standalone framework architecture limitations. Preserve the supported target boundary. Static and dynamic/dependency coverage need fresh validation.

## Tests and environment

- macOS 15.7.9, ARM64; Xcode 26.3 (17C529); Apple Swift 6.2.4. JBR 21.0.5 from PyCharm; Gradle 8.14.3 distribution and Kotlin/Native 2.3.21 cached in earlier checkout. The default `java` shim alone is unavailable.
- Executed `JAVA_HOME=/Applications/PyCharm.app/Contents/jbr/Contents/Home BRIDGEGUARD_GRADLE_LIB=../bridgeguard/gradle-8.14.3/lib bash core/test.sh` (using an absolute library path). **31 core checks passed**.
- Executed conventional offline Gradle `check :cli:installDist :benchmarks:runBenchmark` with the cached Gradle user home; startup failed before task execution with `FileLockContentionHandler` / `java.net.SocketException: Operation not permitted`. Direct Gradle TestKit and staged installation are subject to this restriction.
- Public registry check: an isolated temporary project used solely `gradlePluginPortal()` with `io.github.dheerajsingam.bridgeguard` version `0.1.0` and a new Gradle user home. Gradle `--no-daemon --console=plain --stacktrace tasks --all` failed before plugin resolution due to a forbidden datagram socket bind. Direct marker HTTP request failed DNS (curl exit 6). The user reports approval; clean public installation is **blocked** in this environment and remains a release gate.
- Prior published release commit `4039331` passed seven GitHub workflows including staged installation, macOS KMP and consumer checks. The later docs-only feasibility run failed runner acquisition. GitHub web results were stale as of this audit; no new remote result is claimed.

## Evaluation and credibility

The historical model benchmark has 40 authored model cases and two captured importer cases (42 expected outcome matches: 17 TP, 9 TN, 8 potential, 8 inconclusive, zero FP/FN within that suite). The labels were authored, and the 17.75 ms timing is engine-only. The previous external cohort already contains six version pairs across five upstream libraries and 12 umbrella Kotlin frameworks; one unchanged Swift usage site per pair. Okio 3.17.0→3.18.0 confirmed a missing `includePadding` argument, two pairs had unchanged observations, and three other changed pairs remained potential or inconclusive although the tested usage compiled. The largest observed export was datetime (865→1095 symbols). These narrow historical results warrant expanded usage patterns, separate cohorts and careful claims.

## Priorities

1. Corroborate live structural declaration inventory against independent structured compiler output; leave saved graphs and unverified categories explicitly incomplete. Diagnose extraction provenance changes, preserve existing stable-ID rules and classify type/nullability directions conservatively.
2. Integrate contracts and search paths in Gradle, verify failure propagation and protect the baseline. Keep the public 0.1.0 artifact untouched.
3. Extend real native mutation fixtures and retain per-command evidence; seek clean staged and public Gradle runs on a network-enabled host. Keep benchmark cohorts distinct.
4. Shorten onboarding and correct independently labeled/pending-registry language without altering historical measurements. Final release recommendation depends on executed qualification and outstanding gates.

### Historical status recovered during documentation review

The prior Codex thread’s actual normal-host status record was recovered after the initial audit. It shows the docs-only feasibility retry completed successfully, all seven workflows on `5929326` passed, and the public README-only CLI quick-start run `52276820412` passed with the sample uploaded. The earlier marker HTTP 404 was observed before the maintainer reported approval. See [the preserved record](historical-prelaunch-status.json). The hardened development commit still requires new CI and installation runs.
