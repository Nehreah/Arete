# Instalación del parche acumulativo 13

Extraer en la raíz de Arete-main.zip (12/12/2026), junto a settings.gradle.kts. Incluye parches 01 a 13; se puede aplicar directamente sobre la base o sobre ellos. Guardar commit antes y aceptar reemplazos. No incluye el proyecto entero ni cambia dependencias; incluye las modificaciones de persistencia local de las fases 06 y 09. Compilar y probar en Android Studio.

Prueba específica: tocar comedero o soles en sanctuary/lounge con hambre suficiente; comprobar aproximación, consumo progresivo, cancelación antes del final y recompensa única. Sin raciones solares, los soles no están disponibles. Probar el regreso a Areté y Minijuegos. Las comprobaciones JVM no sustituyen Android.

Para revertir, restaurar archivos modificados desde el commit y eliminar los nuevos según el inventario. El inventario excluye el propio inventario.

Prueba entrega 04: abrir selector de alimentos, consultar modo Súper, enviar ración solar desde la ficha del Michi y desde Cercanos, revisar aviso y chat. Verificar saldo anterior y envío a una versión anterior.

Prueba entrega 05: con hambre y sin espera, tocar el túnel junto a las croquetas, comprobar entrada al último nivel de Snake, abandonar sin recompensa y regresar por el túnel. Repetir terminando una partida válida; comprobar una sola alimentación. Verificar que Minijuegos sigue abriendo el menú de Snake y que el túnel bloquea interacciones simultáneas.

Prueba entrega 06: actualizar una mascota existente y comprobar que no pierde higiene, inventario ni nivel. Esperar a que hidratación sea inferior a 90 (o usar un estado de prueba) y tocar la fuente. Verificar ruta, bebida de 5,76 s, +45 agua con tope 100, sin modificar limpieza; cancelar a mitad y comprobar que no se concede agua. Comprobar los cinco mapas, guardado tras reiniciar, rechazo cuando hidratación >=90 y retorno desde minijuegos. Verificar el HUD en teléfonos estrechos. Las pruebas de serialización reales aún están pendientes.

Prueba entrega 07: con higiene inferior a 95 y sin espera, tocar el computador en cada mapa, comprobar llegada por el frente y mirar al norte. Cancelar el diálogo: sin recompensa. Elegir Desinfectar: comprobar 7,04 s de tecleo, progreso del monitor, higiene y XP una sola vez al terminar (según reglas existentes). Salir a mitad: sin cuidado antes de la confirmación. Elegir Hangman: comprobar menú del juego, abandono sin recompensa y partida válida con desfragmentación; Minijuegos debe conservar su acceso. Confirmar que el menú no muestra Analizar y que el modo no inmersivo sigue funcionando. Revisar el diálogo en horizontal, contacto con el teclado y animaciones en cada evolución.

Prueba entrega 08: acercarse al rascador desde cada lado en cada hábitat. Comprobar que orienta el cuerpo hacia el poste, mantiene 7,68 s de rascado y que las fibras y oscilación solo aparecen en contacto. Confirmar felicidad y XP conforme a las reglas existentes una vez al finalizar, sin segundo PLAY. Cancelar a mitad y verificar ausencia de recompensa. Verificar poses laterales en cada evolución; pueden requerir nuevos sprites.

Prueba entrega 09: con energía inferior a 90, tocar cama desde distintas posiciones; debe acercarse por el frente, subir, acomodarse, permanecer en la misma habitación y respirar. Cerrar y abrir mientras duerme: debe seguir en la cama del mismo hábitat. Tocar cama/Michi para despertar; verificar animación inversa, recuperación y Turbo según reglas existentes. Probar despertar automático y toque tardío, salida durante entrada, las cuatro etapas y los cinco mapas. Verificar que el modo antiguo sigue funcionando.

Prueba entrega 10: con Michi enfermo, despierto y una medicina recibida, tocar la estación verde. Verificar llegada frontal, entrada al centro, escaneo de 6,4 s y salida; comprobar consumo único y beneficio de salud según reglas originales. Salir antes del final: no consumir medicina. Sin medicina, estando sano, dormido o fuera de línea: no iniciar escaneo. Verificar aviso de medicina faltante y regalos desde Mapa. Revisar las cinco estaciones, escala y oclusión del sprite. Curar no debe aparecer en el menú inmersivo; modo anterior intacto.

Prueba entrega 11: dejar a Michi despierto sin tocar durante 30–60 s y comprobar pausas y paseos cortos. Tocar suelo, comedero, cama o rascador durante un paseo y comprobar prioridad manual. Abrir menú/minijuegos, acariciar, dormir, minimizar y regresar; comprobar que la autonomía no compite con cuidados, no cambia de habitación por sí sola y no consume comida ni medicina. Con una necesidad baja, observar el pensamiento temporal. Revisar posición del texto y movimiento en los cinco mapas.

Prueba entrega 12: recorrer los cinco hábitats mediante las puertas y comprobar comedero, soles, túnel, fuente, PC, rascador, cama y estación médica. Revisar contactos desde los lados y la visibilidad de los objetos cerca de los límites; comprobar pantallas horizontales anchas y tabletas. La cámara usa hasta 14 × 8 casillas y mantiene una escala uniforme. Verificar la oclusión y los toques en dispositivo.

## Previa 13 — Pruebas reproducibles
Desde la raíz, ejecutar `bash tools/michi-inmersivo/verificar_jvm.sh` (requiere Kotlin/JVM y Java) y `python3 tools/michi-inmersivo/verificar_mapas.py` (Python 3). Luego sincronizar Android Studio y ejecutar `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug` (en Windows, `gradlew.bat`). El entorno de preparación no pudo descargar Gradle 9.5.0, por lo que estas últimas tareas no se han validado.

### Lista de aceptación en dispositivo
- [ ] Entrar a mascota, verificar rotación horizontal, HUD, regreso y restauración de barras/orientación; repetir tras minimizar y reabrir.
- [ ] Abrir y cerrar menús, chat, estado, renombrar e informe; Michi no debe ejecutar interacciones detrás de diálogos.
- [ ] Recorrer puertas, minimizar durante el fundido y regresar; no debe quedar la pantalla negra ni bloqueada.
- [ ] Probar los ocho objetos en cada hábitat; validar contactos, animaciones, colisiones y profundidad.
- [ ] Salir durante cada cuidado antes de finalizar y comprobar que no consume recursos ni concede premios. Al completar, comprobar una sola confirmación. Acariciar y pulsar varios objetos durante un cuidado; no deben duplicarse acciones.
- [ ] Probar Snake y Hangman desde objetos y Minijuegos; abandonar, ganar y perder; comprobar recompensas únicas y regreso.
- [ ] Reiniciar con una mascota existente, comprobar inventarios, agua, limpieza, sueño y Turbo; revisar intercambio de regalos con otro dispositivo.
- [ ] Probar las cuatro evoluciones y estados especiales (huevo, corrupción, enfermedad, otras especies y visitas).
- [ ] Medir fluidez, memoria y tamaño de APK contra la base. Inspeccionar escala y HUD en pantallas 16:9, 20:9 y tabletas.

Los puntos anteriores están pendientes de validación Android. Esta es una previa de código fuente, no una versión certificada.
