# Phase 0 progress

- Verified actual five independent Kotlin/Native mutation scenarios with unchanged Swift source.
- Reproduced three Kotlin ABI gaps (identical JVM/KLib dumps and successful `checkKotlinAbi`).
- Verified structured symbol graph, Clang AST, Swift API Digester and raw header changes, including actual exported rename identity.
- Captured compiler diagnostics, commands, toolchain information and measured results.
- Implemented portable artifact-resolution foundation and tests.
- Prepared macOS feasibility CI; remote execution remains pending.

The development CLI, Gradle plugin and broader benchmark qualification remain separate milestones. See [technical report](docs/feasibility-report.md).
