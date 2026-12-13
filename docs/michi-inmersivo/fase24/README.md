# Fase 24 — Candidato consolidado, no publicación certificada

Base exacta: `Arete-main(1)(1).zip` (1.640 archivos), más los 34 ZIP de las fases 00–23 (incluidas las subdivisiones A–E). Se verificó CRC y la última versión de cada una de las 611 rutas de los parches. Se mantienen 1.570 archivos originales byte a byte. No se aplican parches históricos encima del acumulado.

## Instalación y reversión

- Si ya aplicaste 00–23, extrae **Arete_Michi_Fase_24.zip** en la raíz donde está `gradlew`.
- Si partes de la base original exacta, extrae **Arete_Michi_Parche_Acumulativo_00-24.zip** en esa raíz. No hace falta instalar los ZIP intermedios ni aplicar ambos paquetes.
- Crea un commit o respaldo antes de extraer. No mezcles con una rama divergente sin revisar diferencias. No se incluyen archivos de build, credenciales nuevas, APK nuevo ni local.properties.
- Para revertir fase 24, restaura `app/src/main/java/com/renea/arete_social/data/mesh/MessageRouterMesh.kt` desde fase 21A/última base 23 (la ruta exacta aparece en el inventario de fase 24) y retira los nuevos archivos de esta entrega, preservando cambios propios. Para revertir el acumulado, restaura las rutas REEMPLAZO desde el ZIP original y retira las rutas NUEVO y el inventario final; es preferible usar el commit previo. No se tocan los datos de mascotas.
- `INVENTARIO_FINAL.tsv` contiene hashes de la base y la versión final, excluyendo únicamente el propio inventario. Los inventarios históricos documentan su entrega original y no deben exigirse como hashes de una fase posterior.

## Cambios de cierre

1. Verificador unificado para todas las suites de las fases 00–23. Compila los dominios Kotlin seleccionados conjuntamente, con anotaciones de serialización simuladas, R.drawable generado desde los recursos y declaración de HabitatFacing extraída de su fuente original. No compila Android, Compose, repositorios Android ni el router.
2. Defensa en profundidad: `abrirMichiPrivado` rechaza las compilaciones de producción y `michiVigente` exige también `BuildConfig.DEBUG`. El selector de amistades en modo lectura se conserva. La interfaz y el proveedor ya restringían la activación. No se amplían permisos ni se modifican otras rutas de red. Esta modificación requiere verificación Android.
3. Inventario final, registros reales y matriz de aceptación. No se cambia versión de Gradle, SDK, dependencias ni versionCode. No se aprueba la publicación.

## Validación reproducible

Bash, JDK 21, kotlinc, Python 3 con Pillow, ffmpeg y ffprobe. En Unix, si el extractor no preserva permisos:

```bash
chmod +x gradlew
python3 tools/michi-inmersivo/verificar_integridad24.py
bash tools/michi-inmersivo/verificar_fase24.sh
bash tools/michi-inmersivo/verificar_fase24.sh --android
```

Las salidas quedan en `build/michi-fase24/`. Las 33 suites JVM pasaron (2.797.720 comprobaciones reportadas, incluidos bucles y combinaciones, no pruebas Android individuales). El primer intento de crear el verificador conjunto omitió el enum HabitatFacing; se corrigió la herramienta extrayendo su declaración original. Se conserva ese registro separado. Pasaron los 6 verificadores de mapas, recursos, respaldo, eclosión, gestos y audio; los controles de integridad y arquitectura, 9 tests del gate y el gate de Snake (13 OK, 1 aviso, 0 bloqueos).

Gradle no pudo descargar 9.5.0; el registro exacto se incluye en `pruebas/gradle.log`. No se pudo ejecutar la compilación Android, Robolectric, Lint ni generar APK. No se ejecutó CI remoto. El entorno no tiene SDK Android configurado. El incremento compilado máximo de 50 MB, la privacidad extremo a extremo y la calidad visual/sonora siguen sin certificar.

## Puerta de publicación

No activar el envío social en producción. Ejecutar todas las pruebas Android y físicas de la matriz de aceptación. Corregir cualquier error real de compilación antes de generar una versión candidata firmada. No sustituir el APK de distribución antiguo por el ZIP.
