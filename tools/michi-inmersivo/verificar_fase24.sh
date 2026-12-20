#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Dfile.encoding=UTF-8"
if [[ $# -gt 1 || ( $# -eq 1 && "$1" != "--android" ) ]]; then echo "Uso: bash tools/michi-inmersivo/verificar_fase24.sh [--android]"; exit 2; fi
command -v kotlinc >/dev/null; command -v java >/dev/null; command -v python3 >/dev/null
p=app/src/main/java/com/renea/arete_social
d=core/domain/src/main/kotlin/com/renea/arete_social/domain
a=feature/ahorcado/src/main/kotlin/com/renea/arete_social/feature/ahorcado
m=feature/miausnake/src/main/kotlin/com/renea/arete_social/feature/miausnake
s=$p/gui/tamagotchi
b=$p/feature/tamagotchi/brain
logs="$PWD/build/michi-fase24"
mkdir -p "$logs"
# Se verifica el permiso Unix con el control de integridad. En una extracción ZIP
# que no preserve permisos, ejecutar chmod +x gradlew antes de este verificador.
t=$(mktemp -d)
trap 'rm -rf "$t"' EXIT
printf 'package kotlinx.serialization\nannotation class Serializable\nannotation class SerialName(val value: String)\n' > "$t/Annotations.kt"
python3 - "$d/util/FormatoDuracion.kt" "$t/Duration.kt" <<'PY'
import sys
from pathlib import Path
s=Path(sys.argv[1]).read_text(); start=s.index('fun duracionLegible('); end=s.index('\n}',start)+2
Path(sys.argv[2]).write_text('package com.renea.arete_social.domain.util\nimport kotlin.math.ceil\nimport kotlin.math.max\n'+s[start:end]+'\n')
PY
python3 - "$t" <<'PY'
import json,sys
from pathlib import Path
out=Path(sys.argv[1]); data=json.loads(Path('app/src/main/assets/michi/habitats/maps.json').read_text())
with (out/'maps02.tsv').open('w',encoding='utf-8') as f2, (out/'maps06.tsv').open('w',encoding='utf-8') as f6:
    for name,m in data['maps'].items():
        mask=[row[:] for row in m['collision']]; props=[]
        for p in m['props']:
            width=data['propLibrary'][p['id']].get('footprintWidth',2)
            for x in range(p['x'],p['x']+width): mask[p['y']][x]=1
            props.append(f"{p['id']},{p['x']},{p['y']},{width}")
        for a in m['architecture']:
            for x in (a['x'],a['x']+1): mask[a['y']][x]=1
        fields=[name,str(m['width']),str(m['height']),''.join(str(n) for row in mask for n in row)]
        f2.write('\t'.join(fields)+'\n')
        f6.write('\t'.join(fields+[';'.join(f"{p['x']},{p['y']}" for p in m['portals']),';'.join(props)])+'\n')
PY
python3 - "$t" <<'PYR'
from pathlib import Path
import sys
out=Path(sys.argv[1]); res=Path('app/src/main/res/drawable-nodpi')
names=sorted(f.stem for f in res.glob('michi_*_gesture_*.png'))
(out/'R.kt').write_text('package com.renea.arete_social\nobject R { object drawable {\n'+'\n'.join(f'const val {name} = {i}' for i,name in enumerate(names,1))+'\n}}\n')
PYR
# Extraer el enum real de su archivo Android, sin duplicar sus valores manualmente.
python3 - "$s/PixelHabitatBackground.kt" "$t/Facing.kt" <<'PYF'
import re,sys
from pathlib import Path
text=Path(sys.argv[1]).read_text(); decl=re.search(r'^enum class HabitatFacing\s*\{[^}]+\}',text,re.M)
assert decl is not None
Path(sys.argv[2]).write_text('package com.renea.arete_social.gui.tamagotchi\n'+decl.group(0)+'\n')
PYF
kotlinc "$t/Facing.kt" "$t/R.kt" "$t/Annotations.kt" "$t/Duration.kt" "$p/feature/personajes/model/Temperamento.kt" "$p/feature/tamagotchi/model/"*.kt "$p/feature/tamagotchi/logic/"*.kt "$s"/{MichiOrientationPolicy,HabitatNavigation,HabitatTouchPolicy,HabitatInteraction,HabitatWakeSequence,HabitatAutonomy,TunnelMotion,CareVisualMotion,MichiEvolutionMotion,MichiHatchMotion,HabitatBrainNavigation,TunnelSpritePose,MichiAmbientPolicy,MichiGesturePolicy,MichiGestureSprites,MichiBodyMotion,MichiAudioPolicy}.kt "$b"/Michi*.kt "$m/core/Geometry.kt" "$p/feature/miausnake/ui/render/PixelEndMotion.kt" "$p/feature/miausnake/ui/theme/BugGlitchCycle.kt" "$a/core/"{Estado,Normalizacion,Reglas,Jugada}.kt "$p/feature/ahorcado/ui/ExpresionPartida.kt" "$d/mesh/"{PaqueteMesh,MichiPrivateChannel}.kt "$d/model/FeatureFlags.kt" tools/michi-inmersivo/Check*.kt -include-runtime -d "$t/all.jar" > "$logs/compile.log" 2>&1 || { cat "$logs/compile.log"; exit 1; }
failed=0
for file in tools/michi-inmersivo/Check*.kt; do
  name=$(basename "$file" .kt); pkg=$(sed -n 's/^package //p' "$file"|head -1); class=${pkg:+$pkg.}${name}Kt; arg=; case "$name" in Check02|Check03) arg="$t/maps02.tsv";; Check06) arg="$t/maps06.tsv";; esac
  if java -cp "$t/all.jar" "$class" $arg > "$logs/$name.log" 2>&1; then echo "$name PASS"; else echo "$name FAIL"; failed=1; fi
done

for f in verificar_mapas.py verificar_sprites05d.py verificar_privacidad15.py verificar_recursos16.py verificar_gestos22a.py verificar_audio23.py; do
  if python3 "tools/michi-inmersivo/$f" > "$logs/$f.log" 2>&1; then echo "$f PASS"; else echo "$f FAIL"; failed=1; fi
done
for f in scripts/validar-integridad-entrega.py scripts/validar-descentralizacion-soberana.py scripts/miausnake/test_pixel_asset_gate.py; do
  if python3 "$f" > "$logs/$(basename "$f").log" 2>&1; then echo "$f PASS"; else echo "$f FAIL"; failed=1; fi
done
if python3 scripts/miausnake/phase7_check.py . --ci > "$logs/snake_gate.log" 2>&1; then echo "Snake gate PASS"; else echo "Snake gate FAIL"; failed=1; fi
if [[ $# -eq 1 ]]; then
  if bash gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug :app:lintDebug > "$logs/gradle.log" 2>&1; then echo "Gradle PASS"; else echo "Gradle FAIL/BLOQUEADO (ver registro)"; failed=1; fi
else
  echo "Gradle NO EJECUTADO (usar --android)"
fi
exit "$failed"
