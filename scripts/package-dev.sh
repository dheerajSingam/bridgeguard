#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
"$root/cli/build.sh"
python3 - "$root" <<'PY'
import hashlib
from pathlib import Path
import sys
import zipfile

root=Path(sys.argv[1]); output=root/'dist'; output.mkdir(exist_ok=True)
name='bridgeguard-0.1.0-dev'; path=output/(name+'.zip')
launcher='''#!/usr/bin/env bash
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
exec "$java" -cp "$root/lib/bridgeguard.jar:$root/lib/*" io.bridgeguard.cli.MainKt "$@"
'''
readme='''BridgeGuard 0.1.0-dev\n\nRequires Java 17 or newer. Set JAVA_HOME if Java is not on PATH.\nRun bin/bridgeguard --help. Live artifact extraction requires macOS with Xcode and the ARM64 iOS simulator SDK.\nThis is a local development build. Actual generated KMP framework extraction and consumer regression detection have been verified. Complete inventory coverage and production release qualification remain pending.\n'''
with zipfile.ZipFile(path,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=9) as archive:
 def add(relative,data,mode=0o644):
  item=zipfile.ZipInfo(f'{name}/{relative}',date_time=(1980,1,1,0,0,0));item.create_system=3;item.external_attr=(0o100000|mode)<<16;item.compress_type=zipfile.ZIP_DEFLATED
  archive.writestr(item,data)
 add('bin/bridgeguard',launcher.encode(),0o755)
 add('README.txt',readme.encode())
 for f in ['LICENSE','THIRD_PARTY_NOTICES.md']: add(f,(root/f).read_bytes())
 add('lib/bridgeguard.jar',(root/'cli/build/bridgeguard.jar').read_bytes())
 for p in sorted((root/'cli/build/lib').glob('*.jar')): add('lib/'+p.name,p.read_bytes())
checksum=hashlib.sha256(path.read_bytes()).hexdigest()
(output/(path.name+'.sha256')).write_text(f'{checksum}  {path.name}\n')
print(f'Built {path} ({path.stat().st_size} bytes)')
print(f'SHA-256 {checksum}')
PY
