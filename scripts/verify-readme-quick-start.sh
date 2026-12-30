#!/usr/bin/env bash
# Verify README's post-download commands with the selected candidate ZIP in bash and zsh.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
archive="$(cd "$(dirname "${1:?Usage: verify-readme-quick-start.sh ZIP}")" && pwd)/$(basename "$1")"
version="${BRIDGEGUARD_EXPECTED_VERSION:-$(cat "$root/VERSION")}"
work="$(mktemp -d "${TMPDIR:-/tmp}/bridgeguard-readme.XXXXXX")"
trap 'rm -rf "$work"' EXIT
python3 - "$root/README.md" "$work/quick-start.sh" "$version" <<'PY'
from pathlib import Path
import re, sys
readme, script, version = sys.argv[1:]
quick_start = Path(readme).read_text().split('## Quick start\n', 1)[1].split('\n## ', 1)[0]
commands = re.search(r'```sh\n(.*?)\n```', quick_start, re.S).group(1)
# Use the exact candidate artifact supplied by CI, plus the immutable portable sample.
# The public-install workflow independently checks the actual download URLs.
commands = '\n'.join(line for line in commands.splitlines() if not line.startswith('curl '))
commands = re.sub(r'bridgeguard-\d+\.\d+\.\d+', f'bridgeguard-{version}', commands)
Path(script).write_text(commands + '\n')
PY
for shell in bash zsh; do
    command -v "$shell" >/dev/null
    mkdir -p "$work/$shell/home" "$work/$shell/consumer"
    (
        cd "$work/$shell/consumer"
        cp "$archive" "bridgeguard-$version.zip"
        shasum -a 256 "bridgeguard-$version.zip" > SHA256SUMS
        cp "$root/examples/quick-start/bridgeguard-sample.zip" "$root/examples/quick-start/bridgeguard-sample.zip.sha256" .
        if [[ "$shell" == bash ]]; then
            HOME="$work/$shell/home" bash --noprofile --norc -euxo pipefail "$work/quick-start.sh"
        else
            HOME="$work/$shell/home" zsh -f -eux -o pipefail "$work/quick-start.sh"
        fi
        grep -F 'BG002 [BREAKING]' comparison.txt
    ) > "$work/$shell.log" 2>&1 || { cat "$work/$shell.log"; exit 1; }
    cat "$work/$shell.log"
    printf 'PASS README commands (%s, local verified archive %s)\n' "$shell" "$version"
done
