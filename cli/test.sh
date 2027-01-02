#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-cli.XXXXXX")"
trap 'rm -rf "$work"' EXIT
cli="${BRIDGEGUARD_CLI:-$root/bridgeguard}"
probe="$root/fixtures/importer-probe"
if [[ -z "${BRIDGEGUARD_CLI:-}" ]]; then
    "$root/cli/build.sh"
fi
test -x "$cli"
python3 "$root/cli/report-safety-test.py" "$cli"
"$cli" --version
test "$("$cli" version)" = "$("$cli" --version)"
"$cli" --help > "$work/help.txt"
"$cli" -h > "$work/short-help.txt"
cmp "$work/help.txt" "$work/short-help.txt"
for command in snapshot compare check doctor; do
    "$cli" "$command" --help > "$work/$command-help.txt"
    test -s "$work/$command-help.txt"
    "$cli" help "$command" > "$work/$command-alias.txt"
    cmp "$work/$command-help.txt" "$work/$command-alias.txt"
done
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
"$cli" compare --baseline "$work/baseline.json" --candidate "$work/candidate.json" \
    --fixtures "$probe/swift" --new "$work/missing.framework" --format json > "$work/structural-with-invalid-contract.json" || status=$?
test "$status" = 1
python3 - "$work/structural-with-invalid-contract.json" <<'PYTEST'
import json, sys
report=json.load(open(sys.argv[1]))
assert report['overallStatus']=='BREAKING'
assert report['contracts']['status']=='INVALID_CONFIGURATION'
PYTEST
printf 'PASS confirmed structural break takes precedence over invalid contract configuration\n'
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
# Equal partial graph observations are insufficient to establish unchanged API.
status=0
"$cli" compare --baseline "$work/baseline.json" --candidate "$work/baseline.json" --format json > "$work/unchanged.json" || status=$?
test "$status" = 3
status=0
"$cli" compare --baseline "$work/baseline.json" --candidate "$work/baseline.json" --coverage strict --format json > "$work/strict.json" || status=$?
test "$status" = 3
python3 - "$work" <<'PYTEST'
import json,sys
from pathlib import Path
work=Path(sys.argv[1])
observed=json.loads((work/'unchanged.json').read_text())
strict=json.loads((work/'strict.json').read_text())
for r in (observed,strict):
    assert r['structuralStatus']=='INCONCLUSIVE'
    assert r['observationsUnchanged'] is True and r['coverageWarnings']
assert observed['acceptedUnchangedObservations'] is False
assert strict['acceptedUnchangedObservations'] is False
assert observed['policyVerdict']=='REVIEW' and strict['policyVerdict']=='REVIEW'
changed=json.loads((work/'baseline.json').read_text())
changed['extraction']['toolchain']['testCompiler']='different'
(work/'different-toolchain.json').write_text(json.dumps(changed))
changed=json.loads((work/'baseline.json').read_text())
changed['declarations']=[]
(work/'empty.json').write_text(json.dumps(changed))
PYTEST
status=0
"$cli" compare --baseline "$work/baseline.json" --candidate "$work/different-toolchain.json" --format json > "$work/toolchain.json" || status=$?
test "$status" = 3
status=0
"$cli" compare --baseline "$work/empty.json" --candidate "$work/empty.json" --format json > "$work/empty-report.json" || status=$?
test "$status" = 3
python3 - "$work" <<'PYTEST'
import json,sys
from pathlib import Path
for name in ('toolchain','empty-report'):
    r=json.loads((Path(sys.argv[1])/(name+'.json')).read_text())
    assert r['observationsUnchanged'] is False
    assert r['acceptedUnchangedObservations'] is False
PYTEST
printf 'PASS equal incomplete observations, changed provenance and empty inventory require review\n'
python3 - "$work" <<'PYTEST'
import json,sys
from pathlib import Path
work=Path(sys.argv[1]); old=json.loads((work/'baseline.json').read_text())
new=json.loads(json.dumps(old)); new['declarations'].pop()
new['extraction']['toolchain']['swift']='different observed Swift version'
(work/'provenance-removal.json').write_text(json.dumps(new))
PYTEST
for coverage in observed strict; do
    rc=0
    "$cli" compare --baseline "$work/baseline.json" --candidate "$work/provenance-removal.json" --coverage "$coverage" --format json > "$work/provenance-removal-$coverage.json" || rc=$?
    test "$rc" = 3
    python3 - "$work/provenance-removal-$coverage.json" <<'PYTEST'
import json,sys
r=json.load(open(sys.argv[1])); assert r['policyVerdict']=='REVIEW' and not r['coverageOnly']
assert any(f['before'] and f['after'] is None and f['severity']=='UNKNOWN' for f in r['findings'])
assert any('migrated baseline' in w for w in r['coverageWarnings'])
PYTEST
done
printf 'PASS provenance differences preserve unresolved removals in both coverage policies\n'
python3 - "$work" <<'PYTEST'
import json,sys
from pathlib import Path
work=Path(sys.argv[1])
base=json.loads((work/'baseline.json').read_text())
base['extraction']['completeKinds']=['CLASS']
candidate=json.loads(json.dumps(base))
added=next(d.copy() for d in base['declarations'] if d['kind']=='CLASS')
added.update(identity='authored-new-class',name='AddedClass')
candidate['declarations'].append(added)
(work/'scoped-base.json').write_text(json.dumps(base))
(work/'scoped-addition.json').write_text(json.dumps(candidate))
PYTEST
status=0
"$cli" compare --baseline "$work/scoped-base.json" --candidate "$work/scoped-addition.json" --format json > "$work/confirmed-addition.json" || status=$?
test "$status" = 3
status=0
"$cli" compare --baseline "$work/scoped-base.json" --candidate "$work/scoped-addition.json" --coverage strict --format json > "$work/strict-addition.json" || status=$?
test "$status" = 3
status=0
"$cli" compare --baseline "$work/scoped-addition.json" --candidate "$work/scoped-base.json" --format json > "$work/confirmed-removal.json" || status=$?
test "$status" = 1
python3 - "$work" <<'PYTEST'
import json,sys
from pathlib import Path
work=Path(sys.argv[1])
addition=json.loads((work/'confirmed-addition.json').read_text())
strict=json.loads((work/'strict-addition.json').read_text())
removal=json.loads((work/'confirmed-removal.json').read_text())
assert addition['structuralStatus']=='INCONCLUSIVE' and addition['acceptedConfirmedAdditions'] is False
assert strict['structuralStatus']=='INCONCLUSIVE' and strict['acceptedConfirmedAdditions'] is False
assert removal['structuralStatus']=='BREAKING' and not removal['acceptedConfirmedAdditions']
PYTEST
printf 'PASS scoped addition with incomplete unrelated evidence requires review; removal exits 1\n'
status=0
"$cli" snapshot --framework "$work/missing.framework" --output "$work/invalid.json" > "$work/invalid.stdout" 2> "$work/invalid.stderr" || status=$?
test "$status" = 2
test ! -f "$work/invalid.json"
printf 'PASS missing artifact exits 2 without snapshot\n'
status=0
"$cli" compare --baseline "$work/missing-baseline.json" --candidate "$work/candidate.json" > "$work/missing-baseline.stdout" 2> "$work/missing-baseline.stderr" || status=$?
test "$status" = 2
grep -F 'Approved baseline is missing or unreadable' "$work/missing-baseline.stderr"
printf '{invalid' > "$work/corrupt-baseline.json"
status=0
"$cli" compare --baseline "$work/corrupt-baseline.json" --candidate "$work/candidate.json" > "$work/corrupt.stdout" 2> "$work/corrupt.stderr" || status=$?
test "$status" = 2
grep -F 'Approved baseline is invalid' "$work/corrupt.stderr"
printf 'PASS missing and corrupt baseline diagnostics\n'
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
test "$status" = 3
python3 - "$work/slice.json" <<'PYTHON'
import json,sys
report=json.load(open(sys.argv[1]))
assert report['structuralStatus']=='INCONCLUSIVE'
assert report['findings'][0]['ruleId']=='BG014'
PYTHON
printf 'PASS metadata-only missing simulator slice requires review with BG014\n'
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
    # A stale candidate snapshot must not pass against an independently modified artifact,
    # even when all configured Swift fixtures use only unrelated API.
    mkdir "$work/unrelated"
    printf 'import BridgeSample\n' > "$work/unrelated/Stable.swift"
    for coverage in observed strict; do
        rc=0
        "$cli" compare --baseline "$work/live-baseline.json" --candidate "$work/live-baseline.json" \
            --old "$work/baseline path/BridgeSample.framework" --new "$work/candidate path/BridgeSample.framework" \
            --fixtures "$work/unrelated" --coverage "$coverage" --format json > "$work/stale-$coverage.json" || rc=$?
        test "$rc" = 2
        python3 - "$work/stale-$coverage.json" <<'PYTEST'
import json,sys
report=json.load(open(sys.argv[1]))
assert report['policyVerdict']=='ERROR'
assert 'does not match its snapshot' in report['extractionError']
PYTEST
    done
    printf 'PASS stale candidate cannot pass despite unrelated fixtures under either policy\n'
    cp "$work/live-baseline.json" "$work/protected-copy.json"
    rc=0
    "$cli" compare --baseline "$work/live-baseline.json" --candidate "$work/live-baseline.json" \
        --old "$work/baseline path/BridgeSample.framework" --new "$work/baseline path/BridgeSample.framework" \
        --fixtures "$work/unrelated" --new-compiler-arg -Xfrontend \
        --new-compiler-arg -serialize-diagnostics-path --new-compiler-arg -Xfrontend \
        --new-compiler-arg "$work/live-baseline.json" --format json > "$work/unsafe-compiler-args.json" || rc=$?
    test "$rc" = 2
    cmp "$work/protected-copy.json" "$work/live-baseline.json"
    python3 - "$work/unsafe-compiler-args.json" <<'PYTEST'
import json,sys
report=json.load(open(sys.argv[1]))
assert report['policyVerdict']=='ERROR'
assert 'compiler argument' in report['extractionError'].lower()
PYTEST
    printf 'PASS compiler arguments cannot overwrite the approved baseline\n'
    status=0
    "$cli" compare --baseline "$work/live-baseline.json" --candidate "$work/live-candidate.json" \
        --old "$work/baseline path/BridgeSample.framework" --new "$work/candidate path/BridgeSample.framework" \
        --fixtures "$probe/swift" --format json > "$work/compare-contract.json" || status=$?
    test "$status" = 1
    status=0
    "$cli" compare --baseline "$work/live-baseline.json" --candidate "$work/live-baseline.json" \
        --new "$work/baseline path/BridgeSample.framework" --fixtures "$probe/swift" \
        --new-include-path "$work" --new-compiler-arg -Xcc --new-compiler-arg -DBRIDGEGUARD_TEST \
        --format json > "$work/candidate-only.json" || status=$?
    test "$status" = 3
    status=0
    "$cli" compare --baseline "$work/live-baseline.json" --candidate "$work/live-baseline.json" \
        --new "$work/baseline path/BridgeSample.framework" --fixtures "$probe/swift" \
        --new-dependency-artifact "$work/missing.framework" --format json > "$work/missing-dependency.json" || status=$?
    test "$status" = 2
    python3 - "$work" <<'PYTHON'
import json,sys,pathlib
root=pathlib.Path(sys.argv[1])
regression=json.loads((root/'compare-contract.json').read_text())
assert regression['contracts']['status']=='CONFIRMED_INCOMPATIBILITY'
candidate=json.loads((root/'candidate-only.json').read_text())
assert candidate['contracts']['status']=='INCONCLUSIVE'
assert candidate['contracts']['baselineCompile'] is None
assert candidate['contracts']['candidateCompile']['exitCode']==0
assert '-DBRIDGEGUARD_TEST' in candidate['contracts']['candidateCompile']['command']
missing=json.loads((root/'missing-dependency.json').read_text())
assert missing['overallStatus']=='EXECUTION_ERROR' and 'Cannot resolve dependency artifact' in missing['contracts']['explanation']
PYTHON
    printf 'PASS compare contracts with history, candidate-only evidence, custom inputs and missing dependency diagnostics\n'
    "$cli" check --old "$work/baseline path/BridgeSample.framework" --new "$work/baseline path/BridgeSample.framework" \
        --fixtures "$probe/swift" --format json > "$work/unchanged-contract.json"
    python3 - "$work/unchanged-contract.json" <<'PYTEST'
import json,sys
r=json.load(open(sys.argv[1]))
assert r['structuralStatus']=='INCONCLUSIVE'
assert r['acceptedUnchangedObservations'] is True
assert r['contracts']['status']=='PASSED'
PYTEST
    printf 'PASS unchanged real framework and consumer check with exit 0\n'
    # The selected framework's implicit -F root may contain third-party modules.
    # Adding a sibling changes compiler-input provenance even if the primary artifact bytes match.
    mkdir -p "$work/baseline path/Other.framework/Headers"
    printf '/* newly available dependency */\n' > "$work/baseline path/Other.framework/Headers/Other.h"
    rc=0
    "$cli" compare --baseline "$work/live-baseline.json" --candidate "$work/live-baseline.json" \
        --new "$work/baseline path/BridgeSample.framework" --format json > "$work/implicit-dependency.json" || rc=$?
    test "$rc" = 3
    python3 - "$work/implicit-dependency.json" <<'PYTEST'
import json,sys
report=json.load(open(sys.argv[1]))
assert report['policyVerdict']=='REVIEW'
assert any(f['ruleId']=='BG018' and 'compiler inputs differ' in f['message'] for f in report['findings'])
PYTEST
    printf 'PASS implicit framework dependency changes require review\n'

else
    printf 'Apple-only CLI checks skipped on non-macOS host\n'
fi
