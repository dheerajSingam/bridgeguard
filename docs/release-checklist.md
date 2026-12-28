# BridgeGuard 0.1.0 release checklist

This checklist tracks release qualification separately from implementation. A local test does not establish the status of a remote workflow or public registry.

| Item | Status | Evidence or remaining condition |
| --- | --- | --- |
| All GitHub Actions verification workflows pass | Verified | All seven push verification workflows passed on release commit `4039331`, including the actual macOS KMP example using the staged Maven publication. [Actions results](https://github.com/dheerajSingam/bridgeguard/actions?query=event%3Apush+branch%3Amain). |
| Practical unchanged framework comparison | Verified | Identical nonempty normalized observations with matching extraction provenance pass exit 0 by default; incomplete structural coverage stays in the report. Strict mode still exits 3. Actual body-only and formatting controls now exit 0; a changed public inventory exits 3. |
| Clean standalone CLI installation | Verified | Clean JDK 17 installation passed on Linux and macOS for `4039331`; the release workflow also verified the exact archive and its checksum. |
| Clean Gradle plugin installation | Verified | Both OS jobs verified the staged marker, Maven metadata, JAR, sources and fresh consumer Gradle home. The macOS KMP example also successfully ran all five plugin tasks. Public Portal installation awaits approval. [Integration run](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770). |
| Publish v0.1.0 on GitHub Releases | Verified | Published December 27, 2026 from `4039331` with the checked ZIP and SHA256SUMS. [Release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0). |
| Verify Gradle Plugin Portal namespace | Validated; review pending | Official Portal validation succeeded for `io.github.dheerajsingam.bridgeguard`. Registry availability and final ownership approval remain to be confirmed. [Validation run](https://github.com/dheerajSingam/bridgeguard/actions/runs/52081442929/attempts/2). |
| Publish the Gradle plugin | Submitted; review pending | Official Portal submission succeeded on December 27, 2026. Public registry availability and clean installation from the Portal remain to be verified after approval. [Submission run](https://github.com/dheerajSingam/bridgeguard/actions/runs/52083788480). |
| Test five external KMP projects | Verified | Twelve independent framework builds, six observed pairs across five upstream libraries, all six unchanged controls passed, and all six contract statuses agreed with the independent Swift compiler. One confirmed Okio regression. [Measured results](../benchmarks/external-projects/ci-results.json). |
| Expand benchmark using report-derived real-world regressions | Verified | Four independent real framework pairs, one compiler-option workaround, three confirmed Swift regressions, and one malformed import diagnosed correctly by the hardened release. |

## Release verification

Run the checks in [GitHub Actions](https://github.com/dheerajSingam/bridgeguard/actions) for the final main commit, then review the report artifacts. The local equivalent uses the normal network-enabled macOS host and can be run with `scripts/verify-release-host.sh`.

The [external dependency harness](../benchmarks/external-projects/README.md) and [report-derived benchmark](../benchmarks/real-world/README.md) retain evidence and explain their scopes. External source-use hypotheses may differ from independently measured Swift compiler results; inconclusive builds and disagreements remain failures for qualification.

## GitHub Releases

When all required checks for the current main commit are successful, run the **Release preparation** workflow with `publish` enabled. The publication job verifies that exact commit and workflow success again, checks the distribution checksum, and creates the `v0.1.0` release with the ZIP and SHA256SUMS. A normal push creates only the build artifact.

## Gradle Plugin Portal

Follow the [publication instructions](gradle-plugin.md). The maintainer creates the Portal account, links the owning GitHub identity, and generates the Portal API key and secret. Store them in GitHub Actions secrets `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET` if using the manual **Publish Gradle plugin** workflow. Run validation first, then enable `submit` after the matching GitHub release exists. The first Portal submission may require manual approval.

## Pre-launch verification

| Check | Evidence and reproduction |
| --- | --- |
| Feasibility CI rerun | [December 27 run and annotations](https://github.com/dheerajSingam/bridgeguard/actions/runs/52088680435). Its failed macOS job could not acquire a hosted runner. Check the latest attempt. |
| Public Gradle Plugin Portal availability | [Versioned listing](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.1.0). The submission succeeded and public approval remains pending as of the latest recorded registry check. |
| Clean installation of published CLI | Run the [Published CLI quick start](https://github.com/dheerajSingam/bridgeguard/actions/workflows/prelaunch.yml) workflow. It installs downloaded release assets in a new Ubuntu runner with JDK 17. |
| README-only quick start | The same workflow extracts and executes the README's command block. Its logs verify the unchanged exit-0 comparison and BG002 exit-1 regression. |
| Downloadable demonstration | [Five-minute sample](../examples/quick-start/README.md) with reproducible ZIP and checksum. |
| GitHub issue templates | [Bug report form](../.github/ISSUE_TEMPLATE/bug_report.yml) and [feature request form](../.github/ISSUE_TEMPLATE/feature_request.yml). |
| Contributor starter issues | [Good first issues](https://github.com/dheerajSingam/bridgeguard/issues?q=is%3Aissue+is%3Aopen+label%3A%22good+first+issue%22). |
| Compatibility matrix | [Supported platforms and toolchains](supported-platforms.md). |
