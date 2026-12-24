# Contributing to BridgeGuard

Contributions should preserve reproducibility, distinguish real compiler observations from hypotheses, and document incomplete extraction or tool failures.

## Local checks

```sh
./gradlew check
./artifact-resolver/test.sh
python3 -m unittest discover -s scripts -p 'test_*.py' -v
python3 -m unittest discover -s fixtures/importer-probe -p 'test_*.py' -v
```

On an appropriately configured ARM64 Mac, also run the importer and KMP experiments as described in the README. Keep generated framework binaries, module caches, and Gradle caches out of version control. Small compiler output evidence may be checked in with the corresponding reproducible source fixture and toolchain record.

Changes should be focused, tested, and documented. Keep approved ABI baselines unchanged during compatibility checks. A failed import, failed extraction or missing toolchain should produce an explicit inconclusive or execution-error result.

By submitting a contribution, you agree to license it under the Apache License 2.0.
