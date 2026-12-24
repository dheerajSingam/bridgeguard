#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-cli.XXXXXX")"
trap 'rm -rf "$work"' EXIT
cli="$root/bridgeguard"
probe="$root/fixtures/importer-probe"
"$root/cli/build.sh"
"$cli" --version
"$cli" --help > "$work/help.txt"
for variant in baseline candidate; do
    "$cli" snapshot --graphs "$probe/evidence/ios-simulator/$variant/graphs" --module BridgeSample --output "$work/$variant.json"
done
status=0
"$cli" compare --baseline "$work/baseline.json" --candidate "$work/candidate.json" --current-version 1.4.0 --proposed-version 1.5.0 --format json --report "$work/report.json" > "$work/stdout.json" || status=$?
test "$status" = 1
cmp "$work/report.json" "$work/stdout.json"
python3 - "$work/report.json" <<'PY'
import json,sys
report=json.load(open(sys.argv[1]))
assert report['structuralStatus']=='BREAKING'
assert [(f['ruleId'], f['severity']) for f in report['findings']]==[('BG002','BREAKING')]
assert report['findings'][0]['before']['name']=='lookup'
assert report['findings'][0]['after']['name']=='find'
assert report['versionRecommendation']['suggestedMinimum']=='2.0.0'
assert report['versionRecommendation']['meetsRecommendation'] is False
PY
printf 'PASS saved graph snapshots, real BG002 finding, JSON report and exit 1\n'
status=0
"$cli" compare --baseline "$work/baseline.json" --candidate "$work/candidate.json" --color always --report "$work/plain.txt" > "$work/colored.txt" || status=$?
test "$status" = 1
python3 - "$work/colored.txt" "$work/plain.txt" <<'PYTEST'
import sys
from pathlib import Path
assert b'\x1b[31m' in Path(sys.argv[1]).read_bytes()
assert b'\x1b[' not in Path(sys.argv[2]).read_bytes()
PYTEST
printf 'PASS optional console color; saved report has no escape sequences\n'
status=0
"$cli" compare --baseline "$work/baseline.json" --candidate "$work/baseline.json" --format markdown > "$work/inconclusive.md" || status=$?
test "$status" = 3
grep -q INCONCLUSIVE "$work/inconclusive.md"
printf 'PASS intentionally incomplete coverage exits 3\n'
status=0
"$cli" snapshot --framework "$work/missing.framework" --output "$work/invalid.json" > "$work/invalid.stdout" 2> "$work/invalid.stderr" || status=$?
test "$status" = 2
test ! -f "$work/invalid.json"
printf 'PASS missing artifact exits 2 without snapshot\n'
python3 - "$work" "$probe" <<'PYTHON'
import plistlib, pathlib, shutil, sys
root, probe = map(pathlib.Path, sys.argv[1:])
for variant, identifier, device in [('old', 'ios-arm64-simulator', False), ('new', 'ios-arm64', True)]:
    xc = root / (variant + '.xcframework')
    fw = xc / identifier / 'BridgeSample.framework'
    (fw / 'Headers').mkdir(parents=True)
    (fw / 'Modules').mkdir()
    shutil.copyfile(probe / 'baseline/BridgeSample.h', fw / 'Headers/BridgeSample.h')
    (fw / 'Modules/module.modulemap').write_text('framework module BridgeSample { umbrella header "BridgeSample.h" export * }\n')
    library = {'LibraryIdentifier': identifier, 'LibraryPath': 'BridgeSample.framework', 'SupportedArchitectures': ['arm64'], 'SupportedPlatform': 'ios'}
    if not device: library['SupportedPlatformVariant'] = 'simulator'
    (xc / 'Info.plist').write_bytes(plistlib.dumps({'AvailableLibraries': [library]}))
PYTHON
status=0
"$cli" check --old "$work/old.xcframework" --new "$work/new.xcframework" --format json > "$work/slice.json" || status=$?
test "$status" = 1
python3 - "$work/slice.json" <<'PYTHON'
import json,sys
report=json.load(open(sys.argv[1]))
assert report['structuralStatus']=='BREAKING'
assert report['findings'][0]['ruleId']=='BG014'
PYTHON
printf 'PASS authoritative missing simulator slice exits 1 with BG014\n'
if [[ "$(uname -s)" == Darwin ]]; then
    "$cli" snapshot --header "$probe/baseline/BridgeSample.h" --module BridgeSample --output "$work/header.json"
    python3 - "$work/header.json" <<'PYTHON'
import json,sys
report=json.load(open(sys.argv[1])); assert report['module']=='BridgeSample'
assert any('Header-only extraction' in item for item in report['extraction']['limitations'])
PYTHON
    printf 'PASS Objective-C header-only snapshot using Swift importer\n'
    for variant in baseline candidate; do
        framework="$work/$variant path/BridgeSample.framework"
        mkdir -p "$framework/Headers" "$framework/Modules"
        cp "$probe/$variant/BridgeSample.h" "$framework/Headers/BridgeSample.h"
        printf 'framework module BridgeSample { umbrella header "BridgeSample.h" export * }\n' > "$framework/Modules/module.modulemap"
        "$cli" snapshot --framework "$framework" --output "$work/live-$variant.json"
    done
    status=0
    "$cli" check --old "$work/baseline path/BridgeSample.framework" --new "$work/candidate path/BridgeSample.framework" \
        --fixtures "$probe/swift" --format json --report "$work/full-report.json" > "$work/full-stdout.json" || status=$?
    test "$status" = 1
    python3 - "$work/full-report.json" <<'PY'
import json,sys
report=json.load(open(sys.argv[1]))
assert report['structuralStatus']=='BREAKING'
assert report['contracts']['status']=='CONFIRMED_INCOMPATIBILITY'
assert report['contracts']['baselineCompile']['exitCode']==0
assert report['contracts']['candidateCompile']['exitCode']==1
assert "has no member 'lookup'" in report['contracts']['candidateCompile']['stderr']
PY
    printf 'PASS live Swift extraction, path spaces, confirmed consumer regression and JSON report\n'
else
    printf 'Apple-only CLI checks skipped on non-macOS host\n'
fi
