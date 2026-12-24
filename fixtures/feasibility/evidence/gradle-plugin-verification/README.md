# Actual Gradle and KMP plugin verification

On macOS ARM64, JDK 21.0.5, Gradle 8.14.3, Kotlin 2.3.21 and Xcode 26.3, the normal host executed the root build and the included KMP example. Both returned 0. TestKit completed three tests, including configuration-cache reuse, missing producer rejection and explicit baseline update. The CLI distribution also ran against real saved Kotlin-generated graphs (83 declarations each; BG002 / exit 1). The logs have had local paths and the hostname redacted.

Root command: `gradle --no-daemon --console=plain check :cli:installDist :cli:distZip :benchmarks:runBenchmark`

KMP example command: `gradle --no-daemon --console=plain -p examples/kmp bridgeGuardDump bridgeGuardUpdateBaseline`
