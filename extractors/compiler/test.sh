#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
classes="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-extraction.XXXXXX")"
trap 'rm -rf "$classes"' EXIT
compiler_lib="${BRIDGEGUARD_KOTLIN_LIB:-$root/gradle-8.14.3/lib}"
if [[ -n "${JAVA_HOME:-}" ]]; then
    java="$JAVA_HOME/bin/java"
    javac="$JAVA_HOME/bin/javac"
else
    java=java
    javac=javac
fi
stdlib="$compiler_lib/kotlin-stdlib-2.0.21.jar"
"$javac" --release 17 -encoding UTF-8 -d "$classes" "$root"/artifact-resolver/src/main/java/io/bridgeguard/artifact/*.java
"$java" -cp "$compiler_lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
    -classpath "$classes:$stdlib" -d "$classes" "$root"/extractors/compiler/src/main/kotlin/io/bridgeguard/compiler/*.kt \
    "$root"/extractors/compiler/src/test/kotlin/io/bridgeguard/compiler/*.kt
"$java" -cp "$classes:$stdlib" io.bridgeguard.compiler.SwiftSymbolGraphCommandTestKt "$root"
