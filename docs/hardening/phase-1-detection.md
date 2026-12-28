# Phase 1 — detection correctness

## Decision: cross-check the live compiler inventory

BridgeGuard continues to normalize Swift symbol graphs into deterministic snapshots keyed by precise identifiers. Swift API Digester supplements live Objective-C framework extraction with a second structured inventory from the same module, SDK, target, search paths and Swift toolchain. Successful extraction, a supported dump format, clean diagnostics, direct public-header provenance, and matching Swift name, owner and USR sets are required before a particular declaration kind is treated as corroborated. Inherited constructors and unsupported Swift projections are explicitly outside this assurance. A failed or inconsistent corroboration retains the graph observations and does not certify absence. Arbitrary saved graphs and header-only artifacts remain incomplete.

This bounded coverage retains identity-based rename detection, approved baselines, explicit rules and compiler-backed consumer contracts. Both tools use the Apple importer, so matching inventories increase evidence for the exercised public Objective-C declarations without establishing every language-level or binary compatibility property. Digester's diagnostic process exit code alone cannot establish compatibility. Its historical diagnostics identified all five original Kotlin/Native regressions, including ones the original graph rules could not classify. Digester can expose broader information about SDK and inherited declarations. BridgeGuard uses the structured inventory for consistency rather than treating undocumented diagnostic text as a verdict.

New metadata records the parser revision, corroboration format/mechanism, Swift, Xcode, SDK, deployment target, platform and architecture. A mismatching relevant extraction environment prevents an unreliable structural comparison; the report directs maintainers to re-extract the approved historical artifact under the new environment and review migration. Kotlin compiler version is retained when known; ordinary framework metadata does not reliably identify it. Supplementary inventory differences leave matching graph observations available and add coverage warnings.

## Policy and rules

- A disappearance needs candidate-side corroboration for its kind. An addition needs baseline-side corroboration, with an exception for members of an established new owner. Unmatched identities are separate addition/removal findings. An alternative matching Swift signature with a different compiler identity leaves compatibility unresolved instead of asserting a Swift source removal.
- A new required member of an existing protocol is breaking when its previous absence is established. Kotlin interface methods with default bodies were still imported as required Objective-C requirements in the actual experiment. An extension function was a compatible control at the tested call and conformance sites. Optional requirements are treated separately from required ones.
- Type spelling and generic argument changes are potential breaks pending Swift consumer evidence. Known same-spelling non-null result becoming nullable, nullable parameter becoming non-null, and nullable writable property tightening are structurally breaking. Reverse directions require care: optional-specific reads, overrides, function values and overloads can be affected. Unknown nullability stays unknown.
- An established addition without overload/requirement risks is a compatible finding. Observed coverage permits exit 0 for corroborated additions only when every prior observation is preserved, provenance/coverage match, and any requested contract passes. Both accepted unchanged observations and accepted confirmed additions retain structural INCONCLUSIVE when unsupported fields or kinds remain. Strict coverage still returns 3 in that circumstance.
- Verification tasks always fail confirmed breaks, including when `failOnInconclusive=false` or the legacy `failOnBreakingChanges=false` is present. The explicit report-only task remains available. CLI exit 1 takes precedence over uncertainty and execution problems when confirmed incompatibility evidence is available.

## Executed evidence

| Test | Observed result |
| --- | --- |
| Offline core regression | 38 checks passed, including changed provenance, addition/removal direction, required protocol and nullability rules. |
| Swift extractor | Six groups passed, including real captured Digester/graph cross-check and rejection of missing/malformed inventory. |
| Live compiler extractor | Two groups passed for header-only and malformed-header extraction. |
| Gradle policy direct JUnit | Four tests passed under JBR 21 using compiled Gradle API and CLI classes; TestKit remains blocked on sockets. |
| Actual Kotlin/Native baseline | 66 declarations; five corroborated kinds (class, initializer, method, property, protocol). |
| Actual new method | 67 declarations; same five kinds. BG015 COMPATIBLE, observed exit 0 with structural INCONCLUSIVE, strict exit 3. |
| Actual removed method | 65 declarations; same five kinds. BG001 BREAKING, observed and strict exit 1. |
| Actual unchanged | Observed exit 0, structural INCONCLUSIVE; strict exit 3. |

The three live snapshots ran concurrently in about 32 seconds each on Xcode 26.3 / Swift 6.2.4 / simulator SDK 26.2. The direct Kotlin/Native matrix built 21 genuine static frameworks using Kotlin 2.3.21 and compiled unchanged Swift usage source for each case. The full per-scenario compiler, Digester, symbol graph and BridgeGuard replay evidence is recorded in the Phase 3 matrix. No cross-tool speed claim is justified by cold-cache versus warmed invocation timings.

## Outstanding limits

Direct Swift export, completeness of unsupported and inherited APIs, dynamic frameworks, toolchain-version upgrade experiments, and arbitrary Swift source compatibility remain outside the verified scope. A source pattern compiling successfully establishes compatibility at that usage site only. Clean Gradle installation and full TestKit qualification require a host with working network and local sockets.
