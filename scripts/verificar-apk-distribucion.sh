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
huellas=$(sed -nE 's/^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-fA-F]+)$/\1/p' <<< "$firmas")
if [[ "${huellas,,}" != "${certificado,,}" ]] || grep -iq 'certificate DN:.*Android Debug' <<< "$firmas"; then
  echo "La firma del APK no corresponde al certificado de distribución." >&2
  exit 1
fi
sha256sum "$apk"
