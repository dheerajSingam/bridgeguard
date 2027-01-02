# Compatibility rules

The [core module](../core/README.md) lists the initial compatibility rules. The behavior described here applies to the published `0.2.2` release. [Published 0.1.0](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) uses provisional symbol graph inventories and classifies known nullability changes as potential breaking.

## Evidence and verdicts

The comparison operates on normalized snapshots. An exact precise identity permits field comparisons. For declarations that disappear, the candidate's relevant inventory must be corroborated before the engine confirms removal. An addition needs corroborated baseline coverage or a newly established owning declaration. Otherwise the finding remains `UNKNOWN`. Ordinary compatible additions use BG015. Overload additions and new enum cases are potential breaks, while required additions to existing exported protocols are breaking when the requirement and prior inventory are established.

An exported name change on the same stable identity is BG002. A rename with changed identity is reported as removal/addition with the relevant coverage. If an added declaration exposes the same observed Swift signature in the same observed owner context as an absent one, the engine retains uncertainty and recommends compiler verification. This avoids classifying a Kotlin source rename as a Swift source break when the imported API remains equivalent.

### Type and nullability changes

Type spelling, generic parameter and collection element changes remain `POTENTIAL_BREAKING` unless a stronger rule applies. A known change in outer nullability with the same type spelling is classified directionally.

| Change | Structural severity | Rationale |
| --- | --- | --- |
| Non-null return/read becomes nullable | BREAKING | Existing consumers expecting a non-optional value require unwrapping. |
| Nullable return/read becomes non-null | POTENTIAL_BREAKING | Direct reads can use the non-optional value, while existing optional chaining, optional binding or other optional-specific usage may fail. |
| Nullable argument becomes non-null | BREAKING | Existing calls with `nil` or optional values can fail. |
| Non-null argument becomes nullable | POTENTIAL_BREAKING | Existing direct non-null arguments remain valid, while function references, overrides and overload resolution may change. |
| Nullable writable property becomes non-null | BREAKING | Existing assignments of `nil` or optional values can fail. |
| Required protocol signature changes nullability | BREAKING | Existing conformers may fail to satisfy the changed requirement. |
| Different underlying type plus changed nullability | POTENTIAL_BREAKING | Swift type equivalence and conversion still require evidence. |
| Unknown outer optionality | UNKNOWN | The extractor lacks the evidence for a directional verdict. |

A method with a default Kotlin body may still appear as a required Swift protocol member. The [measured matrix](../benchmarks/hardening/README.md) includes unchanged Swift conformers, direct callers, optional chaining and overload calls. A compatible protocol extension and an optional requirement are governed by their actually exported declaration and coverage. General availability of usable Swift default implementations remains outside the supported structural model.

## Consumer contracts

A passing baseline, successful candidate module import and an attributable source API diagnostic from the same unchanged Swift fixture establish a confirmed compiler-backed incompatibility. Type changes and overload issues can therefore produce a confirmed overall break with a potential structural finding. A failing baseline or an unavailable historical framework leaves regression attribution inconclusive. Missing dependencies, invalid configurations and compiler execution failures are reported separately and preserve diagnostics. Successful contracts establish source type-checking for the provided usages.

## Policy and migration

Structural and contract verdicts remain visible in the report. A confirmed break always fails. Default observed coverage can allow identical nonempty normalized observations with sufficient corroboration or ordinary BG015 additions when previous observations are preserved and any configured contracts pass. Unresolved absences and potentially breaking changes require review under both verification policies. This policy retains the inconclusive structural verdict and coverage warnings where coverage is incomplete. Strict coverage keeps such comparisons inconclusive and returns exit 3.

A changed or missing relevant compiler, SDK, Xcode, deployment target, extraction mechanism or parser provenance can make identity and signature comparison unreliable. Re-extract the exact historical artifact with the intended candidate toolchain where possible, inspect the differences and explicitly approve a migrated baseline. Preserve the prior baseline for review. A missing historical artifact limits what can be confirmed about regression origin.

See the [CLI reference](cli-reference.md), [extractor design](extractor-design.md) and [supported platforms](supported-platforms.md) for configuration and scope.

## 0.2.1 refinements

Coverage may be established for an exact `(declaration kind, owner identity)` instead of an entire kind. A removed owner whose disappearance is corroborated can also establish the absence of its previously observed members. Missing inventory remains UNKNOWN, and unrelated passing Swift fixtures do not change its decision. Callable throwing and asynchronous effects, supported availability changes, and observed inheritance/conformance changes receive explicit findings when the extractor has evidence. Type changes and relationship changes with unresolved Swift semantics remain potential or unknown pending compiler evidence. Version-only provenance mismatches retain declaration comparisons and warning-guided migration.

## 0.2.2 evidence rules

BG016 tracks missing, conflicting or changed independent declaration evidence. BG017 records independent API Digester diagnostics or a comparison that needs review. BG014 compares complete validated distribution target sets. Source incompatibility is confirmed by reliable structural evidence or compiler failure on a previously passing unchanged fixture. Digester-only findings remain potential until reconciled. Equal partial snapshots cannot establish safety. See [migration](baseline-migration.md) and [release qualification](hardening/v0.2.2-readiness.md).

In the candidate's actual warning-only Kotlin deprecation example, ordinary Swift use remained accepted under observed coverage. When the same `-warnings-as-errors` setting was supplied on both fixture compiler invocations, baseline compilation returned 0 and candidate compilation returned 1 with Swift's `DeprecatedDeclaration` diagnostic. BridgeGuard returned REVIEW (exit 3), preserving the failure and requiring review without giving a warning-only declaration a universal source-breaking classification. Both verification policies gate this unresolved configured fixture failure. [Measured warning-as-error evidence](../benchmarks/hardening/audit-022/warnings-as-errors-observation.json).

## 0.2.3 candidate

BG018 records missing artifact pairing or compiler-input provenance. Invalid artifact identity is an execution error. A verified target removed from the candidate's advertisement is BG014 BREAKING even if unrelated slices remain unverified. Any incomplete required target inventory is unresolved and cannot be accepted. Strict coverage validates individual signatures, declaration owners and contradictory independent observations; an inventory flag alone cannot establish completeness. Compiler attribution recognizes additional ambiguous type lookup and method-to-property errors only after a successful historical compile. The policy verdict distinguishes confirmed FAIL, ERROR and REVIEW.
