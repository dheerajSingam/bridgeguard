#!/usr/bin/env bash
set -eu

root="$(cd "$(dirname "$0")" && pwd)"
classes="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-resolver.XXXXXX")"
trap 'rm -rf "$classes"' EXIT

if [[ -n "${JAVA_HOME:-}" ]]; then
    javac="$JAVA_HOME/bin/javac"
    java="$JAVA_HOME/bin/java"
else
    javac=javac
    java=java
fi

"$javac" --release 17 -encoding UTF-8 -d "$classes" \
    "$root"/src/main/java/io/bridgeguard/artifact/*.java \
    "$root"/src/test/java/io/bridgeguard/artifact/*.java
"$java" -cp "$classes" io.bridgeguard.artifact.ArtifactResolverTest

if [[ $# == 4 && "$1" == --universal ]]; then
    shift
    "$java" -cp "$classes" io.bridgeguard.artifact.UniversalArtifactTest "$@"
elif [[ $# == 1 || $# == 2 ]]; then
    "$java" -cp "$classes" io.bridgeguard.artifact.RealArtifactSmoke "$@"
elif [[ $# != 0 ]]; then
    echo "Usage: $0 [compiler-built probe artifact [expected module]] or --universal XCFRAMEWORK THIN_SIMULATOR_FRAMEWORK THIN_DEVICE_FRAMEWORK" >&2
    exit 2
fi
