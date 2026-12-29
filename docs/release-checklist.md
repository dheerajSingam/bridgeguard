# Release qualification checklist

The public `0.1.0` release was published on 27 December 2026 from commit `4039331`. The Plugin Portal lists 0.1.0 and its public marker POM returned HTTP 200. The hardened candidate now identifies as `0.2.0`. **Current assessment: NO-GO for publication until the remaining qualification gates pass and the maintainer approves.** [Public release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) · [Plugin Portal](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.1.0).

## Current hardened version

The hosted evidence below is for the development commit `79cbab7` and precedes the final version bump. [Machine-readable hosted results, artifact checksums and exact run IDs](hardening/hosted-qualification-79cbab7.json) · [Previous local qualification](hardening/final-qualification-results.json).

| Gate | Status | Evidence or remaining condition |
| --- | --- | --- |
| Core and rule correctness | COMPLETED | Hosted core and model benchmark passed; 42/42 expected classifications. |
| Actual Apple framework and cinterop checks | COMPLETED | [Full native ABI run](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570278394) passed, including 25/25 selected compiler-use agreements, actual 25-case Gradle ABI validation, static/dynamic XCFrameworks, configured/missing dependency and separate Objective-C overload probes. |
| Complete JVM/CLI regression suite | PARTIALLY COMPLETED | Hosted Core and Linux/macOS CLI passed, Ubuntu Gradle TestKit passed. Dedicated Swift extraction and Apple Gradle jobs failed to acquire a runner. Final candidate exact-commit tests pending. |
| CLI distribution | PARTIALLY COMPLETED | Hosted [development packaging](https://github.com/dheerajSingam/bridgeguard/actions/runs/52569788847) passed clean JDK17 verification and SHA-256. Final-version local ZIP prepared and clean installed; conventional 0.2.0 distribution and exact-commit CI remain pending. |
| Gradle integration and staging | PARTIALLY COMPLETED | Ubuntu TestKit/staging passed [run 52569788801](https://github.com/dheerajSingam/bridgeguard/actions/runs/52569788801). Apple KMP task/configuration-cache job failed before runner assignment. |
| Fresh public 0.1.0 Plugin Portal install | PARTIALLY COMPLETED | Public marker POM returned HTTP 200; the isolated hosted Gradle consumer [run 52570058529](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570058529) did not acquire a macOS runner. The marker request establishes availability only. |
| Published CLI README quick start | COMPLETED | Ubuntu public-install job in [run 52570058529](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570058529) succeeded, with the exact README script, log and BG002 report downloaded and inspected. |
| Hosted CI exact final commit | PARTIALLY COMPLETED | Development commit core, CLI, packaging, regular and expanded external evaluation, and manual full native feasibility passed. Four workflows reported failure with cancelled unassigned Apple jobs and no failed test steps. Final version needs fresh exact-commit verification. |
| External library breadth | COMPLETED | [Expanded hosted evaluation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570223925) observed 7 pairs across 6 projects, including Ktor, all 12 extra usage probes, and one confirmed Okio Swift regression. Scope and structural uncertainty are documented in [external evidence](../benchmarks/external-projects/README.md). |
| Toolchain migration | PARTIALLY COMPLETED | Real deployment mismatch and controlled Swift version mismatch reported correctly; older Swift toolchain could not import the SDK. Two-version live success remains unverified. |
| External pull requests | COMPLETED | Reviewed both open PRs; neither was merged. See [PR review](hardening/external-pr-review.md). |
| Documentation and claims | COMPLETED | Version-specific onboarding, measured cohorts, failure policies and support boundaries documented. |
| Release artifacts and notes | PARTIALLY COMPLETED | Final version and [release notes](releases/v0.2.0.md) prepared, local clean ZIP verified. Final hosted package/checksum, Portal validate-only workflow and approval pending. |
| Release publication and clean 0.2.0 public installation | BLOCKED | Requires qualification and explicit approval before release and Portal submission. Clean public installation follows public availability. |

## Reproduce qualification

Use a macOS Apple silicon host with Xcode, JDK 21 and network-enabled Gradle. Run `scripts/verify-release-host.sh` for conventional build, distribution, staged installation and external evaluation. Use `scripts/verify-public-plugin.sh` for the immutable public plugin, and execute the manually dispatched [published install workflow](../.github/workflows/prelaunch.yml) for the README downloads. The [CI guide](hardening/ci-verification.md) lists expanded framework matrix and verification jobs. Review the uploaded reports at the exact commit proposed for release.

The release preparation workflow runs tests and packages the version in `VERSION`. Publication requires an explicit manual dispatch and a final (non-development) version; the job verifies required workflows for the exact commit. Portal submission is also separately dispatched after the corresponding GitHub release exists. The maintainer must approve both actions. See the [Gradle publication guide](gradle-plugin.md).

## Historical public version

- The [0.1.0 release workflow](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083591132) published and verified the standalone ZIP and SHA256SUMS using a clean JDK 17 environment.
- Official Portal [validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52081442929/attempts/2) and [submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083788480) succeeded. The listing and marker are publicly available; isolated public installer qualification is tracked above.
- The [pre-launch status](hardening/historical-prelaunch-status.json) records sample asset upload and checksum, successful feasibility retry and all seven successful workflow conclusions for `5929326`; the [published quick start](https://github.com/dheerajSingam/bridgeguard/actions/runs/52276820412) passed before this hardening work.
- The historical report-derived and external evaluation results are preserved in [benchmarks](../benchmarks/README.md). The earlier feasibility runner acquisition failure is documented in [run 52088680435](https://github.com/dheerajSingam/bridgeguard/actions/runs/52088680435) and [PROGRESS.md](../PROGRESS.md).
