# Areté Michi — Fase 04: interacciones y transacciones

Base: Arete-main(1)(1).zip + fases 00, 01, 02 y 03, en ese orden. Descomprimir este ZIP directamente junto a `gradlew`, aceptando los reemplazos. No copiar parches pixel art anteriores. No se elimina ningún archivo. El TSV registra SHA-256 antes/después de los archivos modificados; verificar y respaldar antes de instalar. Para revertir, restaurar los cinco archivos reemplazados desde la fase 03 acumulada y eliminar los archivos nuevos de esta entrega. El libro local nuevo puede quedar ignorado en la versión previa; no reinstalar una versión anterior con una interacción en curso.

## Cambios

- Cada cuidado inmersivo (comida normal/especial, agua, rascador, PC, estación médica, dormir/despertar) genera un UUID local antes de iniciar la animación, vinculado a identidad, nacimiento, tipo y habitación. Solo al terminar la secuencia se pide la confirmación, no al iniciar el desplazamiento.
- `HabitatCareTransactions` delega en las funciones de PetSimulation ya existentes. Los recibos de éxito y rechazo se conservan en un libro por propietario separado de `PetEntity`; ticket válido por 120 s, máximo 256 recibos vigentes. Si se llena, rechaza en vez de expulsar un ticket válido. Marca temporal máxima para evitar reabrir tickets purgados tras retroceso de reloj. No se cambia esquema 9, nombres históricos, mensajes de red ni política de XP.
- `PetRepositoryLocal` guarda mascota y libro juntos en una edición de SharedPreferences bajo el mismo mutex, usa `commit` y publica el estado solo si devuelve true. La E/S y la publicación son no cancelables una vez iniciada la confirmación; si el commit falla se intenta restaurar los valores previos y se devuelve error. Un libro ilegible no se trata como vacío. No se garantiza recuperación de fallas físicas de disco ni de un rollback fallido.
- Snake y Hangman conservan su política existente: se guarda el libro de sesiones y la mascota juntos antes de publicar y no se otorga éxito si falla el guardado. No se cambia el protocolo remoto. El túnel no concede alimento por entrar; el PC no concede limpieza por abrir Hangman.
- Se reinician fotogramas y progreso visual al cancelar un cuidado. Se interrumpe subida a la cama y entrada al túnel si deja de estar disponible la escena antes de confirmar/abrir; el retorno desde un juego conserva la secuencia de salida. La cama reutiliza el despertar de la fase 03.
- No se modifica arte, duraciones (6,4/7,68/5,76/7,04/7,68/6,4 s), navegación por casillas, consumos, cooldowns ni reglas originales. La UI antigua conserva sus callbacks.

## Evidencia ejecutada

- `bash tools/michi-inmersivo/verificar_fase04.sh`: 2.918 comprobaciones de dominio real Kotlin (anotaciones de serialización sustituidas localmente únicamente para la prueba; no prueba JSON ni Android). Compara cada tipo con el cuidado original, 5 habitaciones × 8 tipos (incluye sueño/despertar; no equivale a probar físicamente los 40 muebles); duplicados, identidad, caducidad, reloj, capacidad del libro, rechazo por condiciones, cierre/abandono de minijuegos.
- Regresión: 2.005 comprobaciones JVM originales, 676 orientación, 51.120 táctil, 309.763 despertar. Auditoría de mapas: 5, 40 objetos, 1.009 casillas, 119 contactos, 10 portales, 45 PNG.
- 9 archivos Kotlin analizados con PSI: sin errores de sintaxis (no prueba resolución de tipos ni compilación Compose).
- `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`: bloqueado por UnknownHostException services.gradle.org antes de compilar. Se incorporan pruebas JUnit de serialización y Robolectric de concurrencia/reapertura de repositorio, todavía no ejecutadas.

## Pruebas pendientes para cerrar la fase

1. Ejecutar Gradle y los tests incluidos; instalar APK. Repetir en cada mapa los 8 objetos (40 casos), verificar contacto, duración, inventario, XP, cooldown y rechazo.
2. Interrumpir al caminar, durante cada fotograma, justo antes de confirmar y justo después del commit mediante salida, retroceso, segundo plano y diálogos. Verificar recuperación de cama, túnel, puerta y HUD. Repetir pulsaciones y gestos rápidos. Confirmar que ninguna acción cancelada antes del commit consuma recursos.
3. Cerrar/reabrir aplicación durante una confirmación; comprobar persistencia real, JSON anterior, recibos rechazados, lectura corrupta y fallos de escritura. El test Robolectric de reapertura no equivale a pérdida de alimentación real.
4. Validar Snake/Hangman en todos los modos disponibles y compatibilidad con versiones anteriores, partida remota, reintento, abandono y recompensas. Intercambiar regalos con dos dispositivos; no se ha certificado la atomicidad distribuida. Las operaciones antiguas de regalos y el reemplazo directo de snapshots desde Casa no se rediseñaron; siguen fuera de la garantía de idempotencia nueva. Revisar especialmente concurrencia entre esos flujos y los cuidados, y no declarar cierre global sin ello.
5. Probar huevo, otras especies, visitas y modo antiguo; medir coste del guardado síncrono en IO. Verificar que los recibos no afectan red, privacidad ni esquema 9.

Estado: implementación local entregada, validación parcial; no APK, no aprobación visual. La siguiente fase es 05 (pixel art, hábitats y minijuegos).
