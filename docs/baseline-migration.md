# Migrating an approved API baseline

Version 0.2.2 schema 2 snapshots preserve a normalized Apple API Digester dump and independent declaration evidence alongside the existing Swift graph declarations, target evidence and extraction provenance. The original schema 1 baselines remain readable. Older live snapshots may lack the evidence needed for an affirmative compatibility verdict, even when their supported declarations are identical. Such comparisons can still report reliably established breaking changes.

## Re-extract the approved historical artifact

Keep the previously released framework (and dependency artifacts) available. Use the same supported Xcode, SDK, target and dependency/compiler search paths for both extractions.

```sh
bridgeguard snapshot --framework approved/Shared.xcframework --output baseline-migration.json
bridgeguard snapshot --framework current/Shared.xcframework --output candidate.json
rc=0
bridgeguard compare --baseline baseline-migration.json --candidate candidate.json \
  --format json --report migration-check.json || rc=$?
printf 'Verification exit %s\n' "$rc"
```

Review the new historical snapshot, the previous baseline, toolchain differences and the report. Only explicitly replace the tracked approved baseline after verifying that the re-extracted historical artifact represents the intended release. Commit the migration separately from candidate API approval. When using Gradle, configure the historical artifact and extraction inputs, or run `bridgeGuardUpdateBaseline` in a checkout of the approved release and review the resulting snapshot before copying it to the current branch. `bridgeGuardCheck` and `bridgeGuardReport` never approve a baseline.

If the historical framework cannot be obtained, preserve the old baseline, review unresolved findings, and recover the original released artifact from a trusted source. An unrelated passing Swift fixture cannot establish that unobserved historical API survived.

## Saved comparisons

The portable comparison engine uses saved evidence on Linux or macOS. A sufficiently reconciled unchanged interface may pass offline; changed or missing evidence may require review or an Apple toolchain to diagnose. The schema stores the compiler dump within the JSON snapshot so both travel together. This increases storage based on the exported API size. In a preliminary real mixed-framework extraction, the compiler dump was about 220 KB and the complete snapshot about 801 KB (uncompressed). Measure your own artifacts rather than treating this as a general storage estimate. The new snapshot includes no framework binary.

Exit 0 means the configured verification policy has enough positive evidence, exit 1 means a confirmed break, exit 2 means execution/configuration failure and exit 3 means review is required. Strict coverage can require further review even when observed policy accepts a sufficiently reconciled result.

## Version 0.2.3 candidate: schema 3 artifact provenance

New live artifact snapshots store SHA-256 fingerprints of the artifact tree and explicitly declared compiler inputs. The artifact fingerprint covers the distribution contents, including unselected XCFramework slices and metadata. Moving an unchanged artifact to another location preserves the fingerprint. Changes to binary or header contents require a fresh candidate snapshot. This is a content-integrity check, not a cryptographic signature of approval.

Schema 1 and 2 snapshots remain readable for portable comparisons. When providing a matching historical or candidate artifact to `compare`, a missing fingerprint requires review, and a content mismatch is an execution error. A compiler-input context mismatch requires review. Use `check --old APPROVED_ARTIFACT --new CANDIDATE_ARTIFACT` for live extraction of both sides, or re-extract each snapshot with the same explicit input paths and compiler settings. Approve historical baseline changes only after review. Do not use a new candidate to manufacture the historical baseline.

Keep artifacts and compiler inputs unchanged throughout verification; the fingerprints check the declared input trees before and after compilation/extraction but do not make actively modified files atomic or capture all implicit SDK state.
