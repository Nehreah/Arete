#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social/gui/tamagotchi
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc "$p/CareVisualMotion.kt" tools/michi-inmersivo/Check05B.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
