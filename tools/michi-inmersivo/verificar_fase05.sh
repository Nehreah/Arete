#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc "$p/feature/miausnake/core/Geometry.kt" "$p/feature/miausnake/ui/render/PixelEndMotion.kt" "$p/feature/miausnake/ui/theme/BugGlitchCycle.kt" "$p/gui/tamagotchi/TunnelSpritePose.kt" "$p/feature/ahorcado/core/Estado.kt" "$p/feature/ahorcado/core/Normalizacion.kt" "$p/feature/ahorcado/core/Reglas.kt" "$p/feature/ahorcado/core/Jugada.kt" "$p/feature/ahorcado/ui/ExpresionPartida.kt" tools/michi-inmersivo/Check05.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
