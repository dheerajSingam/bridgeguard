# Extractor design

The historical extraction design below records 0.1.0–0.2.1 experiments. Version 0.2.2 additionally preserves the independent Apple API Digester dump, per-declaration observations and full generated header signatures. It runs independent Digester diagnosis where available and requires review for missing, contradictory and insufficient evidence. See [architecture](architecture.md) and [candidate qualification](hardening/v0.2.2-readiness.md).

The published 0.1.0 extractor uses Swift symbol graph 0.6.x JSON. The `0.2.0` extractor preserves that format and adds bounded inventory corroboration during live framework extraction.

## Symbol graphs and identity

Graphs must agree on their Apple module, target, supported graph format and compiler metadata. The extractor selects supported public/open declaration kinds, preserves compiler-provided precise identifiers and uses explicit ownership, conformance, protocol-requirement and signature relationships. Unavailable fields remain unknown. Conflicting duplicate identities, empty supported inventories and malformed graphs fail extraction.

Swift argument labels come from the compiler's exported names, including `_` for an unlabeled argument. Structured type fragments establish imported spellings and outer optionality where evidence is available. Objective-C selectors and precise identifiers can preserve identity across an explicit `swift_name` rename. For ordinary Kotlin renames that produce different Swift-facing identities, the engine reports absent and added declarations separately. Exact observed Swift signatures on replacement identities guard against a false confirmed removal, and changed identity with an equivalent observed signature remains inconclusive.

## Live inventory corroboration

`SwiftSymbolGraphCommand` runs the selected `xcrun swift-symbolgraph-extract` with the simulator SDK, deployment target, framework/module search paths and an isolated module cache. For a resolved binary framework with clean extraction and compatible compiler options, it also invokes `swift-api-digester -dump-sdk -abort-on-module-fail` with the same module, SDK, target and supported search paths.

The Swift extractor validates Digester inventory format 8. It compares the sets of direct module-owned declarations by declaration kind, compiler USR, owner and complete imported Swift name. Digester entries must originate in the artifact's resolved public headers. Module-owned extension members on external types can participate when their header origin is verified. Repeated inherited constructor entries are excluded only when their declaring USR and override evidence establish inheritance. A malformed dump, foreign-header entry, unsupported declaration shape, async projection, duplicate or unmatched entry prevents the corresponding inventory from being corroborated. Empty outputs cannot establish completeness.

Only `CLASS`, `PROTOCOL`, `METHOD`, `INITIALIZER` and `PROPERTY` are eligible for `completeKinds` in this cross-check. Every eligible kind must agree exactly across the tools. The real framework matrix established all five direct inventories in the measured pairs. Both tools share the Swift importer. Their agreement provides bounded compiler corroboration of the supported direct inventory. Saved graphs, header-only modules and unsupported or failed Digester extraction keep provisional coverage. The verified Digester tool rejects `-Xcc`, so custom include paths and compiler arguments are passed to the symbol graph tool and Swift consumer compiler while retaining graph-only coverage.

## Provenance and trade-offs

Snapshots record the module, platform, variant, architecture, deployment target, symbol graph generator and format, parser version and, for live runs, Swift compiler, Xcode version, SDK version and artifact target evidence. When available, inventory corroboration and Digester format are recorded. The Kotlin compiler version can be supplied explicitly by the producer or CLI when known. Comparable extraction provenance is required before the engine compares identities and rule-relevant fields.

Digester can identify API changes independently through its diagnostic command. Actual feasibility outputs show that those diagnostics can accompany exit 0. The normalized signature source remains the symbol graph, with structured Digester inventory corroboration for eligible declaration kinds. Consumer compilation supplies concrete source usage evidence for overloads, generic and type changes, conformer obligations and importer behavior.

Generic bounds, inherited API surfaces, aliases, availability, static/instance distinctions, complex closure optionality, direct Kotlin Swift export and third-party Swift wrappers remain limited or unverified. Header-only import supplies source evidence without establishing framework binary identity or target availability. See [research notes](research-notes.md), [feasibility report](feasibility-report.md), [actual hardening matrix](../benchmarks/hardening/README.md) and [architecture](architecture.md).

## 0.2.1 inventory corroboration

Live extraction records exact owner-scoped declaration inventories. Digester entries are matched using Objective-C USR, exact owner and fully qualified exported title. Existing symbol graph async and completion-handler projections remain distinct. Public header-backed underscore-prefixed observations visible only to Digester are retained as partially observed declarations. Inherited constructors and ambiguous or mismatched categories remain incomplete in the relevant owner scope. Stored snapshots from earlier versions remain readable; review and regenerate the approved historical artifact before relying on new coverage.
