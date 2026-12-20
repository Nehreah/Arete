#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
source_dir=app/src/main/java/com/renea/arete_social/gui/tamagotchi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc "$source_dir/MichiOrientationPolicy.kt" tools/michi-inmersivo/Check01.kt -include-runtime -d "$tmp/check.jar"
java -jar "$tmp/check.jar"
