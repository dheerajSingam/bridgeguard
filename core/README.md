# Portable Kotlin core

This artifact-independent foundation defines versioned source API snapshots and compares structured observations. The core can be compiled without a Gradle daemon using the Kotlin compiler and Kotlin serialization JSON runtime bundled with Gradle 8.14.3. The rules below describe the `0.2.3` release candidate. See the [published 0.1.0 release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) for the original provisional inventory and nullability behavior.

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

The `ApiSnapshot` schema (version 3) records the public module, platform, variant, architecture, observed declaration identities, extraction identity scheme, toolchain, declared completeness by declaration kind or exact owner scope, and limitations. The optional `availableTargets` inventory records a complete set of binary-verified targets. Schema 3 also records separately advertised and verified partial target inventories. A previously verified target absent from complete candidate advertisements is a confirmed removal. An advertised but unverified target requires review. Unknown fields are nullable or use `Nullability.UNKNOWN`. An empty parameter list establishes zero known parameters. The declaration name is the exported base name, labels are distinct, `_` denotes an unlabeled argument, and a null label is unknown. Outer optionality must be separated by the extractor from a type's spelling when it has enough evidence to do so.

`SnapshotJson.encode` sorts declarations by identity, sets and metadata keys deterministically. It normalizes insignificant type spelling whitespace without assuming Swift type equivalence. It preserves meaningful parameter and generic parameter order and rejects duplicate declaration identities. Declaration ownership must resolve to a nominal type, or to a compiler-observed external nominal container in the saved API Digester dump. Missing and cyclic owner identities require review.

`ComparisonReport` includes findings, before and after declarations, severity, supporting observations, optional remediation and coverage warnings. Reports are ordered deterministically. Structural breaking and potential findings take precedence over inconclusive coverage. A comparison without detected regressions is inconclusive if declaration inventories are partial, identities or targets cannot be compared reliably, rule-relevant fields are unknown, or extractors declare limitations. `COMPATIBLE` refers to the covered structural comparisons.

The engine checks relevant extraction provenance, including available Swift/Xcode/SDK and Kotlin compiler versions, deployment target, symbol graph format, parser and extraction method. A mismatch provides baseline migration guidance while the engine continues matching stable identities. A different identity scheme or target prevents a reliable declaration comparison. Version-only differences can allow identical observations with corroborated coverage. Differences in inventory corroboration metadata remain visible as coverage warnings. Explicit changes to a module name or proven target availability are evaluated separately.

When an added declaration has the same observed Swift signature and owner context as an absent declaration, the engine retains uncertainty about source compatibility. It reports the distinct identities without inventing a rename relationship. A candidate's corroborated inventory is required to confirm a removal. An addition requires corroborated baseline coverage or a proven new owner.

`observationsUnchanged`, `unchangedCoverageAcceptable`, `onlyConfirmedAdditions` and `coverageOnly` distinguish identical observations from sufficient evidence for a harmless-coverage policy decision. Live binary-backed and legacy live graph-only equality without corroborated coverage requires review. The CLI's observed-coverage policy can accept bounded coverage limitations when independently corroborated signatures establish sufficient compatibility and any configured contracts pass. Unknown fields of newly observed declarations are included in coverage validation. Confirmed independent signature records must match the saved Apple API Digester declaration. An accepted inconclusive report retains its structural status and warnings. Strict coverage preserves the inconclusive verdict. Compiler-backed contract results are integrated by the CLI.

## Artifact identity and legacy snapshots

`ArtifactIdentity` records SHA-256 fingerprints of artifact contents and explicitly declared compiler inputs. The artifact digest includes every distributed file and slice, binary and metadata. Framework search roots contribute their immediate framework children. Explicit include and module search directories are hashed by their contents. The compiler input digest also captures order, deployment target and argument strings. Relocating identical contents does not change the fingerprint.

The CLI validates both supplied artifact identities before relying on saved snapshots, and checks that the artifact and declared compiler inputs are unchanged during verification. Custom compiler arguments may refer to files outside declared search roots, so paired verification cannot certify their provenance from argument text alone. Use a live artifact comparison for these configurations.

Snapshot schema versions 1 and 2 remain readable for portable structural comparisons. A legacy snapshot paired with an actual framework lacks the artifact identity required to establish an affirmative verification result. Re-extract the approved historical framework, review its recorded changes and explicitly approve a migrated snapshot. BridgeGuard never approves an updated baseline as part of comparison.

## Rule support and limits

| Rule | Observed evidence and classification |
| --- | --- |
| BG001 | Declaration missing from a corroborated comparable candidate inventory is breaking. Incomplete coverage or equivalent observed replacement signature yields unknown. |
| BG002 | Export name changes on the same stable identity are breaking. Distinct identities receive separate absence/addition findings. Selector-only changes require compiler evidence. |
| BG003 | Observed argument label changes are breaking. Unknown labels are unknown. |
| BG004 | Changed type spelling, parameter count or generic parameter list is potentially breaking. Type equivalence, defaults, and Swift conversion rules require compiler evidence. Change of declaration kind on a stable identity is breaking. Observed inheritance and conformance changes are potentially breaking when both sides record the relationship; an unknown side remains inconclusive. Callable throwing/async changes are classified directionally. |
| BG005 | For the same observed type spelling, a non-null result becoming nullable, a nullable parameter becoming non-null, a nullable writable property becoming non-null, or a required protocol member changing nullability is breaking. A nullable result becoming non-null or non-null input becoming nullable is potentially breaking because broader Swift usage can change. Underlying type changes remain potential and unobserved nullability is unknown. |
| BG006 | A known writable property becoming read-only is breaking. |
| BG007 | New known required members on an existing protocol, or optional members becoming required, are breaking with applicable inventory/identity evidence. Unknown requirement status is inconclusive. Kotlin default method bodies can still export required Swift protocol members. |
| BG008 | Initializer disappearance is breaking with corroborated candidate inventory and no equivalent observed replacement signature. |
| BG009 | A known externally subclassable class losing external subclassability is breaking. |
| BG010 | An added same-name callable in the same scope is potentially ambiguous where inventory coverage establishes addition. |
| BG011 | Removed enum case is breaking with corroborated candidate inventory. An added case is potentially breaking. |
| BG012 | Becoming unavailable on the measured target is breaking. Increasing the minimum platform version is potentially breaking. |
| BG013 | Comparing a replacement artifact whose module name differs is breaking for the original import. |
| BG014 | A different candidate target with explicit inventory proving the baseline target absent is breaking. Other target mismatches are inconclusive. |
| BG015 | Ordinary addition established by corroborated baseline inventory or a proven new owner is compatible. Specialized overload, enum and protocol rules take precedence. |

The extractor supplies inventory completeness as explicit scoped evidence. Shape comparisons use only fields represented by the extractor. Missing dependencies and failed extraction must be surfaced before constructing a trustworthy snapshot. Compiler invocation, Swift type resolution, dynamic library analysis, generic constraints and production packaging are outside the portable core. The optional semantic version recommendation policy includes confirmed consumer breaks, explicit zero-major and prerelease behavior, and abstains for potential or inconclusive findings. The test harness exercises rules with authored model data. Real compiler coverage and measured usage outcomes are documented in the [hardening matrix](../benchmarks/hardening/README.md) and [compatibility rules](../docs/compatibility-rules.md).
