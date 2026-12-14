#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../../.." && pwd)"
SRC="$ROOT/app/src/main/java/com/renea/arete_social/gui/tamagotchi"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
kotlinc "$SRC/HabitatNavigation.kt" "$SRC/HabitatTouchPolicy.kt" "$SRC/MichiMovementController.kt" "$HERE/MichiMovementChecks.kt" -include-runtime -d "$TMP/checks.jar"
java -jar "$TMP/checks.jar"
