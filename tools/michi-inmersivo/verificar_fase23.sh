#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social/gui/tamagotchi
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc "$p/MichiAudioPolicy.kt" "$p/HabitatInteraction.kt" "$p/HabitatNavigation.kt" tools/michi-inmersivo/Check23.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
python3 tools/michi-inmersivo/verificar_audio23.py
python3 tools/michi-inmersivo/verificar_mapas.py
