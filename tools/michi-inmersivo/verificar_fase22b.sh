#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social/gui/tamagotchi
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc "$p/MichiBodyMotion.kt" "$p/HabitatNavigation.kt" "$p/HabitatInteraction.kt" tools/michi-inmersivo/Check22B.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
python3 tools/michi-inmersivo/verificar_mapas.py
python3 tools/michi-inmersivo/verificar_recursos16.py
