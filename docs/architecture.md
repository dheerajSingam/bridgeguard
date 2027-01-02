# Architecture

BridgeGuard separates deterministic, platform-independent API comparison from Apple compiler integration. The current published version is `0.2.2`. See the [qualification report](hardening/v0.2.2-readiness.md) for measured coverage and limitations. The [published 0.1.0 release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) uses the same snapshot foundation and initially relied on provisional Swift symbol graph coverage.

| Module | Responsibility |
| --- | --- |
| `artifact-resolver` | Resolve framework public module maps and headers or select an XCFramework slice and validate available binary targets. |
| `core` | Normalize schema 1 and 2 snapshots, reconcile independent declaration evidence and compare observed API fields, and provide semantic version guidance. |
| `extractors/swift` | Normalize Swift compiler symbol graphs and corroborate scoped Objective-C inventories, preserve Digester dumps and header observations, including absent or conflicting entries. |
| `extractors/compiler` | Invoke the Xcode tools with the selected simulator SDK, target, search paths and isolated module cache. Record extraction provenance and independently diagnose saved API Digester dumps. |
| `consumer-testing` | Type-check unchanged Swift fixtures against provided artifacts and record compiler diagnostics and their attribution. |
| `cli` | Snapshot, compare, check and doctor commands. JSON, Markdown and console reporting, exit codes and policy decisions. |
| `gradle-plugin` | KMP producer integration, explicit approved baseline management, structural and configured consumer checks, and CI task results. |
| `benchmarks` | Reproducible authored model cases, captured importer results, real Kotlin/Native mutation experiments, issue reproductions and external library evaluations. |

## Data flow

1. Resolve the requested framework and dependency artifacts for ARM64 iOS simulator. Live extraction produces compiler symbol graphs and, where supported, an independent declaration inventory from Swift API Digester plus generated Objective-C header observations.
2. Normalize compiler identities, Swift-facing signature fields, extraction provenance and declaration-kind and owner-scope coverage into a deterministic schema 2 JSON snapshot with preserved independent evidence. Saved symbol graphs can also be normalized offline with explicitly incomplete inventory coverage.
3. Compare a current snapshot with an explicitly approved baseline. On a supported Apple toolchain, diagnose the preserved old and new API Digester dumps; an API diagnostic is a potential source break until reconciled. Findings distinguish confirmed breaking changes, potential breaking changes, compatible additions and insufficient evidence. Provenance mismatches retain reliable declaration comparisons and attach reviewed migration guidance.
4. If configured, type-check unchanged Swift sources against both framework artifacts. With only the current framework, the compiler evidence remains useful and regression attribution is inconclusive.
5. Combine structural and contract results in the report. Confirmed breaks fail the check. The observed-coverage policy requires positive evidence, including retained independently observed signatures, unchanged verified targets and no unresolved findings. Equal incomplete graph inventories alone require review. The strict policy requires complete evidence for a compatible structural verdict.

## Extraction decision

The extractor uses symbol graphs for stable declaration identity, signatures, relationships and deterministic normalization. A matching format-8 Digester inventory corroborates scoped direct Objective-C classes, protocols, methods, initializers and properties on the measured toolchain. Exact matching uses compiler USRs, owners, imported Swift names and public header origin. Nested owner identities and distinct async/completion projections remain separate. Inherited constructors and unsupported Swift projections require separate evidence. Saved graphs without independent evidence retain provisional coverage. Explicit header-only modules can be imported with Digester; they provide source-interface observations and no verified binary support. Incompatible compiler options, unsupported Digester formats and mismatched inventories require review.

This preserves the existing baseline and comparison model while reducing ambiguous removals and additions for verified direct declarations. Swift API Digester also has its own structural diagnosis capability, and the benchmark compares its actual outputs alongside BridgeGuard and unchanged Swift usage. Digester's diagnosis output can contain breakage diagnostics even with a successful exit code. BridgeGuard 0.2.2 runs independent Digester diagnosis and preserves its output and execution status in reports. Per-declaration graph, header and Digester observations are reconciled alongside verified target inventory and Swift contract evidence. The portable core can compare saved signature evidence without Xcode and requires review when meaningful changes cannot be reconciled. See [baseline migration](baseline-migration.md).

See [extractor design](extractor-design.md), [compatibility rules](compatibility-rules.md), [feasibility evidence](feasibility-report.md) and the [real-framework hardening matrix](../benchmarks/hardening/README.md). The portable core and saved-snapshot workflow can run on non-Apple hosts, while live source-import comparisons require the supported Xcode environment. Consumer type-checking covers the supplied source usage. Binary, linking, runtime and behavioral compatibility require additional verification.

## Verification safety boundary in the 0.2.3 candidate

Artifact resolution records validated and advertised targets, including partial distribution evidence. Schema 3 snapshots bind live extraction to SHA-256 fingerprints of the distributed artifact and the declared compiler inputs, including the implicit framework search root. Paired comparisons check identity before and after Swift contracts. The core reconciles observed declarations, signature completeness, owner identities, independent digester evidence and target coverage. Missing essential evidence requires REVIEW. A confirmed break remains FAIL.

The CLI owns protected output validation, compiler argument validation, and report initialization. Report writes use atomic replacement and serialized canonical output paths. Gradle preflight invalidates earlier reports before framework production and uses the same path protection. Compiler and artifact inspection subprocesses share cancellation and timeout handling. The Gradle report-only operation preserves findings without gating on structural compatibility outcomes. Verification distinguishes confirmed source breaks, unresolved evidence and execution errors.
