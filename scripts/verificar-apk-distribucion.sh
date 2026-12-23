#!/usr/bin/env bash
set -euo pipefail

tools=${1:?Directorio de Android SDK build-tools}
apk=${2:?Ruta al APK}
version=${3:?versionCode esperado}
certificado=${ARETE_RELEASE_SHA256:?Configura la huella SHA-256 del certificado de distribución}

badging=$("$tools/aapt" dump badging "$apk")
if grep -q '^application-debuggable' <<< "$badging"; then
  echo "El APK de distribución es depurable." >&2
  exit 1
fi
if ! grep -Fq "package: name='com.renea.arete_social' versionCode='$version'" <<< "$badging"; then
  echo "El identificador o versionCode del APK no coincide." >&2
  exit 1
fi

firmas=$("$tools/apksigner" verify --print-certs "$apk")
if grep -iq 'certificate DN:.*Android Debug' <<< "$firmas"; then
  echo "El APK está firmado con el certificado Android Debug." >&2
  exit 1
fi
huellas=$(sed -nE 's/^(Signer #[0-9]+|V[0-9]+ Signer):? certificate SHA-256 digest: ([0-9a-fA-F]+)[[:space:]]*$/\2/p' <<< "$firmas")
if [[ -z "$huellas" ]]; then
  echo "No se pudo leer el certificado de distribución del APK." >&2
  echo "Build-tools: $tools" >&2
  "$tools/apksigner" version >&2 || true
  printf '%s\n' "$firmas" >&2
  exit 1
fi
while IFS= read -r huella; do
  if [[ "${huella,,}" != "${certificado,,}" ]]; then
    echo "La firma del APK no corresponde al certificado de distribución (obtenido: ${huella,,})." >&2
    exit 1
  fi
done <<< "$huellas"
sha256sum "$apk"
