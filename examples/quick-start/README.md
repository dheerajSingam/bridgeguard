# BridgeGuard five-minute sample

Detect a Swift-facing Kotlin Multiplatform API break on a machine with a JDK 17+ and a shell. The sample contains actual compiler-derived snapshots and saved Swift symbol graphs. You can exercise the comparison without installing Xcode, Gradle, or the Kotlin compiler.

## Run

Download `bridgeguard-0.1.0.zip`, `SHA256SUMS`, `bridgeguard-sample.zip` and `bridgeguard-sample.zip.sha256` from [the 0.1.0 release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.1.0) into the same directory. Verify and unpack both archives on macOS or Linux:

```sh
shasum -a 256 -c SHA256SUMS
shasum -a 256 -c bridgeguard-sample.zip.sha256
unzip bridgeguard-0.1.0.zip
unzip bridgeguard-sample.zip
export PATH="$PWD/bridgeguard-0.1.0/bin:$PATH"
cd bridgeguard-sample
bridgeguard --version
```

If you already installed BridgeGuard 0.1.0 and unpacked this sample, start with the comparison below in the `bridgeguard-sample` directory.

First compare the baseline to itself. This should pass with exit code 0. The report retains the incomplete extraction coverage warnings.

```sh
bridgeguard compare --baseline baseline.json --candidate baseline.json
echo $?
```

Now compare the real candidate and write a machine-readable report:

```sh
bridgeguard compare --baseline baseline.json --candidate candidate.json \
  --current-version 1.4.0 --proposed-version 1.5.0 --format json --report report.json
echo $?
```

The expected exit code is 1, which indicates a detected breaking change. To view the human-readable result:

```sh
bridgeguard compare --baseline baseline.json --candidate candidate.json \
  --current-version 1.4.0 --proposed-version 1.5.0
echo $?
```

The output includes:

```text
Structural result: BREAKING
BG002 [BREAKING] Exported name changed for the same stable identity
Before: method getUser(id: String) -> User
After: method lookupUser(id: String) -> User
```

It also suggests version 2.0.0 under the default semantic versioning policy.

## Recreate the snapshots

The archive includes the saved compiler symbol graphs that produced the observations. With BridgeGuard 0.1.0, regenerate both snapshots in seconds and repeat the comparison:

```sh
bridgeguard snapshot --graphs graphs/baseline --module Shared --output generated-baseline.json
bridgeguard snapshot --graphs graphs/candidate --module Shared --output generated-candidate.json
bridgeguard compare --baseline generated-baseline.json --candidate generated-candidate.json
echo $?
```

The expected structural verdict is again BG002 with exit code 1. A regenerated snapshot can contain updated canonical metadata because the supplied snapshots were captured during the feasibility experiments.

## What actually changed?

The candidate adds one annotation to the Kotlin source:

```diff
+ @ObjCName(swiftName = "lookupUser")
  fun getUser(id: String): User = User(id, null)
```

The Kotlin declarations and Objective-C selector `getUserId:` stay the same. In captured research, Kotlin ABI validation accepted the candidate while unchanged Swift consumer code failed against the new framework. See `sources/baseline/Api.kt`, `sources/candidate/Api.kt`, `sources/Consumer.swift`, and the copied ABI dumps, compiler diagnostic, and command outcomes under `evidence/`. The command outcomes refer to the original full experiment directory.

These are saved observations from Kotlin/Native 2.3.21, Swift 6.2.4 and iOS Simulator SDK 26.2. Their provenance is the [KMP exported-name feasibility evidence](https://github.com/dheerajSingam/bridgeguard/tree/v0.1.0/fixtures/feasibility/evidence/kmp-exported-name). The archive does not contain compiled Apple frameworks. The portable demo compares structural evidence and cannot run a live Swift consumer contract without the original frameworks and an Apple toolchain.

For live artifact comparison and compiler-backed consumer tests, see the [full demo](https://github.com/dheerajSingam/bridgeguard/blob/main/docs/media/README.md) and [CLI reference](https://github.com/dheerajSingam/bridgeguard/blob/main/docs/cli-reference.md).

## Sample packaging

From the BridgeGuard source checkout, run `python3 examples/quick-start/package.py` to generate the ZIP from the tracked experiment files. Run `python3 examples/quick-start/package.py --check` to check both the archive and its SHA-256. The packaging script uses the Python standard library, sorted archive entries, and fixed timestamps and permissions. The sample is distributed under Apache 2.0. See the included license and notices.
