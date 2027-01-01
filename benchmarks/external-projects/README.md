# External KMP project evaluation

Evaluate actual published Kotlin/Native code from five upstream open-source projects. Each case uses a small isolated umbrella project to export the published Native dependency using Kotlin 2.3.21. Gradle resolves the pinned versions through their published KMP metadata. Both baseline and candidate are independently compiled for ARM64 iOS simulator. These projects test the Apple-facing surface of real third-party artifacts as consumed by a downstream KMP project, without requiring unrelated Android, JVM or upstream CI setup.

| Upstream project | Pinned dependency versions | Swift usage being evaluated |
| --- | --- | --- |
| [kotlinx-datetime](https://github.com/Kotlin/kotlinx-datetime/blob/master/CHANGELOG.md#070) | 0.6.2 → 0.7.0 | The old LocalDate day property. Upstream documented an incompatible rename. |
| [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization/releases/tag/v1.8.1) | 1.8.0 → 1.8.1 | Json configuration property. |
| [Okio](https://github.com/square/okio/blob/master/CHANGELOG.md#version-391) | 3.9.0 → 3.9.1 | ByteString Base64 encoding call. |
| [Kermit](https://github.com/touchlab/Kermit/releases/tag/2.0.6) | 2.0.4 → 2.0.6 | Logger tag property. |
| [Koin](https://github.com/InsertKoinIO/koin/releases/tag/4.1.0) | 4.0.0 → 4.1.0 | Closing a KoinApplication (type-check only). |

The additional `okio-native-base64-regression` case uses 3.17.0 → 3.18.0. The [Okio release notes](https://github.com/square/okio/blob/master/CHANGELOG.md#version-3181) acknowledge a Kotlin/Native binary signature incompatibility in 3.18.0. A binary incompatibility does not establish a Swift source incompatibility, so the case leaves the expected Swift outcome unset. The runner reports the compiler's actual result.

## Run on macOS

Prerequisites: ARM64 iOS simulator SDK and Xcode, Python 3, a working JDK/Gradle host, and access to Maven Central (or an already populated local Gradle cache). From the BridgeGuard checkout:

```sh
./gradlew --no-daemon :cli:installDist
python3 benchmarks/external-projects/run.py \
  --cli cli/build/install/bridgeguard/bin/bridgeguard \
  --output benchmarks/external-projects/build/evaluation \
  --include-regressions
```

Use `--gradle /path/to/gradle` if a local verified 8.14.3 distribution is installed. Use `--case datetime-day-rename` for a single case or omit `--include-regressions` for the five-project cohort. Pass `--offline` only when all dependencies are cached. The output path must be new. Real artifacts, generated build scripts, source, compiler diagnostics, versions, timings and individual JSON reports remain under that folder.

The runner compares the baseline to itself using the exact same fixture to establish that the chosen Swift names and usages compile, then compares the independent candidate. An independent Swift import probe and type-check also runs for each framework; BridgeGuard must agree with the verified compiler result. Each build is attempted separately; a missing framework, failed extraction, failed baseline, dependency error or unavailable compiler leaves the case inconclusive. Project-authored source-compatibility hypotheses and their upstream sources are recorded in [cases.json](cases.json), never substituted for actual observations. A mismatch is retained in the results. Exit 2 means at least one case lacked a real observation, exit 1 means all cases observed with at least one hypothesis mismatch, and exit 0 means all cases observed with no hypothesis mismatches. A confirmed break can be an expected benchmark result.

The sample exports the named published dependency, and the observed API is the generated umbrella framework. Transitive dependency versions may change according to upstream metadata. The study does not run upstream projects' own build or test suites, establish ABI/runtime behavior, or measure all possible Swift API use sites.

## Actual initial attempt

The [measured sandbox attempt](sandbox-attempt.json) includes all six cases. Twelve real Gradle framework tasks failed at service initialization because the sandbox denied a required Gradle local socket. Independent Maven Central and GitHub probes also failed to resolve their hosts. The cache available during this evaluation contains no required external-project iOS KLibs. Zero external projects were successfully evaluated, so there are no observed upgrade or Swift compatibility labels in this attempt. Run the above commands on the ordinary macOS host or a macOS CI runner to obtain real results.

## Measured macOS CI results

The [external KMP evaluation run](https://github.com/dheerajSingam/bridgeguard/actions/runs/51811194144) completed on commit `bc85cad1cac2de6efffa03bad5ce8124e9f65e0b` using Xcode 26.0.1, Swift 6.2, Kotlin 2.3.21, Gradle 8.14.3 and Temurin 21.0.13.1. All twelve frameworks built successfully, and all six independent baseline Swift imports and type-checks passed. BridgeGuard contract results agreed with direct Swift type-checks of the selected usages in every case. The [machine-readable results](ci-results.json) include observed declaration counts, build times, diagnostic evidence and the originating artifact checksum.

| Version pair | Swift contract | BridgeGuard exit |
| --- | --- | --- |
| kotlinx-datetime 0.6.2 → 0.7.0 | Passed | 3 |
| kotlinx.serialization 1.8.0 → 1.8.1 | Passed | 3 |
| Okio 3.9.0 → 3.9.1 | Passed | 0 |
| Kermit 2.0.4 → 2.0.6 | Passed | 0 |
| Koin 4.0.0 → 4.1.0 | Passed | 3 |
| Okio 3.17.0 → 3.18.0 | Confirmed incompatibility | 1 |

All six baseline-versus-itself controls exited 0. The datetime rename hypothesis was disproved for the tested usage (the old Swift property remained usable). The Okio regression was measured independently: an unchanged `ByteString.base64()` call failed because the generated API requires an `includePadding` argument. The three exit-3 observations retain structural uncertainty or potential changes despite passing the selected source contracts. These measurements cover selected Swift use sites across five published libraries.

## Hardening expansion

The initial six version-pair measurements above tested a single unchanged Swift usage for each pair. The expanded runner preserves these primary hypotheses and can independently compile additional usage patterns against the same two artifacts. A baseline source that cannot be compiled is recorded as inconclusive. Only patterns that passed the baseline and produced a normal candidate compiler result are collected into one additional BridgeGuard contract check. The combined result must agree with the direct compiler observations. Build, dependency and toolchain failures remain explicit, even if another pattern in the same library can be measured.

A further optional case investigates Ktor client core, `io.ktor:ktor-client-core:3.1.2 → 3.1.3`. Ktor is an Apache 2.0-licensed KMP framework with a Native HTTP client. The experiment pins two documented patch releases and proposes a Swift `HttpClient.close()` call, engine-property access and request-pipeline access as type-check-only probes. The generated umbrella framework exports client core and does not execute a real network request. The hosted results below record whether these Swift spellings compile. See the [Ktor project](https://github.com/ktorio/ktor), [release 3.1.2](https://github.com/ktorio/ktor/releases/tag/3.1.2), [release 3.1.3](https://github.com/ktorio/ktor/releases/tag/3.1.3) and [Native client support](https://ktor.io/docs/client-engines.html).

Additional proposed patterns include date year and old month-number access, JSON parsing and serializers-module access, ByteString UTF-8 and hexadecimal conversion, logger tag cloning, and Koin application property access. These are recorded in [cases.json](cases.json); the hosted results below retain the observed baseline and candidate outcomes.

```sh
python3 benchmarks/external-projects/run.py \
  --cli cli/build/install/bridgeguard/bin/bridgeguard \
  --include-regressions --include-large-library --extended-usage \
  --output benchmarks/external-projects/build/expanded
```

Use `--case ktor-client-patch --extended-usage` to run only the new Ktor experiment. `--extended-usage` enables additional probes; omission retains the original single-use methodology. The runner exits 2 if any requested extended case aggregate lacks conclusive compiler agreement. Primary observations and individual extended outcomes are retained even if another usage is inconclusive.

The [fresh measured attempt](hardening-attempt.json) on December 29, 2026 used Gradle 8.14.3 and the available local cache, JBR 21.0.5, Kotlin 2.3.21 project settings, Xcode 26.3 and Swift 6.2.4. All fourteen actual Gradle framework link commands returned 1 before project configuration because the sandbox denied the `FileLockContentionHandler` socket. Maven Central and the Plugin Portal HTTP probes independently failed DNS resolution. Zero of seven pairs and zero of twelve proposed additional usages could be observed. This was an unsuccessful local attempt. The subsequent hosted expansion below supplies the actual observations.

A separate authored runner smoke check used two locally generated KMP frameworks with one retained usage, one removed method and one deliberately invalid baseline spelling. The two valid usage observations matched the combined BridgeGuard contract (confirmed incompatibility, exit 1), and the invalid baseline usage remained inconclusive. This verified the new probe aggregation behavior independently of external library availability.

## Hosted hardening results

The [expanded evaluation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52570223925) completed on `79cbab7` with Kotlin 2.3.21 and Xcode 26.0.1 / Swift 6.2. Its 14 umbrella frameworks produced seven observed primary version-pair results across six projects and 12/12 observed additional usages. All additional usage sites type-checked against both versions. BridgeGuard agreed with the direct compiler at all primary and aggregate usage checks. The primary datetime hypothesis was still disproved for the old property access. Its wider structural comparison reported confirmed declaration changes and exit 1. That exit is distinct from the passing supplied consumer source. The Okio `base64()` regression was reproduced again; its UTF-8 and hexadecimal usages passed. The Ktor client core experiment observed 2,198 supported declarations in each framework and tested `close()`, engine property, and request pipeline access; all three type-checked. No network calls or upstream runtime tests were performed.

| Library pair | Primary / additional compiler usage | Structural verdict | Primary / aggregate exit |
| --- | --- | --- | --- |
| kotlinx-datetime 0.6.2 → 0.7.0 | Pass / 2 pass | BREAKING | 1 / 1 |
| kotlinx.serialization 1.8.0 → 1.8.1 | Pass / 2 pass | INCONCLUSIVE | 3 / 3 |
| Okio 3.9.0 → 3.9.1 | Pass / 2 pass | INCONCLUSIVE | 0 / 0 |
| Kermit 2.0.4 → 2.0.6 | Pass / 1 pass | INCONCLUSIVE | 0 / 0 |
| Koin 4.0.0 → 4.1.0 | Pass / 1 pass | INCONCLUSIVE | 3 / 3 |
| Okio 3.17.0 → 3.18.0 | Fail / 2 pass | INCONCLUSIVE | 1 / 3 |
| Ktor client core 3.1.2 → 3.1.3 | Pass / 2 pass | INCONCLUSIVE | 0 / 0 |

The [regular hosted evaluation](https://github.com/dheerajSingam/bridgeguard/actions/runs/52569788724) also succeeded with six pairs. [Case-level outcomes, timings, and artifact checksums](../../docs/hardening/hosted-qualification-79cbab7.json) keep these observations distinct from the historical cohort. A passing selected usage or observed-coverage exit 0 has limited coverage of the full generated umbrella framework.

## Published v0.2.1 evaluation

The expanded evaluation completed all eight pinned version pairs across seven external projects on the normal host and Xcode 26.0.1 hosted CI. All eight primary consumer comparisons agreed with independent Swift compilation; 14 additional usage probes passed both versions. Digester completed all eight comparisons. The datetime day-rename hypothesis differed from the selected passing usage. Additional `Instant` and Koin scope probes established actual different regressions, and the Okio base64 regression was confirmed. The four observed-policy passes establish bounded observations, while serialization remained REVIEW. [Normal-host results](v0.2.1-normal-host-results.json) · [Hosted summary](v0.2.1-hosted-summary.json) · [Additional probes](v0.2.1-additional-probes.json).

## Published v0.2.2 evaluation

The exact-commit expanded hosted run completed all eight pinned release pairs across seven projects, including Ktor, with Digester evidence for all eight and no disagreement between the selected direct Swift compiler outcomes and BridgeGuard's contract attribution. Fourteen further selected usage patterns compiled against both versions. The broader policy results were 3 FAIL, 4 REVIEW, 1 PASS. One predeclared usage hypothesis differed from the direct Swift result. See [hosted summary](v0.2.2-hosted-summary.json) and [full qualification](../../docs/hardening/v0.2.2-hosted-qualification.md).
