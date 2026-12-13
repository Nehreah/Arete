# Fase 06 — MichiBrain (implementación inicial)

Base: Arete-main(1)(1).zip + parches 00, 01, 02, 03, 04, 05A, 05B, 05C y 05D, en ese orden. Descomprimir este ZIP en la raíz donde está gradlew. No contiene carpeta Arete-main envolvente. No se eliminan archivos. Para revertir, restaurar los dos Kotlin reemplazados desde la base acumulada y retirar los archivos nuevos enumerados en el inventario.

## Cambios

- `feature/tamagotchi/brain/MichiBrain.kt`: dominio Kotlin puro con percepción, necesidades, memoria temporal, intención tipada, prioridad, caducidad y ejecutor de permisos exclusivamente visuales. Aleatoriedad inyectable y tiempo monotónico desde Android. No tiene acceso a repositorios, inventarios, redes ni datos sociales.
- `gui/tamagotchi/HabitatBrainNavigation.kt`: un BFS de hasta cinco pasos; candidatos a paseo de 2–5 pasos; contactos con objetos a 0–5 pasos. Excluye entradas de portales como destinos y túnel de las opciones de observación. Pasar por una casilla de portal no lo activa: solo la navegación manual asigna `pendingPortal`.
- `MichiImmersiveScene.kt`: proporciona las necesidades reales del gato propio.
- `PixelHabitatBackground.kt`: conecta el motor al controlador de movimiento existente, valida ruta al partir y llegada antes de mostrar pensamiento, orienta el personaje hacia el objeto, interrumpe la intención ante gestos, menús, sueño, cambio de mapa o minijuego. No invoca cuidados, no establece `pending` ni `contextAction` para acciones autónomas.

## Política inicial

| Intención | Efecto |
|---|---|
| PAUSE | Permanecer quieto, mostrar aviso contextual si corresponde |
| EXPLORE | Pasear por suelo libre |
| OBSERVE | Acercarse y mirar un objeto |
| SEEK_CARE | Acercarse al objeto asociado a la necesidad, sin iniciar cuidado |
| REST | Pausa visual cerca de la cama si está alcanzable, sin dormir efectivamente |

Prioridad médica cuando `isSick`, luego necesidades ponderadas por déficit; umbrales de aviso 30 para hambre, hidratación, higiene, felicidad; 25 para energía. Noche y energía <=55 favorecen calma. Salud <=20 sin enfermedad no dispara reparación; inhibe exploración recreativa. La memoria temporal registra hasta seis destinos finalizados y aplica una penalización por repetición. Histéresis de seis puntos para la necesidad previa; nunca desplaza prioridad médica. Pausa entre decisiones 4,5–10 s después de terminar una acción, pensamiento como máximo cada 30 s dentro del mapa montado, intención caduca a los 10 s, observación 1,4 s, pausa de descanso 2,3 s. Todos son parámetros de política inicial, no requisitos previamente fijados salvo el rango de paseo heredado.

La memoria es efímera por mapa montado, no persiste entre sesiones ni registra experiencias de terceros. No hay modelo generativo. No se modifica `PetEntity`, JSON, costes, XP, salud ni reglas de cuidados. Los mensajes son simulación de una mascota, no evidencia de consciencia. La antigua función `HabitatAutonomy` se mantiene para compatibilidad de comprobaciones históricas; ya no dirige el modo inmersivo.

## Validación

Ejecutar desde raíz:

```sh
bash tools/michi-inmersivo/verificar_fase06.sh
bash tools/michi-inmersivo/verificar_jvm.sh
python3 tools/michi-inmersivo/verificar_mapas.py
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug
```

Registros reales adjuntos. 149223 comprobaciones (21631 sintéticas, 127592 en los cinco mapas; 1009 orígenes), 2005 de regresión original. Son aserciones de lógica JVM y geometría, no casos instrumentados de interfaz. Se analizó la sintaxis de los cinco Kotlin nuevos/modificados incluyendo el comprobador. Gradle bloqueado en descarga por UnknownHostException; la compilación Android, el comportamiento Compose y las pruebas de interfaz no están certificados.

## Aceptación pendiente en dispositivo

1. Abrir cada hábitat con gato despierto; observar pausas, paseos, mirada y diversidad de rutas; no abrir objetos o puertas por iniciativa autónoma.
2. Probar hambre/sed/cansancio/enfermedad en una copia de datos de prueba; comprobar que solo hay acercamiento/aviso y no cambios de inventario, XP, estadísticas ni sesiones de juego atribuibles al cerebro.
3. Interrumpir paseo/observación con toque, arrastre, caricia, menú, minijuego, pantalla bloqueada y cambio de habitación; verificar que el gesto manual prevalece y no se ejecuta una intención antigua.
4. Mantener dos dedos y soltarlos; comprobar que la autonomía vuelve después de una nueva pausa sin alterar el latch de los gestos multitáctiles.
5. Dormir y despertar; verificar que el cerebro no actúa durante la secuencia, y que luego vuelve a decidir; revisar otras mascotas y visitas sin cambios.
6. Medir batería, CPU, FPS y latencia en dispositivo real; no hay servicio en segundo plano nuevo.

## Pendientes que no se cierran aquí

Personalidad y emociones (07), hábitos persistentes (08), memoria duradera (09), conversación (10), contexto social (11–12), autonomía ampliada (13–14), privacidad y optimización (15), validación final (16). No se cierran los pendientes artísticos de 05B–05D. El sueño autónomo real y la hidratación autónoma requieren política explícita y validación del repositorio para no otorgar XP/recursos de forma accidental.
