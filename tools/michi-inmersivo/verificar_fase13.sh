#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social/feature/tamagotchi/brain
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
printf 'package kotlinx.serialization\nannotation class Serializable\n' > "$out/Annotations.kt"
kotlinc "$out/Annotations.kt" "$p/MichiBrain.kt" "$p/MichiPersonality.kt" "$p/MichiRoutine.kt" "$p/MichiMemory.kt" "$p/MichiInitiative.kt" tools/michi-inmersivo/Check13Initiative.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
