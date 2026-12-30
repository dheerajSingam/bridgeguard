#!/usr/bin/env bash
# Publish into an isolated file-based Maven repository and consume only its artifacts.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
gradle="${BRIDGEGUARD_GRADLE_BIN:-$root/gradlew}"
version="${BRIDGEGUARD_PLUGIN_VERSION:-$(cat "$root/VERSION")}"
plugin_id="io.github.dheerajsingam.bridgeguard"
mkdir -p "$root/gradle-plugin/build"
work="$(mktemp -d "$root/gradle-plugin/build/publication-verification.XXXXXX")"
repo="${BRIDGEGUARD_LOCAL_REPOSITORY:-$work/maven}"
consumer="$work/consumer"
mkdir -p "$repo" "$consumer"
printf 'Publication verification evidence: %s\n' "$work"

"$gradle" -p "$root" --no-daemon --console=plain \
    -PbridgeguardVerificationRepository="$repo" \
    :gradle-plugin:publishAllPublicationsToLocalVerificationRepository 2>&1 | tee "$work/publish.log"

python3 - "$repo" "$plugin_id" "$version" <<'PY'
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET
import zipfile

repo, plugin_id, version = Path(sys.argv[1]), sys.argv[2], sys.argv[3]
group = repo.joinpath(*plugin_id.split("."))
artifact = group / "gradle-plugin" / version
marker = group / (plugin_id + ".gradle.plugin") / version
ns = {"m": "http://maven.apache.org/POM/4.0.0"}

def dependencies(path):
    pom = ET.parse(path)
    return {
        (dep.findtext("m:groupId", namespaces=ns),
         dep.findtext("m:artifactId", namespaces=ns))
        for dep in pom.findall("m:dependencies/m:dependency", ns)
    }

assert dependencies(marker / f"{plugin_id}.gradle.plugin-{version}.pom") == {
    (plugin_id, "gradle-plugin")
}
runtime = dependencies(artifact / f"gradle-plugin-{version}.pom")
assert ("org.jetbrains.kotlin", "kotlin-stdlib") in runtime
assert ("org.jetbrains.kotlinx", "kotlinx-serialization-json") in runtime
assert all(not group.startswith("io.bridgeguard") and group != plugin_id
           for group, _ in runtime), runtime
metadata = json.loads((artifact / f"gradle-plugin-{version}.module").read_text())
for variant in metadata["variants"]:
    for dep in variant.get("dependencies", []):
        assert not dep["group"].startswith("io.bridgeguard"), dep
        assert dep["group"] != plugin_id, dep

with zipfile.ZipFile(artifact / f"gradle-plugin-{version}.jar") as archive:
    names = set(archive.namelist())
    for prefix in ("io/bridgeguard/artifact/", "io/bridgeguard/core/",
                   "io/bridgeguard/compiler/", "io/bridgeguard/consumer/",
                   "io/bridgeguard/extractors/swift/", "io/bridgeguard/cli/",
                   "io/bridgeguard/gradle/"):
        assert any(n.startswith(prefix) and n.endswith(".class") for n in names), prefix
    assert f"META-INF/gradle-plugins/{plugin_id}.properties" in names
    assert "META-INF/LICENSE" in names and "META-INF/THIRD_PARTY_NOTICES.md" in names
    assert not any(n.startswith(("org/gradle/", "kotlin/", "kotlinx/")) for n in names)
with zipfile.ZipFile(artifact / f"gradle-plugin-{version}-sources.jar") as archive:
    names = set(archive.namelist())
    assert "io/bridgeguard/core/Model.kt" in names
    assert "io/bridgeguard/gradle/BridgeGuardPlugin.java" in names
    assert "META-INF/LICENSE" in names
print("PASS plugin marker, Maven/module metadata, bundled implementation and sources")
PY

export BRIDGEGUARD_LOCAL_REPOSITORY="$repo"
cat > "$consumer/settings.gradle" <<'GRADLE'
pluginManagement {
    repositories {
        exclusiveContent {
            forRepository {
                maven { url = uri(System.getenv('BRIDGEGUARD_LOCAL_REPOSITORY')) }
            }
            filter { includeGroup('io.github.dheerajsingam.bridgeguard') }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}
rootProject.name = 'bridgeguard-publication-smoke'
GRADLE
cat > "$consumer/build.gradle" <<GRADLE
plugins {
    id '$plugin_id' version '$version'
}
bridgeGuard {
    moduleName.set('Shared')
    frameworkBuildTask.set('')
    framework.set(layout.projectDirectory.dir('Shared.framework'))
}
GRADLE
# The fresh consumer's Gradle cache is isolated from the source project's cache.
export GRADLE_USER_HOME="$work/gradle-home"
"$gradle" -p "$consumer" --no-daemon --console=plain tasks --all 2>&1 | tee "$work/consume.log"
for task in bridgeGuardDump bridgeGuardCheck bridgeGuardConsumerCheck bridgeGuardReport bridgeGuardUpdateBaseline; do
    grep -q "$task" "$work/consume.log"
done
if [[ "$(uname -s)" == Darwin ]]; then
    fixture="$root/fixtures/feasibility/evidence/kmp-exported-name/extraction/baseline"
    mkdir -p "$consumer/Shared.framework/Headers" "$consumer/Shared.framework/Modules"
    cp "$fixture/Shared.h" "$consumer/Shared.framework/Headers/"
    cp "$fixture/module.modulemap" "$consumer/Shared.framework/Modules/"
    # This fixture reconstructs captured headers for source extraction only.
    # Do not preserve a declaration of an executable that was never copied.
    python3 - "$fixture/Info.plist" "$consumer/Shared.framework/Info.plist" <<'PYPLIST'
import plistlib
import sys
from pathlib import Path
source, destination = map(Path, sys.argv[1:])
metadata = plistlib.loads(source.read_bytes())
metadata.pop("CFBundleExecutable", None)
destination.write_bytes(plistlib.dumps(metadata))
PYPLIST
    "$gradle" -p "$consumer" --no-daemon --console=plain bridgeGuardDump bridgeGuardUpdateBaseline 2>&1 | tee "$work/extraction.log"
    cp "$consumer/api/baseline.json" "$work/approved-before.json"
    "$gradle" -p "$consumer" --no-daemon --console=plain bridgeGuardCheck bridgeGuardReport 2>&1 | tee "$work/comparison.log"
    cmp "$work/approved-before.json" "$consumer/api/baseline.json"
    python3 - "$consumer" <<'PY'
import json
from pathlib import Path
import sys
root = Path(sys.argv[1])
candidate = root / "build/bridgeguard/candidate.json"
baseline = root / "api/baseline.json"
assert candidate.read_bytes() == baseline.read_bytes()
data = json.loads(candidate.read_text())
assert data["module"] == "Shared" and data["declarations"]
report = json.loads((root / "build/reports/bridgeguard/check.json").read_text())
assert report["structuralStatus"] == "INCONCLUSIVE"
assert report["observationsUnchanged"] is True
assert report["acceptedUnchangedObservations"] is True
assert report["coverageWarnings"]
print("PASS published plugin extracted Kotlin exports and passed unchanged API check while preserving coverage limitations")
PY
else
    printf 'SKIP Swift extraction in publication smoke on non-macOS\n'
fi

printf 'Publication verified from a fresh Gradle home. Evidence: %s\n' "$work"
