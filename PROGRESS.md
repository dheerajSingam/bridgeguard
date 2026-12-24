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
