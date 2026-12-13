#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc app/src/main/java/com/renea/arete_social/gui/tamagotchi/MichiAmbientPolicy.kt tools/michi-inmersivo/Check14.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
