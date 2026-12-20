#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
base=app/src/main/java/com/renea/arete_social/gui/tamagotchi
kotlinc "$base/MichiGesturePolicy.kt" tools/michi-inmersivo/Check22A.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
python3 tools/michi-inmersivo/verificar_gestos22a.py
# Compilar también el selector real con identificadores de recursos simulados.
python3 - "$out" <<'PY'
from pathlib import Path
import sys
out=Path(sys.argv[1]); res=Path('app/src/main/res/drawable-nodpi')
names=sorted(f.stem for f in res.glob('michi_*_gesture_*.png'))
(out/'R.kt').write_text('package com.renea.arete_social\nobject R { object drawable {\n' + '\n'.join(f'const val {name} = {i}' for i,name in enumerate(names,1)) + '\n}}\n')
(out/'Model.kt').write_text('package com.renea.arete_social.feature.tamagotchi.model\nenum class PetStage { HUEVO,BEBE,NINO,ADULTO,ANCIANO }\nenum class PetMood { DORMIDO,ENFERMO,HAMBRIENTO,SUCIO,CANSADO,TRISTE,FELIZ,NORMAL }\n')
(out/'Facing.kt').write_text('package com.renea.arete_social.gui.tamagotchi\nenum class HabitatFacing { NORTH,SOUTH,EAST,WEST }\n')
PY
kotlinc "$base/MichiGesturePolicy.kt" "$base/MichiGestureSprites.kt" "$out/R.kt" "$out/Model.kt" "$out/Facing.kt" tools/michi-inmersivo/Check22ASprites.kt -include-runtime -d "$out/sprites.jar"
java -jar "$out/sprites.jar"
