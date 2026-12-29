# Release qualification checklist

The public `0.1.0` release was published on 27 December 2026 from commit `4039331`. The maintainer reports Gradle Plugin Portal approval. Its seven GitHub push-verification workflows passed, including staged Maven consumer verification and the real KMP sample. The subsequent pre-launch commit `5929326` also passed all seven workflows and the published README-only quick-start workflow, as recorded in [historical pre-launch status](hardening/historical-prelaunch-status.json). The local development build is `0.2.0-dev`; the proposed next release is `0.2.0` after review and qualification. **Current assessment: NO-GO for the hardened release until critical Gradle and hosted CI gates pass.** [Published release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) · [Historical integration run](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770) · [Plugin Portal 0.1.0](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.1.0).

## Current hardened version

| Gate | Status | Evidence or remaining condition |
| --- | --- | --- |
| Core and rule correctness | COMPLETED | Offline model suite 42/42 and real native matrix 25/25 selected compiler-use agreements; historical and current evidence separated. |
| Actual Apple framework and cinterop checks | COMPLETED | [Actual resolver/CLI evidence](../fixtures/hardening-artifacts/observations.json) includes static/dynamic, removed API, missing slice and configured/missing dependency behavior. |
| Complete JVM/CLI regression suite | PARTIALLY COMPLETED | Final offline 38 core checks, 24 resolver checks, six Swift extractor, three compiler extractor, ten consumer groups, 14 Python tests and four direct policy JUnit tests passed. Packaged CLI full shell suite passed all 11 groups. Conventional Gradle check and runtime TestKit blocked. [Final results](hardening/final-qualification-results.json). |
| New development CLI distribution | PARTIALLY COMPLETED | Offline development ZIP built twice byte-identically, verified SHA-256 and notices, clean HOME/working directory JBR21 and packaged CLI suite passed. Conventional Gradle ZIP and fresh JDK17 runtime await CI. |
| Current Gradle integration and staging | PARTIALLY COMPLETED | Integration implemented and Java/TestKit sources compile; staged/runtime TestKit and configuration-cache tests need network-enabled Gradle host or CI execution. |
| Fresh public 0.1.0 Plugin Portal install | BLOCKED | Clean isolated project attempted using Portal only. Gradle denied local socket before resolution; direct DNS failed. [Public sample](../examples/public-kmp/README.md). |
| Published CLI README quick start | PARTIALLY COMPLETED | The exact unchanged public README commands passed on a fresh hosted runner [run 52276820412](https://github.com/dheerajSingam/bridgeguard/actions/runs/52276820412) before hardening. Tracked sample checksum and current local comparison verified; a new public download attempt was blocked by DNS. |
| Hosted CI current commit | BLOCKED | [CI configuration and local checks](hardening/ci-verification.md); new workflows await push and actual execution; `git push origin main` was attempted and returned 128 due GitHub DNS failure. |
| External library breadth | PARTIALLY COMPLETED | Six historical version pairs across five real projects; expanded probes and Ktor have no new compiler observations due blocked Gradle/DNS. [External evidence](../benchmarks/external-projects/README.md). |
| Toolchain migration | PARTIALLY COMPLETED | Real deployment mismatch and controlled Swift version mismatch reported correctly; older Swift toolchain could not import the SDK. Two-version live success remains unverified. |
| Documentation and claims | COMPLETED | Version-specific onboarding, measured cohorts, failure policies and support boundaries documented. |
| Release artifact review and final approval | PARTIALLY COMPLETED | Final package/checksum/license review and release notes are part of qualification. Obtain maintainer approval before selecting final version and dispatching publication. |
| Release publication and Slack announcement | NOT APPLICABLE | Development qualification only. Publication and external announcement require maintainer approval. |

## Reproduce qualification

Use a macOS Apple silicon host with Xcode, JDK 21 and network-enabled Gradle. Run `scripts/verify-release-host.sh` for conventional build, distribution, staged installation and external evaluation. Use `scripts/verify-public-plugin.sh` for the immutable public plugin, and execute the manually dispatched [published install workflow](../.github/workflows/prelaunch.yml) for the README downloads. The [CI guide](hardening/ci-verification.md) lists expanded framework matrix and verification jobs. Review the uploaded reports at the exact commit proposed for release.

The release preparation workflow runs tests and packages the version in `VERSION`. Publication requires an explicit manual dispatch and a final (non-development) version; the job verifies required workflows for the exact commit. Portal submission is also separately dispatched after the corresponding GitHub release exists. The maintainer must approve both actions. See the [Gradle publication guide](gradle-plugin.md).

## Historical public version

- The [0.1.0 release workflow](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083591132) published and verified the standalone ZIP and SHA256SUMS using a clean JDK 17 environment.
- Official Portal [validation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52081442929/attempts/2) and [submission](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083788480) succeeded. Fresh public installation remains unverified after approval.
- The [pre-launch status](hardening/historical-prelaunch-status.json) records sample asset upload and checksum, successful feasibility retry and all seven successful workflow conclusions for `5929326`; the [published quick start](https://github.com/dheerajSingam/bridgeguard/actions/runs/52276820412) passed before this hardening work.
- The historical report-derived and external evaluation results are preserved in [benchmarks](../benchmarks/README.md). The earlier feasibility runner acquisition failure is documented in [run 52088680435](https://github.com/dheerajSingam/bridgeguard/actions/runs/52088680435) and [PROGRESS.md](../PROGRESS.md).
