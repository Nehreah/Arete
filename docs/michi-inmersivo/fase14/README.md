# Fase 14 — Ambiente dinámico (entrega inicial)

## Instalación y reversión
Aplicar después de la fase 13, con todas las fases y subfases anteriores. Extraer en la raíz que contiene `gradlew`. Guardar los tres Kotlin reemplazados antes de sobrescribir. Para revertir, restaurarlos de la base 13 y retirar los archivos nuevos del inventario; no borrar la base de mascotas. La nueva preferencia de pantalla puede permanecer sin uso.

## Cambios
- `MichiAmbientPolicy`: iluminación continua por hora local: amanecer 06:00–08:00, día 08:00–17:00, atardecer 17:00–20:00 y noche 20:00–06:00. Interpolación suave entre los tintes existentes; el sueño mantiene la luz nocturna. No cambia el reloj de simulación, los cuidados o las necesidades.
- `MichiAmbientSettings`: dos preferencias visuales del dispositivo, activadas por defecto, en el menú «Ambiente y movimiento». Se puede desactivar la luz horaria (retorna al criterio anterior) o el movimiento decorativo. No recopila datos de usuario ni consulta Internet.
- `MichiImmersiveScene`: consulta local de hora, ahorro de energía y animaciones del sistema cada 15 s mientras el hábitat está visible y sin los diálogos principales. Pausa las decoraciones en segundo plano, minijuegos y menús principales. El diálogo contextual del terminal también pausa el reloj decorativo de mobiliario.
- `PixelHabitatBackground`: reloj decorativo de 120 ms en modo inmersivo (antes 60 ms), mantiene los tiempos de los fotogramas mediante tiempo transcurrido; luces, animaciones de mobiliario y hasta seis partículas discretas alrededor de objetos de decoración, sin afectar colisiones ni interacción táctil. Al desactivar movimiento, los fotogramas decorativos quedan estáticos y los de cuidados siguen siendo controlados por su secuencia.
- `PetView`: suspende el bucle ornamental, respiración de reposo y destellos cuando se desactiva movimiento ambiental; conserva las animaciones de acción y desplazamiento. No añade sprites ni archivos de audio.

## Pruebas realizadas
- `bash tools/michi-inmersivo/verificar_fase14.sh`: 1.336.169 comprobaciones JVM de la política visual, no de renderizado. Incluye ciclo de 24 horas, continuidad, monotonicidad, tabla de habilitación, índices de fotograma, pulsos y límites de partículas.
- `bash tools/michi-inmersivo/verificar_fase13.sh`: 1.748 comprobaciones JVM de iniciativa.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: cinco mapas, 40 cuidados, 1.009 casillas, 119 contactos, 10 portales, 45 PNG.
- Análisis sintáctico Kotlin: cinco archivos de producción y un verificador sin errores de parseo; no verifica tipos ni integración Android.
- Gradle: bloqueado por `UnknownHostException: services.gradle.org` al descargar 9.5.0. No se ha producido APK ni medido FPS, CPU o batería. Los registros se adjuntan.

## Pruebas pendientes en Android
1. Comprobar las transiciones a las 06:00, 08:00, 17:00 y 20:00 en los cinco hábitats, legibilidad HUD y cambios de zona horaria; validar que el sueño conserva el tono nocturno.
2. Alternar las dos preferencias, reiniciar Areté y comprobar persistencia. Activar ahorro de batería y desactivar animaciones del sistema; verificar el cambio en el siguiente muestreo (hasta 15 s mientras el hábitat está visible).
3. Abrir menú, diálogo de terminal, Snake y Hangman; volver y verificar que el movimiento decorativo se recupera sin afectar cuidados, navegación, transacciones ni recompensas. Probar también otras mascotas.
4. Medir tiempos de frame, CPU, memoria y batería antes/después en el mismo dispositivo y escenario. No inferir reducción de consumo a partir del intervalo del reloj.

## Pendientes y decisiones
No se ha implementado sonido ambiental ni dibujado gestos anatómicos nuevos de orejas/cola. Se utilizan recursos existentes. El reloj de iluminación es local y fijo, no astronómico. Los ajustes de movimiento se aplican al dispositivo, no a la identidad de una mascota. Los pendientes de fases 05, 12 y 13 se mantienen; no se activa comunicación social real. Fase 15: privacidad, rendimiento y persistencia.
