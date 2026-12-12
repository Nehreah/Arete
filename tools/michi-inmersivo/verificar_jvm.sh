#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
source_dir=app/src/main/java/com/renea/arete_social/gui/tamagotchi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc "$source_dir/HabitatNavigation.kt" "$source_dir/HabitatAutonomy.kt" "$source_dir/HabitatInteraction.kt" "$source_dir/TunnelMotion.kt" tools/michi-inmersivo/Check13.kt -include-runtime -d "$tmp/check.jar"
java -jar "$tmp/check.jar"
