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

## Replay archived importer evidence

`CoreArchived.kt` and `CrossCaptured.kt` are the exact local replay scripts retained with their measured reports. Compile the scripts against the candidate CLI implementation and its Kotlin serialization runtime (see `cli/build.sh` for the pinned compiler classpath). Invoke `CoreArchivedKt` with the directory produced by the previous `benchmarks/external-projects/run.py` evaluation and a fresh output directory. It uses the previous normalized importer snapshots, saved Digester dumps and original generated headers. `CrossCapturedKt` takes a folder containing `hosted` and `local` subdirectories, each with `baseline`, `exported-name` and `hidden-export` scenario folders containing `graphs/`, `digest.json` and `Shared.h`. See the archived [cross-toolchain report](cross-captured-observations.json) and [external core result](external-archived-core-observations.json) for exact provenance, scope and outcomes. They are evidence replays, with full fresh artifact/CI verification still required.
