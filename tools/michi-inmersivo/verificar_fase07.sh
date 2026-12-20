#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social/feature/tamagotchi/brain
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc "$p/MichiBrain.kt" "$p/MichiPersonality.kt" "$p/MichiRoutine.kt" tools/michi-inmersivo/Check07.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
