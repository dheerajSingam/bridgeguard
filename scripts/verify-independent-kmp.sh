#!/usr/bin/env bash
# Independently exercise the published or explicitly staged plugin in a new project.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
gradle="${BRIDGEGUARD_GRADLE_BIN:-$root/gradlew}"
work="${BRIDGEGUARD_INDEPENDENT_OUTPUT:-$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-independent-kmp.XXXXXX")}"
mkdir -p "$work/project/src/commonMain/kotlin/dispatch" "$work/project/consumer" "$work/gradle-home"
project="$work/project"
export GRADLE_USER_HOME="$work/gradle-home"
local_repository="${BRIDGEGUARD_LOCAL_REPOSITORY:-}"
public_version="$(sed -nE 's/.*id\("io.github.dheerajsingam.bridgeguard"\) version "([0-9]+\.[0-9]+\.[0-9]+)".*/\1/p' "$root/examples/public-kmp/build.gradle.kts")"
version="${BRIDGEGUARD_TEST_VERSION:-$public_version}"
if [[ -n "$local_repository" ]]; then
    version="${BRIDGEGUARD_TEST_VERSION:-$(cat "$root/VERSION")}"
fi
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
printf 'BridgeGuard version: %s\n' "$version"
printf 'Independent KMP evidence: %s\n' "$work"
test "$(uname -s)" = Darwin && test "$(uname -m)" = arm64
xcodebuild -version > "$work/xcode.txt"
xcrun swiftc --version > "$work/swift.txt"
cat > "$project/settings.gradle.kts" <<'EOF'
pluginManagement { repositories { gradlePluginPortal() } }
dependencyResolutionManagement { repositories { mavenCentral() } }
rootProject.name = "independent-dispatch"
EOF
cat > "$project/build.gradle.kts" <<'EOF'
plugins {
    kotlin("multiplatform") version "2.3.21"
    id("io.github.dheerajsingam.bridgeguard") version "BRIDGEGUARD_TEST_VERSION"
}
kotlin {
    iosSimulatorArm64 { binaries.framework { baseName = "ParcelAuditKit"; isStatic = true } }
}
bridgeGuard {
    moduleName.set("ParcelAuditKit")
    baseline.set(layout.projectDirectory.file("approved/baseline.json"))
    baselineFramework.set(layout.projectDirectory.dir("approved/ParcelAuditKit.framework"))
    consumerFixtures.set(layout.projectDirectory.dir("consumer"))
    failOnInconclusive.set(false)
}
EOF
python3 - "$project" "$version" "$local_repository" <<'PYCONFIG'
from pathlib import Path
import sys
project, version, repository = Path(sys.argv[1]), sys.argv[2], sys.argv[3]
build = project / "build.gradle.kts"
build.write_text(build.read_text().replace("BRIDGEGUARD_TEST_VERSION", version))
if repository:
    settings = project / "settings.gradle.kts"
    settings.write_text(settings.read_text().replace("repositories { gradlePluginPortal() }",
        'repositories { exclusiveContent { forRepository { maven { url = uri("' + Path(repository).resolve().as_uri() +
        '") } }; filter { includeGroup("io.github.dheerajsingam.bridgeguard") } }; gradlePluginPortal() }'))
PYCONFIG
source_file="$project/src/commonMain/kotlin/dispatch/Dispatch.kt"
cat > "$work/baseline.kt" <<'EOF'
package dispatch

data class Parcel(val trackingId: String)

class DispatchDesk {
    fun trackingCode(parcel: Parcel): String = parcel.trackingId
    fun resolve(key: String?): String = key ?: "unknown"
}
EOF
cp "$work/baseline.kt" "$source_file"
cat > "$project/consumer/Tracking.swift" <<'EOF'
import ParcelAuditKit
func useTracking(_ desk: DispatchDesk, _ parcel: Parcel) -> String {
    desk.trackingCode(parcel: parcel)
}
EOF
cat > "$project/consumer/Lookup.swift" <<'EOF'
import ParcelAuditKit
func useLookup(_ desk: DispatchDesk) -> String {
    desk.resolve(key: "A-42")
}
EOF
cat > "$project/consumer/NilLookup.swift" <<'EOF'
import ParcelAuditKit
func useMissingLookup(_ desk: DispatchDesk) -> String {
    desk.resolve(key: nil)
}
EOF
run_gradle() {
    local name="$1" rc=0
    shift
    "$gradle" -p "$project" --no-daemon --console=plain "$@" > "$work/$name.log" 2>&1 || rc=$?
    printf '%s\n' "$rc" > "$work/$name.exit"
    cat "$work/$name.log"
}
compile_swift() {
    local name="$1" framework_parent="$2" file pattern rc
    mkdir -p "$work/cache-$name"
    for file in "$project/consumer/"*.swift; do
        pattern="$(basename "$file" .swift)"
        rc=0
        xcrun swiftc -typecheck -target arm64-apple-ios15.0-simulator \
          -sdk "$(xcrun --sdk iphonesimulator --show-sdk-path)" -F "$framework_parent" \
          -module-cache-path "$work/cache-$name" "$file" > "$work/$name-$pattern.swift.log" 2>&1 || rc=$?
        printf '%s\n' "$rc" > "$work/$name-$pattern.swift.exit"
    done
}
framework_parent="$project/build/bin/iosSimulatorArm64/releaseFramework"
run_gradle baseline bridgeGuardUpdateBaseline
test "$(cat "$work/baseline.exit")" = 0
mkdir -p "$project/approved"
cp -R "$framework_parent/ParcelAuditKit.framework" "$project/approved/"
cp "$project/approved/baseline.json" "$work/approved.json"
compile_swift baseline "$project/approved"
for exit_file in "$work/"baseline-*.swift.exit; do test "$(cat "$exit_file")" = 0; done
run_gradle unchanged bridgeGuardCheck
test "$(cat "$work/unchanged.exit")" = 0
cp "$project/build/reports/bridgeguard/check.json" "$work/unchanged.json"
for scenario in addition removal overload; do
    python3 - "$work/baseline.kt" "$source_file" "$scenario" <<'PY'
from pathlib import Path
import sys
old, new, scenario = sys.argv[1:]
s = Path(old).read_text()
if scenario == 'addition':
    s=s.replace('    fun resolve', '    fun describe(parcel: Parcel): String = parcel.trackingId\n    fun resolve')
elif scenario == 'removal':
    s=s.replace('    fun trackingCode(parcel: Parcel): String = parcel.trackingId\n','')
elif scenario == 'overload':
    s=s.replace('    fun resolve(key: String?): String = key ?: "unknown"','    fun resolve(key: String?): String = key ?: "unknown"\n    fun resolve(key: Int?): String = key?.toString() ?: "unknown"')
Path(new).write_text(s)
PY
    cp "$source_file" "$work/$scenario.kt"
    # Remove the previous report, so a build/extraction failure cannot masquerade as a fresh result.
    rm -f "$project/build/reports/bridgeguard/check.json"
    run_gradle "$scenario" bridgeGuardCheck
    cp "$project/build/reports/bridgeguard/check.json" "$work/$scenario.json"
    compile_swift "$scenario" "$framework_parent"
    cp "$framework_parent/ParcelAuditKit.framework/Headers/ParcelAuditKit.h" "$work/$scenario.h"
done
cmp "$work/approved.json" "$project/approved/baseline.json"
python3 - "$work" <<'PY'
from pathlib import Path
import json,sys
p=Path(sys.argv[1]); summary={}
for name in ('unchanged','addition','removal','overload'):
    r=json.loads((p/(name+'.json')).read_text())
    gradle=int((p/(name+'.exit')).read_text())
    swift={f.name.removeprefix(name+'-').removesuffix('.swift.exit'):int(f.read_text()) for f in p.glob(name+'-*.swift.exit')}
    c=r['contracts']; verdict=r['policyVerdict']
    assert c['baselineCompile']['exitCode']==0, (name,c['status'])
    if name in ('unchanged','addition'):
        assert gradle==0 and verdict=='PASS' and c['status']=='PASSED'
        if name=='addition': assert swift and all(code==0 for code in swift.values())
    elif name=='removal':
        assert swift['Tracking']!=0 and gradle!=0 and verdict=='FAIL' and c['status']=='CONFIRMED_INCOMPATIBILITY'
    else:
        assert swift and all(code in (0,1) for code in swift.values()), swift
        if any(swift.values()):
            assert gradle!=0 and verdict=='FAIL' and c['status']=='CONFIRMED_INCOMPATIBILITY', (swift,verdict,c['status'])
        else:
            assert gradle!=0 and verdict in ('FAIL','REVIEW'), (swift,verdict)
    summary[name]={'gradleExit':gradle,'policyVerdict':verdict,'structural':r['structuralStatus'],'contract':c['status'],'directSwiftExits':swift,'rules':[{'ruleId':f['ruleId'],'severity':f['severity'],'message':f['message']} for f in r.get('findings',[])]}
(p/'independent-results.json').write_text(json.dumps(summary,indent=2)+'\n')
print(json.dumps(summary,indent=2));print('PASS independent fresh KMP project: compatible addition, actual breaking removal, overload risk and direct Swift evidence')
PY
