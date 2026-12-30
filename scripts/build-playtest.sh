#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
PLUGIN="${1:-target/britannia1066-0.10.0.jar}"
OUT="${2:-build/playtest}"
if [[ ! -f "$PLUGIN" ]]; then echo "Build Maven package first: $PLUGIN";exit 1;fi
mkdir -p "$OUT/plugins" "$OUT/docs" build/launcher-classes
if command -v javac >/dev/null; then compiler=(javac);else compiler=(java -m jdk.compiler/com.sun.tools.javac.Main);fi
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -d build/launcher-classes playtest/Launcher.java
python3 - "$OUT" <<'PY'
from pathlib import Path
import sys,zipfile
out=Path(sys.argv[1])
with zipfile.ZipFile(out/'launcher.jar','w',zipfile.ZIP_DEFLATED) as z:
    z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nMain-Class: Launcher\n\n')
    for p in Path('build/launcher-classes').rglob('*.class'):
        z.write(p,p.relative_to('build/launcher-classes'))
PY
cp playtest/{Launcher.java,server.properties,bukkit.yml,eula.txt,start-windows.bat,start-mac.command,start-linux.sh,README.txt} "$OUT/"
cp "$PLUGIN" "$OUT/plugins/britannia1066-0.10.0.jar"
cp src/main/resources/atlas/terrain.png "$OUT/docs/map-preview.png"
chmod +x "$OUT/start-mac.command" "$OUT/start-linux.sh"
(cd "$OUT" && java -jar launcher.jar --self-test && java -jar launcher.jar --check)
