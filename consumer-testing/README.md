# Swift consumer contract testing

`ConsumerContractRunner` uses resolved framework artifacts and recursively collects an unchanged directory of `.swift` files. A temporary copy preserves the sources for all compiler invocations. Directory symlinks inside the configured fixture root are followed, with physical aliases compiled once. Cycles, dangling links, unreadable fixture paths and links escaping the fixture root produce a configuration error; move external fixtures into the configured root before checking. The runner locates the selected Xcode simulator SDK, probes each module import, then runs `swiftc -typecheck` against each artifact with separate module caches. Framework and module search directories, Clang include paths and extra compiler arguments can be configured independently for each side in `0.2.0-dev`. The CLI also resolves configured dependency framework and XCFramework artifacts to framework search paths.

The supported live target is ARM64 iOS simulator with a default deployment target of iOS 15.0. Results include commands, exit codes, compiler diagnostics, SDK and Swift version. A successful result establishes type-checking for the supplied usages. Linking, runtime behavior and binary compatibility remain outside the contract check.

## Attribution and policy

When the same fixtures compile against the baseline and the candidate module imports, a recognized candidate diagnostic on the copied fixture source establishes `CONFIRMED_INCOMPATIBILITY`. This covers measured issues such as changed exported names, missing declarations, type and nullability mismatches, ambiguous overloads and type lookups, method-to-property changes and unsatisfied protocol requirements.

If the baseline fixture fails, the result is `BASELINE_COMPILATION_FAILED` and candidate regression attribution is unavailable. Explicit missing module or header diagnostics produce `MISSING_DEPENDENCIES`. Malformed modules and other generic import failures produce `MODULE_IMPORT_FAILED`. Invalid configuration, compiler execution problems and unsupported diagnostics receive separate status and retain available evidence.

Published 0.1.0 supports two-artifact checks through `check`. Development `compare` can combine an approved snapshot comparison with configured contracts. If a historical artifact is unavailable, the candidate import and fixture compilation still run but regression attribution remains `INCONCLUSIVE` for successful or attributable source-failing fixtures. Dependency and execution errors retain their error status. The supplied historical artifact must belong to the expected module and target. Retain the precise approved historical version. The caller is responsible for matching its artifact bytes to the approved snapshot.

## Verification

Tests use actual Swift compiler calls against controlled Objective-C header modules and captured Kotlin/Native generated headers. The regression suite covers successful and failing two-artifact checks, candidate-only success and source failure, actual renamed-to, nil argument, type-lookup ambiguity and method-to-property diagnostics, missing dependencies, malformed modules, baseline failures, fixture-directory links and artifact paths with spaces. Compiler cancellation tests exercise interruption and timeout, including descendant cleanup on hosts that permit process enumeration. On non-macOS hosts, portable configuration and applicable cancellation tests run and Apple compiler integration is explicitly skipped.

The offline harness uses Java 17 or newer and the embedded Gradle 8.14.3 Kotlin compiler and runtime. No Gradle daemon or dependency downloads are required.

```sh
./consumer-testing/test.sh
```

Set `BRIDGEGUARD_KOTLIN_LIB` to the matching Gradle `lib` directory if it is installed outside the checkout. The [real Kotlin/Native hardening matrix](../benchmarks/hardening/README.md) records the scoped compiler outcomes and current CLI replay. See the [CLI reference](../docs/cli-reference.md) for exit codes and configuration.
