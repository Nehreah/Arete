# Fase 03 — Sueño y despertar natural

## Instalación

Base: ZIP original `Arete-main(1)(1).zip` + fases 00, 01 y 02 en orden. Extraer este parche en la carpeta que contiene `gradlew` y `app/`, aceptando reemplazos. No contiene carpeta raíz adicional ni recursos duplicados. `ARCHIVOS_SHA256.tsv` identifica las versiones anterior y nueva de cada archivo entregado (excluido el propio inventario).

## Implementación

- `HabitatWakeSequence.kt`: intención local con estados RESTING, REQUESTED, WAITING_STATE, RISING, EXITING y AWAKE. La confirmación del repositorio no habilita la marcha hasta que el estado observado indica que despertó y acaba la secuencia visual. Conserva el último destino de suelo alcanzable, lo revalida al salir y lo descarta si se deshabilita la interacción. Un rechazo vuelve al descanso sin ruta. Una respuesta tardía no revierte un despertar automático ya observado.
- `PixelHabitatBackground.kt`: un toque en el mapa, muebles, cama o cuerpo del Michi despierta; el suelo conserva un destino válido. Un arrastre iniciado en suelo libre puede despertar y actualizar el destino, incluso mientras se incorpora. Se mantiene el reconocimiento de gestos de fase 02 y se evita reiniciarlo al cambiar `movable` en modo inmersivo. La solicitud tiene un identificador independiente de los destinos; un mismo arrastre no reintenta indefinidamente una solicitud rechazada. Los toques iniciados durante el sueño/despertar no activan cuidados, portales o juegos aunque el estado cambie al soltar. La mascota sale hacia el frente de la cama; sin una cama válida, se incorpora en la posición transitable disponible. Los controles del HUD mantienen su navegación; los menús, overlays, juegos y pérdida de disponibilidad impiden iniciar el despertar y descartan rutas pendientes. Si el componente se destruye, no se conserva la intención táctil ni se intenta reproducir al reabrirlo.
- `MichiImmersiveScene.kt`: disponibilidad de gestos de despertar separada de la movilidad; no se confunde el cambio de estado persistido con el final de la animación.
- `PetCanvas.kt`: pose de despertar dirigida desde la escena: cuatro intervalos de 120 ms (480 ms) con fotogramas de descanso existentes, después 650 ms de salida de cama con marcha hacia el sur y oclusión original. Solo después se ejecuta la ruta solicitada. Despertar automático y manual comparten la secuencia. Se conserva la selección de sprites por etapa y el modo clásico; no se redibujan recursos en esta fase.
- `PetRepositoryLocal.kt`: `setHabitatSleep` conserva el mismo Mutex, la puesta al día y la lógica de sueño/Turbo. Usa `SharedPreferences.commit()` en IO y publica el nuevo estado solo si la escritura explícita devuelve éxito. Una escritura fallida devuelve NO_DISPONIBLE sin publicar esa mutación. No cambia el esquema 9 ni el método clásico `toggleSleep`. El tick periódico y demás cuidados conservan la persistencia previa (`apply`); su endurecimiento integral corresponde a fase 04. `commit()` puede modificar la caché de SharedPreferences aun si falla la escritura a disco; no constituye un mecanismo de rollback completo.
- `PetViewModel.kt`: si el tick ya despertó al gato por energía completa antes de atender la solicitud, se reconoce el estado observado sin repetir recompensa ni volverlo a dormir. Conserva controles de propietario, foreground y cancelación. El resultado visual siempre depende del estado observado.

## Evidencia ejecutada

- `bash tools/michi-inmersivo/verificar_fase03.sh`: 309.763 aserciones JVM correctas. Usa máscaras reales de cinco mapas; muestrea orígenes transitables y todas las celdas objetivo, incluso fuera del mapa. Verifica petición repetida, espera del estado, rechazo, carrera con despertar automático, retarget, cancelación, rutas inalcanzables y tiempos. No es una prueba de Android ni de eventos Compose.
- Regresión: `verificar_jvm.sh` 2.005 aserciones; `verificar_fase01.sh` 676; `verificar_fase02.sh` 51.120. `verificar_mapas.py`: cinco mapas, 40 cuidados, 1.009 casillas, 119 contactos, 10 portales y 45 PNG. Registros adjuntos.
- Ocho archivos Kotlin revisados mediante parser PSI sin errores sintácticos. No se verificaron tipos de Android/Compose mediante compilación.
- Se intentó `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`; Gradle 9.5.0 no se descargó por fallo DNS de services.gradle.org. No hay APK ni resultados de JUnit Android de esta fase. Se incorpora `HabitatWakeSequenceTest.kt` al árbol de tests para ejecución posterior.

## Aceptación pendiente en dispositivo

| ID | Prueba | Esperado |
|---|---|---|
| S01 | Dormir en cada uno de los cinco mapas, tocar suelo libre | Despertar, levantarse, bajar y caminar al destino sin teleportación |
| S02 | Arrastrar sobre suelo mientras duerme, cambiar objetivo durante la salida | Último destino válido; no reiniciar la animación ni atravesar muebles |
| S03 | Tocar cama, cuerpo, paredes, PC, comida, fuente, túnel, medicina o puerta | Despertar sin cuidado, consumo, partida ni portal; nuevo toque para acción |
| S04 | Repetir toques, combinar arrastres y dos dedos | Una solicitud en curso; sin duplicar transacciones ni movimientos involuntarios |
| S05 | Mantener dedo en mueble hasta que acabe la salida | Al soltar no activar el mueble; otro toque sí puede activarlo |
| S06 | Despertar automático por energía completa, con/sin solicitud simultánea | Misma secuencia; Turbo según reglas originales, sin doble recompensa |
| S07 | Forzar rechazo o fallo de persistencia de solicitud explícita | No mostrar despertar ni caminar si el estado sigue dormido; permitir otro gesto |
| S08 | Salir, bloquear, minimizar o abrir overlay durante petición/pose/salida | Estado persistido correcto; ninguna ruta antigua al reingresar; sin control pegado |
| S09 | Reabrir con sueño persistido, habitación inválida o cama inaccesible | Habitación válida de respaldo o pose in situ, sin colisiones |
| S10 | Cuatro etapas nacidas, 16:9/20:9/tablet, ambas orientaciones | Contacto y oclusión correctos, sin salto de perspectiva; arte pendiente de fase 05 |
| S11 | Tras despertar, volver a dormir y repetir | Sin estado residual ni rutas viejas |
| S12 | Modo clásico, huevos, visitas y otras especies | Sin regresiones en reglas ni cuidados |

## Límites y decisiones

Se reutilizan los sprites disponibles; la anatomía y continuidad artística aún necesitan las correcciones R.02/R.03 de fase 05. La transición es de 480 + 650 ms con cama, 480 ms sin ella. No se persisten los gestos ni posiciones intermedias, solo el estado del sueño mediante el repositorio existente. La validación de durabilidad ante fallo real de almacenamiento, animación, hit-testing del HUD, recomposición, suspensión y compilación Android queda abierta. No se declara cierre total de la fase.
