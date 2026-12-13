# Fase 05C — Cuidados y transición visual de etapas (entrega parcial)

Aplicar después de 00, 01, 02, 03, 04, 05A y 05B, descomprimiendo en la raíz donde está `gradlew`. Parche diferencial, sin carpeta raíz adicional ni archivos eliminados.

## Cambios

- 8 sprites de bebida lateral, fotograma 03: lengua dibujada localmente para las cuatro etapas y dos direcciones. Se conserva la imagen original fuera del hocico, incluso la asimetría del manto. No son dibujos anatómicos completos. Las secuencias de comida y agua frontales/laterales tienen tres poses distintas entre sí; las norte conservan dos poses comunes por etapa. No se dibuja boca en la nuca.
- 4 sprites `rest_transition_2`: ojos entreabiertos en perspectiva existente, cian o dorados según la etapa, conservando exactamente la silueta. Aporta una transición de mirada al dormir y despertar; el giro corporal de frontal a tres cuartos y la anatomía de flexión siguen pendientes.
- La cápsula raster de incubación del gato propio se activa en su pantalla vertical habitual; los cuatro recursos existentes se reproducen en ping-pong (0,1,2,3,2,1). No se cambia la interfaz de visitas ni el resto de especies.
- `MichiEvolutionMotion` y `PetCanvas`: cambio de etapa consecutivo observado durante una instancia raster estable: fundido saliente y entrante de 720 ms, sin escalar ni superponer siluetas. Se cancela al empezar otra actividad; la clave de identidad incluye propietario, personaje, nacimiento y tipo. No se reproduce un cambio de etapa que ocurrió durante una ausencia, ni se altera la evolución persistida. El estado de descanso visual también está aislado por identidad.
- La animación de nacimiento completa aún no está implementada: el cambio HUEVO→BEBE puede desmontar la pantalla antigua y activar el modo inmersivo. Los cambios de edad, los cuidados, el inventario, los protocolos, los tiempos y las recompensas del dominio quedan intactos.

## Pruebas reales de esta entrega

- `bash tools/michi-inmersivo/verificar_fase05c.sh`: 28.546 comprobaciones JVM de política visual, límites y reloj de incubación.
- `bash tools/michi-inmersivo/verificar_fase05b.sh`: 1.732 comprobaciones en 48 combinaciones de etapa, dirección y recipiente.
- `bash tools/michi-inmersivo/verificar_jvm.sh`: 2.005 comprobaciones JVM originales.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: 5 mapas, 40 objetos, 119 contactos, 10 portales, 1.009 casillas conectadas, 45 PNG.
- `python3 tools/michi-inmersivo/verificar_sprites05c.py`: 536 sprites; 16 configuraciones de comida/bebida; 8 pares de poses norte compartidas registrados. El inventario describe esta entrega, no futuras modificaciones.
- Auditoría general `verificar_pixel05.py`: 536 sprites, 69 recursos Snake, 26 conectores, 6 retratos Hangman, 605 referencias; esa herramienta histórica regenera el inventario 05A, que se ha restaurado para no incluirlo como modificación.
- Análisis sintáctico Kotlin de 5 archivos (no compilación Android).
- Gradle: descarga 9.5.0 fallida por UnknownHostException services.gradle.org. No APK ni pruebas instrumentadas. Logs incluidos.

## Pendientes explícitos para cerrar fase 05

Redibujo corporal completo del giro y descanso, masticación y bebida con movimiento anatómico de cabeza y mandíbula (en especial norte), alternancia real de patas del rascador lateral, apertura de cápsula/eclosión y metamorfosis dibujadas, captura de contacto con muebles, validación visual de los cinco mapas y minijuegos en Android. No declarar aprobación artística por el número de comprobaciones. Las láminas de esta entrega son comparativas estáticas de los sprites realmente modificados.
