# Current progress — v0.2.3 candidate

- Reproduced v0.2.2 audit false PASS and integrity failures and implemented schema 3 identity, report lifecycle, fixture traversal, target inventory, coverage validation, compiler diagnostics and subprocess safety. Independent review identified additional compiler-output and implicit dependency risks; both were addressed.
- Executed portable/core, resolver, extractor, consumer, direct Gradle policy and fresh Kotlin/Native checks. The complete local CLI suite passed on the integrated comparison code. Full hosted and staged Gradle qualification remain pending due to local socket and DNS restrictions. [Candidate readiness and results](docs/hardening/v0.2.3-readiness.md).
- Public installation remains at v0.2.2. The candidate is unpublished. No public release or Portal submission will occur without maintainer approval.

# Historical development progress — v0.2.2 candidate

- Reopening release qualification after reported v0.2.1 false negatives. See [the v0.2.2 qualification record](docs/hardening/v0.2.2-readiness.md).
- Implemented independent API Digester diagnosis, versioned declaration evidence reconciliation, safe acceptance and complete validated XCFramework target inventory in source commit `00c5e44`. Local core 56 checks, extractor, consumer and resolver tests passed; critical before/after and intermediate 31-case replay evidence recorded. The final local candidate ZIP passed clean CLI, bash/zsh quick start, archive integrity and migration probes.
- Revised 17-case actual audit replay passed all 102 checks with zero violations. The revised 73-case portable replay and all 14 actual artifact controls passed. Prior 31/25 and eight external pairs completed live on the preceding package; exact revised-source hosted reruns, staged Gradle and public qualification remain pending due to managed Gradle/network restrictions. No publication or tag has been created.

The following v0.2.1 evidence records what passed in that release's tested matrix. It does not establish current launch readiness.

# Current progress — published v0.2.1

- Phases 1–2: reproduced and fixed inventory, relaxed policy, provenance, consumer diagnostics and universal simulator defects within the verified source-compatibility scope.
- Phase 3: 31 actual mixed native cases and eight adversarial comparisons passed policy assertions; earlier 25-case matrix and actual eight external version pairs across seven projects also matched compiler usage evidence. Local and hosted expanded evaluations completed, with one predeclared external usage hypothesis mismatch preserved as research evidence.
- Phase 4: portable quick start, current published plugin and CLI instructions, security policy and explicit scope limits. PRs #4 and #5 reviewed and left unmerged.
- Phases 5–6: all ten exact-commit hosted workflows passed. Maintainer approved publication; GitHub and Portal public artifacts were independently checked in isolated environments. Public CLI matches qualified ZIP and public plugin contains byte-identical staged implementation classes and Portal-added descriptor metadata. GO for early public testing within documented scope. See [final qualification](docs/hardening/v0.2.1-readiness.md) and [publication evidence](docs/hardening/v0.2.1-publication.json).

The remainder of this file preserves historical progress through v0.2.0.

# Phase 0 progress

- Verified actual five independent Kotlin/Native mutation scenarios with unchanged Swift source.
- Reproduced three Kotlin ABI gaps (identical JVM/KLib dumps and successful `checkKotlinAbi`).
- Verified structured symbol graph, Clang AST, Swift API Digester and raw header changes, including actual exported rename identity.
- Captured compiler diagnostics, commands, toolchain information and measured results.
- Implemented portable artifact-resolution foundation and tests.
- Prepared macOS feasibility CI; remote execution remains pending.

The development CLI, Gradle plugin and broader benchmark qualification remain separate milestones. See [technical report](docs/feasibility-report.md).

## Phase 1 — Core compatibility engine

- Implemented canonical, deterministic schema-version-1 snapshots with explicit nullability/coverage and stable identities.
- Implemented BG001–BG015 supported rule observations and conservative classification; no inferred rename for unrelated identities.
- Added SemVer recommendations for complete supported observations.
- Executed 30 core checks. The importer-specific coverage and runtime compiler integration follow in Phase 2.
- Added the official pinned Gradle wrapper (distribution and wrapper JAR checksums verified against Gradle's published checksums).

## Phase 2 — Compiler integration

- Implemented live `swift-symbolgraph-extract` invocation, saved graph parser and Swift consumer contracts with isolated compiler caches.
- Verified genuine captured Kotlin/Native 2.3.21 symbol graphs: 83 declarations per export-name variant, exact BG002 finding, typed nullability, overloads and protocol requirement. Tested all four additional real variants' structural findings.
- Verified actual unchanged Swift consumer compilation against captured KMP-generated header modules, plus the earlier successful real framework and XCFramework checks.
- Kept incomplete declaration inventory coverage explicit; label/hidden cases have confirmed source regressions but incomplete structural identity evidence.

## Phase 3 — standalone CLI

Implemented snapshot, compare, check and doctor, with JSON, Markdown and console reports, SemVer recommendations and exit codes 0–3. Offline compilation and live Swift importer verification passed. The development distribution was verified through direct compilation; Phase 4 also verified conventional Gradle packaging.

## Phase 4 — Gradle plugin and CI

Verified conventional Gradle check, distribution and benchmark on macOS; all three TestKit tests passed, including configuration-cache reuse, stale producer rejection and baseline protection. The included KMP example linked its real simulator framework, extracted 83 declarations and explicitly updated the baseline. Both host commands returned 0. CI configured for Linux and macOS; remote runs remain unverified. See fixtures/feasibility/evidence/gradle-plugin-verification.


## Phase 5 — benchmark and 0.1.0 preparation

- 42 expected model/importer labels matched across 40 project-authored model fixtures and two captured compiler fixtures. This was the finite 0.1.0-era rule and importer suite.
- Eight separately built compiler-backed KMP usage cases were exercised, comprising five confirmed regressions and three compatible-use controls. Kotlin ABI identified two of the five regressions; Digester emitted diagnostics for all five and none for the three controls; header diffs changed for the five regressions and one control.
- Conventional Gradle distribution (development version) and standalone CLI execution verified. The 0.1.0 CLI passed saved and live Swift tests, including console color with plain reports. Its local standalone ZIP was independently unpacked, checksum-verified, and executed against actual saved KMP graphs (83 each, BG002 / exit 1 / SemVer 2.0.0).
- The GitHub workflow configurations cover core, CLI, KMP builds, plugin TestKit, benchmark and distribution. Remote workflow status remains unverified. The sandbox cannot resolve GitHub and browser access was unavailable. The normal host is used for push and conventional Gradle execution.
- Remaining research: full symbol inventory, independent compiler and dependency upgrade matrices, and additional third-party tool evaluations. At that milestone, package registry publication still awaited coordinate ownership and authorization.

Reproduce: `./gradlew check :cli:installDist :cli:distZip :benchmarks:runBenchmark`, `./cli/test.sh`, `./scripts/package-dev.sh` and the [benchmark instructions](benchmarks/README.md). See the [feasibility report](docs/feasibility-report.md).

## Release qualification follow-up

The [nine-item checklist](docs/release-checklist.md) records the current release status. The CLI unchanged-observation policy is verified with real frameworks; strict mode and changed provenance still exit 3. Clean standalone packaging passes with isolated HOME, and repeated packaging from the same source produced identical checksums. Four additional actual KMP compiler scenarios and a workaround were measured; all four hardening outcomes matched the direct compiler evidence. There are 31 core checks, 42 labeled model/importer benchmark cases, the original eight actual KMP usage cases and four report-derived pairs. The public plugin ID is now `io.github.dheerajsingam.bridgeguard`; packaged marker and Portal configuration are prepared, pending actual fresh Gradle-host checks and review. The six external dependency scenarios attempted real link tasks and were blocked by the sandbox. At that milestone, remote verification and publication were pending.

## CI failure investigation

The latest pushed hardening commit `fc4cfd6` produced failures in seven verification workflows. Public GitHub run annotations showed that the six external matrix jobs and the feasibility macOS job failed to acquire hosted ARM64 runners; the portable Gradle jobs failed after starting. The developer ran a normal-host Gradle diagnostic and reproduced two compilation errors in the plugin archive configuration: a trailing configuration lambda was passed to the vararg `from` overload. Both archive declarations now pass one list to `from`; an independent Kotlin DSL compile against Gradle 8.14.3 APIs passed. Full host build/publication verification remains pending.

CI now uses the documented macos-26 image with the same Xcode 26.0.1 pin, runs external scenarios in one job to reuse the KMP/SDK cache, and keeps the remaining platform matrix running when another platform fails. Current Node 24 action versions replace deprecated versions. GitHub runner acquisition remains dependent on service capacity. [External workflow failure](https://github.com/dheerajSingam/bridgeguard/actions/runs/51765361826) and [portable build failure](https://github.com/dheerajSingam/bridgeguard/actions/runs/51765361791/job/160029905773).

## Verified CI and external-project measurements

On `bc85cad`, six verification workflows succeeded (core, extraction, CLI, feasibility, external evaluation and release preparation). Both Gradle plugin jobs passed TestKit and fresh local Maven installation. The macOS KMP example failed in Gradle configuration with `Current thread does not hold the state lock for project ':bridgeguard:gradle-plugin'`. The example now depends on the staged versioned Maven publication, exercising the same packaged plugin that was verified by the smoke tests. Full KMP integration still needs a successful CI run on this change. The first Portal validation failed authentication; replacement credentials are being validated.

The external evaluation built twelve KMP umbrella frameworks for six pairs across five published libraries and separately type-checked one unchanged Swift usage per pair. All six unchanged-framework comparisons passed. BridgeGuard contract results agreed with the direct Swift compiler for every pair. One actual regression was confirmed: Okio 3.17.0 → 3.18.0 added a required `includePadding` argument to the exported `ByteString.base64` call. The datetime hypothesis was disproved at the selected usage site. Three changed pairs remained structurally uncertain or potential despite passing their contracts. See [measured CI results](benchmarks/external-projects/ci-results.json) and [reproduction instructions](benchmarks/external-projects/README.md).

## 0.1.0 release — December 27, 2026

- All seven GitHub Actions push verification workflows passed on release commit `4039331657c5e36bba6a15619dda00a383b9eee5`. Both fresh staged plugin installations passed, and the real KMP example passed all five plugin tasks (including unchanged Swift fixtures and baseline preservation). [CI results](https://github.com/dheerajSingam/bridgeguard/actions?query=event%3Apush+branch%3Amain).
- The official Gradle Portal validation first encountered hosted macOS runner capacity, then passed on attempt two. [Validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52081442929/attempts/2).
- GitHub published v0.1.0 with the checked CLI ZIP and SHA256SUMS. The packaging and installation workflow passed on JDK 17. [Release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) and [publication workflow](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083591132).
- The official Gradle Plugin Portal submission succeeded for `io.github.dheerajsingam.bridgeguard:0.1.0`. At submission time, public listing, marker availability and fresh installation still awaited approval. [Submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083788480).

See the [release checklist](docs/release-checklist.md) for the evidence and remaining registry conditions.

## Pre-publicity improvements

- Added release, CI, license and pinned Gradle badges and moved the installation quick start to the top of the README. The Gradle Portal installation snippet was conditional on approval at that time.
- Recorded a 47-second terminal replay from a real BridgeGuard 0.1.0 comparison of two Kotlin/Native XCFrameworks. The live check returned exit 1 after 55.275 seconds, found BG002, confirmed the Swift consumer regression and recommended 2.0.0. The GIF and replay are in [docs/media](docs/media/README.md).
- Prepared the [v0.1.0 release notes](docs/releases/v0.1.0.md) for the published GitHub release.

## Pre-launch qualification — December 28, 2026

- The docs-only commit `0ba11ee` had a feasibility workflow failure because GitHub Actions could not acquire a hosted ARM64 macOS runner; no KMP compiler step ran in that job. The previous release commit had passed all seven workflows. [Failed run and annotations](https://github.com/dheerajSingam/bridgeguard/actions/runs/52088680435).
- Added a five-minute portable sample with the real exported-name baseline/candidate snapshots, saved Swift symbol graphs, Kotlin ABI evidence and Swift source. Its checksum and regenerated ZIP matched. The README's exact post-download commands ran successfully against a local packaged CLI in an isolated home, returning exit 0 for the unchanged comparison and exit 1 for BG002.
- Added the manual [published CLI quick-start workflow](.github/workflows/prelaunch.yml). It downloads the README and published assets on a fresh Ubuntu JDK 17 runner and executes the documented commands without building or checking out BridgeGuard source. Actual public-download verification follows sample publication.
- Added [supported platforms and toolchains](docs/supported-platforms.md), bug and feature issue forms, and prepared three scoped, independently reproduced good-first-issue proposals.
- Gradle Portal submission was accepted for review on December 27. The public marker returned HTTP 404 at that time, before the subsequently reported approval. The clean public plugin installation was still pending.

## Historical pre-launch verification correction — December 29, 2026

Recovered the earlier pre-launch record for commit `5929326`. All seven verification workflows succeeded on that historical commit, including feasibility attempt three. The published README-only CLI quick start succeeded in run [52276820412](https://github.com/dheerajSingam/bridgeguard/actions/runs/52276820412), using the published sample assets and verified checksum. The Plugin Portal marker returned HTTP 404 at that earlier check, before the subsequently reported approval of v0.1.0. Clean public plugin installation remains unverified. These observations concern the historical 0.1.0/pre-launch build. The current development CI runs remain pending. See the [preserved pre-launch record](docs/hardening/historical-prelaunch-status.json).

## Pre-launch hardening — Phase 0 (28 December 2026)

- Audited release commit lineage, extraction, core, CLI, Gradle, resolver, benchmark and CI. See [current-state audit](docs/hardening/phase-0-audit.md).
- 31 existing offline core checks passed using the existing cached Gradle compiler libraries and JBR 21.0.5. Full Gradle startup and clean Portal installation are blocked by local socket restrictions; direct Portal DNS also failed. User reports approval of 0.1.0. Public installation remains unverified.
- Historical real compiler and external evaluation measurements are retained. New measurements will be recorded separately by phase.

## Pre-launch hardening — Phase 1

- Added per-kind live Swift API Digester corroboration while retaining conservative saved-graph coverage, precise identities and explicit unknown findings. Added extraction provenance and reviewed-baseline migration diagnostics; see [detection decision and measurements](docs/hardening/phase-1-detection.md).
- Confirmed on actual Kotlin/Native frameworks: 66-symbol baseline, 67-symbol method addition (BG015 COMPATIBLE / observed exit 0 / strict exit 3), 65-symbol removal (BG001 BREAKING / exit 1). Five direct declaration kinds were corroborated on each. Unchanged observed exit 0 and strict exit 3.
- Added directional nullability rules, preserved potential type changes until compiler evidence, and guarded against false removal conclusions when a different compiler ID exposes the same observed Swift signature. Confirmed policy checks now always fail exit 1; explicit report-only task keeps its behavior.
- Executed core suite (38 checks), Swift extractor suite (six groups), compiler extractor suite (two groups) and direct JUnit policy suite (four tests). Actual direct-native matrix build and Swift compilation completed; full replay and additional integration testing follow. Full Gradle startup/TestKit remains blocked on sandbox sockets.

## Pre-launch hardening — Phase 2

- Combined approved-snapshot comparison and configured Swift contracts in `bridgeGuardCheck`. Without historical artifacts the candidate is type-checked and the result remains inconclusive. Added per-side dependency artifacts, framework/module/include paths, compiler arguments and optional Kotlin compiler provenance. `bridgeGuardReport` retains structural report-only behavior.
- Verified actual static and dynamic two-slice XCFrameworks (simulator and device) and genuine cinterop dependency: static→dynamic unchanged check exit 0, version with method removed exit 1, configured dependency exit 0, missing candidate dependency exit 2 / `MISSING_DEPENDENCIES`. See [reproduction](fixtures/hardening-artifacts/README.md) and [observations](fixtures/hardening-artifacts/observations.json).
- Phase 1 complete offline CLI regression suite passed. Phase 2 compiler and consumer suites passed (three and ten groups, respectively); combined compare was verified against actual KMP artifacts, including unavailable history and two diagnostics found during the matrix replay. Gradle Java and TestKit sources compiled, four standalone JUnit policy checks passed. Runtime Gradle/TestKit and public/staged plugin installation remain blocked before configuration by the sandbox UDP bind restriction.
- Added isolated [published 0.1.0 KMP sample](examples/public-kmp/README.md), fresh public-install script and manual CI job. Set current build identity to `0.2.0-dev` so staged/local packages cannot be mistaken for the published release. Expanded staged macOS CI to assert combined contracts, compatible addition, confirmed regression, configuration-cache reuse and baseline preservation; these remote checks await execution. The existing public release is untouched.

## Pre-launch hardening — Phase 3 (29 December 2026)

- Built 25 independently mutated, authored Kotlin/Native static framework candidates across three baseline builds and verified unchanged Swift source patterns; 19 cases contained failing usages and six passed all tested usages. The current `0.2.0-dev` pinned build (`b8178c2`) replayed all 25 actual pairs: 19 confirmed compile regressions/exit 1, four accepted observed results/exit 0, two passing contracts with potential structural findings/exit 3. All 25 selected compiler outcomes matched. [Detailed matrix](docs/hardening/compatibility-matrix.md).
- Two original consumer-diagnostic gaps (renamed declaration and nil argument incompatibility) were reproduced, corrected and rechecked. Kotlin overload export disambiguation disproved two initial ambiguity hypotheses. Separate real Objective-C importer overload control confirmed actual Swift ambiguity while the typed usage passed; BridgeGuard returned 1 and 3 respectively.
- Real saved graph omission, actual deployment target mismatch and controlled Swift version mismatch yielded inconclusive migration/coverage reports. A Swift 6.1 live import attempt with iOS SDK 26.2 failed in Apple headers; no successful cross-version live comparison is claimed.
- Current model suite 42/42 expected classification matches, including authored and captured cases, separately measured engine timing. Real 25-case Native `klib dump-abi` comparisons succeeded; actual Gradle ABI matrix baseline update blocked before configuration. The historical Gradle ABI results remain separate.
- Expanded external evaluation runner with opt-in additional usage probes and experimental Ktor pair. Two portable runner tests passed. Fourteen real external link attempts failed before configuration due the socket restriction; Maven/Portal DNS also failed. No new external-library compatibility observations are claimed. The previous six successfully observed pairs remain available.
- Expanded CI verification to run the actual matrix, ABI checks, dependency and artifact qualification, full CLI and sample verification. All nine workflow YAML files and embedded shell blocks parsed successfully. Local full CLI, actual six-case artifact qualification and portable sample checks passed. Remote workflows await push and execution. [CI verification](docs/hardening/ci-verification.md).

## Pre-launch hardening — Phase 4 (29 December 2026)

- Rewrote the [README](README.md) around published-version onboarding and the real Kotlin ABI/Swift regression demo; preserved the exact previously verified public quick-start command block. Added [tool comparison](docs/tool-comparison.md), version-specific CLI/Gradle guidance, supported configurations, migration and troubleshooting, contributor instructions and development changelog.
- Corrected independent-label wording and benchmark scope without replacing measured historical results. The recovered [historical normal-host record](docs/hardening/historical-prelaunch-status.json) confirms all seven 5929326 workflows and the published CLI quick-start run passed before Portal approval. The hardened version still requires fresh hosted CI and public/staged Gradle installation.
- Reviewed existing 0.1.0 GIF and terminal replay, retained their historical version label and documented current output differences. All edited relative documentation links and Gradle DSL examples checked; repository diff whitespace checks passed.

## Pre-launch hardening — Phase 5 (29 December 2026)

- Final source qualification (07e5344) passed the offline core 38, artifact resolver 24, Swift graph extractor six, compiler extractor three, consumer testing ten groups, 14 Python tests, direct Gradle Java/TestKit compilation and policy JUnit 4/4. The final model run matched all 42 expected classifications (18.12 ms engine-only). The full packaged CLI regression suite passed all 11 groups.
- Built the offline `0.2.0-dev` CLI ZIP twice, byte-identical SHA-256 `bd40ddcffef3fdb55bcd9beea6dfd48d60240a4886542b5406edd9dc6b17e66f`; checked the archive, expected runtime dependencies, class-file target Java 17, license and notices. Isolated JBR21 clean install and portable sample tests passed. README's prior published quick-start CI passed; current public download blocked by DNS, exact post-download commands with local archive/sample passed.
- Final normal Gradle build, runtime TestKit, staged publication and clean public Portal attempts all failed before task configuration on sandbox socket restrictions. Direct marker DNS lookup failed. Current hosted CI remains pending. [Final qualification results](docs/hardening/final-qualification-results.json).
- Proposed next version `0.2.0` after qualification, with [draft release notes](docs/releases/v0.2.0-draft.md) and [Slack draft](docs/releases/soft-launch-draft.md). [Final readiness assessment](docs/hardening/final-readiness.md) marks each requirement and the remaining gates. Current decision is NO-GO for hardened release pending normal-host/CI verification and maintainer approval. No release or announcement published.
- The requested `git push origin main` was attempted after committing all six phases. It returned exit 128 because `github.com` could not be resolved. The final commits remain local and the working tree is clean; hosted CI cannot start until they are pushed from a network-enabled host.

## Final release qualification follow-up — 29 December 2026

- `79cbab7` was pushed to `main`. Live hosted evidence confirms core, both CLI platforms, release preparation, Ubuntu Gradle TestKit and staging, full native ABI feasibility, and regular and expanded external evaluation succeeded. Downloaded artifacts passed ZIP integrity and the hosted development CLI checksum matched. The published README-only quick-start job also passed.
- Four workflows failed with cancelled Apple jobs, no assigned runner and no failed test step: Swift extraction, Gradle integration, default native feasibility, and published plugin installation. These jobs need a runner-allocation retry. Public Portal marker POM returned HTTP 200; isolated installation remains outstanding. [Hosted evidence](docs/hardening/hosted-qualification-79cbab7.json).
- The full native run measured all 25 authored Kotlin ABI cases and selected Swift usages with Xcode 26.0.1. It reproduced 19 compiler-confirmed breaks, four passing checks and two potential exit-3 outcomes. The expanded external run observed seven pairs across six projects and 12 additional Swift usages, including Ktor. The Okio regression remained compiler-confirmed. [External evidence](benchmarks/external-projects/README.md).
- Reviewed [PRs #4 and #5](docs/hardening/external-pr-review.md) and ran their targeted regressions in isolated scratch copies. No PR merge or publication was performed.
- Prepared source version `0.2.0`, the changelog and [release notes](docs/releases/v0.2.0.md). The local final-version ZIP is 2,452,538 bytes, SHA-256 `d2af3e7e6d2268ec3d9d67a2e20d0549d1b468b1b8c324e599ec36a0d3c597d4`. Clean JBR21 install and the full CLI regression script passed. The exact final commit needs hosted verification and Portal validate-only before approval. [Release checklist](docs/release-checklist.md).

## Final-version hosted qualification — 30 December 2026

- Candidate `e9dbfe28ea1c9269d3a55025f2bc7a92fad4f1b0` is on `main`. All seven exact-commit GitHub Actions push workflows, the isolated published installation workflow and the official Portal validate-only workflow succeeded. Runner-allocation retries were necessary for Swift extraction, native feasibility, public installation and Portal validation; the failed attempts had no assigned runner or failed test steps. [Exact-commit evidence](docs/hardening/hosted-qualification-e9dbfe2.json).
- The hosted final CLI ZIP passed JDK 17 clean installation, archive and checksum checks, license and notices review, and a separate local clean install and version-adjusted README replay. SHA-256 `dfbcc241c28e407483aefe25688ada525df683b5f4b4af519226b13dec66bed7`.
- Apple Gradle TestKit, staged installation, real KMP integration, configuration cache, integrated Swift contracts, compatible addition and confirmed regression all passed. The final native replay matched 25/25 selected compiler outcomes; the regular six-pair external evaluation reproduced the Okio regression. The prior expanded seven-pair evaluation and full 25-case ABI check remain separate evidence.
- Public 0.1.0 Plugin Portal resolution and README quick start passed. Official 0.2.0 Portal validation succeeded with submission skipped. GO for publication subject to explicit maintainer approval. Public 0.2.0 installation and final public-testing decision follow availability. [Release qualification checklist](docs/release-checklist.md).

## Approved 0.2.0 publication — 30 December 2026

- Maintainer approved both publications. [GitHub v0.2.0](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.2.0) published the exact qualified commit in [run 52721157557](https://github.com/dheerajSingam/bridgeguard/actions/runs/52721157557). The release asset is the checked 2,534,124-byte CLI distribution with identical SHA-256 `dfbcc241c28e407483aefe25688ada525df683b5f4b4af519226b13dec66bed7` and accompanying SHA256SUMS.
- The matching [Gradle Portal submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52721539791) succeeded after staging, validation and verification of the matching published GitHub release. Public Plugin Portal availability and a clean 0.2.0 install are pending verification.

## Published 0.2.0 installation and final decision — 30 December 2026

- The public 0.2.0 CLI ZIP and SHA256SUMS downloaded successfully and matched the qualified release. The captured sample downloaded from the original 0.1.0 release; the updated README post-download commands passed in an isolated home.
- The public Gradle marker and plugin resolved from a new Gradle user home using public repositories. The real KMP sample linked an ARM64 simulator framework, approved a baseline, passed unchanged and compatible addition checks (exit 0 with passing Swift contracts), reused the configuration cache, and failed the exported rename with BG002 and a confirmed Swift error (Gradle exit 1, candidate Swift exit 1). The approved snapshot was byte-identical.
- Public plugin JAR integrity, license and notices verified. Updated published-version onboarding, public sample and published-install workflow. The original immutable portable sample was retained and its reproducible checksum passed. [Final evidence](docs/hardening/hosted-qualification-e9dbfe2.json).
- **GO for public testing** within documented platform and usage coverage. Both external PRs remain unmerged. No community announcements were drafted or posted during final qualification.

## v0.2.2 final qualification and publication — 1 January 2027

- Corrected candidate `84b56e3c65e6e0b0f8421f3e7c407839abdaf5cb` passed all ten exact-commit hosted workflows, including the live 17-case audit and 31 mixed cohort, 25 prior native cases, 18 original Gradle safety checks, 14 artifact checks, expanded external evaluation and Portal validate-only. [Final evidence](docs/hardening/v0.2.2-hosted-qualification.md).
- Maintainer approved publication. GitHub and Gradle Portal workflows succeeded, and the public ZIP was byte-identical to the qualified archive, SHA-256 `b2d632a398a26dc433acd9f1cf2bafe158039e60135689ddab3d9fc38d2c24e2`. Actual clean public CLI and Gradle plugin installation passed, including baseline and cache reuse, passing compatible addition, failing compiler-confirmed rename, and preserved baseline. [Publication evidence](docs/hardening/v0.2.2-publication.json).
- **Published artifacts verified.** Xcode 27.x, Kotlin 2.5.0 and Gradle 9.9.4 remain unverified; SKIE and direct Swift export remain outside verified scope. PRs #4 and #5 remain open with conflicts and repository settings are unchanged. No community announcements were made.

## v0.2.2 independent public pre-launch verification — 1 January 2027

- Refreshed the actual 0.2.2 demo and verified current README commands in local bash/zsh and the [updated hosted public-install workflow](https://github.com/dheerajSingam/bridgeguard/actions/runs/53190242815). Both hosted jobs passed, including the new fresh-project `ParcelAuditKit` KMP integration. [Direct Swift and Gradle evidence](docs/hardening/v0.2.2-independent-public-kmp.json).
- Independent unchanged and addition checks passed (0); removal and overload changes failed (1) with confirmed compiler incompatibility. Separate actual Objective-C nil ambiguity returned FAIL/1, typed usage returned REVIEW/3, harness exit 0. The actual public CLI explicit copied-baseline update, error messages and help aliases succeeded as expected.
- **GO for experimental public testing within measured scope.** The exact release and current public verification passed. Repeat CI on the documentation/test commit has two failures pending job-level classification and two longer repeat workflows still running at the latest observation. No repository settings, external PRs or community messages changed.
