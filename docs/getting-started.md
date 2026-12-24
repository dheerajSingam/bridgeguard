# Getting started

BridgeGuard's local development CLI requires a JDK 17 or newer. For live iOS artifact extraction, use macOS with Xcode and its iOS simulator SDK configured.

## Use the local development package

Use the locally prepared `dist/bridgeguard-0.1.0-dev.zip` (the archive was extracted and verified with a real comparison). To rebuild and unpack:

```sh
./scripts/package-dev.sh
unzip dist/bridgeguard-0.1.0-dev.zip -d /tmp/bridgeguard-dev
/tmp/bridgeguard-dev/bridgeguard-0.1.0-dev/bin/bridgeguard --help
```

Set `JAVA_HOME` if `java` is unavailable on PATH. The archive contains the CLI and its pinned JVM dependencies. It does not install Xcode or Gradle.

## Save and compare an API

```sh
bridgeguard snapshot --framework path/to/Shared.framework --output api-baseline.json
bridgeguard snapshot --framework path/to/new/Shared.framework --output api-candidate.json
bridgeguard compare --baseline api-baseline.json --candidate api-candidate.json
```

The candidate CLI reports `BREAKING`, `POTENTIAL_BREAKING`, `COMPATIBLE`, or `INCONCLUSIVE` structural status. Extractor coverage is currently provisional, so no observed differences may still produce an inconclusive result.

Use the same Swift source against both versions to corroborate usage-specific problems:

```sh
bridgeguard check --old old/Shared.xcframework --new new/Shared.xcframework \
  --fixtures swift-contract-tests --format markdown --report bridgeguard-report.md
```

See [CLI options](cli-reference.md) and [known feasibility limits](feasibility-report.md). Real KMP extraction and consumer regression detection have been verified. Release qualification remains in progress.
