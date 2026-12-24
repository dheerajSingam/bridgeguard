#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
lib="${BRIDGEGUARD_GRADLE_LIB:-$root/gradle-8.14.3/lib}"
classes="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-plugin.XXXXXX")"
trap 'rm -rf "$classes"' EXIT
if [[ ! -f "$root/cli/build/bridgeguard.jar" ]]; then
    "$root/cli/build.sh"
fi
javac="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
"$javac" --release 17 -proc:none -classpath "$lib/*:$lib/plugins/*:$root/cli/build/bridgeguard.jar:$root/cli/build/lib/*" \
    -d "$classes" "$root"/gradle-plugin/src/main/java/io/bridgeguard/gradle/*.java "$root"/gradle-plugin/src/test/java/io/bridgeguard/gradle/*.java
printf 'Gradle plugin sources and TestKit test sources compiled against Gradle 8.14.3.\n'
printf 'TestKit execution requires a functioning Gradle host; this command only compiles.\n'
