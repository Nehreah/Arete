#!/usr/bin/env bash
# Verificación reproducible de la base auditada; no regenera hashes.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $# -gt 1 || ( $# -eq 1 && "$1" != '--android' ) ]]; then
  echo 'Uso: bash scripts/verificar-fase25.sh [--android]' >&2; exit 2
fi
logs="$PWD/build/auditoria-fase25"
mkdir -p "$logs"
failed=0
run() {
  local name="$1"; shift
  if "$@" > "$logs/$name.txt" 2>&1; then
    printf '%s OK\n' "$name"
  else
    printf '%s FALLO (ver %s/%s.txt)\n' "$name" "$logs" "$name"; failed=1
  fi
}
run base python3 scripts/verificar-base25.py
run pruebas_base python3 scripts/test_verificar_base25.py
run integridad python3 scripts/validar-integridad-entrega.py
run arquitectura python3 scripts/validar-descentralizacion-soberana.py
run snake python3 scripts/miausnake/phase7_check.py . --ci
run pruebas_snake python3 scripts/miausnake/test_pixel_asset_gate.py
for f in verificar_mapas verificar_sprites05d verificar_privacidad15 verificar_recursos16 verificar_gestos22a verificar_audio23; do
  run "$f" python3 "tools/michi-inmersivo/$f.py"
done
if [[ $# -eq 1 ]]; then
  run android bash gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
else
  echo 'Android NO EJECUTADO (usar --android).'
fi
exit "$failed"
