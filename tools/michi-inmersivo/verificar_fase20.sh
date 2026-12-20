#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
printf 'package kotlinx.serialization\nannotation class Serializable\n' > "$out/Annotations.kt"
b=app/src/main/java/com/renea/arete_social/feature/tamagotchi/brain
kotlinc "$out/Annotations.kt" "$b/MichiMemory.kt" "$b/MichiBrain.kt" "$b/MichiPersonality.kt" "$b/MichiRoutine.kt" "$b/MichiInitiative.kt" "$b/MichiSuggestion.kt" tools/michi-inmersivo/Check20.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
