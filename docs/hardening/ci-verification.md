# CI coverage and qualification

The workflows below cover development builds. The published v0.1.0 artifacts and Plugin Portal coordinates remain unchanged. A successful historical release workflow is evidence about that release commit, and qualification of the hardened development version requires new runs on its exact commit.

| Workflow | Development verification |
| --- | --- |
| [`core.yml`](../../.github/workflows/core.yml) | JVM compatibility rules, snapshot handling and artifact resolver tests on Linux. |
| [`extraction.yml`](../../.github/workflows/extraction.yml) | Live Swift extraction, compiler command tests and consumer contracts on ARM64 macOS with pinned Xcode. |
| [`cli.yml`](../../.github/workflows/cli.yml) | Gradle CLI distribution, isolated JDK 17 clean installation, complete CLI shell regression suite against the packaged launcher and portable sample comparison with SHA-256 verification on Linux and macOS. |
| [`gradle-plugin.yml`](../../.github/workflows/gradle-plugin.yml) | TestKit, fresh staged Maven consumer, real KMP framework baseline, integrated Swift fixtures, configuration-cache reuse, compatible addition and confirmed regression. |
| [`feasibility.yml`](../../.github/workflows/feasibility.yml) | Historical KMP regression reproduction, complete authored real-native matrix and live BridgeGuard replay, Gradle Kotlin ABI validation, actual static/dynamic XCFrameworks and cinterop dependency tests. The portable job also exercises external evaluation runner unit tests. |
| [`external-evaluation.yml`](../../.github/workflows/external-evaluation.yml) | Published open-source dependency version pairs and their unchanged Swift usage. Manual runs can expand usage patterns and opt into the experimental Ktor export. |
| [`prelaunch.yml`](../../.github/workflows/prelaunch.yml) | Manual public current-version Plugin Portal resolution in an isolated Gradle home and published CLI quick start from README download commands. |
| [`release.yml`](../../.github/workflows/release.yml) | Model benchmark, CLI packaging and checksums. Public release creation is gated by explicit workflow input and qualifying runs on the exact final-version commit. |

The real-framework workflow builds and checks the authored Kotlin/Native cases on push and pull request. A prediction that differs from measured Swift compiler behavior is retained in the evidence. Failed framework builds, unmeasured usage, failed corpus replay and missing extraction evidence fail qualification. The selected push and pull request ABI cases cover unchanged APIs, addition, removal, ordinary rename, exported-name rename, required protocol member addition and return nullability. Manual dispatch defaults to all Gradle ABI scenarios (`full_abi`) and includes a separate Objective-C overload ambiguity experiment. The KMP compiler installation is reused by the matrix and artifact build. Generated matrix frameworks and XCFrameworks are uploaded with 14-day retention. Command logs, compiler diagnostics, API dumps, symbol graphs and BridgeGuard reports are uploaded separately.

The external evaluation workflow keeps the established published version pairs in its ordinary push job. Manual dispatch can set `extended_usage` and optionally `include_large_library`. The expanded Ktor case requires a successful framework export before it can yield a compatibility result.

## Local verification of the configured workflows

On ARM64 macOS with Xcode 26.3 and JBR 21.0.5, all nine workflow YAML files were parsed with Ruby/Psych. Their embedded Bash command blocks passed Bash syntax validation after substitution of GitHub expression placeholders. The changed shell scripts also passed `bash -n`. These static checks do not establish successful hosted workflow execution.

- The portable sample checksum, accepted unchanged comparison, captured `BG002` regression, exit codes and SemVer recommendation passed with the development launcher. `examples/quick-start/package.py --check` also verified deterministic repackaging.
- The full `cli/test.sh` suite passed against the development launcher, including live Apple importer checks, source regressions, missing dependencies, approved snapshot comparison with and without historical artifacts, and unchanged contracts.
- The two external evaluation runner unit tests and three toolchain evidence collector unit tests passed.
- The actual native artifact qualification script passed all six checks. Both static and dynamic XCFrameworks resolved the ARM64 simulator slice with authoritative metadata. The static-to-dynamic comparison returned 0, a real method-removal XCFramework returned 1 with a confirmed Swift consumer regression, and a device-only XCFramework returned 1 for the missing simulator target. The configured cinterop dependency returned 0, the missing candidate dependency returned 2, and malformed metadata returned 2. The resolver's 24 portable tests also passed for both artifact checks.

The sandbox denied Gradle's local lock communication socket and external DNS lookups. Full hosted CI, TestKit execution, public Plugin Portal resolution and the staged Gradle publication workflow remain unverified for the hardened commit. Run the workflows on an ordinary network-enabled host or GitHub Actions and retain their logs before claiming release qualification.

## Hosted qualification follow-up

The [hosted development-commit record](hosted-qualification-79cbab7.json) captures actual job outcomes, artifact SHA-256 values, and case-level results for `79cbab7`. Core, both CLI platforms, Gradle TestKit/staging on Ubuntu, release preparation, the full native ABI workflow, regular external evaluation, expanded external evaluation, and the public README quick-start job passed. The dedicated extraction job and three other Apple jobs had no assigned runner and no failed test steps, and their workflows concluded failure. They still require a retry. The public 0.1.0 marker is available; fresh isolated installation requires completion of the Apple installation job. The final 0.2.0 version needs exact-commit hosted qualification and validate-only Portal preparation before approval. See the [release checklist](../release-checklist.md).

The [final 0.2.0 exact-commit qualification](hosted-qualification-e9dbfe2.json) records all nine successful runs and approved publication outcomes. On the subsequent documentation checkout, the published-install workflow and sample pin 0.2.0 while preserving the original published sample archive. See the [release checklist](../release-checklist.md) for clean public installation evidence.
