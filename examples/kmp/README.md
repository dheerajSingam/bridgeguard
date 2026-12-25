# KMP example (development)

This project applies the BridgeGuard Gradle plugin via the included local build. See [plugin configuration](../../docs/gradle-plugin.md). It pins KGP 2.3.21, and builds a release framework named `Shared` for ARM64 iOS simulator. It requires JDK 21, Gradle 8.14.3 and a compatible, installed Xcode (documented tuple Xcode 26.0).

```sh
cd examples/kmp
../../gradle-8.14.3/bin/gradle bridgeGuardDump
../../gradle-8.14.3/bin/gradle bridgeGuardUpdateBaseline
../../gradle-8.14.3/bin/gradle bridgeGuardReport
```

`bridgeGuardUpdateBaseline` explicitly creates the approved baseline. Retain the approved framework at `approved/Shared.framework` to run `bridgeGuardConsumerCheck`. Identical nonempty normalized observations from the same extractor and toolchain pass the default check, with incomplete coverage retained in the report. Set `strictCoverage.set(true)` to require complete coverage. Other inconclusive comparisons fail by default. Generate your approved baseline from the actual linked framework.

The example was built on macOS ARM64 with Gradle 8.14.3, Kotlin 2.3.21, JDK 21 and Xcode 26.3. The actual framework yielded 83 declarations; dump and explicit baseline update both succeeded. Three TestKit tests passed.
