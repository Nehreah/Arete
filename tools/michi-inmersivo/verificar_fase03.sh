#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
source_dir=app/src/main/java/com/renea/arete_social/gui/tamagotchi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/maps.tsv" <<'PY'
import json,sys
from pathlib import Path
data=json.loads(Path('app/src/main/assets/michi/habitats/maps.json').read_text())
with open(sys.argv[1],'w') as f:
    for name,m in data['maps'].items():
        w,h=m['width'],m['height']; mask=[list(row) for row in m['collision']]
        for p in m['props']:
            for x in range(p['x'],p['x']+data['propLibrary'][p['id']].get('footprintWidth',2)): mask[p['y']][x]=1
        for a in m['architecture']:
            for x in (a['x'],a['x']+1): mask[a['y']][x]=1
        f.write(f"{name}\t{w}\t{h}\t{''.join(str(n) for row in mask for n in row)}\n")
PY
kotlinc "$source_dir/HabitatNavigation.kt" "$source_dir/HabitatInteraction.kt" "$source_dir/HabitatWakeSequence.kt" tools/michi-inmersivo/Check03.kt -include-runtime -d "$tmp/check.jar"
java -jar "$tmp/check.jar" "$tmp/maps.tsv"
