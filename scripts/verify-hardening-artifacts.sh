#!/usr/bin/env bash
# Qualify compiler-produced XCFrameworks and external dependencies with the selected CLI.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cli="${1:?Usage: verify-hardening-artifacts.sh CLI ARTIFACT_OUTPUT MATRIX_OUTPUT}"
cli="$(cd "$(dirname "$cli")" && pwd)/$(basename "$cli")"
artifacts="$(cd "${2:?Missing artifact output directory}" && pwd)"
matrix="$(cd "${3:?Missing matrix output directory}" && pwd)"
reports="$artifacts/verification"
mkdir "$reports"

for mode in static dynamic; do
    "$root/artifact-resolver/test.sh" "$artifacts/$mode/Shared.xcframework" Shared > "$reports/$mode-resolver.log"
    grep -F 'ios-arm64-simulator' "$reports/$mode-resolver.log"
    grep -F 'XCFRAMEWORK_METADATA' "$reports/$mode-resolver.log"
done

"$root/artifact-resolver/test.sh" --universal "$artifacts/universal/Shared.xcframework" \
    "$artifacts/simulator/static/Shared.framework" "$artifacts/device/static/Shared.framework" \
    > "$reports/universal-resolver.log"
grep -F 'PASS real universal simulator framework with stale embedded platform metadata' "$reports/universal-resolver.log"

xcodebuild -create-xcframework -framework "$matrix/baseline/Shared.framework" \
    -output "$reports/baseline.xcframework" > "$reports/baseline-xcframework.log" 2>&1
xcodebuild -create-xcframework -framework "$matrix/method-removed/Shared.framework" \
    -output "$reports/removed.xcframework" > "$reports/removed-xcframework.log" 2>&1
xcodebuild -create-xcframework -framework "$artifacts/device/static/Shared.framework" \
    -output "$reports/device-only.xcframework" > "$reports/device-xcframework.log" 2>&1
xcodebuild -create-xcframework -framework "$artifacts/simulator/static/Shared.framework" \
    -output "$reports/simulator-only.xcframework" > "$reports/simulator-xcframework.log" 2>&1
xcodebuild -create-xcframework \
    -framework "$artifacts/universal/Shared.xcframework/ios-arm64_x86_64-simulator/Shared.framework" \
    -framework "$artifacts/device/static/Shared.framework" \
    -output "$reports/universal-and-device.xcframework" > "$reports/complete-universal.log" 2>&1

check() {
    local label="$1" expected="$2" result=0
    shift 2
    "$cli" check "$@" --format json --report "$reports/$label.json" \
        > "$reports/$label.stdout" 2> "$reports/$label.stderr" || result=$?
    printf '%s\n' "$result" > "$reports/$label.exit"
    printf '%s exit=%s (expected %s)\n' "$label" "$result" "$expected"
    test "$result" = "$expected"
}

check universal 0 --old "$artifacts/static/Shared.xcframework" \
    --new "$reports/universal-and-device.xcframework" --fixtures "$root/examples/kmp/swift-contract-tests"
cp -R "$artifacts/universal/Shared.xcframework" "$reports/stale-universal.xcframework"
inner="$reports/stale-universal.xcframework/ios-arm64_x86_64-simulator/Shared.framework/Info.plist"
plutil -replace CFBundleSupportedPlatforms -json '["iPhoneOS"]' "$inner"
plutil -replace DTPlatformName -string iphoneos "$inner"
check stale-universal 0 --old "$artifacts/universal/Shared.xcframework" \
    --new "$reports/stale-universal.xcframework" --fixtures "$root/examples/kmp/swift-contract-tests"
grep -F 'both actual binary architectures' "$reports/stale-universal.stderr"
check static-to-dynamic 0 --old "$artifacts/static/Shared.xcframework" \
    --new "$artifacts/dynamic/Shared.xcframework" --fixtures "$root/examples/kmp/swift-contract-tests"
check removed-version 1 --old "$reports/baseline.xcframework" --new "$reports/removed.xcframework" \
    --fixtures "$matrix/method-removed/fixtures"
check missing-slice 1 --old "$artifacts/static/Shared.xcframework" --new "$reports/device-only.xcframework"
for policy in observed strict; do
    check "device-removed-$policy" 1 --old "$artifacts/static/Shared.xcframework" \
        --new "$reports/simulator-only.xcframework" --coverage "$policy"
    check "intel-removed-$policy" 1 --old "$reports/universal-and-device.xcframework" \
        --new "$artifacts/static/Shared.xcframework" --coverage "$policy"
    check "simulator-removed-$policy" 1 --old "$reports/universal-and-device.xcframework" \
        --new "$reports/device-only.xcframework" --coverage "$policy"
done

# Retain a missing unrelated tvOS slice in all three copies while removing known iOS
# targets from the candidate's complete metadata inventory. Rename the selected
# executable in the baseline and device-removed pair to reproduce the published
# v0.2.2 false-negative path; the module name remains Shared.
python3 - "$reports" <<'PYTHON'
import plistlib
from pathlib import Path
import shutil
import sys

root = Path(sys.argv[1])
for source, label in (
    ("universal-and-device", "partial-baseline"),
    ("universal-and-device", "partial-device-removed"),
    ("device-only", "partial-simulator-removed"),
):
    target = root / (label + ".xcframework")
    shutil.copytree(root / (source + ".xcframework"), target)
    info = target / "Info.plist"
    metadata = plistlib.loads(info.read_bytes())
    libraries = metadata["AvailableLibraries"]
    for library in libraries[:]:
        if label == "partial-device-removed" and library["SupportedPlatform"] == "ios" and not library.get("SupportedPlatformVariant"):
            libraries.remove(library)
            shutil.rmtree(target / library["LibraryIdentifier"])
        elif library.get("SupportedPlatformVariant") == "simulator":
            framework = target / library["LibraryIdentifier"] / library["LibraryPath"]
            inner = framework / "Info.plist"
            bundle = plistlib.loads(inner.read_bytes())
            (framework / bundle["CFBundleExecutable"]).rename(framework / "SharedBinary")
            bundle["CFBundleExecutable"] = "SharedBinary"
            inner.write_bytes(plistlib.dumps(bundle))
            library["BinaryPath"] = "Shared.framework/SharedBinary"
    libraries.append({
        "LibraryIdentifier": "tvos-arm64",
        "LibraryPath": "Shared.framework",
        "BinaryPath": "Shared.framework/Shared",
        "SupportedArchitectures": ["arm64"],
        "SupportedPlatform": "tvos",
    })
    info.write_bytes(plistlib.dumps(metadata))
PYTHON
for policy in observed strict; do
    check "partial-unchanged-$policy" 3 --old "$reports/partial-baseline.xcframework" \
        --new "$reports/partial-baseline.xcframework" --coverage "$policy"
    check "partial-device-removed-$policy" 1 --old "$reports/partial-baseline.xcframework" \
        --new "$reports/partial-device-removed.xcframework" --coverage "$policy"
    check "partial-simulator-removed-$policy" 1 --old "$reports/partial-baseline.xcframework" \
        --new "$reports/partial-simulator-removed.xcframework" --coverage "$policy"
done

# Header-only inputs retain Clang's original source-relative lookup, including
# nested and parent-relative imports. No manual -I workaround is required.
mkdir -p "$reports/local headers/nested"
cat > "$reports/local headers/Example.h" <<'HEADER'
#import <Foundation/Foundation.h>
#import "nested/LocalType.h"
@interface Example : NSObject
- (LocalType *)value;
@end
HEADER
cat > "$reports/local headers/nested/LocalType.h" <<'HEADER'
#import "../ParentType.h"
@interface LocalType : ParentType
@end
HEADER
cat > "$reports/local headers/ParentType.h" <<'HEADER'
#import <Foundation/Foundation.h>
@interface ParentType : NSObject
@end
HEADER
"$cli" snapshot --header "$reports/local headers/Example.h" --module RelativeHeader \
    --output "$reports/relative-header.json" > "$reports/relative-header.stdout" 2> "$reports/relative-header.stderr"

dependency="$artifacts/dependencies/DependencyKit.framework"
dependent="$artifacts/dependent/Shared.framework"
fixtures="$artifacts/dependent/fixtures"
check configured-dependency 0 --old "$dependent" --new "$dependent" --fixtures "$fixtures" \
    --old-dependency-artifact "$dependency" --new-dependency-artifact "$dependency"
check missing-dependency 2 --old "$dependent" --new "$dependent" --fixtures "$fixtures" \
    --old-dependency-artifact "$dependency"

# A malformed metadata copy must invalidate any earlier PASS and report ERROR.
mkdir "$reports/malformed.xcframework"
printf '%s\n' '<?xml version="1.0" encoding="UTF-8"?><plist version="1.0"><dict/></plist>' \
    > "$reports/malformed.xcframework/Info.plist"
check malformed-metadata 2 --old "$artifacts/static/Shared.xcframework" --new "$reports/malformed.xcframework"
test -f "$reports/malformed-metadata.json"

python3 - "$reports" <<'PY'
import json
from pathlib import Path
import sys

root = Path(sys.argv[1])
def report(name):
    return json.loads((root / (name + '.json')).read_text())
for name in ('universal', 'stale-universal', 'static-to-dynamic', 'configured-dependency'):
    data = report(name)
    assert data['acceptedUnchangedObservations'] or data['acceptedConfirmedAdditions'] or data['structuralStatus'] == 'COMPATIBLE'
    assert data['contracts']['status'] == 'PASSED'
removed = report('removed-version')
assert removed['overallStatus'] == 'BREAKING'
assert removed['contracts']['status'] == 'CONFIRMED_INCOMPATIBILITY'
assert removed['contracts']['baselineCompile']['exitCode'] == 0
assert removed['contracts']['candidateCompile']['exitCode'] == 1
assert any(f['ruleId'] == 'BG001' and f['severity'] == 'BREAKING' for f in removed['findings'])
for name in ('missing-slice', *(f'{target}-removed-{policy}' for target in ('device', 'intel', 'simulator') for policy in ('observed', 'strict'))):
    assert any(f['ruleId'] == 'BG014' and f['severity'] == 'BREAKING' for f in report(name)['findings']), name
for policy in ('observed', 'strict'):
    unchanged = report(f'partial-unchanged-{policy}')
    assert unchanged['policyVerdict'] == 'REVIEW' and not unchanged['sufficientEvidence']
    for missing_target in ('device', 'simulator'):
        removed = report(f'partial-{missing_target}-removed-{policy}')
        assert removed['policyVerdict'] == 'FAIL'
        assert any(f['ruleId'] == 'BG014' and f['severity'] == 'BREAKING' for f in removed['findings'])
relative = report('relative-header')
assert {'Example', 'LocalType', 'ParentType'} <= {d['name'] for d in relative['declarations']}
assert any(d['name'] == 'value' and d['returnType']['spelling'].split('.')[-1] == 'LocalType' for d in relative['declarations'])
missing = report('missing-dependency')
assert missing['overallStatus'] == 'EXECUTION_ERROR'
assert missing['contracts']['status'] in ('MISSING_DEPENDENCIES', 'MODULE_IMPORT_FAILED')
assert 'DependencyKit' in json.dumps(missing['contracts'])
assert report('malformed-metadata')['policyVerdict'] == 'ERROR'
assert 'AvailableLibraries' in (root / 'malformed-metadata.stderr').read_text()
PY
printf 'PASS actual XCFramework slices, linkage modes, removal and external dependency verification\n'
