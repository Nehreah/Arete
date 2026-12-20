#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
printf 'package kotlinx.serialization\nannotation class Serializable\n' > "$out/Annotations.kt"
kotlinc "$out/Annotations.kt" app/src/main/java/com/renea/arete_social/feature/tamagotchi/brain/MichiMemory.kt tools/michi-inmersivo/Check09.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
