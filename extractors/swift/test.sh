#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
lib=${GRADLE_LIB_DIR:-"$root/gradle-8.14.3/lib"}
java=${JAVA_HOME:+"$JAVA_HOME/bin/"}java
if [[ ! -f "$lib/kotlin-compiler-embeddable-2.0.21.jar" ]]; then
    echo "Set GRADLE_LIB_DIR to the Gradle 8.14.3 lib directory." >&2
    exit 1
fi
classpath="$lib/kotlin-stdlib-2.0.21.jar:$lib/kotlinx-serialization-core-jvm-1.6.2.jar:$lib/kotlinx-serialization-json-jvm-1.6.2.jar"
classes=$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-swift-classes.XXXXXX")
trap 'rm -rf "$classes"' EXIT
"$java" -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
    -classpath "$classpath" -d "$classes" \
    "$root/core/src/main/kotlin/io/bridgeguard/core/ArtifactIdentity.kt" \
    "$root/core/src/main/kotlin/io/bridgeguard/core/Model.kt" \
    "$root/core/src/main/kotlin/io/bridgeguard/core/SnapshotJson.kt" \
    "$root/core/src/main/kotlin/io/bridgeguard/core/CompatibilityEngine.kt" \
    "$root/extractors/swift/src/main/kotlin/io/bridgeguard/extractors/swift/SymbolGraphExtractor.kt" \
    "$root/extractors/swift/src/test/kotlin/io/bridgeguard/extractors/swift/SymbolGraphExtractorTest.kt"
"$java" -cp "$classes:$classpath" io.bridgeguard.extractors.swift.SymbolGraphExtractorTestKt "$root"
