#!/usr/bin/env bash
set -euo pipefail
core_dir="$(cd "$(dirname "$0")" && pwd)"
repo_dir="$(dirname "$core_dir")"
lib_dir="${BRIDGEGUARD_GRADLE_LIB:-$repo_dir/gradle-8.14.3/lib}"
java_cmd="${JAVA_HOME:+$JAVA_HOME/bin/}java"
if [[ ! -f "$lib_dir/kotlin-compiler-embeddable-2.0.21.jar" ]]; then
    echo "Gradle 8.14.3 libraries required: set BRIDGEGUARD_GRADLE_LIB to the extracted distribution's lib directory." >&2
    exit 2
fi
build_dir="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-core.XXXXXXXX")"
trap 'rm -rf "$build_dir"' EXIT
classpath="$lib_dir/kotlin-stdlib-2.0.21.jar:$lib_dir/kotlinx-serialization-core-jvm-1.6.2.jar:$lib_dir/kotlinx-serialization-json-jvm-1.6.2.jar"
sources=()
while IFS= read -r source; do sources+=("$source"); done < <(find "$core_dir/src/main/kotlin" "$core_dir/src/test/kotlin" -name '*.kt' | sort)
"$java_cmd" -cp "$lib_dir/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$classpath" -d "$build_dir/core.jar" "${sources[@]}"
"$java_cmd" -cp "$build_dir/core.jar:$classpath" io.bridgeguard.core.CoreTestKt
