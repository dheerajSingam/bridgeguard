#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
lib="${BRIDGEGUARD_GRADLE_LIB:-${BRIDGEGUARD_KOTLIN_LIB:-$root/gradle-8.14.3/lib}}"
output="$root/cli/build"
if [[ -n "${JAVA_HOME:-}" ]]; then
    java="$JAVA_HOME/bin/java"
    javac="$JAVA_HOME/bin/javac"
else
    java=java
    javac=javac
fi
if [[ ! -f "$lib/kotlin-compiler-embeddable-2.0.21.jar" ]]; then
    echo 'Extract Gradle 8.14.3 or set BRIDGEGUARD_GRADLE_LIB to its lib directory.' >&2
    exit 2
fi
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-build.XXXXXX")"
trap 'rm -rf "$work"' EXIT
classpath="$lib/kotlin-stdlib-2.0.21.jar:$lib/kotlinx-serialization-core-jvm-1.6.2.jar:$lib/kotlinx-serialization-json-jvm-1.6.2.jar"
"$javac" --release 17 -encoding UTF-8 -d "$work" "$root"/artifact-resolver/src/main/java/io/bridgeguard/artifact/*.java
sources=()
while IFS= read -r source; do sources+=("$source"); done < <(find "$root/core/src/main/kotlin" "$root/extractors/swift/src/main/kotlin" "$root/extractors/compiler/src/main/kotlin" "$root/consumer-testing/src/main/kotlin" "$root/cli/src/main/kotlin" -name '*.kt' | sort)
"$java" -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$work:$classpath" -d "$work" "${sources[@]}"
mkdir -p "$output/lib"
# Python's standard ZIP writer gives both the compiler classes and the manifest stable
# entry order and timestamps, including on JDK distributions without the jar executable.
python3 - "$work" <<'PYJAR'
from pathlib import Path
import sys
import zipfile

work = Path(sys.argv[1])
with zipfile.ZipFile(work / "bridgeguard.jar", "w", compression=zipfile.ZIP_DEFLATED) as archive:
    def write(relative, data):
        entry = zipfile.ZipInfo(relative, date_time=(1980, 1, 1, 0, 0, 0))
        entry.create_system = 3
        entry.external_attr = 0o100644 << 16
        entry.compress_type = zipfile.ZIP_DEFLATED
        archive.writestr(entry, data)
    write("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\r\n\r\n")
    files = [path for directory in ("io", "META-INF") for path in (work / directory).rglob("*") if path.is_file()]
    for path in sorted(files):
        relative = path.relative_to(work).as_posix()
        if relative != "META-INF/MANIFEST.MF":
            write(relative, path.read_bytes())
PYJAR
mv "$work/bridgeguard.jar" "$output/bridgeguard.jar"
for name in kotlin-stdlib-2.0.21.jar kotlinx-serialization-core-jvm-1.6.2.jar kotlinx-serialization-json-jvm-1.6.2.jar; do
    cp "$lib/$name" "$output/lib/$name"
done
printf 'Built %s\n' "$output/bridgeguard.jar"
