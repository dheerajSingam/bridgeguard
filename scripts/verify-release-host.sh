#!/usr/bin/env bash
# Full release qualification on an ordinary network-enabled macOS host.
set -uo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root" || exit 2
gradle="${BRIDGEGUARD_GRADLE_BIN:-$root/gradlew}"
if [[ ! -x "$gradle" || "$(uname -s)" != Darwin || "$(uname -m)" != arm64 ]]; then
    echo 'Configure Gradle 8.14.3 and use an ARM64 Mac with Xcode.' >&2
    exit 2
fi
export BRIDGEGUARD_GRADLE_BIN="$gradle"
mkdir -p build/verification
logs="$(mktemp -d "$root/build/verification/release-host.XXXXXX")" || exit 2
printf 'Verification evidence: %s\n' "$logs"
overall=0
run_step() {
    local name="$1"
    shift
    "$@" 2>&1 | tee "$logs/$name.log"
    local result=${PIPESTATUS[0]}
    printf '%s\n' "$result" > "$logs/$name.exit"
    if [[ "$result" != 0 ]]; then overall=2; fi
    return "$result"
}
run_step build "$gradle" --no-daemon --console=plain check :cli:installDist :cli:distZip :benchmarks:runBenchmark
build_result=$?
if [[ "$build_result" == 0 ]]; then
    archive="cli/build/distributions/bridgeguard-$(cat VERSION).zip"
    launcher="$root/cli/build/install/bridgeguard/bin/bridgeguard"
    run_step clean-cli scripts/verify-clean-install.sh "$archive"
    run_step readme scripts/verify-readme-quick-start.sh "$archive"
    run_step portable-sample scripts/verify-portable-sample.sh "$launcher"
    run_step cli-regressions env BRIDGEGUARD_CLI="$launcher" bash cli/test.sh
    export BRIDGEGUARD_LOCAL_REPOSITORY="$logs/staged-repository"
    run_step plugin-publication gradle-plugin/verify-publication.sh
    if [[ "$?" == 0 && -n "${BRIDGEGUARD_AUDIT_MATRIX:-}" ]]; then
        run_step staged-audit scripts/verify-audit-gradle.sh "$BRIDGEGUARD_AUDIT_MATRIX" "$logs/staged-audit"
    fi
    run_step external-projects python3 benchmarks/external-projects/run.py \
        --gradle "$gradle" --cli "$launcher" \
        --output "$logs/external-projects" --include-regressions --include-large-library --extended-usage
fi
# Public API calls need no credentials. Record current Actions and registry status.
curl --fail --silent --show-error --connect-timeout 15 --max-time 40 \
    "https://api.github.com/repos/dheerajSingam/bridgeguard/actions/runs?per_page=100" > "$logs/github-actions.json" || true
curl --silent --show-error --connect-timeout 15 --max-time 40 --location \
    --output "$logs/plugin-portal.html" --write-out '%{http_code}\n' \
    'https://plugins.gradle.org/plugin/io.github.dheerajsingam.bridgeguard' > "$logs/plugin-portal.status" || true
printf 'Release host check exit=%s\nEvidence: %s\n' "$overall" "$logs"
exit "$overall"
