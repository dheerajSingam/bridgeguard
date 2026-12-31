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
