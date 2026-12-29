#!/usr/bin/env bash
# Exercise the immutable published 0.1.0 plugin using only the public Plugin Portal.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
gradle="${BRIDGEGUARD_GRADLE_BIN:-$root/gradlew}"
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-public-plugin.XXXXXX")"
consumer="$work/project"
cp -R "$root/examples/public-kmp" "$consumer"
export GRADLE_USER_HOME="$work/gradle-home"
mkdir "$GRADLE_USER_HOME"
printf 'Verification evidence: %s\n' "$work"
run() {
    local name="$1" expected="$2"
    shift 2
    local result=0
    "$gradle" -p "$consumer" --no-daemon --console=plain "$@" > "$work/$name.log" 2>&1 || result=$?
    printf '%s\n' "$result" > "$work/$name.exit"
    cat "$work/$name.log"
    if [[ "$expected" == pass ]]; then test "$result" = 0; else test "$result" != 0; fi
}
run environment pass --version
run configure pass tasks --all
if [[ "$(uname -s)" != Darwin || "$(uname -m)" != arm64 ]]; then
    printf 'Resolved public plugin; KMP Apple framework verification requires ARM64 macOS.\n'
    exit 0
fi
xcodebuild -version | tee "$work/xcode.log"
xcrun swiftc --version | tee "$work/swift.log"
run baseline pass bridgeGuardUpdateBaseline
mkdir -p "$consumer/approved"
cp -R "$consumer/build/bin/iosSimulatorArm64/releaseFramework/Shared.framework" "$consumer/approved/"
cp "$consumer/api/baseline.json" "$work/approved.json"
run unchanged pass --configuration-cache bridgeGuardCheck bridgeGuardConsumerCheck
run cache-reuse pass --configuration-cache bridgeGuardCheck bridgeGuardConsumerCheck
grep -F 'Reusing configuration cache' "$work/cache-reuse.log"
cp "$consumer/build/reports/bridgeguard/check.json" "$work/unchanged.json"
cp "$consumer/build/reports/bridgeguard/consumer.json" "$work/unchanged-consumer.json"
source_file="$consumer/src/commonMain/kotlin/sample/Api.kt"
python3 - "$source_file" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1]); p.write_text(p.read_text().replace('"baseline"', '"updated"'))
PY
run body-change pass bridgeGuardCheck
cp "$consumer/build/reports/bridgeguard/check.json" "$work/body-change.json"
# 0.1.0 has provisional addition coverage; record its real strict and relaxed behavior.
python3 - "$source_file" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1]); p.write_text(p.read_text().replace('fun load(): String = "updated"', 'fun load(): String = "updated"\n    fun extra(): String = "extra"'))
PY
run ordinary-addition fail bridgeGuardCheck
cp "$consumer/build/reports/bridgeguard/check.json" "$work/addition-strict-policy.json"
run ordinary-addition-relaxed pass -PallowInconclusive=true bridgeGuardCheck
cp "$consumer/build/reports/bridgeguard/check.json" "$work/addition-relaxed.json"
cp "$root/examples/public-kmp/src/commonMain/kotlin/sample/Api.kt" "$source_file"
python3 - "$source_file" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1]); p.write_text(p.read_text().replace('swiftName = "read"', 'swiftName = "lookup"'))
PY
run breaking fail -PallowInconclusive=true bridgeGuardCheck
cp "$consumer/build/reports/bridgeguard/check.json" "$work/breaking.json"
run breaking-consumer fail -PallowInconclusive=true bridgeGuardConsumerCheck
cp "$consumer/build/reports/bridgeguard/consumer.json" "$work/breaking-consumer.json"
cmp "$work/approved.json" "$consumer/api/baseline.json"
python3 - "$work" <<'PY'
import json, sys
from pathlib import Path
root = Path(sys.argv[1])
def report(name): return json.loads((root / (name + '.json')).read_text())
assert report('unchanged')['acceptedUnchangedObservations']
assert report('unchanged-consumer')['contracts']['status'] == 'PASSED'
assert report('body-change')['acceptedUnchangedObservations']
assert report('addition-strict-policy')['structuralStatus'] == 'INCONCLUSIVE'
assert report('addition-relaxed')['structuralStatus'] == 'INCONCLUSIVE'
assert any(f['ruleId'] == 'BG002' and f['severity'] == 'BREAKING' for f in report('breaking')['findings'])
assert report('breaking-consumer')['contracts']['baselineCompile']['exitCode'] == 0
assert report('breaking-consumer')['contracts']['candidateCompile']['exitCode'] == 1
print('PASS public plugin configuration, real KMP baseline, unchanged, addition policy, compiler regression and baseline preservation')
PY
