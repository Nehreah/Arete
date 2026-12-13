# Fase 02 — Movimiento táctil y navegación

## Instalación

Base exacta: `Arete-main(1)(1).zip` + fase 00 + fase 01, en ese orden. Extraer este ZIP directamente en la carpeta que contiene `gradlew` y `app/`. Aceptar reemplazos. El inventario SHA-256 permite comprobar la versión previa y la nueva. Si hay cambios propios en los mismos archivos, revisar el diff antes de sobrescribirlos.

## Implementación

- `PixelHabitatBackground.kt`: gesto de suelo con umbral táctil de Compose; un toque sigue navegando, un deslizamiento iniciado en suelo transitable propone destinos sucesivos sin activar mobiliario ni portales al cruzarlos. Coordenadas con cámara y densidad actualizadas; fuera del viewport o en zonas bloqueadas se conserva el último destino aceptado. Al soltar, se procesa la última muestra pendiente sin volver a mapear una posición inmóvil por efecto de la cámara.
- `HabitatTouchGestures.kt`: reconocedor compartido de toque/arrastre para suelo, muebles y cama. Una vez superado el umbral, no vuelve a ser toque aunque regrese al origen. Los muebles solo reaccionan a toques. El observador del hábitat cancela los gestos de suelo/mueble ante múltiples dedos, incluso cuando los dedos empiezan en distintas capas del escenario. No consume los eventos del HUD. El reconocimiento de caricias existente se conserva; no se certifica aún el comportamiento multitáctil de caricias ni la interacción simultánea con el HUD.
- `HabitatTouchPolicy.kt`: transformación de coordenadas, umbral persistente, filtro de destinos (70 ms como mínimo entre evaluaciones ordinarias y actualización final al soltar) y cursor de ruta cardinal. Reutiliza `HabitatNavigation` sin modificar sus colisiones ni sus reglas.
- El efecto de marcha ya no se reinicia al cambiar el destino o los objetos pendientes. Termina el paso de 140 ms en curso y consulta el nuevo destino al llegar a una casilla. Al comenzar un gesto sobre suelo libre, se cancelan paseos autónomos y aproximaciones pendientes, sin alterar transacciones de cuidado ya iniciadas. Los gestos no reanudan autonomía hasta soltar y terminar el desplazamiento. Se mantienen los bloqueos durante diálogos, juegos, túneles, sueño, transiciones y cuidados en ejecución. La cancelación por overlays/rotación conserva el comportamiento previo, que requiere comprobación en dispositivo.
- `PetView.kt` y `MichiImmersiveScene.kt`: área de caricias reducida al rectángulo aproximado del raster (52% del ancho y 55% de la altura del canvas de tres casillas). El resto del espacio transparente permite tocar el suelo. El modo clásico conserva su área táctil original. No se modifican sprites ni recompensas.
- Fase 03 (despertar al tocar cualquier parte del mapa, secuencia de salida de cama y destino pendiente) queda expresamente pendiente. La fase 04 abordará cancelación/atomicidad de cuidados en curso.

## Evidencia ejecutada

- `bash tools/michi-inmersivo/verificar_fase02.sh`: 51.120 comprobaciones Kotlin JVM correctas. Prueba el código puro con máscaras reales de los cinco mapas, incluidas huellas de muebles y arquitectura; 1.009 casillas transitables, rutas cardinales, retarget tras un paso, obstáculos, origen/destino, umbral, frecuencia, coordenadas y tres relaciones de aspecto por tres densidades. Son aserciones, no 51.120 pruebas instrumentadas.
- `bash tools/michi-inmersivo/verificar_jvm.sh`: 2.005 comprobaciones previas correctas.
- `bash tools/michi-inmersivo/verificar_fase01.sh`: 676 comprobaciones de orientación correctas.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: cinco mapas, 40 cuidados, 119 contactos, 10 portales, 1.009 casillas, 45 PNG.
- Análisis sintáctico Kotlin mediante PSI: siete archivos Kotlin sin errores de sintaxis. No comprueba tipos ni integración de Compose.
- Se intentó `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`: descarga bloqueada por `UnknownHostException: services.gradle.org`. No se obtuvo APK ni se ejecutaron los tests JUnit de Android. No se modificaron dependencias para eludir el fallo.

## Matriz de aceptación pendiente en Android

| ID | Prueba | Resultado esperado |
|---|---|---|
| T01 | Pulsar suelo libre en cinco mapas | Ruta hasta destino, sin saltos ni colisiones |
| T02 | Arrastrar lentamente, rápido, cambiar de rumbo | Retarget al acabar cada paso, marcha continua |
| T03 | Arrastrar hacia muros/muebles y fuera de pantalla | Mantener último objetivo válido, sin atravesar obstáculos |
| T04 | Arrastrar sobre puerta, comida, PC, túnel | Sin abrir portal, cuidado ni juego |
| T05 | Iniciar arrastre en un mueble y regresar | No activar interacción; toque posterior sí funciona |
| T06 | Arrastrar sobre cuerpo del gato y sobre suelo contiguo | Caricia y marcha respectivamente; ajustar hitbox si procede |
| T07 | Tocar/arrastrar durante paseo autónomo o aproximación | Prioridad manual; ninguna recompensa del acercamiento cancelado |
| T08 | Toque durante cuidado, juego, menú, giro o túnel | No iniciar una segunda acción; sin duplicación |
| T09 | Dos dedos en suelo o suelo/mueble, levantar en distinto orden | No transferir gesto ni activar toque; último objetivo válido como máximo |
| T10 | Caricias multitáctiles y segundo dedo sobre HUD | Verificar ausencia de efectos accidentales; no se declara validado |
| T11 | Pantallas 16:9, 20:9, tabletas, ambas orientaciones horizontales | Coordenadas y encuadre correctos; no hay salto al retarget |
| T12 | Minimizar durante arrastre, reabrir, volver a juegos/perfil | Sin gesto pegado ni autonomía duplicada; regresión de fase 01 |
| T13 | Cama y modo antiguo/visitas/otras especies | Comportamiento previo intacto; no despertar por suelo todavía |

## Límites y decisiones

Se mantiene la velocidad existente (140 ms/casilla), el motor cardinal y un límite ordinario de 70 ms entre evaluaciones de destino. El límite permite reducir búsquedas; no es una medición de rendimiento Android. La zona de caricias aproxima el rectángulo del sprite y no realiza hit-testing alfa individual por etapa. El arrastre en esta fase controla el destino, no obliga al gato a reproducir cada trayectoria física del dedo. Los casos de aceptación real y la compilación quedan pendientes; no declarar cierre total de fase.
