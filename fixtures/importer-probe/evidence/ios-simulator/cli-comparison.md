# BridgeGuard — Compatibility Check
Module: BridgeSample
Target: ios-simulator-arm64
Structural result: BREAKING

## BG002 [BREAKING] Exported name changed for the same stable identity
Identity: c:objc(cs)BGUserService(im)lookupId:
Before: method lookup(id: String) -> String
After: method find(id: String) -> String
Evidence: lookup
Evidence: find

## Coverage limitations
- Baseline: Apple availability, Objective-C selectors, and class extensibility are populated only where explicit evidence exists.
- Baseline: Framework dependencies, binary compatibility, direct Swift export, and consumer behavior are outside this extractor's verified scope.
- Baseline: Generic bounds, static/instance distinctions, deprecation, and accessor-specific availability are not modeled.
- Baseline: Symbol graph coverage is unverified for generated KMP artifacts; absent declarations are inconclusive.
- Baseline: Type spellings and optionality are derived from structured Swift fragments; aliases and semantic generic constraints are unresolved.
- Candidate: Apple availability, Objective-C selectors, and class extensibility are populated only where explicit evidence exists.
- Candidate: Framework dependencies, binary compatibility, direct Swift export, and consumer behavior are outside this extractor's verified scope.
- Candidate: Generic bounds, static/instance distinctions, deprecation, and accessor-specific availability are not modeled.
- Candidate: Symbol graph coverage is unverified for generated KMP artifacts; absent declarations are inconclusive.
- Candidate: Type spellings and optionality are derived from structured Swift fragments; aliases and semantic generic constraints are unresolved.
- Complete declaration inventories were not established for: CLASS, ENUM, ENUM_CASE, FUNCTION, INITIALIZER, METHOD, PROPERTY, PROTOCOL, STRUCT, TYPE_ALIAS.
- Some matched declarations have unknown fields: availability.
