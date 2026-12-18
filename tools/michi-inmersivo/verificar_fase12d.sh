#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
printf 'package kotlinx.serialization\nannotation class Serializable\n' > "$out/Annotations.kt"
base=core/domain/src/main/kotlin/com/renea/arete_social/domain
kotlinc "$out/Annotations.kt" "$base/mesh/PaqueteMesh.kt" "$base/mesh/MichiPrivateChannel.kt" "$base/model/FeatureFlags.kt" tools/michi-inmersivo/Check12D.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
