# Portable Kotlin core

This artifact-independent foundation defines a versioned source API snapshot and compares structured observations. The core can be compiled without a Gradle daemon using the Kotlin compiler and Kotlin serialization JSON runtime bundled with Gradle 8.14.3. The actual KMP feasibility reproduction is published with the project; this core remains independent of compiler and artifact formats.

## Run the tests

Requires a JDK 17 or newer and the extracted Gradle 8.14.3 JVM libraries. In the project layout, `gradle-8.14.3/lib` is used by default. Set `BRIDGEGUARD_GRADLE_LIB` to that distribution's `lib` directory if it is installed elsewhere.

```sh
./core/test.sh
```

The dependency-free executable test harness compiles sources with the bundled Kotlin 2.0.21 compiler, runs on the JVM, and uses the bundled `kotlinx-serialization-json` 1.6.2 runtime. It does not invoke Gradle, download dependencies, or use Apple tools. It removes its temporary compilation directory on exit.

## API

```kotlin
import io.bridgeguard.core.CompatibilityEngine
import io.bridgeguard.core.SnapshotJson

val baseline = SnapshotJson.decode(baselineJson)
val candidate = SnapshotJson.decode(candidateJson)
val report = CompatibilityEngine.compare(baseline, candidate)
val canonicalCandidateJson = SnapshotJson.encode(candidate)
```

The `ApiSnapshot` schema (version 1) records the public module, platform, variant, architecture, observed declaration identities, extraction identity scheme, toolchain, declared completeness by declaration kind, and limitations. An optional `availableTargets` inventory is explicit evidence from the artifact. Unknown fields are nullable or use `Nullability.UNKNOWN`; an empty parameter list establishes zero known parameters. The declaration name is the exported base name, labels are distinct, `_` denotes an unlabeled argument, and a null label is unknown. Outer optionality must be separated by the extractor from a type's spelling when it has enough evidence to do so.

`SnapshotJson.encode` sorts declarations by identity, sets and metadata keys deterministically. It normalizes insignificant type spelling whitespace without assuming Swift type equivalence. It preserves meaningful parameter and generic parameter order and rejects duplicate declaration identities. Declarations may record a known stable owner identity, even when the owner's definition was excluded from the extraction scope.

`ComparisonReport` includes findings, before and after declarations, severity, supporting observations, optional remediation and coverage warnings. Reports are ordered deterministically. Structural breaking and potential findings take precedence over inconclusive coverage. A comparison without detected regressions is inconclusive if declaration inventories are partial, identities or targets cannot be compared reliably, rule-relevant fields are unknown, or extractors declare limitations. `COMPATIBLE` refers to the covered structural comparisons.

## Rule support and limits

| Rule | Observed evidence and classification |
| --- | --- |
| BG001 | Declaration missing from a complete comparable inventory is breaking; incomplete coverage is unknown. |
| BG002 | Export name changes on the same stable identity are breaking. Unrelated identities are not inferred to be renames. Selector-only changes require compiler evidence. |
| BG003 | Observed argument label changes are breaking. Unknown labels are unknown. |
| BG004 | Changed type spelling, parameter count or generic parameter list is potential breaking; type equivalence, defaults, and Swift conversion rules require compiler evidence. Change of declaration kind on a stable identity is breaking. Inheritance/conformance changes remain unknown. |
| BG005 | Known nullability changes are potential breaking; unobserved nullability is unknown. |
| BG006 | A known writable property becoming read-only is breaking. |
| BG007 | New known required members on an existing protocol, or optional members becoming required, are breaking. Unknown requirement status is inconclusive. |
| BG008 | Initializer disappearance is breaking with complete inventory evidence. |
| BG009 | A known externally subclassable class losing external subclassability is breaking. |
| BG010 | An added same-name callable in the same scope is potentially ambiguous where inventory coverage establishes addition. |
| BG011 | Removed enum case is breaking with complete inventory evidence; an added case is potentially breaking. |
| BG012 | Becoming unavailable on the measured target is breaking; increasing the minimum platform version is potentially breaking. |
| BG013 | Comparing a replacement artifact whose module name differs is breaking for the original import. |
| BG014 | A different candidate target with explicit inventory proving the baseline target absent is breaking. Other target mismatches are inconclusive. |
| BG015 | Addition established by complete inventories is compatible, except specialized potential or breaking rule conditions. |

Inventory completeness is an extractor claim, not inferred from a nonempty snapshot. Shape comparisons are limited to fields actually represented by the extractor. Missing dependencies and failed extraction must be surfaced before constructing a trustworthy snapshot. This core has no compiler invocation, Swift type resolver, dynamic library analyzer, generic constraint solver or production packaging. It includes an optional semantic version recommendation policy for confirmed structural changes, with explicit zero-major and prerelease behavior. Compiler-backed consumer tests are necessary to confirm impact on actual unchanged call sites. The test harness uses synthetic structured model data to exercise rules, not to assert Kotlin or Swift extractor coverage.
