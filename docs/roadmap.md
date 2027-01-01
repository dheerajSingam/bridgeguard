# Roadmap

## Published 0.1.0

The initial CLI, comparison engine, Swift importer, consumer contracts and Gradle plugin are published. The approved 0.1.0 Gradle Plugin Portal release passed a fresh isolated public installation during the 0.2.0 qualification. See the [release checklist](release-checklist.md).

## Published 0.2.0

The published `0.2.0` release includes compiler inventory corroboration, directional nullability rules, provenance diagnostics, integrated Gradle Swift contracts and per-version dependency inputs. The actual 25-case authored Kotlin/Native matrix and additional Apple artifact tests are recorded in [the evidence](hardening/compatibility-matrix.md). See the [release checklist](release-checklist.md) for hosted CI and public-installation evidence.

## Further work

- Exercise independently sourced, realistic framework changes and a broader range of Swift usage patterns from external libraries, particularly large dependency exports and supported toolchain upgrades.
- Measure inherited and unsupported declaration coverage and improve richer Swift signature analysis where compiler evidence supports it.
- Investigate direct Kotlin Swift export, SKIE-generated Swift interfaces and additional Apple targets through dedicated reproducible experiments.
- Evaluate organization-level version policies, additional report formats, Swift Package Manager integration and binary compatibility testing as separate capabilities.

## Published 0.2.1

The release adds scoped inventory corroboration, safer unresolved-risk verification, universal simulator binary checks and concise reporting. Follow the [final qualification record](hardening/v0.2.1-readiness.md). Full SKIE support, direct Swift export and exhaustive platform coverage remain deferred.

## Published 0.2.2

The safety release reconciles independent Swift API Digester, header, symbol graph, target and fixture evidence. All ten hosted qualification workflows and clean public installation passed. See the [final qualification report](hardening/v0.2.2-readiness.md). Full SKIE, direct Swift export and additional toolchains remain deferred.
