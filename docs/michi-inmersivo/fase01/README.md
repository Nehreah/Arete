# Fase 01 / 01.1 — Orientación, minijuegos y navegación

## Estado

Implementación del parche entregada; validación Android pendiente. Base: `Arete-main(1)(1).zip` más `Arete_Michi_Fase_00.zip`. El ZIP contiene solo archivos modificados o nuevos. No contiene APK, recursos gráficos nuevos, cambios de balance, cambios de protocolo ni cambios de dependencias. No aplicar parches Pixel Art anteriores encima.

## Instalación

1. Conservar una copia de seguridad del proyecto y de los datos de prueba.
2. Aplicar Fase 00 si todavía no se aplicó.
3. Extraer `Arete_Michi_Fase_01.zip` directamente en la carpeta que contiene `gradlew`, `settings.gradle.kts` y `app/`. Aceptar reemplazo de archivos. No crear una segunda carpeta `Arete-main`.
4. Si el proyecto tiene modificaciones locales en cualquiera de los archivos del inventario, revisar el diff antes de reemplazarlo. `ARCHIVOS_SHA256.tsv` identifica los hashes anteriores y posteriores.
5. Ejecutar `bash tools/michi-inmersivo/verificar_fase01.sh` (requiere JDK y kotlinc), y los verificadores de fase 00 sin la opción `--verificar-base`, que ya no representa una base intacta tras el parche.
6. Compilar: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug` (Windows: `gradlew.bat ...`). Instalar el APK debug resultante en un dispositivo de prueba.
7. Ejecutar la matriz de aceptación. Si ocurre un fallo, adjuntar `adb logcat -s MichiOrientation:D` y una grabación de pantalla. El log DEBUG no incluye datos de perfil.

## Cambios de implementación

- `MapaScreen.kt`: destino explícito de navegación y un único efecto de desplazamiento; el historial solo registra destinos solicitados. Los saltos no contiguos o que involucren Mascota se realizan de forma directa, sin recorrer pestañas intermedias. La orientación horizontal solo puede adquirirse tras confirmar Mascota como destino real y página asentada, con el pager inmóvil. Las pantallas normales permanecen verticales. La visibilidad del chat también utiliza el destino confirmado.
- `MichiOrientationPolicy.kt`: política Kotlin pura con modos `APP_NORMAL`, `HABITAT_LANDSCAPE` y `GAME_PORTRAIT`; el minijuego tiene prioridad dentro de Mascota y las subpantallas de Espacios/Progreso mantienen vertical. Huevos, visitas y otras especies no adquieren modo hábitat horizontal.
- `MichiWindowMode.kt`: una sesión de ventana por `MapaScreen`; captura el estado original una sola vez, no al cambiar de modo. El modo normal y el modo de juego comparten `SCREEN_ORIENTATION_PORTRAIT`; el hábitat usa `SENSOR_LANDSCAPE`. No repite solicitudes si el modo efectivo no cambia. Restaura las barras y el estado anterior al salir del host. La cubierta de transición espera la configuración de Android, consume gestos y conserva la composición. En pantallas grandes/multiventana o si el sistema ignora la solicitud durante 1,5 s, se permite el diseño adaptativo para no bloquear la app. Ese límite es un fallback, no el mecanismo de navegación.
- `PetScreen.kt`: un solo minijuego activo mediante un enum; todos los accesos al juego notifican al propietario de la ventana. Espera al modo vertical efectivo antes de montar el juego (o fallback adaptativo). Una vez montado, no desmonta por cambios de configuración. Los callbacks de cierre originales y los coordinadores de sesión se conservan. Retroceso durante la espera cancela sin iniciar partida. Notificaciones de navegación ordinaria se difieren hasta cerrar el juego principal para no destruir su composición; se conserva la última solicitud. Una llamada aceptada tiene prioridad y solicita el cierre habitual del juego, sin alterar las reglas de recompensa/abandono. La interacción con llamadas debe probarse en dispositivos reales.
- `MichiImmersiveScene.kt`: suspende movimiento, acciones, autonomía y animación ambiental durante el giro y el juego. Conserva la composición del hábitat durante el cambio de orientación normal; mantiene la transición de salida del túnel hasta que el hábitat pueda mostrarse de nuevo.
- `MiauSnakeEnMichi.kt` y `AhorcadoEnMichi.kt`: conservan su `Dialog`, controladores y lógica de juego. Si el sistema no permite la orientación vertical, el contenido se centra en una columna adaptativa. Incorporan la salida habitual si hay una llamada aceptada.
- `MichiOrientationPolicyTest.kt` y herramientas JVM: casos de regresión de política, desplazamiento y prioridad de juego. No son pruebas instrumentadas de Compose.

## Evidencia local

| Verificación | Resultado |
|---|---|
| Política Kotlin de orientación (ejecutable JVM) | 676 comprobaciones correctas |
| Verificador JVM existente | 2.005 comprobaciones correctas |
| Mapas | 5, 40 objetos, 1.009 casillas, 119 contactos, 10 portales y 45 PNG correctos |
| Análisis sintáctico Kotlin con PSI | 9 archivos sin errores sintácticos; no verifica tipos ni APIs Compose |
| Gradle / compilación / JUnit Android | No ejecutados: descarga de Gradle 9.5.0 bloqueada por `UnknownHostException: services.gradle.org` |
| APK / emulador / grabaciones de pantalla | No disponibles |

Los registros de ejecución se incluyen en esta carpeta. Las pruebas de política no demuestran por sí solas que no existan fotogramas transitorios en Android. No se certifica compilación ni cierre de fase hasta ejecutar los casos de aceptación.

## Matriz manual de aceptación (pendiente en Android)

| ID | Prueba | Aceptación |
|---|---|---|
| O01 | Mapa → Perfil y Perfil → Mapa, 20 veces, gato nacido | Sin giro horizontal ni solicitud landscape en log; sin pantalla deformada |
| O02 | Perfil ↔ Comunidad y Chat | Vertical continuo; historial sin Mascota intermedia |
| O03 | Mapa → Mascota → Mapa (flecha, atrás) | Un giro por transición; retorno vertical y barras normales |
| O04 | Mascota → Espacios/Progreso → Compañero | Vertical en subpantallas y horizontal al volver al hábitat |
| O05 | Snake desde Minijuegos, selector y túnel | Vertical antes de ver menú/partida; vuelta horizontal, misma habitación/posición, salida de túnel |
| O06 | Hangman desde PC y menú, selector clásico | Vertical antes de ver juego; retorno horizontal si venía de hábitat |
| O07 | Cancelar antes del giro, menú, partida, victoria/derrota | Sin sesión al cancelar antes de montar; abandono sin recompensa; resultado válido una vez |
| O08 | Bloquear, minimizar, reabrir durante cada minijuego | Estado de partida conservado durante cambios de configuración soportados; sin sesión duplicada |
| O09 | Navegación rápida, retroceso, pantallas secundarias | Último destino válido y orientación estable; no activar hábitat incidentalmente |
| O10 | Huevo, otras especies y visitas | Mantener interfaz clásica vertical; sin cuidados de visita habilitados |
| O11 | Teléfono, tableta, multiventana, rotación automática desactivada | Sin bloqueo; layout usable, fallback adaptativo cuando Android ignore el giro |
| O12 | Notificación de chat/perfil durante juego; llamada aceptada | Navegación ordinaria tras cierre; llamada aceptada prioritaria mediante salida normal |
| O13 | Entrar/salir con avisos de Bluetooth/GPS, estado de carga/error | Sin barras persistentes incorrectas ni cambios involuntarios de orientación |

## Límites y decisiones

- Se fija vertical explícitamente para la navegación principal, aunque el estado original del manifiesto sea `unspecified`; se restaura al desmontar `MapaScreen`. Android puede ignorar restricciones en determinadas pantallas grandes. No se modifica el manifiesto ni los SDK/Gradle originales.
- Los saltos no contiguos pierden la animación de páginas intermedias deliberadamente. Las transiciones adyacentes normales conservan animación.
- El manifiesto existente maneja `orientation|screenSize|keyboardHidden|screenLayout`, lo que permite mantener los `remember` y ViewModels durante giros ordinarios. No se añade persistencia integral de partidas o posiciones ante muerte de proceso; esa prueba y eventual refuerzo quedan pendientes. Las pantallas Espacios/Progreso pueden recrear el escenario al volver como ya ocurría antes. Se preserva el escenario específicamente durante el juego, sin crear motores nuevos.
- No se ha probado aún la latencia de la cubierta, el comportamiento de Android en tablets, la aceptación visual del marco adaptativo ni la navegación de llamadas. Si falla un caso, corregir antes de declarar fase 01 cerrada.
- Las fases 02 (deslizamiento) y 03 (despertar) no están implementadas en este parche.
