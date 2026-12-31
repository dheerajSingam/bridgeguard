#!/usr/bin/env bash
# Exercise the tracked portable compiler evidence with the selected CLI.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cli="${1:?Usage: verify-portable-sample.sh PATH_TO_CLI}"
cli="$(cd "$(dirname "$cli")" && pwd)/$(basename "$cli")"
test -x "$cli"
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-sample.XXXXXX")"
trap 'rm -rf "$work"' EXIT

python3 - "$root/examples/quick-start" "$work" <<'PY'
import hashlib
from pathlib import Path
import sys
import zipfile

source, output = map(Path, sys.argv[1:])
archive = source / 'bridgeguard-sample.zip'
expected, filename = (source / 'bridgeguard-sample.zip.sha256').read_text().split()
assert filename == archive.name
assert hashlib.sha256(archive.read_bytes()).hexdigest() == expected
with zipfile.ZipFile(archive) as sample:
    assert sample.testzip() is None
    sample.extractall(output)
PY
cd "$work/bridgeguard-sample"
"$cli" --version
status=0
"$cli" compare --baseline baseline.json --candidate baseline.json --format json > unchanged.json || status=$?
test "$status" = 3
status=0
"$cli" compare --baseline baseline.json --candidate candidate.json \
    --current-version 1.4.0 --proposed-version 1.5.0 --format json --report regression.json > stdout.json || status=$?
test "$status" = 1
cmp regression.json stdout.json
python3 - <<'PY'
import json
from pathlib import Path

unchanged = json.loads(Path('unchanged.json').read_text())
regression = json.loads(Path('regression.json').read_text())
assert unchanged['structuralStatus'] == 'INCONCLUSIVE'
assert unchanged['acceptedUnchangedObservations'] is False
assert unchanged['policyVerdict'] == 'REVIEW'
assert regression['structuralStatus'] == 'BREAKING'
assert any(f['ruleId'] == 'BG002' and f['severity'] == 'BREAKING' for f in regression['findings'])
assert regression['versionRecommendation']['suggestedMinimum'] == '2.0.0'
PY
printf 'PASS portable sample checksum, unchanged comparison and captured Swift-facing rename\n'
