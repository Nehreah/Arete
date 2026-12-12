# Michi inmersivo — plan por fases

Base: Arete-main.zip, entregado por el usuario el 12/12/2026.

Objetivo: convertir el hábitat existente en un videojuego horizontal sin dock permanente de cuidados. Mantener el motor actual, las reglas de cuidado y los cinco hábitats. Compartir recursos gráficos, evitar duplicación y mantener el presupuesto objetivo de 50 MB adicionales de tamaño compilado.

## Avance

| Fase | Alcance | Estado |
|---|---|---|
| 01 | Modo horizontal, salida, ocultación de navegación y barras del sistema | Código incorporado; pendiente Android |
| 02 | HUD, menú desplegable, botón Minijuegos y escenario completo | Primera implementación; pendiente Android |
| 03 | Motor de interacciones, rutas, tiempos, cancelaciones y aplicación única | Base integrada; validación Android pendiente |
| 04 | Comedero y solecitos especiales, masticación 5–8 s | Integración preliminar; sprites y ciclo incorporados; pendiente Android |
| 05 | Túnel de Snake: entrada, estiramiento, salida, recompensas | Integración preliminar; Android y arte pendientes |
| 06 | Fuente e hidratación, bebida 4–6 s | Integración preliminar; pendiente Android |
| 07 | PC, análisis y tecleo, Hangman | Integración preliminar; pendiente Android |
| 08 | Rascador, cuatro orientaciones, rascar 6–10 s | Integración preliminar en cinco mapas; reacción y partículas; arte anatómico y Android pendientes |
| 09 | Cama, entrada, sueño, respiración y despertar | Integración preliminar; pendiente Android |
| 10 | Estación biocibernética, medicina y curación | Integración preliminar; pendiente Android |
| 11 | Autonomía, ambiente y reacciones | Exploración y avisos integrados; arte y Android pendientes |
| 12 | Integrar y verificar cinco hábitats | Pendiente |
| 13 | Compilar, probar, medir y entregar diferencial definitivo | Pendiente |

## Contrato de interacción

Tocar objeto -> validar permisos, estado y disponibilidad -> elegir punto de contacto alcanzable -> caminar -> orientar -> ejecutar ciclo -> confirmar una vez -> volver al estado normal. No aplicar beneficios por fotograma. No duplicar recompensas de sesiones. Si se cancela antes de confirmar, no aplicar resultado; conservar la transacción existente si ya fue confirmada. Mantener visitas de solo lectura.

- Croquetas de datos en comedero; Ración solar especial con apariencia de pequeños soles dorados. Conservar economía y claves internas históricas.
- Túnel en suelo o pared junto al comedero: entrada del Michi estirándose y transición a Snake; regreso al mismo punto.
- Fuente: animación de bebida repetida. El indicador azul actual mide limpieza; no cambiar su significado sin diseñar persistencia y equilibrio de hidratación.
- PC: tecleo y análisis; mantener modalidades actuales, incluida desfragmentación mediante Hangman.
- Cama: aproximación, acomodación, respiración, despertar. Evitar cambios bruscos de perspectiva.
- Rascador: aproximación desde las direcciones alcanzables y contacto de patas alternadas según orientación.
- Curación: estación médica pequeña con escaneo verde, ligada a las reglas existentes de salud y medicina.
- Menú: conservar acceso a espacios, progreso, notas, estado público y Parche. Botón Minijuegos permanente. No mantener accesos de cuidado visibles tras implementar los objetos.

## Decisiones de la entrega 01

El modo inmersivo se activa solo en la pestaña principal si la mascota propia es gato y ya nació. Los huevos, otras especies y las visitas mantienen la interfaz existente. La ventana solicita orientación horizontal sensor-landscape y restaura la política de orientación anterior y las barras al salir. Se declara configChanges para que el giro no reinicie la navegación principal; requiere verificar efectos en todas las pantallas. El HUD usa los tiles y sprites reales sin modificar assets. El menú ofrece cuidados provisionales para no perder ninguna función hasta que existan sus objetos. No se cambian estadísticas, economía, reglas ni dependencias. El acceso directo a Snake y Hangman mantiene los umbrales de cuidado y sus coordinadores de sesión.

## Pruebas manuales pendientes

1. Entrar a Mascota desde Mapa: girar y ocultar barra general y barras del sistema; comprobar cámara y márgenes en ambas orientaciones horizontales.
2. Pulsar flecha y retroceso Android: volver al mapa y restaurar orientación previa, barras y navegación.
3. Abrir Espacios, Progreso, notas, nombre, estado público y Parche; volver a Compañero.
4. Visitar otra mascota; verificar que no se active el nuevo modo ni cuidados del dueño.
5. Huevo u otra especie: conservar pantalla anterior.
6. Abrir y cerrar minijuegos; comprobar umbrales, diálogos, recompensas y retorno al hábitat.
7. Probar dormir, despertar, alimentar, jugar, analizar, curar y reiniciar si corrupto mediante los accesos temporales.
8. Rotar, bloquear, desbloquear, minimizar, recibir notificación y regresar; comprobar que no se duplican acciones y que la ventana vuelve a su estado anterior.
9. Probar pantallas estrechas y tabletas Android 16 (la orientación solicitada puede no aplicarse en ciertas pantallas grandes).
10. Compilar y revisar rendimiento. El intento de `bash gradlew :app:compileDebugKotlin --offline` falló antes de compilar: `java.net.UnknownHostException: services.gradle.org` al obtener Gradle 9.5.0. No se cambió el wrapper.

## Entrega 02 — Motor de interacciones

- `HabitatInteractionTimeline`: entrada 0–1, 11 bucles de contacto 2–5, salida 6–7 a 160 ms por fotograma; total 7.680 ms nominales para el rascador. No se dibujaron nuevos fotogramas.
- `HabitatNavigation.approach`: rutas válidas hacia cuatro lados, preferencia vertical cuando el objeto la requiere; el rascador usa el camino más corto sin preferencia vertical.
- Modo inmersivo: validación al tocar, llegar y durante el ciclo; confirmación del rascado al terminar mediante `vm.play()`. Bloqueo de cuidados alternativos y minijuegos mientras se camina o interactúa; salida del hábitat cancela el ciclo antes de confirmar. La actividad no reanudada cancela la secuencia. El repositorio conserva sus propias reglas. No se afirma atomicidad extremo a extremo ni validación Android.
- El comedero abre el selector existente al llegar; todavía no tiene la masticación temporizada ni los soles. PC abre selector al llegar; la cama conserva el mecanismo anterior. La fuente y la estación médica aún no tienen acción inmersiva nueva. El rascador sustituye el acceso provisional Jugar del menú; está en sanctuary. Los demás mapas no tienen todos los objetos aún.
- Se conservan los accesos temporales a comer, analizar, dormir/despertar y curar hasta terminar las fases respectivas. Se conserva el botón Minijuegos. No se cambian reglas, economía, sprites ni mapas.
- Pruebas: compilación y ejecución de `HabitatNavigation.kt` y `HabitatInteraction.kt` con kotlinc/JVM, ocho comprobaciones satisfactorias (secuencia, acción no definida, cuatro direcciones, alternativa y ausencia de ruta). Se incluyen pruebas JUnit para ejecución posterior; Gradle y Compose no validados.
- Próxima fase: selección contextual de comida, ciclo de masticación, consumo confirmado al finalizar y soles especiales. Completar arte del rascador y verificar interacción real más adelante.

## Entrega 03 — Alimentación pasiva
- Toque directo en comedero (Croquetas de datos, 6.400 ms, 9 bucles) o solecitos (Ración solar, 7.680 ms, 11 bucles). Sin selector ni acceso Comer en menú inmersivo. Snake sigue disponible desde Minijuegos hasta fase 05.
- Se reutilizan los sprites de las cuatro evoluciones y orientaciones. El comedero tiene cuatro niveles de llenado; los soles tienen cuatro estados de consumo y dos estados de brillo. Recursos compartidos, no nuevos tilesets. Soles colocados junto al comedero en sanctuary y lounge, no en los otros tres mapas hasta la fase 12.
- Al finalizar se confirma una vez mediante el repositorio; no se repite FEED. Se conserva el coste de una chispa, cooldown y reglas originales. Si se cancela antes de confirmar, no se invoca el repositorio. El guardado iniciado puede terminar al salir. La reposición visual es local a la escena, no un inventario persistente.
- Pruebas: 17 comprobaciones JVM independientes de secuencias, reducción y rutas; cinco mapas conectados, entradas y contactos accesibles, PNG decodificables. No se ha compilado Compose ni probado la integración en Android. Los nuevos soles y la reducción del comedero son arte preliminar; verificar contacto y tamaño en dispositivo. En modo antiguo se conserva el selector; los soles son decorativos.
- Próximo: fase 05, túnel y transición de Snake.

## Entrega 04 — Nomenclatura de alimentos y regalos
- Croquetas de datos: alimento habitual, gratis, conserva FoodType.RACION_SOLAR.
- Ración solar: alimento especial, consume una unidad del inventario existente, conserva FoodType.CHISPA_SOCIAL, TipoRegalo.CHISPA y darkEnergy. No se migra ni se reinicia ningún saldo.
- Mapa (ficha y Cercanos), chat, avisos, rasgo Sociable, selector y modo Súper usan la nueva nomenclatura. El selector muestra un sol vectorial; el mapa usa el símbolo solar. Se conserva el icono Spark para eventos y análisis.
- El túnel y la fase 05 siguen pendientes. Pruebas Android y envío entre versiones pendientes.

## Entrega 05 — Túnel de alimentación activa
- Túnel de suelo compartido en sanctuary y lounge, a dos casillas o menos del comedero. Aproximación por ruta libre.
- Entrada de 1.100 ms, desplazamiento al centro, estiramiento direccional provisional, oclusión y desaparición. Al cerrar Snake, retorno inverso de 900 ms en la misma escena.
- La entrada abre el último nivel y modo seleccionado mediante la sesión con Michi; Minijuegos conserva el selector completo. No se concede comida por entrar ni salir. Se reutiliza el puente transaccional de alimentación existente (sin cambios en recompensas, verificaciones ni protocolos).
- 12 comprobaciones JVM independientes de movimiento y rutas, 5 mapas conectados (1.048 casillas), PNG válido. Prueba JUnit incluida; Compose y ejecución Android no validados.
- El estiramiento utiliza una transformación provisional del sprite completo, no nuevos fotogramas anatómicos. Pendientes sprites de cabeza, tronco y cola, continuidad visual con Snake, ajuste de cámara y validación de salida en dispositivo. Los tres mapas restantes se adaptarán en fase 12.
- Siguiente: fase 06, fuente e hidratación.

## Entrega 06 — Fuente e hidratación
- Fuente disponible en los cinco mapas; se añade el mismo objeto a arcade, studio y lounge. Sin duplicar imágenes. Se verificaron 1.042 casillas transitables conectadas y seis contactos alcanzables por fuente.
- Toque directo, ruta, orientación y ocho ciclos de bebida a 160 ms por fotograma (5.760 ms, entrada/salida incluidas). Se usan los sprites direccionales existentes de las cuatro evoluciones y la secuencia existente de seis imágenes de fuente, acompasada al contacto. No se garantiza sincronía anatómica exacta hasta pruebas visuales.
- `hydration` independiente de `hygiene`, esquema local 8, valor predeterminado 100, resto decimal propio. Solo gatos: desgaste 0,035/min despierto y 30 % dormido, recuperación +45 por bebida, tope 100, rechaza si ya tiene 90 o más. Se aplica al final por el repositorio bajo su Mutex; no da XP, no consume inventario ni modifica higiene, salud o condiciones de Modo Súper. Cuenta como atención, sin premio extra. No añade penalización de salud por sed. El desgaste acumulado desde el último tick se aplica según reglas existentes.
- HUD: seis necesidades, agua y limpieza diferenciadas; aviso de sed crítica cuando no hay otro mensaje. No se cambia el protocolo social. No se muestra hidratación en fichas de amigos ni pantalla antigua en esta fase.
- Verificación: 20 comprobaciones JVM ejecutadas con anotaciones de serialización simuladas (sin runtime de kotlinx.serialization); no se probó persistencia real. 96 referencias de sprites de bebida resueltas, seis PNG de fuente válidos. Se añaden tests JUnit, incluido JSON antiguo/nuevo, pendientes de Gradle. Android/Compose no compilados.
- Siguiente: fase 07, PC y análisis. Mantener limpieza como necesidad distinta del agua.

## Entrega 07 — Computador y análisis
- Terminal en los cinco hábitats: se reutilizan los cuatro PNG originales y se añaden terminales en sanctuary y lounge (13,5). Aproximación estricta desde el sur, mirando al norte al teclado; si no hay contacto frontal alcanzable, no se inicia la interacción.
- Al llegar se abre un diálogo contextual con Desinfectar (pasivo), Hangman (desfragmentación activa) y Cancelar. Se retira Analizar del menú inmersivo. Minijuegos mantiene el acceso independiente. El modo no inmersivo conserva su selector anterior.
- Desinfección: entrada 0–1, diez bucles 2–5, salida 6–7 a 160 ms (7.040 ms nominales). Se reutilizan los 64 sprites direccionales de terminal (4 etapas × 4 direcciones × 4 imágenes); el contacto frontal usa la orientación norte. El monitor alterna sus imágenes con el ciclo y muestra líneas de código, progreso y ruido rosa que se desvanece. Sin nueva textura. No se redibujaron las patas ni se verificó el contacto anatómico.
- Confirmación única al finalizar mediante `confirmHabitatAnalyze()` y `repository.clean`: conserva higiene, costes, cooldown y recompensas anteriores; sin duplicar animación CLEAN. Si se cancela antes de confirmar, no se concede cuidado. El guardado ya iniciado puede finalizar al salir. Hangman usa el puente existente y el resultado válido, no concede higiene al abrirlo. Se bloquea la interacción del hábitat mientras hay juego abierto.
- Verificación: 18 comprobaciones Kotlin/JVM de duración, fotogramas, rutas y regresión de otras secuencias; 5 mapas con 1.038 casillas conectadas, dos contactos frontales por terminal y portales alcanzables. Se verificó decodificación de 64 sprites y cuatro PNG de terminal. Incluye nuevo test JUnit, pendiente de Gradle. Compose/Android, diálogo, integración y validación visual todavía no probados. No se modificaron reglas de juego, datos ni dependencias.
- Siguiente: fase 08, rascador multidireccional, animaciones y partículas, confirmación sin repetir PLAY y adaptación de mobiliario.

## Entrega 08 — Rascador multidireccional
- Cinco mapas con rascador compartido y cuatro contactos libres por objeto (20 contactos). Se conserva la ruta más corta y orientación hacia el poste. No se duplica el PNG.
- Ciclo previo de 7.680 ms, 11 bucles. Se reutilizan los 96 sprites existentes de las cuatro etapas y direcciones. Se añade presión visual de aproximación, oscilación del poste y partículas de fibras en la cara correspondiente a la orientación, sincronizadas con los estados 2–5. No se redibujaron las patas; las poses laterales siguen siendo preliminares.
- `confirmHabitatPlay()` ejecuta directamente `repository.play` después de la secuencia, sin volver a lanzar PLAY ni modificar reglas de felicidad, energía, XP o cooldown. Elimina la llamada alternativa inmersiva; modo antiguo intacto. Cancelación antes de confirmar no concede cuidado.
- 27 comprobaciones JVM independientes satisfactorias, 96 PNG de rascado decodificados, 1.034 casillas transitables conectadas, 20 contactos y portales alcanzables. JUnit añadido, aún sin ejecución en Gradle. Android/Compose y el contacto visual real no validados.
- Siguiente: fase 09, cama, permanencia en el hábitat y despertar.

## Entrega 09 — Cama y descanso
- Cama compartida en cinco hábitats. Entrada frontal por ruta libre, desplazamiento visual de 650 ms al cojín y reutilización de los tres fotogramas de acomodación y cuatro de sueño por etapa. Recorte del borde delantero de la cama para oclusión, sin duplicar PNG. Luz nocturna suave durante el sueño.
- Guardado local de la habitación de descanso (esquema 9, valor anterior Lounge). El sueño ya no cambia automáticamente de mapa en modo inmersivo. Recuperación, Turbo y despertar automático conservan las reglas originales. Acción explícita de dormir/despertar, bajo Mutex, sin alternar por un toque tardío.
- Tocar la cama o Michi dormido solicita despertar; se mantiene el anclaje durante los 480 ms de transición y luego sale en 650 ms. Se retira Dormir del menú inmersivo; Curar queda provisional hasta fase 10.
- 60 comprobaciones JVM ejecutadas con anotaciones de serialización y función de formato de duración simuladas; no se ejecutó serialización real. Cinco mapas conectados (1.028 casillas), diez contactos frontales y 28 PNG de descanso decodificados. Pruebas JUnit añadidas, pendientes de Gradle. No se redibujaron las poses ni se validó la oclusión, escala, gestos o sincronización en Android.
- Siguiente: fase 10, estación médica y consumo de medicina.

## Entrega 10 — Estación médica biocibernética
- Plataforma pixel art compartida de 96 × 52, con cruz verde, luces cian y dos postes de escaneo. Se añade en los cinco mapas (10,4), conservando recovery_pod y otros objetos. Acceso frontal con dos casillas libres por estación; 1.018 casillas transitables conectadas.
- Secuencia nominal de 6.400 ms (9 ciclos de contacto, entrada/salida), desplazamiento visual al centro de la plataforma, barrido luminoso y partículas sobre Michi. Se mantiene el sprite direccional existente; no hay poses nuevas de reparación. El escaneo no altera salud por fotograma.
- `confirmHabitatHeal()` confirma una vez mediante `repository.heal` al finalizar; reglas originales intactas: solo enfermo y con medicina recibida, consume una, +50 salud con límite 100, -15 felicidad, XP según reglas existentes. No se concede curación si se interrumpe antes de confirmar. El guardado ya iniciado puede terminar al salir. Sin cambios en regalos, protocolos ni persistencia. Aviso contextual si necesita medicina; se elimina Curar del menú inmersivo, manteniendo el cuidado antiguo fuera de ese modo.
- 44 comprobaciones Kotlin/JVM ejecutadas con anotaciones de serialización y formato de duración simulados. Prueba JUnit añadida, pendiente de Gradle. No se probó Compose, Android, persistencia ni la animación real. Próximo: fase 11, comportamiento autónomo.

## Entrega 11 — Exploración autónoma
- Pausas aleatorias de 4,5–10 s; paseos de 2–5 pasos por rutas transitables. Un tercio de las selecciones intenta favorecer un punto de interés cercano si existe; no activa cuidados ni portales.
- Pensamientos contextuales de 1,8 s según necesidades; prioridad a enfermedad, sed, hambre, sueño, limpieza y felicidad. Umbrales visuales independientes de las reglas de cuidado. No añade estadísticas, recompensas ni consumo.
- Solo modo inmersivo propio, despierto y en primer plano; se suspende durante cuidados, sueño, minijuegos, menús y caricias. Los toques manuales pueden reemplazar el destino autónomo; se conserva el acceso a Minijuegos durante un paseo. Las caricias notifican inicio y fin al escenario.
- 210 comprobaciones ejecutadas en Kotlin/JVM sobre política de destinos, tiempos y pensamientos, usando un mapa sintético. Se incluye test JUnit equivalente, pendiente de Gradle. No valida integración Compose, gestos ni ciclo de vida Android. No se añadieron sprites de orejas, cola ni expresiones, ni se alteraron recursos de ambiente. Se reutilizan animaciones existentes.
- Siguiente: fase 12, completar objetos en los cinco hábitats y revisar cámara, accesibilidad y colisiones.

## Entrega 12 — Cinco hábitats completos en distribución funcional
- Se añaden comedero, solecitos y túnel en arcade (12–14,9), laboratory (5–7,6) y studio (12–14,4). Se mantienen sanctuary y lounge, decoración y tintes existentes. Las cinco habitaciones comparten los mismos recursos, sin PNG nuevos.
- Auditoría estática de los mapas: los ocho objetos de cuidado están presentes en cada uno, huellas sin solapamiento entre objetos, acceso a los 10 portales, 20 lados del rascador, 119 contactos válidos contando todas las alternativas y 1.009 casillas libres conectadas (arcade 202, laboratory 200, lounge 202, sanctuary 204, studio 201). El túnel está a dos casillas o menos del comedero. La comprobación reconstruye las colisiones que añade el cargador.
- Cámara inmersiva horizontal: escala uniforme, seguimiento continuo del centro de Michi y límites de mapa. Ventana de hasta 14 × 8 casillas según la proporción de pantalla; conserva la proporción mascota/mobiliario y evita bandas por desajuste de cámara. El modo anterior conserva su cámara original. 64 verificaciones Kotlin/JVM ejecutadas en cuatro proporciones y cuatro posiciones; test JUnit equivalente añadido, pendiente de Gradle.
- No se redibujan sprites, se mantiene la iluminación diferenciada existente y no se modifica la economía. La evaluación de colisiones es por huella, no por píxel visible. Oclusión artística, escala aparente del Michi, HUD, rendimiento y composición visual requieren pruebas en Android. No se afirma cierre visual definitivo de la fase 12.
- Siguiente: fase 13, auditoría de integración, regresiones, compilación y entrega previa. Mantener un inventario de defectos gráficos pendientes.

## Entrega 13 — Previa integral: auditoría y optimización
- Base reproducida mediante Arete-main.zip + parche acumulativo 12, sin alterar dependencias ni protocolos. Conserva todas las fases 01–12.
- Correcciones en código: pausa del escenario ante menús y diálogos externos (nombre, chat, estado, informe); desactivación de caricias durante cuidados y movimiento manual; menú no disponible durante una interacción; restauración del fundido y la puerta si se cancela o falla la transición. Se pausa el reloj ambiental detrás de minijuegos/diálogos externos o cuando la actividad no está en primer plano. El botón de regreso se mantiene disponible.
- La selección de destino autónomo usa una búsqueda acotada de distancias en vez de una búsqueda por cada candidato. Las búsquedas para aproximarse a mobiliario siguen intactas. No se ha medido el consumo de CPU ni de batería.
- Ejecutado `bash tools/michi-inmersivo/verificar_jvm.sh`: 2.005 comprobaciones correctas de distancias, destinos autónomos, ciclos temporizados, cámara, túnel, cama y estación. Se añade prueba JUnit equivalente de distancias (no ejecutada en Gradle).
- Ejecutado `python3 tools/michi-inmersivo/verificar_mapas.py`: 5 mapas, 40 cuidados, 1.009 casillas libres conectadas, 119 contactos, 10 portales y 45 PNG de hábitat verificados mediante estructura y CRC de fragmentos. No certifica la calidad artística o la decodificación de Android.
- Intento `bash gradlew :app:compileDebugKotlin :app:testDebugUnitTest --offline`: bloqueado antes de compilar por java.net.UnknownHostException: services.gradle.org (Gradle 9.5.0 no disponible localmente). No se han ejecutado pruebas Compose, instrumentadas, serialización real ni instalación APK. Las correcciones UI son cambios estáticos sin verificación de ejecución.
- Fases 01–12 con implementación preliminar; fase 13 con validación parcial. No se declara cierre final. Pendientes: Android, calidad de las animaciones (patas, alimentación, túnel, sueño), profundidad y oclusión, rendimiento medido, persistencia y pruebas sociales entre dispositivos. La entrega no agrega PNG nuevos y no mide tamaño compilado.
