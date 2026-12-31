# Architecture

BridgeGuard separates deterministic, platform-independent API comparison from Apple compiler integration. The current published version is `0.2.1`. The [published 0.1.0 release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) uses the same snapshot foundation and initially relied on provisional Swift symbol graph coverage.

| Module | Responsibility |
| --- | --- |
| `artifact-resolver` | Resolve framework public module maps and headers or select an XCFramework slice from its metadata. |
| `core` | Normalize schema-version-1 snapshots, compare observed API fields using rules BG001–BG015, and provide semantic version guidance. |
| `extractors/swift` | Normalize Swift compiler symbol graphs and corroborate supported direct Objective-C inventories against live Swift API Digester output. |
| `extractors/compiler` | Invoke the Xcode tools with the selected simulator SDK, target, search paths and isolated module cache. Record extraction provenance. |
| `consumer-testing` | Type-check unchanged Swift fixtures against provided artifacts and record compiler diagnostics and their attribution. |
| `cli` | Snapshot, compare, check and doctor commands. JSON, Markdown and console reporting, exit codes and policy decisions. |
| `gradle-plugin` | KMP producer integration, explicit approved baseline management, structural and configured consumer checks, and CI task results. |
| `benchmarks` | Reproducible authored model cases, captured importer results, real Kotlin/Native mutation experiments, issue reproductions and external library evaluations. |

## Data flow

1. Resolve the requested framework and dependency artifacts for ARM64 iOS simulator. Live extraction produces compiler symbol graphs and, where supported, a second declaration inventory from Swift API Digester.
2. Normalize compiler identities, Swift-facing signature fields, extraction provenance and declaration-kind and owner-scope coverage into a deterministic JSON snapshot. Saved symbol graphs can also be normalized offline with explicitly incomplete inventory coverage.
3. Compare a current snapshot with an explicitly approved baseline. Findings distinguish confirmed breaking changes, potential breaking changes, compatible additions and insufficient evidence. Provenance mismatches retain reliable declaration comparisons and attach reviewed migration guidance.
4. If configured, type-check unchanged Swift sources against both framework artifacts. With only the current framework, the compiler evidence remains useful and regression attribution is inconclusive.
5. Combine structural and contract results in the report. Confirmed breaks fail the check. The observed-coverage policy can accept particular unchanged observations or corroborated ordinary additions while retaining coverage warnings. The strict policy requires complete evidence for a compatible structural verdict.

## Extraction decision

The extractor uses symbol graphs for stable declaration identity, signatures, relationships and deterministic normalization. A matching format-8 Digester inventory corroborates scoped direct Objective-C classes, protocols, methods, initializers and properties on the measured toolchain. Exact matching uses compiler USRs, owners, imported Swift names and public header origin. Nested owner identities and distinct async/completion projections remain separate. Inherited constructors and unsupported Swift projections require separate evidence. Saved and header-only graphs retain provisional coverage, as do live runs with incompatible compiler options, unsupported Digester formats or mismatched inventories.

This preserves the existing baseline and comparison model while reducing ambiguous removals and additions for verified direct declarations. Swift API Digester also has its own structural diagnosis capability, and the benchmark compares its actual outputs alongside BridgeGuard and unchanged Swift usage. Digester's diagnosis output can contain breakage diagnostics even with a successful exit code. BridgeGuard uses structured inventory agreement and its explicit rules to determine its structural verdict.

See [extractor design](extractor-design.md), [compatibility rules](compatibility-rules.md), [feasibility evidence](feasibility-report.md) and the [real-framework hardening matrix](../benchmarks/hardening/README.md). The portable core and saved-snapshot workflow can run on non-Apple hosts, while live source-import comparisons require the supported Xcode environment. Consumer type-checking covers the supplied source usage. Binary, linking, runtime and behavioral compatibility require additional verification.
