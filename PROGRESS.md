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

Implemented snapshot, compare, check and doctor, with JSON, Markdown and console reports, SemVer recommendations and exit codes 0–3. Offline compilation and live Swift importer verification passed. A development distribution is available through the packaging script. Conventional Gradle distribution execution is pending normal-host verification.

## Phase 4 — Gradle plugin and CI

Verified conventional Gradle check, distribution and benchmark on macOS; all three TestKit tests passed, including configuration-cache reuse, stale producer rejection and baseline protection. The included KMP example linked its real simulator framework, extracted 83 declarations and explicitly updated the baseline. Both host commands returned 0. CI configured for Linux and macOS; remote runs remain unverified. See fixtures/feasibility/evidence/gradle-plugin-verification.
