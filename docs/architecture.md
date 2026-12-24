# Architecture

BridgeGuard separates deterministic, platform-independent API comparison from Apple compiler integration. The Kotlin/JVM model and engine use immutable data classes, versioned JSON and rule IDs. Artifact resolution is a small Java 17 leaf module callable from Kotlin.

| Module | Current implementation |
| --- | --- |
| `artifact-resolver` | Inspect framework module maps and XCFramework slice metadata. |
| `core` | Canonical snapshot model, JSON serialization, conservative compatibility rules BG001–BG015. |
| `extractors/swift` | Normalize Swift compiler symbol graphs and preserve precise identities and unknown information. |
| `extractors/compiler` | Invoke the selected Xcode Swift symbol graph extractor using the simulator SDK and isolated module cache. |
| `consumer-testing` | Type-check copies of unchanged Swift fixtures against two artifacts, retain diagnostics and distinguish import/dependency and toolchain failures. |
| `cli` | Snapshot, compare, check, doctor, JSON/Markdown/console reporting, version recommendations and exit status. |
| `gradle-plugin` | Lazy Gradle tasks, explicit baseline management and KMP producer integration. |
| `benchmarks` | Labeled model-level scenarios and actual Swift importer and KMP compiler cases. |

Compiler-produced precise symbol identifiers permit supported comparisons of the same declaration. Extracted absent symbols are inconclusive until inventory coverage is demonstrated. The analysis never infers a rename merely from different added and removed declarations. The core is independent of compiler commands and artifact layouts.

The CLI and all components compile offline with the installed Gradle distribution's Kotlin compiler. A normal multi-module Gradle build, the plugin TestKit suite, and the KMP included-build example passed on macOS. Eight actual Kotlin/Native usage scenarios and 42 model/importer scenarios were measured. The compiler matrix and inventory completeness remain open research questions.
