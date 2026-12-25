# BridgeGuard 0.1.0 release checklist

This checklist tracks release qualification separately from implementation. A local test does not establish the status of a remote workflow or public registry.

| Item | Status | Evidence or remaining condition |
| --- | --- | --- |
| All GitHub Actions verification workflows pass | Pending | Six of seven workflows passed on `bc85cad`. Gradle plugin TestKit and fresh installation passed on both OSes; the macOS KMP example failed resolving the included build. The example now consumes the verified staged Maven publication and requires a new successful CI run. |
| Practical unchanged framework comparison | Verified | Identical nonempty normalized observations with matching extraction provenance pass exit 0 by default; incomplete structural coverage stays in the report. Strict mode still exits 3. Actual body-only and formatting controls now exit 0; a changed public inventory exits 3. |
| Clean standalone CLI installation | Verified | Local clean installation passed, as did GitHub Actions JDK 17 clean-install checks on Linux and macOS (`bc85cad`). |
| Clean Gradle plugin installation | Verified | Both OS jobs on `bc85cad` verified the staged marker, Maven metadata, JAR, sources and fresh consumer Gradle home. macOS also extracted real Kotlin export headers and checked identical observations. |
| Publish v0.1.0 on GitHub Releases | Pending | The dispatchable release workflow builds a checked ZIP and SHA256SUMS and checks successful workflows for the exact main commit before publishing. |
| Verify Gradle Plugin Portal namespace | Pending | Proposed public ID `io.github.dheerajsingam.bridgeguard` follows the author's GitHub namespace. Availability and ownership require a live registry check and Portal approval. |
| Publish the Gradle plugin | Pending | Official Portal client and manual validation/submission workflow are configured. Maintainer-linked Portal credentials and approval are required. |
| Test five external KMP projects | Verified | Twelve independent framework builds, six observed pairs across five upstream libraries, all six unchanged controls passed, and all six contract statuses agreed with the independent Swift compiler. One confirmed Okio regression. [Measured results](../benchmarks/external-projects/ci-results.json). |
| Expand benchmark using report-derived real-world regressions | Verified | Four independent real framework pairs, one compiler-option workaround, three confirmed Swift regressions, and one malformed import diagnosed correctly by the hardened release. |

## Release verification

Run the checks in [GitHub Actions](https://github.com/dheerajSingam/bridgeguard/actions) for the final main commit, then review the report artifacts. The local equivalent uses the normal network-enabled macOS host and can be run with `scripts/verify-release-host.sh`.

The [external dependency harness](../benchmarks/external-projects/README.md) and [report-derived benchmark](../benchmarks/real-world/README.md) retain evidence and explain their scopes. External source-use hypotheses may differ from independently measured Swift compiler results; inconclusive builds and disagreements remain failures for qualification.

## GitHub Releases

When all required checks for the current main commit are successful, run the **Release preparation** workflow with `publish` enabled. The publication job verifies that exact commit and workflow success again, checks the distribution checksum, and creates the `v0.1.0` release with the ZIP and SHA256SUMS. A normal push creates only the build artifact.

## Gradle Plugin Portal

Follow the [publication instructions](gradle-plugin.md). The maintainer creates the Portal account, links the owning GitHub identity, and generates the Portal API key and secret. Store them in GitHub Actions secrets `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET` if using the manual **Publish Gradle plugin** workflow. Run validation first, then enable `submit` after the matching GitHub release exists. The first Portal submission may require manual approval.
