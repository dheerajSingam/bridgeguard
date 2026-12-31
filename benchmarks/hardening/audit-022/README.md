# v0.2.2 audit reproductions

This authored Kotlin/Native framework contains ordinary and underscore-prefixed
API, parameter labels, required data-class constructor fields, a protocol,
and methods exported with `swift_private`. Each candidate changes one aspect
of the same baseline, including one simultaneous addition and removal.
The Swift consumer expressions are checked against both compiler-built frameworks.
The refinement probes use the spelling the selected Swift importer exposes.

Build the matrix with a locally installed Kotlin/Native compiler and Xcode:

```sh
python3 benchmarks/hardening/run.py \
  --konanc /path/to/kotlin-native/bin/konanc \
  --baseline-source benchmarks/hardening/audit-022/Baseline.kt \
  --cases benchmarks/hardening/audit-022/cases.json \
  --output build/audit-022/native
```

Replay the same frameworks against the verified published v0.2.1 CLI, then
against the staged candidate. Supply the corresponding CLI path and use a
fresh output directory for each run. The verification script records six
checks for every case: structural, unrelated Swift fixture, and affected
Swift contract under each of the observed and strict policies. Its exit 1
means at least one expectation or safety gate was violated. This is expected
for a released implementation reproducing a false negative.

```sh
python3 benchmarks/hardening/mixed/verify.py \
  --matrix build/audit-022/native \
  --cases benchmarks/hardening/audit-022/cases.json \
  --cli /path/to/bridgeguard/bin/bridgeguard \
  --output build/audit-022/replay
```

Review `results.json`, full per-check reports and compiler logs. A passing
single Swift usage is bounded evidence. The test suite asserts independently
observed usage failures cannot silently pass a compatibility check, and that
unchanged APIs and harmless additions remain accepted when adequately observed.

The real-artifact resolver and CLI matrix (`scripts/verify-hardening-artifacts.sh`)
separately exercise device, simulator and Intel architecture removals using
compiler-produced frameworks. These validate the distribution's target
inventory while the analyzed target remains ARM64 iOS Simulator.

## Archived evidence replay

[`external-archived-core-observations.json`](external-archived-core-observations.json)
records an offline replay of eight pinned external version pairs. It reads the
published v0.2.1 normalized API observations, the original saved Swift API
Digester dumps and headers from the previously built Kotlin/Native frameworks.
The replay rebuilds schema-2 evidence without approving a baseline. Recorded
Swift compiler diagnostics remain separate from the core structural policy
outcomes. The source commit and replay JAR SHA-256 identify the code used.

Recreate the external artifacts with `benchmarks/external-projects/run.py` using
the published v0.2.1 CLI, the pinned versions in its `cases.json`, and the
`--include-regressions --include-large-library --extended-usage` options. Keep
the resulting output directory, including `upgrade.json`, `results.json`,
`baseline-digest.json`, `candidate-digest.json` and compiled framework headers.
To compile and execute the same offline replay, point `GRADLE_LIB_DIR` and
`JAVA_HOME` at Gradle 8.14.3's library directory and a JDK, respectively.

```bash
lib="$GRADLE_LIB_DIR"
cp="$lib/kotlin-stdlib-2.0.21.jar:$lib/kotlinx-serialization-core-jvm-1.6.2.jar:$lib/kotlinx-serialization-json-jvm-1.6.2.jar"
mkdir -p build/audit-022/archived
"$JAVA_HOME/bin/java" -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" \
  -d build/audit-022/archived-replay.jar \
  core/src/main/kotlin/io/bridgeguard/core/{Model,SnapshotJson,CompatibilityEngine}.kt \
  extractors/swift/src/main/kotlin/io/bridgeguard/extractors/swift/SymbolGraphExtractor.kt \
  benchmarks/hardening/audit-022/CoreArchived.kt
"$JAVA_HOME/bin/java" -Xmx2g -cp "build/audit-022/archived-replay.jar:$cp" \
  CoreArchivedKt /path/to/previous/external/results build/audit-022/archived
```

[`cross-captured-observations.json`](cross-captured-observations.json) records
saved-snapshot CLI comparisons on genuine Xcode 26.0.1 and 26.3 compiler output.
The artifact ZIP checksum, source paths, original toolchain provenance and
header hashes are included. `CrossCaptured.kt` converts the archived graphs,
Digester dumps and generated headers into evaluation snapshots. Arrange the
inputs beneath the replay directory as `hosted/{baseline,exported-name,hidden-export}`
and `local/{baseline,exported-name,hidden-export}`, with each directory
containing the captured `Shared.h`, a `graphs/` directory of captured symbol
graphs, and `digest.json` from the original `digester.json`. Remap only the
Digester nodes' `location` values ending in `Shared.framework/Headers/Shared.h`
to the corresponding archived `Shared.h` path, preserving line and column
numbers. The generated headers match across both toolchains byte-for-byte.
Compile `CrossCaptured.kt` against the staged CLI JAR and Kotlin dependencies,
then run `CrossCapturedKt /path/to/replay` and compare the emitted
`snapshot.json` files with `bridgeguard compare --baseline FILE --candidate FILE`
under both coverage policies. These archives do not retain verified binary
target inventories for the cross-toolchain replay.

The same final candidate's portable native replay uses `NativeCaptured.kt`
with the earlier `run.py` output (including `graphs/`, `digest.json`, and
`Shared.framework/Headers/Shared.h` for the baseline and each scenario).
Compile the replay against the final packaged implementation JAR and the
same Kotlin runtime, then invoke it with the JAR, source commit, capture
folder, JSON output and optional directory for recreated snapshots:

```bash
java -cp "$REPLAY_CLASSPATH" NativeCapturedKt "$CANDIDATE_JAR" "$SOURCE_COMMIT" \
  /path/to/native-matrix results.json /path/to/recreated-snapshots
```

The resulting [17-case audit](portable-replay-observations.json),
[31-case mixed](prior-mixed-portable-replay-observations.json), and
[25-case earlier native](prior-25-portable-replay-observations.json)
replays explicitly distinguish previous direct compiler observations from
portable structural policy results. The [final consumer diagnostic retry](final-contract-regression-observations.json)
uses the real framework artifacts and recreated snapshots to run actual
unchanged Swift contracts.
