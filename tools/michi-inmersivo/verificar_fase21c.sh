#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
printf 'package kotlinx.serialization\nannotation class Serializable\n' > "$out/Annotations.kt"
base=app/src/main/java/com/renea/arete_social/feature/tamagotchi/brain
kotlinc "$out/Annotations.kt" "$base/MichiMemory.kt" "$base/MichiSocialMessagePolicy.kt" "$base/MichiEncounter.kt" "$base/MichiSocialSession.kt" "$base/MichiSocialWire.kt" "$base/MichiExchangeCoordinator.kt" "$base/MichiIdentitySession.kt" "$base/MichiForegroundConsent.kt" tools/michi-inmersivo/Check21C.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
