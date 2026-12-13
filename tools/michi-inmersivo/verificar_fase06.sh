#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
python3 - "$out/maps.tsv" <<'PYMAP'
import json, sys
from pathlib import Path
data = json.loads(Path('app/src/main/assets/michi/habitats/maps.json').read_text())
with open(sys.argv[1], 'w') as f:
    for name, m in data['maps'].items():
        mask = [row[:] for row in m['collision']]
        props = []
        for p in m['props']:
            width = data['propLibrary'][p['id']].get('footprintWidth', 2)
            for x in range(p['x'], p['x'] + width): mask[p['y']][x] = 1
            props.append(f"{p['id']},{p['x']},{p['y']},{width}")
        for a in m['architecture']:
            for x in (a['x'], a['x'] + 1): mask[a['y']][x] = 1
        fields = [name, str(m['width']), str(m['height']), ''.join(str(n) for row in mask for n in row),
                  ';'.join(f"{p['x']},{p['y']}" for p in m['portals']), ';'.join(props)]
        f.write('\t'.join(fields) + '\n')
PYMAP
kotlinc "$p/feature/tamagotchi/brain/MichiBrain.kt" "$p/feature/tamagotchi/brain/MichiPersonality.kt" "$p/feature/tamagotchi/brain/MichiRoutine.kt" "$p/gui/tamagotchi/HabitatNavigation.kt" "$p/gui/tamagotchi/HabitatBrainNavigation.kt" tools/michi-inmersivo/Check06.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar" "$out/maps.tsv"
