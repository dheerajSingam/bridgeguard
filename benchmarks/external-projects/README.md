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

The runner compares the baseline to itself using the exact same fixture to establish that the chosen Swift names and usages compile, then compares the independent candidate. An independent Swift import probe and type-check also runs for each framework; BridgeGuard must agree with the verified compiler result. Each build is attempted separately; a missing framework, failed extraction, failed baseline, dependency error or unavailable compiler leaves the case inconclusive. Independently authored source-compatibility hypotheses and their upstream sources are recorded in [cases.json](cases.json), never substituted for actual observations. A mismatch is retained in the results. Exit 2 means at least one case lacked a real observation, exit 1 means all cases observed with at least one hypothesis mismatch, and exit 0 means all cases observed with no hypothesis mismatches. A confirmed break can be an expected benchmark result.

The sample exports the named published dependency, and the observed API is the generated umbrella framework. Transitive dependency versions may change according to upstream metadata. The study does not run upstream projects' own build or test suites, establish ABI/runtime behavior, or measure all possible Swift API use sites.

## Actual initial attempt

The [measured sandbox attempt](sandbox-attempt.json) includes all six cases. Twelve real Gradle framework tasks failed at service initialization because the sandbox denied a required Gradle local socket. Independent Maven Central and GitHub probes also failed to resolve their hosts. The cache available during this evaluation contains no required external-project iOS KLibs. Zero external projects were successfully evaluated, so there are no observed upgrade or Swift compatibility labels in this attempt. Run the above commands on the ordinary macOS host or a macOS CI runner to obtain real results.

## Measured macOS CI results

The [external KMP evaluation run](https://github.com/dheerajSingam/bridgeguard/actions/runs/51811194144) completed on commit `bc85cad1cac2de6efffa03bad5ce8124e9f65e0b` using Xcode 26.0.1, Swift 6.2, Kotlin 2.3.21, Gradle 8.14.3 and Temurin 21.0.13.1. All twelve frameworks built successfully, and all six independent baseline Swift imports and type-checks passed. BridgeGuard agreed with the independent Swift compiler in every case. The [machine-readable results](ci-results.json) include observed declaration counts, build times, diagnostic evidence and the originating artifact checksum.

| Version pair | Swift contract | BridgeGuard exit |
| --- | --- | --- |
| kotlinx-datetime 0.6.2 → 0.7.0 | Passed | 3 |
| kotlinx.serialization 1.8.0 → 1.8.1 | Passed | 3 |
| Okio 3.9.0 → 3.9.1 | Passed | 0 |
| Kermit 2.0.4 → 2.0.6 | Passed | 0 |
| Koin 4.0.0 → 4.1.0 | Passed | 3 |
| Okio 3.17.0 → 3.18.0 | Confirmed incompatibility | 1 |

All six baseline-versus-itself controls exited 0. The datetime rename hypothesis was disproved for the tested usage (the old Swift property remained usable). The Okio regression was measured independently: an unchanged `ByteString.base64()` call failed because the generated API requires an `includePadding` argument. The three exit-3 observations retain structural uncertainty or potential changes despite passing the selected source contracts. These measurements cover selected Swift use sites across five published libraries.
