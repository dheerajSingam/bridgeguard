# Compatibility and supported platforms

BridgeGuard compares the Swift-facing API imported from Kotlin/Native-generated Objective-C frameworks. Live analysis currently targets ARM64 iOS simulator (`ios-simulator-arm64`). Portable saved-snapshot comparison runs independently of Xcode.

## Host and feature matrix

The following table records successful operations for the published 0.2.2 release commit `84b56e3`. An unverified combination has no release qualification evidence.

| Operation | macOS (Apple silicon) | Linux (CI) | Windows / Intel macOS |
| --- | --- | --- | --- |
| Install CLI, compare saved snapshots, normalize saved Swift symbol graphs | Verified | Verified | Unverified |
| Extract live `.framework`, `.xcframework` or Objective-C header API | Verified with Xcode | Unsupported | Windows unsupported, Intel macOS unverified |
| Type-check unchanged Swift consumer fixtures | Verified with Xcode | Unsupported | Windows unsupported, Intel macOS unverified |
| Resolve and exercise locally staged Gradle plugin | Verified | Verified for portable tasks and TestKit | Unverified |
| Build and check a real KMP iOS simulator framework with Gradle | Verified | Unsupported | Windows unsupported, Intel macOS unverified |

The release archive includes its JVM dependencies and requires JDK 17 or later. The documented Gradle environment uses JDK 21 and Gradle 8.14.3. Live extraction and consumer compilation require an Apple Swift toolchain and iOS simulator SDK. The [Plugin Portal 0.2.2 version](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.2.2) is publicly available and passed an isolated installation with a fresh Gradle user home. The [release checklist](release-checklist.md) records installation verification. Staged installation and actual KMP integration passed on hosted CI.

## Verified toolchains

| Environment | Versions and evidence |
| --- | --- |
| 0.2.2 release CI, portable CLI | Ubuntu and macOS runners, JDK 17 clean installation, JDK 21 and Gradle 8.14.3 build |
| 0.2.2 release CI, KMP and Swift | GitHub Actions `macos-26` (ARM64), Xcode 26.0.1, Kotlin/Native 2.3.21, Gradle 8.14.3, JDK 21 |
| Historical local KMP feasibility and terminal demo | ARM64 macOS 15.7.9, Xcode 26.3, iOS simulator SDK 26.2, Swift 6.2.4, Kotlin/Native 2.3.21, Gradle 8.14.3, JDK 21 |
| 0.2.2 clean public installation | ARM64 macOS 15.7.9, Xcode 26.3, Swift 6.2.4, Kotlin 2.3.21, Gradle 8.14.3, JBR 21.0.5. Fresh public CLI, plugin, real KMP framework, Swift contracts and configuration-cache reuse verified. |
| 0.2.1 clean public installation | ARM64 macOS 15.7.9, Xcode 26.3, Swift 6.2.4, Kotlin 2.3.21, Gradle 8.14.3, JBR 21.0.5. Fresh public CLI and plugin resolution, real KMP integration, Swift contracts and cache reuse verified. |
| 0.2.0-dev local hardening | ARM64 macOS 15.7.9, Xcode 26.3, iOS simulator SDK 26.2, Swift 6.2.4, Kotlin/Native 2.3.21, JBR 21.0.5. Direct Kotlin/Native framework builds, live CLI, compiler fixtures and direct JVM checks completed in the local hardening phase. |

Other toolchain versions and upgrades have limited qualification evidence. Use `bridgeguard doctor` on your Apple build host to inspect the local compiler environment. The CLI's default deployment target is iOS 15.0, configurable through `--deployment-target` for live operations. This is one tested setting and does not establish a verified deployment-target range.

## Inputs and compatibility scope

| Input or capability | Scope |
| --- | --- |
| Kotlin/Native-generated Objective-C `.framework` and `.xcframework` | Real ARM64 simulator framework comparisons verified. 0.2.0 qualification also built static and dynamic device and simulator slices and verified simulator selection, static-to-dynamic comparison and removal across actual XCFramework versions. |
| External framework and module dependencies | 0.1.0 CLI supports framework and module search paths. 0.2.0 CLI and Gradle configuration add include paths, compiler arguments and dependency artifacts. A real cinterop/Kotlin/Native framework exposing a foreign Objective-C type passed with the dependency configured and failed with a missing-module diagnostic without it. |
| Standalone Objective-C header | Source import through Apple Swift. Header-only extraction has provisional coverage and lacks binary or slice-availability evidence. |
| Saved Swift symbol graph | Swift symbol graph 0.6 JSON for the initial target, normalized without invoking Xcode. Saved graphs retain incomplete declaration inventory evidence. |
| Direct Kotlin-to-Swift export, Swift-only interfaces, SKIE-generated wrappers | Unverified. |
| iOS devices, Intel iOS simulator, macOS, watchOS, tvOS and visionOS | Unsupported live analysis targets. Device slices can be present in an XCFramework used for selection testing. |
| Declaration inventory completeness | 0.2.0 live extraction cross-checks selected publicly exported Objective-C declarations against Swift API Digester. Unsupported kinds, inherited/projection cases, missing information and toolchain or inventory discrepancies retain incomplete evidence. Configured arbitrary Clang include/compile arguments use graph-only coverage. |
| Source compatibility | Structural findings and unchanged Swift type-checking for supplied usage sites. Passing fixtures establish compatibility at the tested expressions. Linkage, runtime, behavioral and general binary compatibility are outside scope. |

The detailed verification evidence is available in the [historical feasibility report](feasibility-report.md), [release checklist](release-checklist.md), [published-release KMP integration run](https://github.com/dheerajSingam/bridgeguard/actions/runs/51841790770), [development-artifact experiment](../fixtures/hardening-artifacts/README.md), [authored Kotlin/Native matrix](../benchmarks/hardening/README.md) and [development CI qualification](hardening/ci-verification.md). See the [CLI reference](cli-reference.md) and [Gradle plugin guide](gradle-plugin.md) for version-specific configuration, coverage policy and exit codes.

## 0.2.1 measured scope

Version 0.2.1 adds verification of universal ARM64/x86_64 iOS simulator bundles using actual Mach-O slices, while live analysis still uses ARM64. Direct Swift export and SKIE-generated Swift module layouts remain unverified. Scope corroboration uses matching owner identities, direct Objective-C inventory and Swift projections. Digester-only underscore-prefixed declarations can have incomplete signatures. Inherited initializers, unsupported symbol categories, ambiguous projections and compiler inputs that prevent Digester execution may limit coverage. Both strict and observed policies preserve unresolved compatibility risk. See the [final qualification record](hardening/v0.2.1-readiness.md) for the tested environment and results.

The published [0.2.1 release](https://github.com/dheerajSingam/bridgeguard/releases/tag/v0.2.1) and [Plugin Portal listing](https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard/0.2.1) passed clean public installation. Hosted Xcode 26.0.1 / Swift 6.2 / SDK 26.0 and local Xcode 26.3 / Swift 6.2.4 / SDK 26.2 produced matching 187-declaration mixed baseline observations. Confirmed method removal remained breaking in both cross-toolchain directions. See [final qualification](hardening/v0.2.1-readiness.md).

## 0.2.2 measured scope

Current validation is tracked in the [release report](hardening/v0.2.2-readiness.md). SKIE generated extra Swift modules are unsupported by the current module-map resolver. Direct Swift export remains unsupported/unverified. Kotlin 2.5.0, Gradle 9.9.4 and Xcode 27.x require actual qualification. Swift source compatibility, binary ABI compatibility and runtime behavior are distinct. The current live extraction target is ARM64 iOS simulator; complete binary metadata inspection does not imply source compatibility validation for every advertised target.

## 0.2.3 candidate

See the [candidate qualification report](hardening/v0.2.3-readiness.md) for the exact locally tested and pending hosted configurations. This maintenance release retains the same supported live source-analysis target and does not expand the platform support promise. Verified binary target retention is separate from Swift compiler verification for the ARM64 iOS simulator. The current published installation remains v0.2.2 until the candidate is approved and published.
