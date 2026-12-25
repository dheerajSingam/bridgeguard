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

- 42 independently labeled model/importer cases executed, 42 matched. The benchmark includes 40 authored model fixtures and two real compiler fixtures; it measures the finite suite only.
- Eight compiler-backed KMP usage cases were independently exercised: five confirmed regressions and three compatible-use controls. Kotlin ABI identified two of the five regressions; Digester emitted diagnostics for all five and none for the three controls; header diffs changed for the five regressions and one control.
- Conventional Gradle distribution (development version) and standalone CLI execution verified. The 0.1.0 CLI passed saved and live Swift tests, including console color with plain reports. Its local standalone ZIP was independently unpacked, checksum-verified, and executed against actual saved KMP graphs (83 each, BG002 / exit 1 / SemVer 2.0.0).
- The GitHub workflow configurations cover core, CLI, KMP builds, plugin TestKit, benchmark and distribution. Remote workflow status remains unverified. The sandbox cannot resolve GitHub and browser access was unavailable. The normal host is used for push and conventional Gradle execution.
- Remaining research: full symbol inventory, independent compiler and dependency upgrade matrices, and additional third-party tool evaluations. Package registry publication remains pending coordinate ownership and authorization.

Reproduce: `./gradlew check :cli:installDist :cli:distZip :benchmarks:runBenchmark`, `./cli/test.sh`, `./scripts/package-dev.sh` and the [benchmark instructions](benchmarks/README.md). See the [feasibility report](docs/feasibility-report.md).

## Release qualification follow-up

The [nine-item checklist](docs/release-checklist.md) records the current release status. The CLI unchanged-observation policy is verified with real frameworks; strict mode and changed provenance still exit 3. Clean standalone packaging passes with isolated HOME, and repeated packaging from the same source produced identical checksums. Four additional actual KMP compiler scenarios and a workaround were measured; all four hardening outcomes matched the direct compiler evidence. There are 31 core checks, 42 labeled model/importer benchmark cases, the original eight actual KMP usage cases and four report-derived pairs. The public plugin ID is now `io.github.dheerajsingam.bridgeguard`; packaged marker and Portal configuration are prepared, pending actual fresh Gradle-host checks and review. The six external dependency scenarios attempted real link tasks and were blocked by the sandbox. Remote verification and publication are pending.
