# Getting started

BridgeGuard's CLI requires a JDK 17 or newer. For live iOS artifact extraction, use macOS with Xcode and its iOS simulator SDK configured.

## Install the release

Download `bridgeguard-0.1.0.zip` and `SHA256SUMS` from the [GitHub release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0). In the download directory:

```sh
shasum -a 256 -c SHA256SUMS
unzip bridgeguard-0.1.0.zip
export PATH="$PWD/bridgeguard-0.1.0/bin:$PATH"
bridgeguard --version
```

The published distribution passed clean-install CI using JDK 17.

## Install from source

```sh
./gradlew :cli:installDist
export PATH="$PWD/cli/build/install/bridgeguard/bin:$PATH"
bridgeguard --version
```

## Use the local package

Use the locally prepared `dist/bridgeguard-0.1.0.zip` (the archive was extracted and verified with a real comparison). The archive is generated locally; it is not checked into the repository. To rebuild and unpack:

```sh
./scripts/package-dev.sh
unzip dist/bridgeguard-0.1.0.zip -d /tmp/bridgeguard-release
/tmp/bridgeguard-release/bridgeguard-0.1.0/bin/bridgeguard --help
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

See [CLI options](cli-reference.md), the [local staged-publication example](../examples/kmp/README.md), and [known feasibility limits](feasibility-report.md). Real KMP extraction and consumer regression detection have been verified. The ordinary Gradle build and KMP plugin example also passed on the measured macOS host. All seven verification workflows passed on release commit `4039331`, including packaged-plugin KMP integration. The Gradle Portal submission succeeded; public registry availability remains pending approval.
