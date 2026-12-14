#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../../.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
kotlinc "$ROOT/app/src/main/java/com/renea/arete_social/gui/mapa/MichiMapPalette.kt" "$HERE/MichiMapChecks.kt" -include-runtime -d "$TMP/checks.jar"
java -jar "$TMP/checks.jar"
