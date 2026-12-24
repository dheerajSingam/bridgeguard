# Runtime dependencies

The conventional Gradle CLI distribution includes the following unmodified JVM runtime artifacts. The offline packaging script compiles with the embedded Kotlin compiler from Gradle 8.14.3 and bundles Kotlin stdlib 2.0.21 instead of 2.3.21.

- `org.jetbrains.kotlin:kotlin-stdlib:2.3.21` or `2.0.21` — Kotlin contributors, Apache License 2.0. [Kotlin source and notices](https://github.com/JetBrains/kotlin).
- `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.6.2` — Kotlin serialization contributors, Apache License 2.0. [Versioned source](https://github.com/Kotlin/kotlinx.serialization/tree/v1.6.2).
- `org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.6.2` — Kotlin serialization contributors, Apache License 2.0. [Versioned source](https://github.com/Kotlin/kotlinx.serialization/tree/v1.6.2).
- `org.jetbrains:annotations:13.0` — JetBrains, Apache License 2.0, included in the conventional Gradle distribution. [Source](https://github.com/JetBrains/intellij-community).

The dependency versions were inspected in the actual conventional installation. The Apache 2.0 license is included in `LICENSE`. Neither CLI distribution redistributes Gradle, Xcode or the Kotlin compiler.
