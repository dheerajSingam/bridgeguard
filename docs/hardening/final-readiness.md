# Pre-launch hardening — final readiness assessment

**Qualification follow-up:** the original assessment below records the local `0.2.0-dev` snapshot. See the [updated release checklist](../release-checklist.md) and [actual hosted evidence](hosted-qualification-79cbab7.json) for the successful development-commit workflows. The [final-version hosted qualification](hosted-qualification-e9dbfe2.json) and [current release checklist](../release-checklist.md) supersede the historical decision below.

## Decision

**NO-GO for publishing the hardened version.** Recommend `0.2.0` after the remaining critical qualification gates are satisfied. The current source and offline local distribution identify as `0.2.0-dev`. The version represents new detection behavior, normal Gradle contract integration, provenance requiring reviewed baseline migration, and a stricter confirmed-break failure policy. The public 0.1.0 release and Portal submission are preserved. The maintainer reports Portal approval; a fresh public installation is still unverified.

Local evidence supports the bounded Swift-facing behavior documented here. The environment blocked Gradle startup (local UDP socket) and public DNS resolution. This prevents qualifying fresh public/staged Gradle consumption, executing TestKit and the conventional Gradle distribution build, rerunning external library upgrades, or obtaining new hosted CI conclusions. The proposed release and Slack draft require approval after these gates. The requested `git push origin main` also failed with exit 128 (`Could not resolve host: github.com`); completed phase commits are local.

## Outcomes by phase

| Phase | Status | Summary and evidence |
| --- | --- | --- |
| 0 — audit | PARTIALLY COMPLETED | Inspected the original checkout and prior chat evidence and reproduced detection/policy gaps. Public plugin resolution blocked by local socket/DNS. [Audit](phase-0-audit.md). |
| 1 — correctness | PARTIALLY COMPLETED | Live corroborated inventories, directional rules, provenance, compiler diagnostics and confirmed-break policy implemented and verified in local suites and 25 actual KMP comparisons. Actual Gradle TestKit and broader toolchain/default implementation combinations remain unverified. [Architectural decision](phase-1-detection.md). |
| 2 — Gradle/CI integration | PARTIALLY COMPLETED | Integrated contract/structural checks and dependency config, actual framework and XCFramework qualification. Runtime Gradle and clean public/staged installation blocked. [Integration evidence](phase-2-integration.md). |
| 3 — real-world evidence | PARTIALLY COMPLETED | 25 genuine authored KMP version pairs replayed with current CLI, separate actual Objective-C ambiguity and cinterop cases, historical six external pairs retained. New external and actual Gradle ABI experiments and remote CI blocked. [Matrix](compatibility-matrix.md) · [External results](../../benchmarks/external-projects/README.md) · [CI](ci-verification.md). |
| 4 — positioning/docs | PARTIALLY COMPLETED | Concise README, version-specific onboarding, scope, methodology and tool comparison updated. Public GitHub release remains immutable; current clean Portal verification is blocked. [README](../../README.md) · [Tool comparison](../tool-comparison.md). |
| 5 — release readiness | PARTIALLY COMPLETED | Offline qualification, reproducible CLI package, draft release notes and announcement prepared. Runtime Gradle/current hosted CI and fresh public registry verification still gate release. |

## Confirmed defects corrected

- Live symbol graph extraction formerly left `completeKinds` empty, making actual ordinary additions and disappearances unresolved. Cross-checked direct public-header declaration inventories now establish scoped absence/addition where evidence matches. Saved graphs, incomplete or unsupported inventories remain inconclusive.
- External Swift labels previously came from internal parameter names; canonical Swift titles now supply actual labels. Equivalent observed Swift signatures with changed compiler identities cannot falsely establish a removal.
- Known nullability changes were all potential. Directional rules now confirm relevant narrowing/widening where supported; reverse directions and type equivalence remain potential when consumer context matters.
- Extraction provenance mismatch lacked actionable diagnostics. Swift, SDK, Xcode, deployment target, parser version, extraction/inventory mechanism and supplied Kotlin version are recorded and mismatches advise reviewed migration.
- Gradle allowed `failOnBreakingChanges=false` to suppress exit 1. Verification now always rejects confirmed breaks; report-only mode remains explicit. An allowed exit 3 retains its potential/inconclusive result and a policy warning.
- `bridgeGuardCheck` previously omitted configured Swift fixtures. It now emits a combined structural/consumer report, with explicitly inconclusive candidate-only mode when history is unavailable. Dependency path and compiler arguments are exposed per version.
- Actual Swift rename and `nil` argument failure diagnostics were previously inconclusive despite attributable baseline-to-candidate compiler changes. Both were corrected and retested on the entire 25-case current CLI replay.
- Misleading independent-label phrasing and dated Portal instructions were corrected in repository documentation, retaining measured historical results and version-specific workflows.

## Detailed requirement status

### Phase 0

| Requirement | Status | Evidence / blocker |
| --- | --- | --- |
| 0.1 inspect implementation, models, contracts, Gradle, resolver, CLI, benchmarks, CI | COMPLETED | Reviewed existing repository, prior thread and historical normal-host evidence. |
| 0.2 reproduce reported detection issues | COMPLETED | Published 0.1.0 live/captured actual framework snapshots reproduced additions/removals and ordinary changes; policy harness reproduced suppression. |
| 0.3 establish current behavior across the listed mutation, dependency, toolchain and coverage cases | PARTIALLY COMPLETED | Audited historical outcomes and direct reproduction; later phase matrix expanded actual cases. Successful two-different-Swift-version live import was unavailable. |
| 0.4 public Portal download with clean project and home | BLOCKED | Gradle before dependency resolution failed socket initialization, direct marker DNS failed; user reports approval. |
| 0.5 audit with defects, existing capabilities/coverage, risks and changes | COMPLETED | [Audit](phase-0-audit.md) and [historical pre-launch record](historical-prelaunch-status.json). |

### Phase 1

| Requirement | Status | Evidence / blocker |
| --- | --- | --- |
| 1.1 API additions and removals including classes, methods, properties, requirements | COMPLETED | Live dual inventory agrees for five direct declaration kinds on all 25 current pairs; confirmed additions/removals, observed exit0 vs strict exit3, unresolved disappearance exit3. No global completeness claim. |
| 1.2 compare and evaluate Digester, integrate where supported | COMPLETED | Actual historical and current classifier/diagnostic results, per-kind corroboration, inherited/projection limitations; cache timings scoped. Both compiler tools share importer. |
| 1.3 required protocol additions, optional/default behavior | PARTIALLY COMPLETED | Actual added Kotlin abstract and default-body member both imported as required; unchanged Swift conformer fails. Extension control passes; optional requirement rule covered by model tests. No successful actual KMP optional or usable Swift default-implementation test. |
| 1.4 ordinary Kotlin/Swift-facing renames and unchanged Swift API | COMPLETED | Actual function/class/property renames, ObjCName rename and Kotlin rename preserving Swift exported name. Identity-disjoint additions/removals remain separate. |
| 1.5 type and nullability classification | COMPLETED | Actual return/parameter/property/generic/collection and four directional nullability cases; alternate Swift usages and explicit potential/confirmed distinction. |
| 1.6 failure policies and regression tests | PARTIALLY COMPLETED | Confirmed exit1 precedence, relaxed exit3 warning, strict/observed proofs and direct JUnit four tests pass. Runtime Gradle TestKit blocked. |
| 1.7 extraction provenance and mismatches | PARTIALLY COMPLETED | Actual deployment mismatch and controlled Swift-version mismatch correctly flagged with migration. Real Swift 6.1 attempt could not import new SDK; no two-successful-version comparison. Kotlin version supplied where known; default frameworks do not reliably encode it. |
| Phase 1 acceptance and regression | PARTIALLY COMPLETED | All local core/extractor/consumer/CLI tests and actual current 25-case matrix pass. Full normal Gradle suite remains unavailable. |

### Phase 2

| Requirement | Status | Evidence / blocker |
| --- | --- | --- |
| 2.1 integrate Swift contracts into bridgeGuardCheck | PARTIALLY COMPLETED | Combined snapshot/artifact CLI verified against real KMP sources, unavailable history and confirmed regression, Java/TestKit sources compile. Normal Gradle task execution and configuration-cache reuse await hosted/new Gradle run. Failed dump stops Gradle compare before producing a fresh combined report. |
| 2.2 dependency search paths and compiler args | PARTIALLY COMPLETED | Actual cinterop framework with foreign Objective-C type passed configured and failed missing dependency explicitly. Per-side Gradle wiring compiled but runtime blocked; custom include/args tested in direct compiler/CLI suites. |
| 2.3 actual XCFramework support | COMPLETED | Real static/dynamic two-slice artifacts, ARM64 simulator selection, public modules, missing/malformed slice and real method-removal version check plus configured/missing cinterop dependency. Device slice built for selection only. |
| 2.4 isolated public and staged plugin installation | BLOCKED | Created isolated example and scripts, tried fresh public and development stage; runtime blocked before resolution/publication. No newly staged remote artifact. |
| Phase 2 acceptance | PARTIALLY COMPLETED | Source and compiler checks verified; new user installation and integrated Gradle end-to-end CI still require runtime execution. |

### Phase 3

| Requirement | Status | Evidence / blocker |
| --- | --- | --- |
| 3.1 comprehensive real-framework matrix and Kotlin ABI/Digester/compiler evidence | PARTIALLY COMPLETED | 25 actual Kotlin/Native mutation pairs plus real cinterop dependency and saved-graph/provenance probes. Native KLib ABI dump comparisons measured for all; actual Gradle ABI baseline startup blocked. Kotlin overload ambiguity hypotheses disproved by exporter disambiguation. Separate genuine Objective-C overload ambiguity confirmed. Successful cross-Swift-version live comparison blocked. [Full table](compatibility-matrix.md). |
| 3.2 broaden external library evaluation including a substantial library | PARTIALLY COMPLETED | Historical five open-source projects/six version pairs successfully built, largest observed datetime export 1095 symbols, one confirmed Okio Swift regression, narrow use sites. Added independent additional probes and Ktor candidate; all 14 fresh link attempts failed before configuration, no newly observed third-party pair. |
| 3.3 measure detection performance and separate cohorts | COMPLETED | Current authored/captured model and real framework usage metrics, original KMP, separate Objective-C, report-derived and historical external cohorts; counts, abstentions, timings and limitations reported. |
| 3.4 expand CI verification | PARTIALLY COMPLETED | Configured current workflows for all relevant checks, parsed nine YAML files and shell scripts; direct local scripts executed, current hosted runs blocked pending push/CI. |
| Phase 3 acceptance | PARTIALLY COMPLETED | Reproducible actual KMP/compiler evidence for major claims; additional third-party and runtime CI evidence remains outstanding. |

### Phase 4

| Requirement | Status | Evidence / blocker |
| --- | --- | --- |
| 4.1 product positioning | COMPLETED | README uses the requested positioning and complement to Kotlin ABI validation with explicit support boundaries. |
| 4.2 concise README, demo, quick starts, CI, limitations and links | COMPLETED | Restructured README and moved detail into linked documentation. Exact published quick-start block preserved; existing evidence retained. |
| 4.3 benchmark claim audit | PARTIALLY COMPLETED | Repository README, historical release notes, benchmark and external methodology corrected. Published 0.1.0 release itself remains immutable; fresh external site/registry access blocked. No separate project website or tracked promotional content. |
| 4.4 tool comparison | COMPLETED | [Comparison](../tool-comparison.md) grounded in Kotlin documentation, Swift source and observed experiments, including broader Digester evidence and its limitations. |
| 4.5 public Portal instructions | PARTIALLY COMPLETED | Versioned public listing and installation snippet, updated onboarding, staged contributor instructions; user reports approval, clean public test blocked. |
| 4.6 review documentation | COMPLETED | Getting Started, CLI/Gradle, supported platforms, troubleshooting, rules, methodology, architecture, contributing, changelog, progress, release checklist updated. Relative links and Gradle DSL checked. |
| Phase 4 acceptance | PARTIALLY COMPLETED | Repository documentation and honest benchmark/competitor positioning complete; public plugin installation verification still blocked. |

### Phase 5

| Requirement | Status | Evidence / blocker |
| --- | --- | --- |
| 5.1 complete regression test suite | PARTIALLY COMPLETED | Offline JVM/compiler suites, policy JUnit, full CLI script and Python tests pass; normal Gradle check and actual TestKit runtime block on socket. |
| 5.2 run relevant CI workflows | BLOCKED | Historical release/pre-launch all seven passed; nine current workflow files and shell syntax verified. New remote workflow execution awaits successful push and host. |
| 5.3 clean CLI distribution | PARTIALLY COMPLETED | Local 0.2.0-dev ZIP repeatedly byte-identical, clean HOME and cwd passed with JBR21; class target Java 17 verified. Conventional Gradle ZIP and current JDK17 execution await normal host/CI. |
| 5.4 exact README quick start | PARTIALLY COMPLETED | Exact command block passed on historical published fresh run 52276820412. Current direct download failed with DNS; unchanged post-download commands passed with local 0.1.0 archive and tracked sample checksums. |
| 5.5 updated plugin in isolated KMP | BLOCKED | Staged publication/runtime installation blocked by local socket before task configuration. |
| 5.6 successful/failing checks | COMPLETED | Actual CLI and compiler comparisons produced expected exit 0/1/2/3, reviewed combined reports and failure policy JUnit. Gradle integration runtime is tracked separately above. |
| 5.7 reports, exit codes and configurations | COMPLETED | Verified structural/overall/contract evidence, accepted-inconclusive flags and documented exit codes on local CLI; direct policy tests passed. |
| 5.8 demo GIF review | COMPLETED | Inspected 47-second, 15-frame recording at 1240×712. Clearly labeled 0.1.0 and reproduces the same BG002 and source failure. Retained historical GIF; documented output additions in development. |
| 5.9 artifacts, checksum, license/notices | PARTIALLY COMPLETED | Offline ZIP reviewed, SHA256 repeat matched, license and notices identical, expected runtime JARs present. Conventional staged plugin artifacts await Gradle publication. |
| 5.10 recommended version | COMPLETED | `0.2.0` for behavior/configuration changes and added capability; keep development version until approved. |
| 5.11 release notes | COMPLETED | [Draft](../releases/v0.2.0-draft.md). |
| 5.12 soft-launch message | COMPLETED | [Kotlin Slack draft](../releases/soft-launch-draft.md). |
| 5.13 final go/no-go assessment | COMPLETED | This document and [release checklist](../release-checklist.md). |
| Release publication and Slack send | NOT APPLICABLE | Requested draft and approval only. |
| Push completed phase commits | BLOCKED | `git push origin main` attempted; GitHub DNS failed (exit 128). Remote branch has not been updated. |

## Final local test and artifact evidence

[Machine-readable qualification results](final-qualification-results.json) record the final source SHA, toolchain, actual commands and exits.

| Final run | Observed result |
| --- | --- |
| Core | 38 checks, exit 0. |
| Artifact resolver | 24 checks, exit 0. |
| Swift graph extractor | Six groups, exit 0. |
| Live compiler extractor | Three groups, exit 0. |
| Swift consumer contracts | Ten groups, exit 0. |
| Python evidence/preparation/external runner tests | 14 tests, exit 0. |
| Gradle Java and TestKit compilation | Exit 0; direct JUnit policy tests 4/4 passed. |
| Final model benchmark | 42/42 expected labels, seven potential and eight inconclusive, 18.12 ms engine-only in this run. |
| Packaged CLI regression script | All 11 portable and live test groups passed, exit 0. |
| Clean install and portable sample | Exit 0, isolated working directory/HOME and JBR21. The tracked sample checksum and deterministic regeneration passed. |
| Exact README | Historical public run 52276820412 passed; new public download exit 6 (DNS); local historical package and sample post-download commands exit 0. |
| Conventional Gradle check, TestKit, staged and fresh public resolution | Each exits 1 before configuration with `FileLockContentionHandler` / socket policy failure. Public marker request exits 6 due DNS. |
| Current CI syntax | All nine workflow YAML files and configured shell commands checked; hosted execution blocked. |

The local file `dist/bridgeguard-0.2.0-dev.zip` is 2,452,615 bytes. Two independent local packaging executions yielded identical SHA-256 `bd40ddcffef3fdb55bcd9beea6dfd48d60240a4886542b5406edd9dc6b17e66f`, verified against its checksum file. The archive integrity, executable launcher, repository license and third-party notices, expected four runtime JARs and Java 17 class-file version (61) were checked. Runtime clean installation on this host used JBR 21.0.5. Fresh JDK 17 execution of this development build and the conventional Gradle distribution remain hosted CI gates.

## Essential open gates

1. Fresh public 0.1.0 installation from the Plugin Portal, with verified real sample framework, report and policy results.
2. New development staged publication, real KMP `bridgeGuardCheck` integrated contracts/configuration-cache, full TestKit and conventional distribution on normal Gradle host.
3. Push the hardened commit and run all required GitHub workflows for that exact SHA; inspect results before setting a final version.
4. Obtain maintainer release authorization after the above gates. Do not dispatch publication or send the announcement before approval.

External breadth and successful cross-toolchain live comparison remain clearly documented evidence limits. Keep them scoped in positioning and future experiments.
