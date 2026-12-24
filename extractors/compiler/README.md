# Compiler extraction

`SwiftSymbolGraphCommand` invokes `xcrun swift-symbolgraph-extract` for a resolved iOS simulator ARM64 framework. It validates the selected SDK and Swift toolchain, uses an isolated temporary module cache, passes the requested deployment target and framework/module search paths, rejects unsuccessful or empty extraction, and retains compiler diagnostics. The output supplies the graph paths while it is open and removes temporary files on `close()`.

Tests invoke the real Apple compiler for a valid Objective-C module with spaces in the artifact path and an invalid module that must fail. Non-macOS hosts skip Apple compiler integration explicitly. The offline compiler harness is `./extractors/compiler/test.sh` and requires the extracted Gradle 8.14.3 libraries and Java 17 or newer.
