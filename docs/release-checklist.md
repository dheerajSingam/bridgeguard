# Release qualification checklist

**Current candidate: [v0.2.3 qualification](hardening/v0.2.3-readiness.md) — NO-GO pending hosted exact-commit CI and staged Gradle verification.** The later v0.2.2 audit found release-blocking false PASS and baseline/report integrity defects. Fixes and local evidence are recorded in the candidate report; no candidate publication has been requested or performed.

**Previously qualified published release: [v0.2.2 qualification](hardening/v0.2.2-readiness.md) — qualified for experimental public testing within the then-tested configurations.** All ten hosted qualification workflows, authorized GitHub and Portal publication, and clean public installation passed. See the [final evidence report](hardening/v0.2.2-hosted-qualification.md) and [publication evidence](hardening/v0.2.2-publication.json). Earlier releases and their tested cohorts remain recorded below.

## v0.2.2 pre-launch follow-up

| Check | Status |
| --- | --- |
| Actual public Gradle Plugin Portal installation and public CLI clean install | COMPLETED |
| Public-install CI pins 0.2.2 and validates legacy REVIEW/3 | COMPLETED, [updated public-install CI](https://github.com/dheerajSingam/bridgeguard/actions/runs/53190242815) |
| Exact release end-to-end qualification | COMPLETED, all ten workflows. Updated public-install CI also passed. |
| Independent fresh KMP project, compatible addition, breaking removal, overload comparison and direct Swift evidence | COMPLETED, [independent KMP evidence](hardening/v0.2.2-independent-public-kmp.json) |
| Actual XCFramework and larger external-library evaluations | COMPLETED for measured scenarios, including Ktor and separate actual public CLI ambiguity control |
| False-negative and unnecessary block investigations | COMPLETED for reproduced audit and dependency cases; independent addition and breaking usage classifications matched direct Swift |
| Install/configuration, actionable verdicts, baseline updates/migration and dependency troubleshooting | COMPLETED for measured cases, including explicit CLI snapshot update of an isolated approved copy |
| Current version references and refreshed actual CLI demo | COMPLETED |
| README bash and zsh post-download replay on actual public ZIP | COMPLETED; verbatim public-download CI rerun passed |
| Supported platforms, limitations, benchmarks, PRs and issues | COMPLETED; unavailable configurations and open PR status documented |

The independent public-plugin case used a fresh `ParcelAuditKit` KMP project and Gradle home. Unchanged and added APIs passed, removal and overload changes failed, and the affected Swift expressions confirmed both failures. The original baseline remained unchanged. A separate actual Objective-C ambiguity case returned FAIL/1 for the broken nil call and REVIEW/3 for the typed call that compiled. The published source remains commit `84b56e3`; the new consumer workflow ran on documentation/test commit `d143fa4`. The latter's repeat push workflows are separate from release qualification; the CLI and Gradle repeat attempts reported failure, awaiting job-evidence classification, while native and external repeats were still running at the latest observation.

## Historical v0.2.0 qualification

The public `0.1.0` release was published on 27 December 2026 from commit `4039331`. The Plugin Portal lists 0.1.0, its public marker POM returned HTTP 200, and the isolated public installation passed. The earlier hardened release is `0.2.0` at commit `e9dbfe28ea1c9269d3a55025f2bc7a92fad4f1b0`. **Assessment at v0.2.0 publication: GO for public testing on documented supported configurations.** GitHub v0.2.0 and the Gradle Plugin Portal version are publicly available. The clean public CLI and isolated KMP plugin installation both succeeded after maintainer-approved publication. [v0.2.0 release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.2.0) · [Plugin Portal 0.2.0](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.2.0).

## v0.2.0 hardened version

All seven exact-commit push workflows, the public installation workflow and the Portal validate-only workflow completed successfully. Previously cancelled macOS jobs had no assigned runner and no failed step. Their retries succeeded. [Machine-readable final-commit evidence](hardening/hosted-qualification-e9dbfe2.json) · [Development-commit evidence](hardening/hosted-qualification-79cbab7.json).

| Gate | Status | Evidence or remaining condition |
| --- | --- | --- |
| Core and rule correctness | COMPLETED | [Core](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090478) and hosted model benchmark passed; 42/42 expected classifications. |
| Actual Apple framework and cinterop checks | COMPLETED | [Final native feasibility](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090349/attempts/3) passed, including 25/25 selected compiler-use agreements, seven actual Gradle ABI checks, static/dynamic XCFrameworks and configured/missing dependency behavior. The prior [full 25-case Gradle ABI run](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570278394) is preserved separately. |
| Complete JVM/CLI regression suite | COMPLETED | [Linux/macOS CLI](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090233), [Swift extraction and contracts](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090474/attempts/3) and Gradle TestKit succeeded. |
| CLI distribution | COMPLETED | [Final packaging](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090236) passed clean JDK17 verification. Downloaded ZIP, checksum, license, notices, Java class target and local clean installation verified. SHA-256 `dfbcc241c28e407483aefe25688ada525df683b5f4b4af519226b13dec66bed7`. |
| Gradle integration and staging | COMPLETED | [Linux/macOS Gradle integration](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090220) passed. macOS ran 10 tests with no skips/failures; Linux ran six with four Apple-only skips. Actual KMP example verified configuration cache, integrated contracts, passing addition, failing regression and preserved baseline. |
| Fresh public 0.1.0 Plugin Portal install | COMPLETED | Public marker POM HTTP 200 and [isolated public Gradle installation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52618410641/attempts/3) passed using a fresh Gradle user home and public repositories. Baseline creation, compatible body change, strict/relaxed addition policy, compiler regression, cache reuse and approved baseline preservation asserted. |
| Published CLI README quick start | COMPLETED | The public-install job in [run 52618410641](https://github.com/dheerajSingam/bridgeguard/actions/runs/52618410641) downloaded and ran the published 0.1.0 README exactly. The version-adjusted post-download commands also passed locally using the downloaded hosted 0.2.0 ZIP and historical sample. After publication, the public 0.2.0 archive and sample checksums passed, and the exact updated README comparison commands were replayed in an isolated home using those downloads. |
| Hosted CI exact final commit | COMPLETED | All seven push workflows above passed for `e9dbfe2`. |
| External library breadth | COMPLETED | [Final regular evaluation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52613090347) observed all six pairs and reproduced the Okio regression. [Expanded development-commit evaluation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570223925) observed seven pairs across six projects and all 12 additional usage probes. [External evidence](../benchmarks/external-projects/README.md). |
| Toolchain migration | PARTIALLY COMPLETED | Real deployment mismatch and controlled Swift version mismatch reported correctly; older Swift toolchain could not import the SDK. Two-version live success remains unverified. |
| External pull requests | COMPLETED | Reviewed both open PRs; neither was merged. See [PR review](hardening/external-pr-review.md). |
| Documentation and claims | COMPLETED | Version-specific onboarding, measured cohorts, failure policies and support boundaries documented. |
| Release artifacts, notes and Portal preparation | COMPLETED | Final version, [release notes](releases/v0.2.0.md), clean hosted ZIP and checksum verified. [Official Portal validate-only](https://github.com/dheerajSingam/bridgeguard/actions/runs/52618415722/attempts/3) passed; submission was skipped. |
| Release publication and clean 0.2.0 public installation | COMPLETED | Maintainer approved both. [GitHub release](https://github.com/dheerajSingam/bridgeguard/actions/runs/52721157557) and [Portal submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52721539791) succeeded. Fresh public CLI and KMP installation verified, including passing unchanged/compatible addition, source-breaking `BG002` and confirmed Swift compiler failure, configuration-cache reuse and baseline preservation. |

## Clean published 0.2.0 installation evidence

On 30 December 2026, a fresh Gradle user home and a Portal-only plugin management configuration resolved the public 0.2.0 marker, module metadata and JAR. The environment used JBR 21.0.5, Gradle 8.14.3, Kotlin 2.3.21, ARM64 macOS 15.7.9, Xcode 26.3 and Swift 6.2.4. The public plugin JAR SHA-256 was `68a571d21296e0416de5cbc7603d55099d4d4eb2217f62463ea2d7fa2da5f7aa`. The public CLI ZIP checksum matched the qualified hosted artifact. License and notices matched the repository in both distributions.

| Public KMP scenario | Exit | Structural evidence | Swift contracts |
| --- | --- | --- | --- |
| Configuration and initial baseline | 0 | Approval created explicitly | — |
| Unchanged | 0 | INCONCLUSIVE, accepted unchanged observations | PASSED, compiler 0 / 0 |
| Configuration cache reuse | 0 | Approved snapshot preserved | PASSED |
| Ordinary method addition | 0 | INCONCLUSIVE, accepted confirmed compatible additions (BG015) | PASSED, compiler 0 / 0 |
| Swift-exported rename with relaxed inconclusive policy | 1 | BREAKING (BG002) | CONFIRMED_INCOMPATIBILITY, compiler 0 / 1 |

The unchanged Swift consumer failed with `error: value of type 'Service' has no member 'read'` only on the candidate. The approved snapshot was byte-identical before and after the checks. These results are bounded to the tested configurations and supplied fixtures. See the [machine-readable evidence](hardening/hosted-qualification-e9dbfe2.json).

## Reproduce qualification

Use a macOS Apple silicon host with Xcode, JDK 21 and network-enabled Gradle. Run `scripts/verify-release-host.sh` for conventional build, distribution, staged installation and external evaluation. Use `scripts/verify-public-plugin.sh` for the immutable public plugin, and execute the manually dispatched [published install workflow](../.github/workflows/prelaunch.yml) for the README downloads. The [CI guide](hardening/ci-verification.md) lists expanded framework matrix and verification jobs. Review the uploaded reports at the exact commit proposed for release.

The release preparation workflow runs tests and packages the version in `VERSION`. Publication requires an explicit manual dispatch and a final (non-development) version; the job verifies required workflows for the exact commit. Portal submission is also separately dispatched after the corresponding GitHub release exists. The maintainer must approve both actions. See the [Gradle publication guide](gradle-plugin.md).

## Historical public version

- The [0.1.0 release workflow](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083591132) published and verified the standalone ZIP and SHA256SUMS using a clean JDK 17 environment.
- Official Portal [validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52081442929/attempts/2) and [submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083788480) succeeded. The listing and marker are publicly available; isolated public installer qualification passed as documented above.
- The [pre-launch status](hardening/historical-prelaunch-status.json) records sample asset upload and checksum, successful feasibility retry and all seven successful workflow conclusions for `5929326`; the [published quick start](https://github.com/dheerajSingam/bridgeguard/actions/runs/52276820412) passed before this hardening work.
- The historical report-derived and external evaluation results are preserved in [benchmarks](../benchmarks/README.md). The earlier feasibility runner acquisition failure is documented in [run 52088680435](https://github.com/dheerajSingam/bridgeguard/actions/runs/52088680435) and [PROGRESS.md](../PROGRESS.md).
