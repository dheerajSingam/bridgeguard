#!/usr/bin/env bash
# Run the audit's three original false negatives through the staged Gradle plugin.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
matrix="$(cd "${1:?Usage: verify-audit-gradle.sh NATIVE_MATRIX OUTPUT}" && pwd)"
output="${2:?Supply a fresh output directory}"
mkdir -p "$output"
output="$(cd "$output" && pwd)"
gradle="${BRIDGEGUARD_GRADLE_BIN:-$root/gradlew}"
: "${BRIDGEGUARD_LOCAL_REPOSITORY:?Stage the candidate plugin first with gradle-plugin/verify-publication.sh}"
version="$(cat "$root/VERSION")"
project="$output/project"
mkdir "$project"
cat > "$project/settings.gradle" <<'GRADLE'
pluginManagement {
    repositories {
        exclusiveContent {
            forRepository { maven { url = uri(System.getenv('BRIDGEGUARD_LOCAL_REPOSITORY')) } }
            filter { includeGroup('io.github.dheerajsingam.bridgeguard') }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}
rootProject.name = 'bridgeguard-audit-qualification'
GRADLE
cat > "$project/build.gradle" <<GRADLE
plugins { id 'io.github.dheerajsingam.bridgeguard' version '$version' }
bridgeGuard {
    moduleName.set('Shared')
    frameworkBuildTask.set('')
    framework.set(layout.dir(providers.gradleProperty('framework').map { file(it) }))
    baselineFramework.set(layout.dir(providers.gradleProperty('historical').map { file(it) }))
    if (providers.gradleProperty('fixtures').isPresent()) {
        consumerFixtures.set(layout.dir(providers.gradleProperty('fixtures').map { file(it) }))
    }
    strictCoverage.set(true)
    failOnInconclusive.set(!providers.gradleProperty('relaxed').isPresent())
}
GRADLE
old="$matrix/baseline/Shared.framework"
mkdir "$output/unrelated"
printf 'import Shared\nfunc keep(_ service: Service) { _ = service.label }\n' > "$output/unrelated/Stable.swift"
"$gradle" --no-daemon --console=plain -p "$project" -Pframework="$old" -Phistorical="$old" bridgeGuardUpdateBaseline > "$output/baseline.log" 2>&1
cp "$project/api/baseline.json" "$output/approved.json"
for case in order-required-field typename-nullable find-removed-plus-addition; do
    for policy in strict relaxed; do
        for use in structural unrelated affected; do
            label="$case-$policy-$use"
            flags=("-Pframework=$matrix/$case/Shared.framework" "-Phistorical=$old")
            if [[ "$policy" == relaxed ]]; then flags+=(-Prelaxed); fi
            if [[ "$use" == unrelated ]]; then flags+=("-Pfixtures=$output/unrelated"); fi
            if [[ "$use" == affected ]]; then flags+=("-Pfixtures=$matrix/$case/fixtures"); fi
            rc=0
            "$gradle" --no-daemon --console=plain -p "$project" "${flags[@]}" bridgeGuardCheck > "$output/$label.log" 2>&1 || rc=$?
            printf '%s\n' "$rc" > "$output/$label.exit"
            test "$rc" != 0
            cp "$project/build/reports/bridgeguard/check.json" "$output/$label.json"
            cmp "$project/api/baseline.json" "$output/approved.json"
            python3 - "$output/$label.json" "$use" <<'PY'
import json,sys
r=json.load(open(sys.argv[1])); use=sys.argv[2]
assert r['policyVerdict'] == 'FAIL' and r['overallStatus'] == 'BREAKING', r['policyVerdict']
if use == 'unrelated': assert r['contracts']['status'] == 'PASSED'
if use == 'affected': assert r['contracts']['status'] == 'CONFIRMED_INCOMPATIBILITY'
PY
            printf '%s: verified failure, Gradle exit %s\n' "$label" "$rc"
        done
    done
done
