# CLI reference

The published CLI is version `0.2.2`. Features added since 0.1.0 are marked below. The CLI builds deterministic snapshots, compares them and optionally type-checks unchanged Swift fixtures. Live Apple extraction supports ARM64 iOS simulator artifacts.

## Build and run from source

```sh
./gradlew :cli:installDist :cli:distZip
cli/build/install/bridgeguard/bin/bridgeguard --version
```

The offline development build uses JDK 17+, Python 3 and Gradle 8.14.3's extracted libraries. Specify `BRIDGEGUARD_GRADLE_LIB` as the path to the distribution's `lib` directory if it is outside the checkout.

```sh
./cli/build.sh
./bridgeguard --help
```

## Commands

```sh
bridgeguard doctor
bridgeguard snapshot --framework Shared.framework --output baseline.json
bridgeguard snapshot --header Shared.h --module Shared --output baseline.json
bridgeguard snapshot --graphs saved-symbolgraphs --module Shared --output baseline.json
bridgeguard compare --baseline baseline.json --candidate candidate.json
bridgeguard check --old old/Shared.xcframework --new new/Shared.xcframework --fixtures swift-contract-tests
```

- Live `snapshot` and `check` accept `--target ios-simulator-arm64` and `--deployment-target` (default `15.0`). Inputs may be `.framework`, `.xcframework` or, for snapshot, a header or saved Swift symbol graph directory. A header supplies compiler import evidence without a verified framework binary.
- `compare` and `check` accept `--format console|json|markdown`, `--report FILE` and `--color never|auto|always`. Reports also go to stdout. JSON retains snapshots, before/after declarations, rules, coverage warnings and compiler evidence. `--verbose` prints exception details.
- `check --fixtures DIRECTORY` reads Swift source files recursively, copies the unchanged sources and uses distinct compiler module caches for baseline and candidate.
- Live `snapshot` allows repeatable `--framework-search-path` and `--module-search-path`. `check` accepts per-version `--old-framework-path`, `--new-framework-path`, `--old-module-path` and `--new-module-path`. Paths containing spaces work when quoted.

## 0.2.0 additions

Compile configured Swift contracts when comparing approved snapshots.

```sh
bridgeguard compare --baseline api/baseline.json --candidate candidate.json \
  --fixtures swift-contract-tests --old approved/Shared.framework --new candidate/Shared.framework
```

`--fixtures` requires `--new` for this form. `--old` is optional. When absent, the candidate is compiled and regression attribution is inconclusive, while dependency or execution failures retain their corresponding error status. A supplied historical artifact must match the baseline module and target. Retain the exact artifact used at approval. Contract-enabled `compare` accepts `--target ios-simulator-arm64` and `--deployment-target` (defaults to the candidate snapshot's recorded deployment target or `15.0`). A confirmed structural break still returns exit 1 even if contract configuration fails.

Live `snapshot` accepts the repeatable options `--include-path DIRECTORY`, `--dependency-artifact ARTIFACT` and `--compiler-arg ARG`. With `check` and contract-enabled `compare`, use the `--old-` and `--new-` prefixes such as `--new-include-path`, `--old-dependency-artifact` and `--new-compiler-arg`. Use the old-side flags only when supplying an old artifact. Each dependency framework or XCFramework is resolved for the supported target and added to framework search paths. Each compiler argument is a separate option value. For a Clang define use `--compiler-arg -Xcc --compiler-arg -DFEATURE=1`. Include paths and custom compiler arguments use graph-only coverage because the measured Digester lacks compatible argument handling. Supply `--kotlin-compiler-version` for snapshot or `--old-kotlin-compiler-version` and `--new-kotlin-compiler-version` for check if the producer version is known. Saved graph snapshots accept the explicit Kotlin compiler version and use their captured deployment/compiler metadata.

## Exit codes and report verdicts

| Code | Meaning |
| --- | --- |
| 0 | Successful command, compatible comparison within established coverage, or an allowed observed-coverage result. |
| 1 | Confirmed structural breaking change or confirmed consumer incompatibility, even if other evidence is inconclusive. |
| 2 | Execution/configuration failure, including artifact resolution, extraction, tools and missing dependencies. |
| 3 | Potential breaking change or inconclusive analysis. |

The default `--coverage observed` can accept identical nonempty normalized observations with sufficient comparable evidence or corroborated ordinary additions when previous observations are preserved and requested contracts pass. Binary-backed graph-only equality and unresolved disappearance require review. JSON preserves `structuralStatus: INCONCLUSIVE` when incomplete coverage remains, plus `acceptedUnchangedObservations` or `acceptedConfirmedAdditions`. `overallStatus` reflects confirmed contract failures and `policyVerdict` reports PASS, FAIL or REVIEW. Successful contracts establish source compatibility for the supplied usages.

`--coverage strict` keeps exit 3 when evidence is incomplete. Differing or partially recorded relevant toolchain provenance produces baseline migration guidance. Re-extract the approved artifact with the intended candidate toolchain, inspect the changes and explicitly approve a migrated baseline. Differing inventory corroboration appears in coverage warnings. Unresolved declaration disappearance is inconclusive. When baseline XCFramework metadata establishes the required target and the candidate lacks it, BG014 and exit 1 identify the missing slice. Unverified target evidence produces an inconclusive result.

## Semantic version recommendation

Add `--current-version 1.4.0 --proposed-version 1.5.0` to get an informational recommendation. A confirmed break suggests `2.0.0` and a compatible addition within complete evidence suggests a minor increment. `--zero-major-policy minor|major` controls version guidance for 0.x releases. Potential and inconclusive results abstain from a forced version recommendation. The comparison verdict and execution policy determine exit codes independently of this guidance.

The CLI writes snapshots only to the requested output. Review any baseline replacement explicitly. See [compatibility rules](compatibility-rules.md), [supported platforms](supported-platforms.md) and [troubleshooting](troubleshooting.md).

## 0.2.1 behavior

- `snapshot --help`, `compare --help`, `check --help` and `doctor --help` provide command-specific guidance. Console output is bounded. Supply `--format json --report FILE` for detailed machine-readable output. JSON stdout remains available for integrations. The Gradle plugin saves full JSON and prints the console summary.
- JSON `policyVerdict` is `PASS`, `FAIL` or `REVIEW`. `coverageOnly` indicates an inconclusive result with sufficient matching observations or confirmed ordinary additions and satisfied contracts. Only those results can be accepted under observed coverage. Binary-backed graph-only equality and legacy live snapshots without corroborated coverage remain REVIEW, because exports can be omitted from both observations. Structural statuses remain visible, and exit 3 always requires review on the CLI.
- Matching declaration identities continue to be compared across toolchain versions. Identical nonempty observations can be accepted despite version-only provenance differences when both inventories corroborate all observed declarations. Preserve the warnings and explicitly review baseline migration. Differences in parser, deployment target or extraction method remain important uncertainty.
- Version 0.2.1 handles verified direct owner scopes and distinct Swift projections, including partial Digester-only underscore-prefixed observations. Universal simulator XCFramework inputs require actual binary architecture and platform evidence. Unsupported extra Swift module layouts produce an actionable configuration error.

## 0.2.2 behavior

`-h`, `help`, `help COMMAND` and `version` are aliases. Schema 2 reports retain independent declarations, digester dumps and `apiDigester` comparison evidence with diagnostic and execution status. `sufficientEvidence` records whether the comparison has adequate independent evidence for policy acceptance. Legacy live and incomplete graph-only baselines may need [migration](baseline-migration.md). Download examples refer to the published 0.2.2 release.

## 0.2.3 candidate behavior

`compare --baseline BASE --candidate CANDIDATE --new ARTIFACT` validates artifact identity even without Swift fixtures. Supply `--old ARTIFACT` to validate historical evidence where available. Legacy paired snapshots may return REVIEW with BG018; re-extract the approved historical artifact and review migration. A content mismatch returns ERROR (2). Confirmed breaks still take precedence.

Reports use PASS (0), FAIL (1), ERROR (2) and REVIEW (3). A verification initializes a requested report to ERROR before compiler work and replaces it with the current result. Report paths must be separate from input files and directories, including aliases. A failed verification whose report location cannot safely be accessed returns an error and does not modify the protected input. Always consume the process exit code alongside the report. CLI writers of the same canonical report path serialize through a persistent hidden lock file. Use separate build output directories for concurrent Gradle and CLI runs.

Custom compiler arguments are restricted to definitions (Swift `-D`, Clang `-Xcc -DNAME=VALUE` and `-Xcc -UNAME`), supported warning settings and `-swift-version`. Configure search paths through the explicit framework, module and include flags. Arbitrary frontend argument forwarding, response files and output-writing flags are rejected. This protects approved baselines from writes by the compiler.
