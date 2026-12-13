# Fase 17 — Cierre técnico: controles de compilación y recursos

Extensión del plan original (00–16). Aplicar este ZIP diferencial únicamente después de la fase 16 o del acumulativo 00–16, en la raíz de Areté. No cambia archivos Kotlin, imágenes, dependencias, reglas de juego ni versiones. No activa la comunicación real.

## Hallazgos y correcciones

- El antiguo `scripts/miausnake/phase7_check.py` rechazaba cualquier archivo de arte/audio cuyo nombre coincidiera con `miau|snake`, incluso los 69 PNG de Bug Eater y el túnel de hábitat que ya existían. En CI esto era un bloqueo anterior a Gradle. Se sustituye solo esa regla por un contrato exacto de rutas y SHA-256 de los 70 archivos existentes. Los sprites tienen cabecera RGBA 32×32/8 bits; el túnel conserva su formato original. Cualquier archivo no inventariado que coincida con el filtro anterior sigue bloqueando el control. Las modificaciones artísticas intencionales requieren revisar los recursos y actualizar explícitamente el manifiesto; si cambia el conjunto, revisar también el número esperado y sus pruebas. Este contrato no acredita licencias ni calidad visual.
- CI ejecuta las nueve pruebas de regresión del contrato y una tarea explícita de compilación Kotlin antes de los tests. No se alteran los otros controles de CI ni se habilita la cercanía de Snake.
- El ZIP original contiene `gradlew` con modo Unix 0755. La reconstrucción mediante escritura de bytes no lo conservó: el validador falló 9/10. Se restauró el permiso solo en la copia de trabajo; no es necesario reemplazar el script. En Linux/macOS ejecutar `chmod +x gradlew` si el descompresor pierde el permiso. CI ya ejecutaba ese comando.

## Verificación local

```bash
chmod +x gradlew
python3 tools/michi-inmersivo/verificar_integridad17.py
python3 scripts/miausnake/test_pixel_asset_gate.py
python3 scripts/miausnake/phase7_check.py . --ci
python3 scripts/validar-integridad-entrega.py
python3 tools/michi-inmersivo/verificar_recursos16.py
bash tools/michi-inmersivo/verificar_fase16.sh --android
```

La última orden necesita Kotlin CLI, Java, Python/Pillow y, para Gradle, JDK 21, SDK Android conforme a `compileSdk = 37` y acceso a las dependencias. Alternativamente desde la raíz: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`. En Windows usar `gradlew.bat` para Gradle. El modo `--ci` del control Snake conserva el aviso de cercanía sin habilitarla; sin él se mantiene el bloqueo de publicación previo.

## Resultado real

Se ejecutaron las comprobaciones estáticas y las nueve pruebas de regresión Python. La compilación no se ejecutó: `bash gradlew --version` falló al descargar Gradle 9.5.0 por `UnknownHostException: services.gradle.org`. Tampoco se dispone del SDK Android en este entorno. No se ha ejecutado el CI remoto, ni generado APK, ni validado un dispositivo. No se repitieron las 23 suites JVM en esta fase porque no se cambió Kotlin. Los resultados anteriores son históricos de la fase 16.

El inventario de fase 16 sigue intacto: su verificador estricto reportará las dos rutas sustituidas (`.github/workflows/ci.yml`, `scripts/miausnake/phase7_check.py`). Usar el verificador 17 para comprobar la versión actual. No actualizar los hashes históricos.

## Reversión y pendientes

Restaurar las dos rutas sustituidas desde el ZIP original y eliminar los archivos nuevos de fase 17 según su manifiesto (y el propio `SHA256SUMS.txt`). No revertir los parches 00–16. Mantener el informe `fase16/PENDIENTES_Y_ACEPTACION.md`: las puertas P0 de compilación, navegación, transacciones, privacidad y pruebas físicas siguen abiertas, al igual que el transporte social y los pendientes artísticos. Esta fase corrige un bloqueo de CI, no certifica la publicación.
