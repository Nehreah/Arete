#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
p=app/src/main/java/com/renea/arete_social
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Solo anotaciones para compilar dominio real sin descargar kotlinx.serialization.
cat > "$tmp/Annotations.kt" <<'KT'
package kotlinx.serialization
annotation class Serializable
annotation class SerialName(val value: String)
KT
python3 - core/domain/src/main/kotlin/com/renea/arete_social/domain/util/FormatoDuracion.kt "$tmp/Duration.kt" <<'PY'
import sys
from pathlib import Path
s=Path(sys.argv[1]).read_text(); start=s.index('fun duracionLegible('); end=s.index('\n}',start)+2
Path(sys.argv[2]).write_text('package com.renea.arete_social.domain.util\nimport kotlin.math.ceil\nimport kotlin.math.max\n'+s[start:end]+'\n')
PY
kotlinc "$tmp/Annotations.kt" "$tmp/Duration.kt" "$p/feature/personajes/model/Temperamento.kt" "$p/feature/tamagotchi/model/"*.kt "$p/feature/tamagotchi/logic/"*.kt tools/michi-inmersivo/Check04.kt -include-runtime -d "$tmp/check.jar"
java -jar "$tmp/check.jar"
