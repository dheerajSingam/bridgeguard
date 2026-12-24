#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
lib="${BRIDGEGUARD_GRADLE_LIB:-$root/gradle-8.14.3/lib}"
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-benchmark.XXXXXX")"
trap 'rm -rf "$work"' EXIT
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
classpath="$lib/kotlin-stdlib-2.0.21.jar:$lib/kotlinx-serialization-core-jvm-1.6.2.jar:$lib/kotlinx-serialization-json-jvm-1.6.2.jar"
"$java" -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$classpath" -d "$work" \
    "$root"/core/src/main/kotlin/io/bridgeguard/core/*.kt "$root"/extractors/swift/src/main/kotlin/io/bridgeguard/extractors/swift/*.kt \
    "$root"/benchmarks/src/main/kotlin/io/bridgeguard/benchmark/Benchmark.kt
"$java" -cp "$work:$classpath" io.bridgeguard.benchmark.BenchmarkKt "$root" "${1:-$root/benchmarks/results/model-benchmark.json}"
