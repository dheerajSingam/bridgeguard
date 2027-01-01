# External pull request review

Reviewed both open PRs against the hardened development commit `79cbab7`. GitHub returned `mergeable: true` and `mergeable_state: unstable` for both. The PRs were based on `5929326`; the checks below used the current code and the downloaded PR file diffs. No PR was merged or commented on.

## PR #4 — Preserve literal Swift signatures in Markdown reports

[Pull request and proposed patch](https://github.com/dheerajSingam/bridgeguard/pull/4), head `2d67e4512712a22d1bcf05e3599e03973af12e20`.

- Correct and relevant report-formatting fix. The current report leaves generic signatures and identities unquoted in Markdown. The contributor's regression test reproduced the failure on the current candidate (exit 1, Markdown assertion). The code-span delimiter is selected to exceed any embedded contiguous backtick run, with padding to preserve embedded backticks and leading/trailing spaces. Console and JSON rendering stay on their existing paths.
- The downloaded patch failed `git apply --check` at `Reports.kt` because hardening changed the context around `ArtifactFinding` and `humanReport`. The CLI test patch applied. A scratch-only rebase of the literal-rendering edits preserved the current overall verdict and addition policy. The new generic-signature regression passed in that scratch build.
- Recommendation: approve after the contributor rebases and the full hosted regression suite passes. The observed issue affects human-readable Markdown rendering of signatures; the stored structural and JSON semantics are unaffected. Keep the PR separate from release qualification unless the maintainer approves integration.

## PR #5 — Cover missing slice with unverified baseline

[Pull request and proposed patch](https://github.com/dheerajSingam/bridgeguard/pull/5), head `1c98790d0a6e0fff3182ca067a1cbbaaa962a200`.

- Correct and relevant test-only coverage for target provenance. The new case removes enclosing XCFramework metadata from the same synthetic framework and expects exit 3 with `BG014 UNKNOWN`, no extraction error and no contracts. The authoritative case now also verifies the BREAKING severity and XCFRAMEWORK_METADATA evidence.
- The downloaded patch applied cleanly in a scratch copy of the current CLI test. Both the strengthened authoritative case and the new unverified-target case passed using the current candidate CLI. The tests preserve the existing semantics of a confirmed missing platform slice versus incomplete evidence.
- Recommendation: suitable for approval after normal hosted checks. There is no demonstrated source conflict with the hardened version. Both PRs modify nearby portions of `cli/test.sh`; revalidate combined changes if approved.

## v0.2.1 follow-up

The cached PR patches were reassessed against the candidate on 30 December. `git apply --check` returned 1 for PR #4 because `Reports.kt` was substantially revised for bounded output and policy verdicts. The Markdown formatting issue remains relevant and the earlier isolated rebase test passed. PR #5 returned 0 against the current working tree and its test-only coverage remains relevant after binary verification changes. Keep both PRs separate pending maintainer decision. A new network-enabled PR status check is pending; the recorded heads are from the previous qualification. Neither was merged or commented on.

The final read-only PR refresh verified both heads remained open at qualification time. The hosted final package reproduced the unescaped Markdown span in PR #4 and both missing-slice verdicts in PR #5. Neither PR was merged or commented upon.

## v0.2.2 candidate review

The last network-enabled v0.2.1 refresh recorded PR #4 open at `2d67e4512712a22d1bcf05e3599e03973af12e20` and PR #5 open at `1c98790d0a6e0fff3182ca067a1cbbaaa962a200`. Current network refresh is pending. Neither is merged.

- PR #4's Markdown literal formatting remains a relevant independent display fix. Candidate report formatting and evidence fields have changed, so a rebase and re-run would be required before approval.
- PR #5 adds a valuable distinction between verified target disappearance and unverified metadata. The candidate now requires actual binary evidence before confirming loss; a metadata-only synthetic baseline must REVIEW. Rebase/update the assertion to reflect that safety contract, and keep the new compiler-built XCFramework target tests.
- The CLI help issue's requested subcommand help was introduced in 0.2.1. The 0.2.2 candidate adds `-h`, `help COMMAND`, and `version` aliases and corresponding CLI regression checks. Review the issue status when network access is available; closure remains a maintainer decision.
- `SECURITY.md` directs users to private vulnerability reporting when enabled. The previously verified repository setting was disabled. Enabling GitHub private vulnerability reporting is recommended subject to maintainer approval; no setting has been changed.
- Prior hosted macOS runner allocation cancellations were resolved by retry. The current local compiler concurrency/timeouts are separately recorded in [v0.2.2 qualification](v0.2.2-readiness.md). Current hosted CI results require an exact candidate commit and a network-enabled run.

- The v0.2.2 draft release notes use absolute repository documentation links so the same Markdown resolves from GitHub Releases. Historical published release-body link updates require maintainer approval and network-enabled access.

## v0.2.2 publication review

The final exact-commit qualification refreshed PRs #4 and #5. Both remain open and their current patches conflict with the hardened implementation. PR #4 covers Markdown reporting and requires a rebase. PR #5 covers target provenance and requires a rebase plus alignment with binary-validated target evidence: missing binary evidence requires review. CLI help issue #1 remains open, with aliases and subcommand help tested in v0.2.2. Issue #2 concerns Markdown generic signature rendering and remains relevant to PR #4. Issue #3 concerns unsupported target handling; actual binary-backed target tests address the safety concern, and PR #5 still needs updating to the current metadata policy. Both issues remain open. Private vulnerability reporting is disabled. All ten qualification workflows passed. No PR was merged, no issue was closed, and repository settings were not changed.
