# Swift symbol graph extractor

The Kotlin/JVM extractor consumes compiler-generated Swift symbol graph JSON (format 0.6.x) and constructs a normalized BridgeGuard snapshot. Regression tests include captured Apple Swift 6.1 and 6.2.4 output and genuine Kotlin/Native 2.3.21 framework graphs. The development version `0.2.0-dev` adds bounded live Digester inventory corroboration. Published `0.1.0` has provisional inventory coverage.

## API

```kotlin
val snapshot = SymbolGraphExtractor().extract(
    directory = Path.of("graphs"),
    expectedModule = "BridgeSample",
    expectedTarget = ApiTarget("ios", "simulator", "arm64")
)
```

The directory must contain at least one `*.symbols.json`. `extractFiles(List<Path>, expectedModule, expectedTarget)` accepts an explicit file list. `macosx` is normalized to the snapshot platform `macos`. Compiler generator, graph format, parser version and minimum deployment version are preserved as extraction metadata. Equivalent duplicates are reconciled. Conflicting declarations, owners or requirements, mismatched module/target/compiler metadata, invalid formats, malformed JSON and empty supported extraction throw `SymbolGraphException`.

The precise symbol identifier is a compiler-provided identity. In the [original rename example](../../docs/feasibility-report.md), `lookup(id:)` and `find(id:)` share `c:objc(cs)BGUserService(im)lookupId:` and preserve the Objective-C selector and argument label. Required and optional protocol relationships, inheritance, owner identities and supported structured type fragments provide additional evidence. Argument labels use Swift exported names, including `_`. Objective-C completion-handler and async method projections can share a precise ID. Distinct async projections receive a stable synthetic suffix. Unsupported categories appear in extraction limitations.

## Scoped live coverage

The `corroborateLiveInventory(snapshot, digesterFile, publicHeaders)` operation accepts the Digester format-8 output from a successful live compiler extraction using the same module, target and search paths. Direct compiler identities, owners and imported titles must agree exactly per eligible declaration kind with the existing symbol graph. Public-header origin is checked. Inherited constructors are excluded only with evidence of their declaring type and override, and async projections prevent corroboration of the affected method inventory.

The eligible kinds are `CLASS`, `PROTOCOL`, `METHOD`, `INITIALIZER` and `PROPERTY`. All five agreed in the [25-pair real framework replay](../../benchmarks/hardening/current-bridgeguard-results.json). Saved graphs, unverified header-only artifacts and unsupported or incomplete Digester outputs retain explicit incomplete coverage. Alias equivalence, generic constraints, complex type semantics, inherited declarations, static/instance distinctions and full availability remain limited. Direct Kotlin Swift export is unverified. Binary and runtime behavior are outside this extractor's scope.

## Offline verification

Use JDK 17 or newer and the Kotlin compiler and serialization JSON libraries in Gradle 8.14.3. The test script runs without a Gradle daemon or dependency downloads.

```sh
JAVA_HOME=/path/to/jdk GRADLE_LIB_DIR=/path/to/gradle-8.14.3/lib ./extractors/swift/test.sh
```

`GRADLE_LIB_DIR` defaults to the local `gradle-8.14.3/lib` directory. Regression coverage includes actual saved importer graphs, stable renamed identity, external labels, fixed-width Swift integer types, nullable and writable properties, required protocol relationships, initializers, ownership, generic fragment handling, async projections, deterministic serialization, graph order and duplicate handling, malformed/empty inputs, unknown property metadata and missing or malformed Digester inventories.

The actual Kotlin/Native fixture preserved under `fixtures/feasibility/evidence/kmp-exported-name/` contains 83 supported declarations per side and exactly one BG002 rename. The captured Digester corroboration test establishes the five supported direct inventories. The complete [extractor design](../../docs/extractor-design.md) explains the evidence and limitations.
