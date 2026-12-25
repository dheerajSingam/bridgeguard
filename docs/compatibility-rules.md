# Compatibility rules (development)

The core recognizes BG001–BG015 as documented in [the core module](../core/README.md). Rules operate on normalized snapshots. A precise matching identifier establishes identity; absent declaration findings require established completeness for that kind. Unknown fields and coverage limitations result in an inconclusive report where appropriate. The core accepts authoritative abstract snapshots for unit tests. The current Swift symbol graph extractor conservatively leaves `completeKinds` empty until actual KMP coverage is measured.

Confirmed consumer failures are reported independently of structural findings. If a baseline fixture fails, BridgeGuard cannot establish a new regression. If an imported module or dependency is missing, the result reports dependency or execution failure. Only attributable source API diagnostics after a passing baseline and candidate import confirm an incompatibility.

The CLI accepts exact, nonempty normalized observations by default when any requested consumer contracts pass. This execution-policy decision leaves the structural classification and coverage warnings intact. Use strict coverage to require complete structural evidence.

See the [CLI reference](cli-reference.md) for meanings and exit codes. The current release scope is under validation.
