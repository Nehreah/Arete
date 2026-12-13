# Fase 16 — Consolidación y validación integral (parcial)

Base exacta: `Arete-main(1)(1).zip` (1.640 archivos), seguida de los 23 parches de fases 00–15, en orden. Se aplicaron 05A–05D y 12A–12E en su orden alfabético. No se aplicaron parches Pixel Art antiguos ni se reescribió el código de producción en esta entrega de validación. El ZIP acumulativo no es un APK ni una publicación final.

## Instalación

- Si ya aplicaste hasta fase 15: extraer **Arete_Michi_Fase_16.zip** en la raíz que contiene `gradlew`.
- Si partes del ZIP original exacto: extraer **Arete_Michi_Parche_Acumulativo_00-16.zip** sobre su raíz. No hace falta aplicar los 23 parches individualmente. Los dos ZIP no son necesarios a la vez.
- Antes de sustituir archivos, crear un respaldo o commit. No aplicar sobre una variante divergente sin revisar el diff. Los ZIP no contienen carpeta raíz adicional, compilados, claves ni archivos de configuración local agregados.
- El inventario `INVENTARIO_ACUMULADO.tsv` registra las 367 rutas acumuladas de las fases 00–15 y sus hashes de base y finales; `SHA256SUMS.txt` cubre el contenido de entrega de fase 16 (excepto él mismo). Los inventarios de fases anteriores son históricos y no deben compararse contra la última versión como si todos sus hashes siguieran vigentes.
- Reversión de fase 16: retirar los archivos nuevos listados en su SHA256SUMS y el propio SHA256SUMS. Reversión de todo el acumulado: restaurar las 66 rutas marcadas REEMPLAZO desde el ZIP original; retirar las 301 rutas NUEVO y los archivos nuevos de fase 16. Conservar modificaciones propias mediante Git o copia de seguridad. No borrar datos de usuario.

## Verificación reproducible

Desde la raíz, con Bash, Java, kotlinc y Python 3 con Pillow:

```bash
bash tools/michi-inmersivo/verificar_fase16.sh
python3 tools/michi-inmersivo/verificar_integridad16.py
bash tools/michi-inmersivo/verificar_fase16.sh --android
```

El verificador compila en conjunto los dominios Kotlin independientes y sus 23 suites; los archivos Android/Compose y repositorios Android no se compilan en ese paso. Utiliza anotaciones simuladas para `kotlinx.serialization` y la función de duración extraída del fuente real. No prueba serialización real, radio, persistencia Android ni seguridad integral de red. Los resultados se escriben en `build/michi-fase16/`; un fallo devuelve código distinto de cero. La opción `--android` añade la compilación Gradle, tests unitarios y APK debug. Para ejecutar instrumentación con un dispositivo, usar `bash gradlew :app:connectedDebugAndroidTest` (si están configuradas las pruebas y hay un dispositivo disponible). La comprobación de recursos final no altera los inventarios históricos.

## Resultados independientes

23/23 suites JVM sobre la misma base acumulada; 2.515.400 comprobaciones reportadas por los propios verificadores (no son 2.515.400 pruebas Android independientes). 5 mapas, 40 cuidados, 119 contactos, 10 portales, 1.009 casillas transitables y 45 PNG de hábitat. 543 PNG Michi, 69 Bug Eater, 6 retratos de Hangman, 612 referencias de recursos Kotlin por nombre, 26 conectores compatibles y 12 parpadeos con silueta alfa preservada. Validación de 7 fotogramas de eclosión y 16 poses laterales. Tres secciones XML de respaldo y transferencia verificadas. La comparación SHA-256 confirmó 1.574 archivos de base intactos y 367 rutas de parche coincidentes con su última entrega.

Gradle 9.5.0: descarga bloqueada por `UnknownHostException: services.gradle.org`. No hay evidencia de compilación completa ni APK nuevo. No se certifica la publicación, el rendimiento, la privacidad de extremo a extremo ni la aprobación artística. Los registros de esta fase permiten reproducir y verificar estas afirmaciones.

## Puertas de publicación

La matriz `PENDIENTES_Y_ACEPTACION.md` establece qué falta comprobar. No activar el protocolo social real hasta terminar su integración de consentimiento, almacenamiento bilateral y pruebas físicas. Mantener la configuración original de Gradle y SDK (compileSdk 37, Java 21) y verificar su disponibilidad en el equipo. Medir tamaño final comparado con la base (objetivo: incremento máximo 50 MB), tiempos de frame, memoria, CPU y batería en el dispositivo, no a partir de las comprobaciones JVM.
