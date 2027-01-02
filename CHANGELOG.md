# Changelog

## 0.2.3 (unreleased)

- Prevent skipped symlinked Swift fixtures, stale artifact/snapshot pairings, report overwrites of approved inputs and stale PASS reports.
- Preserve metadata-resolved executable names and verified partial XCFramework target evidence.
- Validate strict declaration completeness and ownership, recognize additional compiler-confirmed source failures, and preserve relative header imports.
- Distinguish ERROR from FAIL, restrict compiler passthrough to supported safe settings and improve cancellation cleanup.
- See the [candidate qualification](docs/hardening/v0.2.3-readiness.md) for tested results and remaining gates.

## 0.2.2

- Preserve API Digester dumps and per-declaration evidence in schema 2 snapshots for independent structural diagnosis and safer saved comparisons.
- Require positive, reconciled evidence before observed-policy acceptance and preserve unknown or conflicting observations. Older live baselines may require explicit migration.
- Compare complete validated framework distribution target inventories, including device and universal simulator architectures.
- Improve CLI help aliases, migration diagnostics and concise verification reporting.
- See [release qualification](docs/hardening/v0.2.2-readiness.md) for actual validation status and remaining gates.

## 0.2.1

- Corroborate direct Objective-C declaration inventories by exact Swift owner and declaration kind, preserving nested names and suspend projections. Record partial Digester-only underscore exports.
- Keep observed changes visible across toolchain provenance mismatches. Require REVIEW for uncorroborated binary-backed observations, unresolved removals and other compatibility risks under both verification policies.
- Classify callable effects, availability, and observed inheritance or conformance changes with conservative verdicts. Recognize compiler-confirmed protocol conversion failures.
- Verify universal simulator binaries and report unsupported generated Swift module layouts.
- Save full Gradle JSON reports with bounded PASS/FAIL/REVIEW summaries, subcommand help and portable shell quick start.
- Add realistic mixed Kotlin/Native regressions, adversarial policy cases and expanded external evaluation. See [qualification](docs/hardening/v0.2.1-readiness.md) for executed hosted and local evidence, confirmed public installation and documented limitations.

## 0.2.0

- Corroborate supported direct Objective-C declaration inventories using Swift API Digester together with symbol graphs. Detect ordinary exported additions, removals, renames and required protocol members when evidence is established; retain potential and inconclusive outcomes for unsupported coverage and overload risk.
- Classify directional nullability changes, preserve potential type changes pending compiler evidence, correct Swift argument labels and recognize additional compiler-backed rename and nil argument diagnostics.
- Record Swift, Xcode, SDK, target, parser and inventory provenance, plus supplied Kotlin compiler version. Toolchain mismatches require explicit reviewed baseline migration.
- Integrate configured unchanged Swift contracts into `bridgeGuardCheck`, including candidate-only evidence with inconclusive historical compatibility, and support per-version framework, module, include, dependency artifact and compiler argument inputs.
- Always fail confirmed verification breaks. The legacy `failOnBreakingChanges=false` setting is deprecated and cannot suppress exit 1. Report-only structural tasks remain available. Observed coverage can accept corroborated compatible additions with previous observations preserved; strict coverage keeps incomplete results inconclusive.
- Qualify 25 authored actual Kotlin/Native framework cases, a separate Objective-C overload ambiguity probe, static/dynamic XCFrameworks and real cinterop dependencies. Extend external library usage probes, Gradle ABI experiments and CI evidence collection. [Detailed results](docs/hardening/compatibility-matrix.md) and [remaining qualification gates](docs/release-checklist.md).
- Verify the published 0.2.0 CLI and Gradle plugin from clean environments, including integrated Swift contracts and real KMP configuration-cache reuse. Preserve the historical 0.1.0 installation results and document isolated development staging. See the [release qualification checklist](docs/release-checklist.md).

## 0.1.0

- Accept identical nonempty observed API snapshots in the default check while preserving incomplete coverage; opt into strict coverage for release policies.
- Distinguish malformed Swift module imports and missing dependencies; recognize throwing and removed completion-handler contracts.
- Normalize Clang importer's paired completion-handler and async projections with stable distinct identities.
- Add clean distribution and plugin publication verification, five upstream KMP artifact evaluations, four real-world report-derived regression fixtures and explicit release workflows.

- Reproducible KMP Swift API regression experiments on ARM64 iOS simulator, including three Swift-facing API changes with identical Kotlin ABI dumps.
- Kotlin/JVM canonical snapshot model, deterministic comparison and 15 conservative rule identifiers.
- Framework and XCFramework artifact resolution, Objective-C header imports and Swift compiler symbol graph extraction.
- Compiler-backed Swift consumer contracts with separate caches and distinct regression, dependency, baseline and toolchain statuses.
- CLI snapshot, compare, check and doctor, console/JSON/Markdown reports, optional color, version guidance, and CI exit codes.
- Gradle plugin with producer wiring, baseline management, TestKit tests and a real KMP sample.
- 42 labeled model/importer benchmark scenarios and eight actual KMP usage scenarios, reproducible evidence, Gradle wrapper and standalone distribution packaging.
- Full inventory completeness, additional targets, direct Swift export and compiler/dependency upgrade matrices remain outside verified scope.
