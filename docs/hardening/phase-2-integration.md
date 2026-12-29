# Phase 2 — integration and installation evidence

`bridgeGuardCheck` now compares the approved structural snapshot with the candidate, and runs configured Swift fixtures as one CLI comparison/report. Candidate-only verification preserves the compiler evidence and returns inconclusive if the historical framework is unavailable. With both artifacts supplied, baseline source compilation must succeed before a candidate source API regression can be confirmed. The historical artifact is supplied by the maintainer; its module and target are validated against the snapshot. Retain the exact historical artifact used when approving the baseline.

Gradle candidate and baseline framework/module/include paths, dependency artifacts and compiler arguments flow to the normal extraction and contract commands. Swift API Digester on the measured toolchain does not accept arbitrary Clang include/define flags; those inputs use symbol graph extraction with explicit provisional coverage. Supplied framework dependencies are selected through the existing resolver. A dependent Kotlin/Native framework exposing an Objective-C class from another module compiled successfully with the configured dependency; the candidate without the external module failed with a clear missing-module diagnostic and exit 2.

| Verification | Result |
| --- | --- |
| Actual static and dynamic XCFramework build, iOS device and simulator slices | Completed; all four framework builds and both packaging commands exited 0. |
| Resolver on both real XCFrameworks | Completed; selected `ios-arm64-simulator`, module `Shared`, correct header and metadata evidence. |
| Live check across static/dynamic linkage with unchanged API | Completed; structural INCONCLUSIVE with accepted unchanged observations, contracts PASSED, exit 0. |
| Actual method removed in second XCFramework | Completed; BG001 BREAKING and confirmed Swift compiler failure (exit 1). |
| Real cinterop dependency | Completed; direct Swift success with dependency and missing module without; BridgeGuard exit 0/2 respectively. |
| Direct Gradle Java/JUnit policy verification | Java and TestKit sources compiled; four JUnit tests passed. |
| Runtime Gradle TestKit, configuration cache and staged plugin | Blocked before configuration by `FileLockContentionHandler` / `SocketException: Operation not permitted`. macOS CI is configured to exercise these paths. |
| Fresh public Gradle 0.1.0 | Blocked before resolution, clean user home and public Portal only. Registry DNS also unavailable locally. See [sample](../../examples/public-kmp/README.md). |

Measured artifact evidence and source are in [the artifact fixture](../../fixtures/hardening-artifacts/README.md). The normal Gradle check needs a successful `bridgeGuardDump` before its compare task can produce a fresh combined report; when extraction itself fails the Gradle invocation fails and the extraction logs should be inspected. CLI `check` can still run its contract verification when live structural extraction fails. Local and staged work now identifies as `0.2.0-dev`; no new version was submitted or published.
