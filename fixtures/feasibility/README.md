# KMP Swift export feasibility experiment

The experiment uses a single Kotlin Multiplatform module with JVM and ARM64 iOS
simulator targets. Its Objective-C interop framework exports a class, constructor,
mutable and read-only properties, protocol, enum, overloaded functions, and nullable
and non-null types.

## Requirements

- macOS with Xcode 26.0, including its iOS Simulator SDK. Complete Xcode's license
  and first-launch setup before running compiler commands.
- JDK 21 and Gradle 8.14.3 on PATH, or a Gradle 8.14.3 wrapper.
- Python 3.9 or newer.
- Network access for Gradle dependencies and Kotlin/Native distributions.

Kotlin is pinned to 2.3.21 in the sample project. Its [documented toolchain
compatibility](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html#version-compatibility)
includes Gradle 8.14.3 and Xcode 26.0. The sample uses the integrated [Kotlin ABI
validator](https://kotlinlang.org/docs/gradle-binary-compatibility-validation.html)
with unsupported target inference disabled.

## Run

From the BridgeGuard repository root:

```sh
python3 fixtures/feasibility/run.py --output fixtures/feasibility/build/run
```

If using a wrapper instead of an installed Gradle, pass its path with `--gradle`.
When `--output` is omitted, the runner automatically creates a new timestamped directory under `build/`, preserving previous evidence. Explicit output paths must be new. Gradle output streams to the terminal, and a heartbeat reports ongoing download or compilation progress. Kotlin/Native downloads a distribution and native dependencies such as LLVM on its first run; let this finish. To run only
preflight or one candidate:

```sh
python3 fixtures/feasibility/run.py --preflight-only \
  --output fixtures/feasibility/build/preflight

python3 fixtures/feasibility/run.py --scenario exported-name \
  --output fixtures/feasibility/build/exported-name
```

The script prepares independent Gradle project copies with a consistent module
identity. It builds the baseline, dumps its Kotlin ABI, checks the baseline, and
type-checks the unchanged Swift fixture. For each candidate, it copies the baseline
ABI into the isolated project and compares before independently writing and diffing
the candidate ABI. It also runs an import-only Swift check, preserving module caches
per invocation, and compiles the exact same consumer source against both frameworks.

| Candidate | Change | Hypothesis to test |
| --- | --- | --- |
| exported-name | Add `@ObjCName(swiftName = "lookupUser")` to `getUser` | Swift call fails with Kotlin declaration unchanged |
| argument-label | Add `@ObjCName("userId")` to a parameter | Previous Swift argument label fails |
| hidden-export | Add `@HiddenFromObjC` to `visibleFeature` | Previous Swift method call fails |
| nullability | Change return type from `User` to `User?` | Non-optional Swift assignment fails, Kotlin ABI might differ |
| name-collision | Add a class named `User` in a different Kotlin package | Existing Swift name might change due to compiler allocation |

These are hypotheses. Source declarations, export annotations and current compiler
behavior are evaluated experimentally; a candidate that still type-checks is
recorded as such. A consumer failure is evidence for the included source contract.
The test does not establish binary, linking, runtime or behavioral compatibility.

The script runs extraction probes for each built framework using:

- Swift API Digester (including comparison when both dumps exist).
- Swift symbol graphs.
- Clang JSON AST over the installed umbrella header.
- Raw generated header diff.
- Swift interface file discovery.

The command output records also contain toolchain versions and elapsed wall times.
Inspect the artifacts and diagnostics before drawing coverage conclusions.

## Results

The output directory contains:

- `results.json`: run status, command arguments, actual exit codes, timings,
  relative log paths, candidate outcomes and the SHA-256 of the shared Swift fixture.
- `logs/`: verbatim standard output and error. Clang JSON AST is emitted to its
  stdout log.
- `projects/<scenario>/`: Kotlin projects, generated framework and ABI dumps.
- `extraction/<scenario>/`: header, Digester output, symbol graph and module caches.

An exit code of 0 requires successful baseline checks and at least one candidate
with a successful ABI check, identical baseline and candidate ABI dumps, successful
Swift import, and a source diagnostic from the unchanged Swift fixture. It also
requires a conclusive result for every selected candidate. Exit code 1 means the
selected scenarios completed without reproducing that ABI gap. Exit code 2 means
an experiment was blocked or inconclusive. Individual extraction probe failures
are retained independently of the source contract outcome.

On the initial development machine, the run is blocked by the missing Gradle
executable and Xcode's unaccepted license. Local execution of the preflight
produced real command logs and an inconclusive result. Full KMP framework and
Swift tests require the configured macOS environment.

## Verified real KMP result

The `exported-name` scenario has completed successfully with Kotlin/Native 2.3.21, Gradle 8.14.3, JDK 21, Xcode 26.3 and iOS SDK 26.2. Both frameworks built, both Kotlin ABI dumps are identical, and the candidate passed Kotlin ABI validation while the unchanged Swift consumer failed. The result is preserved in `evidence/kmp-exported-name/`. Omit `--scenario` to reproduce all five independently built KMP variants.
