#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social
a=feature/ahorcado/src/main/kotlin/com/renea/arete_social/feature/ahorcado
m=feature/miausnake/src/main/kotlin/com/renea/arete_social/feature/miausnake
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc "$m/core/Geometry.kt" "$p/feature/miausnake/ui/render/PixelEndMotion.kt" "$p/feature/miausnake/ui/theme/BugGlitchCycle.kt" "$p/gui/tamagotchi/TunnelSpritePose.kt" "$a/core/"{Estado,Normalizacion,Reglas,Jugada}.kt "$p/feature/ahorcado/ui/ExpresionPartida.kt" tools/michi-inmersivo/Check05.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
