# Compatibility and supported platforms

This matrix describes BridgeGuard 0.1.0 and the configurations exercised for release commit `4039331`. **Verified** means that the indicated operation ran successfully on that environment. **Unverified** means that no release verification was performed for that combination.

## Host and feature matrix

| Operation | macOS (Apple silicon) | Linux (CI) | Windows / Intel macOS |
| --- | --- | --- | --- |
| Install CLI, compare saved JSON snapshots, normalize saved Swift symbol graphs | Verified | Verified | Unverified |
| Extract live `.framework`, `.xcframework` or Objective-C header API | Verified with Xcode | Unsupported | Windows unsupported; Intel macOS unverified |
| Type-check unchanged Swift consumer fixtures with `check --fixtures` | Verified with Xcode | Unsupported | Windows unsupported; Intel macOS unverified |
| Resolve and exercise the Gradle plugin from a local Maven publication | Verified | Verified (portable tasks and TestKit) | Unverified |
| Build and check a real KMP iOS simulator framework with the Gradle plugin | Verified | Unsupported | Windows unsupported; Intel macOS unverified |

The release archive runs on JDK 17 or later and includes its JVM runtime dependencies. Live extraction and consumer compilation require an Apple Swift toolchain and iOS simulator SDK. Local Maven plugin installation is verified. The Gradle Plugin Portal submission succeeded on December 27, 2026, and [public installation](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.1.0) awaits registry approval.

## Verified toolchains

| Environment | Versions |
| --- | --- |
| Release CI, portable CLI | Ubuntu and macOS runners, JDK 17 clean installation; build with JDK 21 and Gradle 8.14.3 |
| Release CI, KMP and Swift | GitHub Actions `macos-26` (ARM64), Xcode 26.0.1, Kotlin/Native 2.3.21, Gradle 8.14.3, JDK 21 |
| Local KMP feasibility and terminal demo | macOS 15.7.9 (ARM64), Xcode 26.3, iOS simulator SDK 26.2, Swift 6.2.4, Kotlin/Native 2.3.21, Gradle 8.14.3, JDK 21 |

Other versions have not been systematically qualified. Use `bridgeguard doctor` on your Apple build host to inspect the local compiler environment. The CLI's default deployment target is iOS 15.0, configurable with `--deployment-target` for live operations. This default does not imply a verified range of deployment targets.

## Target and API coverage

| Input or capability | Release scope |
| --- | --- |
| KMP-generated Objective-C framework and XCFramework | ARM64 iOS simulator (`ios-simulator-arm64`); real Kotlin-generated framework and XCFramework comparisons verified |
| Standalone Objective-C header | Supported source import through Apple Swift, with no binary or slice-availability evidence |
| Saved Swift symbol graph | Supported Swift symbol graph 0.6 JSON for the initial target, normalized without invoking Xcode |
| iOS devices, Intel iOS simulator, macOS, watchOS, tvOS and visionOS targets | Unsupported for live analysis in 0.1.0 |
| Direct Kotlin-to-Swift export, Swift-only interfaces, SKIE-generated wrappers | Outside verified scope |
| Public declaration coverage | Provisional; incomplete inventories and insufficient evidence can produce inconclusive results |
| Consumer validation | Swift source type-checking for supplied usage sites; binary, linking, runtime and behavioral compatibility are outside scope |

Verification evidence is available in the [release checklist](release-checklist.md), [feasibility report](feasibility-report.md), [Gradle plugin integration run](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770) and [benchmark results](../benchmarks/README.md). See the [CLI reference](cli-reference.md) and [Gradle plugin guide](gradle-plugin.md) for commands, requirements, exit codes and coverage policy.
