# Runtime dependencies

The development CLI bundles unmodified JVM runtime JARs from the local Gradle 8.14.3 distribution:

- `org.jetbrains.kotlin:kotlin-stdlib:2.0.21` — Kotlin contributors, Apache License 2.0. [Versioned source](https://github.com/JetBrains/kotlin/tree/v2.0.21), [license inventory](https://github.com/JetBrains/kotlin/tree/v2.0.21/license).
- `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.6.2` — Kotlin serialization contributors, Apache License 2.0. [Versioned source](https://github.com/Kotlin/kotlinx.serialization/tree/v1.6.2).
- `org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.6.2` — Kotlin serialization contributors, Apache License 2.0. [Versioned source](https://github.com/Kotlin/kotlinx.serialization/tree/v1.6.2).

The Apache 2.0 license text is included in `LICENSE`. This is the local development distribution; review exact release dependency notices and verified artifact metadata before public release. The runtime package does not redistribute Gradle, Xcode, or the Kotlin compiler.
