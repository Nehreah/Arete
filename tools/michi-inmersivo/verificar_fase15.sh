#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc app/src/main/java/com/renea/arete_social/feature/tamagotchi/brain/MichiStoragePolicy.kt tools/michi-inmersivo/Check15.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
python3 tools/michi-inmersivo/verificar_privacidad15.py
