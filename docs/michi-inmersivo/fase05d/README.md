# Fase 05D — Eclosión y rascado lateral (entrega parcial)

Aplicar tras 00–05C, directamente en la raíz de Areté (junto a `gradlew`). No contiene carpeta raíz adicional. No elimina archivos.

## Implementación

- `PetScreen` observa la transición HUEVO→BEBE del gato propio y sano, mientras la pantalla está confirmada como visible. Se mantienen las reglas de edad y nacimiento existentes. Durante la presentación, la disponibilidad del hábitat horizontal permanece desactivada y la superficie se declara secundaria; al finalizar se devuelve el control de orientación a la política de fase 01. Si se navega fuera, se cambia de mascota o el estado deja de ser válido, la presentación se cancela. No se reproduce un nacimiento antiguo al ingresar por primera vez. No se cambia la pantalla de visitas ni otras especies. La cápsula se abre durante 7 fotogramas de 160 ms (1120 ms nominales). Es un montaje pixel art de paneles desplazados y el bebé original; no una simulación anatómica nueva ni eclosión de un huevo biológico. El pedestal se atenúa al final. La presentación temporal no ofrece controles de cuidado ni concede recompensas.
- 16 sprites `scratch_east/west_03/04` (4 etapas × 2 direcciones × 2 poses) se modifican localmente para mostrar una segunda pata más oscura detrás de la delantera. Se conserva el arte de cada orientación y la pata cercana apoyada en las poses nuevas. No se cambia la duración, las rutas, el inventario ni el reloj de la acción. El segundo miembro se ha compuesto usando píxeles del propio personaje, no es un redibujo completo de articulaciones. La secuencia existente utiliza los fotogramas 03/04.
- Láminas `ECLOSION.png` y `RASCADO_LATERAL.png`: representaciones estáticas de los recursos, no capturas Android. Columnas del rascado: reposo, pata cercana, original 03, nuevo 03, original 04, nuevo 04.

## Verificación ejecutada

- `bash tools/michi-inmersivo/verificar_fase05d.sh`: 2412 comprobaciones de política de inicio, visibilidad, cancelación y límites de fotograma; no pruebas Compose.
- `python3 tools/michi-inmersivo/verificar_sprites05d.py`: 543 PNG Michi con tamaño 64×64 y RGBA, 7 poses de eclosión distintas y extremos idénticos a los recursos de origen, 16 poses laterales comprobadas, conexión de los nuevos píxeles a la figura, 7 referencias a recursos resueltas.
- `bash tools/michi-inmersivo/verificar_jvm.sh`: 2005 comprobaciones JVM originales.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: 5 mapas, 40 objetos, 119 contactos, 10 portales, 1009 casillas y 45 PNG.
- Analizador sintáctico Kotlin: 3 archivos, sin errores sintácticos. No certifica resolución de tipos Android.
- `bash gradlew :app:compileDebugKotlin --offline`: bloqueo al descargar Gradle 9.5.0 (UnknownHostException services.gradle.org), no se compiló Android.
- Los inventarios históricos 05A–05C describen esas entregas; sus hashes y recuentos no se actualizan retroactivamente. Usar el nuevo verificador de sprites para esta entrega.

## Pruebas pendientes en Android

1. Observar en vertical el huevo propio hasta que nazca: 7 poses, una sola apertura, sin giro intermedio; solo después, rotación al hábitat. Volver a entrar no reproduce la secuencia. Repetir abandonando durante la apertura y con una visita, otra especie, un gato ya nacido y un salto de edad superior.
2. Rascador lateral en las cuatro etapas y ambas orientaciones: revisar apoyo, oclusión, longitud de las patas y contacto con el objeto, sin duplicar cuidado al interrumpir.
3. Validar navegación, minijuegos, despertar, rendimiento y continuidad de la fase 01–05C.

## Pendientes artísticos explícitos

No se declara cierre artístico de la fase 05: falta redibujar el giro corporal del descanso, flexión y mandíbula completa de comida/bebida, ocho poses norte compartidas, eclosión y metamorfosis anatómicas dibujadas en vez de composiciones, y contactos reales de rascador y recipientes en Android. El montaje de apertura de cápsula y la alternancia lateral son mejoras incrementales. El motor de inteligencia (fase 06) puede desarrollarse separadamente sin descartar estos pendientes, una vez que se conserve la lista de pruebas visuales.
