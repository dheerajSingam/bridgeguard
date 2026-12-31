#!/usr/bin/env bash
# Exercise the packaged launcher with a fresh home and working directory.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
version="${BRIDGEGUARD_EXPECTED_VERSION:-$(cat "$root/VERSION")}"
archive="${1:?Usage: verify-clean-install.sh PATH_TO_ZIP}"
archive="$(cd "$(dirname "$archive")" && pwd)/$(basename "$archive")"
test -f "$archive"
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-clean.XXXXXX")"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/home" "$work/tmp" "$work/consumer"
unzip -tq "$archive"
unzip -q "$archive" -d "$work"
launcher="$work/bridgeguard-$version/bin/bridgeguard"
test -x "$launcher"
test -f "$work/bridgeguard-$version/LICENSE"
test -f "$work/bridgeguard-$version/THIRD_PARTY_NOTICES.md"
java_home="${JAVA_HOME:-}"
if [[ -z "$java_home" ]]; then
    echo 'Set JAVA_HOME to the JDK used for installation verification.' >&2
    exit 2
fi
test -x "$java_home/bin/java"
graphs="$root/fixtures/feasibility/evidence/kmp-exported-name/extraction"
cp -R "$graphs/baseline/symbolgraph" "$work/consumer/old graphs"
cp -R "$graphs/exported-name/symbolgraph" "$work/consumer/new graphs"
cd "$work/consumer"
run_cli() {
    env -i HOME="$work/home" TMPDIR="$work/tmp" PATH="/usr/bin:/bin" JAVA_HOME="$java_home" "$launcher" "$@"
}
test "$(run_cli --version)" = "BridgeGuard $version"
run_cli --help > help.txt
run_cli snapshot --graphs 'old graphs' --module Shared --output old.json
run_cli snapshot --graphs 'old graphs' --module Shared --output same.json
cmp old.json same.json
run_cli snapshot --graphs 'new graphs' --module Shared --output new.json
result=0
run_cli compare --baseline old.json --candidate same.json --format json > unchanged.json || result=$?
if [[ "$version" == 0.2.0 || "$version" == 0.2.1 ]]; then test "$result" = 0; else test "$result" = 3; fi
result=0
run_cli compare --baseline old.json --candidate same.json --coverage strict --format json > strict.json || result=$?
test "$result" = 3
result=0
run_cli compare --baseline old.json --candidate new.json --format json --report report.json > stdout.json || result=$?
test "$result" = 1
cmp report.json stdout.json
result=0
run_cli compare --baseline missing.json --candidate new.json --format json > invalid.stdout 2> invalid.stderr || result=$?
test "$result" = 2
python3 - "$version" <<'PY'
import json
import sys
from pathlib import Path
unchanged=json.loads(Path('unchanged.json').read_text())
strict=json.loads(Path('strict.json').read_text())
changed=json.loads(Path('report.json').read_text())
assert unchanged['structuralStatus']=='INCONCLUSIVE' and unchanged['acceptedUnchangedObservations'] is (sys.argv[1] in ('0.2.0','0.2.1'))
assert unchanged['coverageWarnings'] and strict['acceptedUnchangedObservations'] is False
assert changed['structuralStatus']=='BREAKING'
assert any(f['ruleId']=='BG002' for f in changed['findings'])
PY
printf 'PASS clean installation with isolated HOME, JDK, working directory, unchanged policy, strict coverage and real KMP rename\n'
