# Roadmap

## Published 0.1.0

The initial CLI, comparison engine, Swift importer, consumer contracts and Gradle plugin are published. The approved Gradle Plugin Portal release still needs a fresh public installation run after approval. See the [release checklist](release-checklist.md).

## Hardened development build

The `0.2.0-dev` checkout includes compiler inventory corroboration, directional nullability rules, provenance diagnostics, integrated Gradle Swift contracts and per-version dependency inputs. The actual 25-case authored Kotlin/Native matrix and additional Apple artifact tests are recorded in [the evidence](hardening/compatibility-matrix.md). Complete hosted CI and fresh staged/public plugin installation before proposing `0.2.0` for publication.

## Further work

- Exercise independently sourced, realistic framework changes and a broader range of Swift usage patterns from external libraries, particularly large dependency exports and supported toolchain upgrades.
- Measure inherited and unsupported declaration coverage and improve richer Swift signature analysis where compiler evidence supports it.
- Investigate direct Kotlin Swift export, SKIE-generated Swift interfaces and additional Apple targets through dedicated reproducible experiments.
- Evaluate organization-level version policies, additional report formats, Swift Package Manager integration and binary compatibility testing as separate capabilities.
