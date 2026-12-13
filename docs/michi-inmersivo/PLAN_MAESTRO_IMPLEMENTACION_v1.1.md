# Plan maestro de implementación — Areté Michi

**Fecha:** 12 de diciembre de 2026  
**Versión:** 1.1 — incorpora corrección del glitch de orientación Mapa/Perfil.  
**Estado:** propuesta de desarrollo; ningún cambio aplicado al código.  
**Base:** `Arete-main(1)(1).zip` (1.935 entradas, CRC correcto) e `INFORME_MAESTRO_PENDIENTES_ARETE_MICHI.md`. No se ha comprobado la compilación Android.  
**Alcance:** únicamente el gato propio nacido y sus minijuegos e integraciones. Mantener huevo, visitas, otras especies y resto de Areté sin regresiones.

## Principios

- Local-first: comportamiento, memoria, rutinas y conversación básica disponibles sin Internet; transporte social a través de las capas ya existentes de Areté.
- Una única fuente de verdad para necesidades, inventario, experiencia, sueño y recompensas. El motor cognitivo propone acciones; el repositorio existente las valida y ejecuta.
- La vida autónoma no exige atención constante ni castiga la ausencia de la persona. No introducir recompensas por tiempo de uso, mensajes de culpa o dependencia emocional.
- El conocimiento procede exclusivamente de datos que el usuario está autorizado a consultar y que están habilitados para el Michi. Privacidad por diseño desde la primera fase, no solamente en la auditoría final.
- No rehacer los recursos artísticos que ya cumplen los requisitos. Mantener tamaño adicional compilado de referencia ≤50 MB; cualquier modelo opcional descargable se mide por separado y requiere consentimiento.
- Todas las cifras nuevas de configuración de este plan son valores iniciales propuestos y se ajustan con pruebas.

## Diagnóstico verificado por lectura de código

| Archivo o módulo | Hallazgo |
|---|---|
| `gui/mapa/MapaScreen.kt:336–339` y `gui/tamagotchi/MichiWindowMode.kt` | El modo inmersivo se activa según pestaña/estado y solicita `SENSOR_LANDSCAPE`, sin conocer la apertura de los minijuegos. |
| `gui/navigation/AreteBottomBar.kt` y `gui/mapa/MapaScreen.kt:336–339,513–519,564,747` | Orden PERFIL → MASCOTA → MAPA → COMUNIDAD → CHAT; `animateScrollToPage` puede atravesar MASCOTA, y `currentPage` activa el modo horizontal durante ese tránsito. Causa probable del glitch Mapa → Perfil; pendiente de reproducción instrumentada. |
| `gui/tamagotchi/PetScreen.kt:387–436` | Snake y Ahorcado se abren mediante estados locales; la escena recibe ambos estados para suspender interacciones. |
| `gui/tamagotchi/PixelHabitatBackground.kt:533–549,613–619,727,773` | El escenario y los objetos emplean `detectTapGestures`; el despertar está ligado a la cama/personaje. |
| `PixelHabitatBackground.kt:458–490` | La cama tiene secuencia de entrada, confirmación de sueño, despertar y salida. Debe reutilizarse. |
| `HabitatAutonomy.kt` | Paseos de 2–5 casillas, pausas 4,5–10 s y pensamientos según necesidades. No ejecuta cuidados ni portales. |
| `feature/tamagotchi/model/PetEntity.kt` | Esquema JSON 9; identidad del personaje, temperamento, hidratación y habitación de sueño. |
| `feature/personajes/model/Temperamento.kt`, `Recuerdo.kt`, `Relacion.kt` | Seis temperamentos, relaciones persistentes, recuerdos sociales con soporte de recibo mutuo. |
| `RepositorioPersonajesLocal.kt` | Almacena hasta 50 recuerdos; el ámbito del almacenamiento debe auditarse para aislamiento entre cuentas. |
| `GestorHistorialMichi.kt`, `MensajeMichiLocal.kt`, `DialogoChatMichi.kt` | Hasta 120 notas por propietario, de solo lectura; no es todavía chat bidireccional. |
| `PetViewModel.kt:397–534` | Avisos de proximidad, eventos afines, modo Súper, energía llena y lecturas. Reutilizar las fuentes y deduplicar; no ejecutar radares paralelos. |
| `feature/personajes/` | Visitas, mundos compartidos, afinidad, sincronización y ajustes sociales. El flag existente está apagado por defecto si no se ha configurado. |

## Bloque I — Correcciones y estabilización

### Fase 00 — Base reproducible (P0)

- Crear rama `fix/michi-estabilizacion`, inventario SHA-256 y referencia exacta del ZIP. No superponer parches históricos. Verificar dependencias, recursos y compilación antes de refactorizar.
- Ejecutar `bash tools/michi-inmersivo/verificar_jvm.sh`, `python3 tools/michi-inmersivo/verificar_mapas.py` y `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`.
- Registrar resultados reales, APK instalable, versión de herramientas y defectos reproducibles. El informe previo registró un fallo DNS al descargar Gradle; no es prueba de un defecto Kotlin.
- Copia de seguridad de datos de prueba; comprobar JSON de versiones anteriores, recompensas, hidratación y habitación. Registrar rendimiento de referencia.
- Cierre: compilación comprobada o bloqueo explícitamente registrado; ninguna afirmación de éxito sin evidencia.

### Fase 01 — Orientación y navegación (P0)

- Fuente única de orientación: `APP_NORMAL`, `HABITAT_LANDSCAPE`, `GAME_PORTRAIT`. Prioridad minijuego > hábitat > estado original de aplicación. No agregar dos efectos de orientación que compitan por la actividad.
- Elevar el estado de apertura de Snake/Ahorcado o comunicarlo mediante un coordinador único desde `PetScreen` hasta el dueño de la ventana en `MapaScreen`. Preservar el estado previo una sola vez, aplicar vertical mientras cualquier juego esté abierto y volver a horizontal cuando termine.
- Cubrir Snake desde túnel, selector y menú; Hangman desde PC, selector y menú; cancelar, retroceso, victoria, derrota, aplicación en segundo plano y rotación. Probar vistas de Espacios/Progreso y retorno a Mapa; restaurar barras originales.
- Guardar sesión, habitación, posición, dirección, transición del túnel y partida en estado de ciclo de vida apropiado. No recrear controlador ni duplicar recompensas por cambio de configuración. Mantener estado del hábitat suspendido hasta terminar el juego; reanudar transición de túnel en el punto de salida.
- Si Android no permite imponer orientación en una ventana grande, asegurar diseño adaptativo y área de juego vertical utilizable, sin recortes.
#### Fase 01.1 — Eliminar glitch de orientación al navegar entre pestañas (P0)

- Reproducir Mapa → Perfil y Perfil → Mapa con gato propio nacido y registrar destino solicitado, `currentPage`, `targetPage`, `settledPage`, estado de scroll, orientación solicitada y configuración efectiva. El orden de `TabNavegacion` sitúa MASCOTA entre PERFIL y MAPA: una página intermedia no debe adquirir control de ventana ni activar el hábitat.
- Centralizar todas las solicitudes de navegación (barra inferior, accesos internos, historial, retroceso y pantallas secundarias). El coordinador debe distinguir destino explícito, transición y pantalla confirmada; no basar el modo horizontal únicamente en `pagerState.currentPage` ni en la composición anticipada de una página.
- Mantener `APP_NORMAL` vertical en las transiciones entre pantallas normales. Entrar en `HABITAT_LANDSCAPE` exclusivamente cuando MASCOTA sea el destino real confirmado, el gato propio sea elegible y no haya una pantalla secundaria incompatible. Solicitar la orientación una sola vez por cambio efectivo; cancelar solicitudes obsoletas si el usuario cambia rápidamente de destino.
- Al salir del hábitat, suspender sus interacciones y solicitar la orientación normal antes de mostrar el contenido de destino. Coordinar con la configuración efectiva de Android y restaurar barras e insets; si hay espera por rotación, mantener un fondo/transición estable sin mostrar Perfil o Mapa de lado ni bloquear indefinidamente la navegación. No recurrir a retardos fijos como solución principal.
- Evaluar `scrollToPage` para saltos no contiguos o transiciones de fundido en lugar de recorrer páginas ajenas; conservar animación normal donde no provoque efectos secundarios. La corrección principal sigue siendo el coordinador de orientación, no eliminar toda animación.
- Conservar prioridad de `GAME_PORTRAIT` sobre hábitat, historial de navegación, estado de mascota y partidas. `MichiWindowMode.kt` no debe competir con otros efectos ni capturar como estado normal una orientación horizontal transitoria.
- Pruebas de regresión: Mapa ↔ Perfil, Perfil ↔ Comunidad/Chat, Mapa ↔ Mascota, Mascota ↔ Perfil/Mapa/Comunidad/Chat; navegación rápida, retroceso, pantallas secundarias, reanudación, apertura/cierre de Snake y Hangman. Probar con y sin gato elegible, huevo, visitas y otras especies. Registrar cambios de orientación y grabar pantalla en dispositivo físico.
- Aceptación: cero solicitudes de orientación horizontal en recorridos entre pantallas normales; ningún fotograma de Perfil o Mapa presentado en horizontal durante esos recorridos en dispositivos compatibles; sin parpadeo de barras, pérdida de estado ni activación accidental del hábitat. Validar también restauración vertical al salir deliberadamente del Michi.

- Cierre de fase 01: todos los accesos a juegos abren vertical en teléfonos compatibles y retornan a su orientación previa sin pérdida de partida ni posición; el glitch de navegación está reproducido y corregido con evidencia Android.

### Fase 02 — Movimiento táctil y navegación (P0)

- Ampliar `PixelHabitatBackground.kt` y reutilizar `HabitatNavigation.kt`, no crear otro motor de rutas. Implementar un reconocedor único de gestos para toque y arrastre; transformar coordenadas de pantalla a casillas considerando escala, densidad y cámara.
- Mantener toque breve para caminar al punto. Con arrastre sobre suelo, Michi sigue el destino del dedo mientras se mueve; al soltar termina el último trayecto válido. El arrastre no teletransporta ni atraviesa paredes.
- Distinguir caricias (gesto iniciado en el cuerpo del gato), movimiento (iniciado en suelo), toque a objeto y HUD. Umbral de arrastre basado en touch slop; usar consumo de eventos y prioridad de capas consistente. No activar puertas, cuidados o juegos por pasar el dedo accidentalmente sobre ellos.
- Recalcular ruta solo al cambiar de casilla válida y limitar frecuencia. Si el punto es inaccesible, continuar hacia el último válido o detenerse; nunca cortar diagonales a través del mobiliario. Actualizar rumbo, marcha, frenado y giros sin saltos de anclaje.
- Prioridad: gesto manual cancela paseo autónomo y rutas pendientes cancelables; transacciones confirmadas no se duplican ni se revierten. Pausar autonomía durante gestos y overlays. Pruebas con cinco mapas, pantallas 16:9/20:9, bordes, toque rápido, dedo fuera de pantalla, múltiples dedos y cambio de orientación.
- Cierre: respuesta táctil fluida, ninguna colisión, doble acción o recompensa involuntaria.

### Fase 03 — Sueño y despertar natural (P0)

- Pulsar cualquier zona interactiva del escenario despierta al Michi; HUD y menús conservan sus funciones. Un gesto de desplazamiento en suelo también puede iniciar el despertar.
- Implementar la secuencia `DORMIDO → DESPERTANDO → SALIENDO_CAMA → DESPIERTO → CAMINANDO`. Reutilizar `bedAction(false, activeHabitat)` y la salida de cama existentes; una sola solicitud de despertar. Guardar un destino pendiente únicamente para toques/arrastres válidos de suelo; ejecutar ruta después de finalizar la salida y comprobar navegación.
- Tocar mobiliario estando dormido despierta, pero no ejecuta automáticamente consumo, medicina o un minijuego. Un toque posterior confirma esa acción. No cruzar portales por despertar accidentalmente.
- Conservar 480 ms de pose de despertar y 650 ms de movimiento de cama como referencia del informe. Revisar anatomía y contacto. Despertar automático y manual comparten transición; distinguir solicitud, confirmación y final visual. Si falla la persistencia, no fingir que despertó.
- Pruebas: toques repetidos, energía completa, cierre durante transición, sueño persistido, ausencia de cama válida, cambio de habitación, Turbo y modo anterior.

### Fase 04 — Interacciones y transacciones (P0)

- Verificar las 40 combinaciones de ocho objetos por cinco mapas, 119 contactos, 10 portales y conectividad según la versión actual. Usar los controladores y repositorios existentes.
- Comida normal 6,4 s, solar 7,68 s; agua 5,76 s; PC 7,04 s; rascador 7,68 s; estación médica 6,4 s. Preservar tiempos y contratos del informe hasta que haya una prueba que justifique cambiarlos.
- Separar aproximación, animación, validación y confirmación; generar identificador de acción y ejecutar la mutación una sola vez de forma atómica. Revalidar condiciones en el momento de confirmar; no gastar recursos en cancelaciones.
- Mantener IDs históricos, nombres visibles, hidratación, regalos, XP, medicinas, cooldowns, modos Súper/Turbo y reglas originales. Validar interoperabilidad entre versiones, sesión remota, offline, reintentos y abandono.
- Cierre: ningún consumo/recompensa doble, acciones consistentes tras interrupciones y sin regresiones de mascotas antiguas.

### Fase 05 — Pixel art, hábitats y juegos (P1)

- Unificar A.01–A.09, R.01–R.03, B/C/D y arte I.04–I.12 del informe. Producir solo recursos faltantes o defectuosos.
- Cuatro etapas nacidas por cuatro direcciones: marcha, parada, giro, masticación, bebida, descanso, despertar, rascado y tecleo; revisar huevo/incubación/eclosión y metamorfosis. Gestos de ojos, orejas, cola y postura, no meros filtros de color. Conservar accesorios e identidad individual de cada etapa.
- Sprites 64×64 RGBA según contrato del informe, ancla propuesta (32,59), nearest, transparencia limpia, PNG de un solo personaje. Manifiesto de etapa, dirección, acción, fotograma, duración, ancla y hash. No reutilizar bebida como descanso ni comprimir un dibujo para simular articulaciones. Validar PNG y secuencias animadas.
- Contactos: 32 combinaciones etapa × dirección × recipiente, más ración solar. Ajustar hocico, oclusión y escala en el render, no cambiar casilla lógica para ocultar errores visuales. Revisar sombras, bordes, puertas, tilesets, iluminación y HUD.
- Snake/Bug Eater: empalmes de cabeza/tronco/cola y curvas; estiramiento de túnel por piezas, no deformación global; glitches recurrentes en insectos incluso sin consumo; rival, túneles, crecimiento, cruces, reinicio, juego local/competitivo y recompensa. No alterar reglas o protocolo.
- Hangman: conservar seis retratos existentes, validar fidelidad, teclado en vertical, expresiones, aciertos/errores y victoria/derrota. Campaña, práctica, cooperativo y duelo según modos existentes; abandono, reconexión, recompensas y retorno al hábitat.
- Cierre: aprobación visual por etapa, dirección, mapa y minijuego; guardar capturas y evidencia de pruebas.

## Bloque II — Vida e inteligencia

### Fase 06 — Motor de comportamiento (P1)

- Proponer `feature/tamagotchi/brain/` como módulo Kotlin puro, con `MichiBrain`, `MichiPerception`, `MichiDecision`, `MichiAction` y `MichiActionExecutor` (nombres nuevos, no clases existentes).
- Entrada: estado de mascota, hora, entorno, acciones posibles, eventos, preferencias y recuerdos autorizados. Salida: intención tipada, motivo, prioridad, caducidad. La UI solo representa estados y recoge gestos; el ejecutor valida en dominio/repositorio.
- Ciclo: percibir → evaluar necesidades y opciones → elegir → planificar ruta → ejecutar → registrar resultado. Usar puntuación de utilidad con histéresis, descanso mínimo entre decisiones, reloj inyectable y aleatoriedad reproducible en tests. No usar un modelo de lenguaje para controlar inventario o navegación.
- Estados: reposo, exploración, curiosidad, juego, socialización, descanso, interacción, despertar, conversación y bloqueo por overlay. La acción manual tiene prioridad sobre autonomía salvo confirmación atómica ya iniciada.
- Inicialmente se permiten paseos, observación, descanso sin gasto y animaciones. Agua autónoma puede habilitarse con preferencia explícita y reglas originales; alimentos, medicinas, regalos y cualquier recurso requieren autorización humana. Autonomía de portales opcional en una fase posterior; nunca mientras una interacción esté activa.

### Fase 07 — Personalidad y emociones (P1)

- Reutilizar `Temperamento`, `PetMood` y `RasgoPet`. Separar rasgos innatos (energético, tranquilo, curioso, sociable, glotón, artista) de estados temporales (curiosidad, alegría, cansancio, calma, aburrimiento).
- Aprender preferencias suaves de ambientes, objetos, horarios y juegos; decay gradual, mínimos de observación y límites para que una sola interacción no cambie personalidad. No inferir estados psicológicos del dueño ni usar señales sensibles.
- Expresión: mirada a objetos relevantes, orejas/cola, acercamiento al usuario, pequeños movimientos espontáneos, pausas, postura y variaciones de voz escrita. No presentar la simulación como consciencia real.
- Prohibir mensajes que culpabilicen por ausencias, demanden atención exclusiva o penalicen desconexión. Dar control de frecuencia y de autonomía.

### Fase 08 — Rutinas y hábitos (P1)

- Reloj local con zona horaria, rutina flexible por franjas y necesidades. Ejemplo: despertar y explorar por la mañana, observar PC/entretenerse al mediodía, socializar o visitar ambientes por la tarde, buscar descanso por la noche. No imponer horas rígidas ni despertar al usuario.
- Registrar hábitos de mascota y acciones realizadas dentro de la aplicación, no vigilancia del dispositivo. El usuario puede consultar, editar o borrar rutinas aprendidas. No inferir sueño real, ubicación precisa o asistencia del dueño a partir de patrones.
- Al cerrar Areté, detener animaciones y decisiones frecuentes; al volver, reconstruir actividad plausible desde timestamps y simulación existente. No inventar encuentros, gastos o recompensas mientras estuvo cerrada. Límites ante cambios de reloj, zona horaria y cierres prolongados.

### Fase 09 — Memoria persistente (P1)

- Reutilizar recuerdos sociales confirmados y mantenerlos diferenciados del conocimiento consultado, conversaciones y preferencias. No duplicar relaciones ni generar confianza por una conversación ficticia.
- Propuesta: almacenamiento local por `ownerId + personajeId`, migrado de forma idempotente con posibilidad de borrado, con registros de tipo, origen, entidad, fecha, revisión de permisos, caducidad y nivel de confianza. Separar: memoria episódica (partidas, cuidados, visitas confirmadas), semántica (hechos explícitos), social (relaciones y recibos), preferencias y memoria de trabajo (contexto reciente).
- Para memoria social, conservar referencias al registro oficial y no copiar indefinidamente campos ajenos. Revalidar permisos en cada consulta; eliminar/invalidar al bloquear, perder acceso, borrar fuente o caducar. Si no puede verificarse la vigencia, omitir el dato.
- Política inicial propuesta: contexto reciente 20 turnos, memoria episódica acotada por 90 días y resúmenes revisables; preferencias explícitas hasta borrado; datos ajenos con caducidad de su fuente. Configurables. La historia social confirmada se conserva según sus reglas existentes, siempre respetando permisos de visualización.
- Pantalla «Recuerdos»: consultar, corregir, borrar, desactivar aprendizaje. No guardar secretos, datos sensibles o conversaciones privadas de terceros. Probar migración de las 120 notas y 50 recuerdos sin duplicación, aislamiento entre cuentas y reinstalación según política local.

### Fase 10 — Conversación bidireccional (P1)

- Ampliar `DialogoChatMichi` y `GestorHistorialMichi`: mensajes de usuario, Michi y sistema; ID estable, fecha, tipo, estado y referencia opcional. Migrar las notas históricas como mensajes automáticos; no volver a enviar notificaciones antiguas.
- Interfaz integrada: burbuja breve en hábitat, chat desplegable, historial, ajustes de memoria. Enviar texto, cancelar, borrar; voz opcional en fase posterior con permisos explícitos.
- Motor inicial local y determinista: detectar intención (saludo, necesidad, recuerdo, rutina, juego, evento, comunidad, lugar), recuperar hechos permitidos y generar respuesta con plantillas variadas por temperamento. Si no conoce la respuesta, reconocerlo. Distinguir ficción de datos reales.
- Extensión opcional: proveedor generativo local descargable o remoto opt-in; no obligatorio, no asumir compatibilidad/tamaño ni coste. Evaluar dispositivos, licencia, consumo y privacidad antes de adoptar uno. La capa generativa solo redacta con contexto mínimo, sin acceso directo a repositorios, red o comandos. Filtrar instrucciones incrustadas en perfiles/eventos; validar hechos y acciones con código. No enviar datos de amigos ni información privada a terceros sin autorización válida.
- Ejemplos ficticios: «Ayer jugamos dos partidas de Bug Eater» solo con registro; «Encontré un evento de tecnología que quizá te interese» solo si la fuente está visible; «No sé si Nube está disponible ahora; mi información no es reciente» si falta actualización. No fingir sentimientos reales o conversaciones inexistentes.

## Bloque III — Inteligencia contextual y social

### Fase 11 — Conocimiento autorizado de Areté (P1)

- Crear `MichiContextProvider` y `MichiAccessPolicy` como adaptadores de lectura para amistades/perfiles, personajes, lugares, eventos y comunidades. Reutilizar repositorios locales y visibilidad por sección, estado de amistad, permisos de membresía y condiciones de descubrimiento/Parche/Modo Súper. `Visibilidad` de proximidad por sí sola no autoriza todo el perfil.
- Amigos: nombre visible, intereses explícitamente compartidos y datos públicos para ese usuario. Michis: nombre, etapa, estado y afinidad visibles. Lugares: nombre, categoría y datos visibles; evitar ubicación exacta de personas. Eventos: nombre, fecha, vigencia, descripción y acceso; comunidades: nombre, actividad pública o expresamente autorizada a integrantes. Nunca leer mensajes privados, chats de grupo, contenido cifrado o campos ocultos para alimentar al Michi.
- Cada resultado incluye `sourceId`, `observedAt`, `expiresAt`, revisión/alcance de permiso y enlace interno. Filtrar antes de indexar, recuperar o generar; revalidar al mostrar. No ampliar el radio o privilegios del radar original ni saltarse bloqueos. Si offline y no hay permiso vigente verificable, no usar la información.
- Sincronización incremental por eventos existentes y cachés autorizadas; no reescanear Bluetooth/GPS ni duplicar consultas periódicas. No anunciar asistencia a un evento por mera aparición en el catálogo.
- Poner enlace de origen en las respuestas (evento, comunidad, lugar, perfil visible); no realizar RSVP, publicación, invitación, ingreso ni mensajes por cuenta propia.

### Fase 12 — Comunicación entre Michis (P1)

- Tres niveles separados: (1) representación ficticia local de una charla basada en hechos visibles, rotulada como simulación; (2) encuentro social real registrado por infraestructura de visitas/ambientes y recibos existentes; (3) intercambio de mensajes estructurados y voluntarios entre mascotas compatibles de amistades confirmadas.
- Para nivel 3, ambos propietarios habilitan la función; validar identidad, destinatario, relación, consentimiento, tipo de mensaje, revisión de permisos y caducidad. Reusar `GestorVisitasMesh`, `SincronizadorPersonajes`, `RepositorioPersonajesRemoto` y transportes existentes cuando encajen; cualquier nuevo protocolo es versionado y separado. No acceder a dispositivos fuera de las reglas vigentes.
- Mensajes tipados: saludo, reacción a partida compartida, invitación de juego que requiere confirmación del usuario, referencia a evento público común. Intercambiar solo datos mínimos autorizados para ambos. No reenviar conversación privada ni perfiles completos. Límite de frecuencia, TTL, identificador único, deduplicación, protección frente a repetición, bloqueo y revocación. Sin texto libre automático de procedencia desconocida en la primera versión.
- Recuerdo real solo tras registro confirmado; no sumar confianza/XP por charla simulada, ni declarar «me dijo» si no llegó un mensaje válido. Distinguir visualmente «simulación», «encuentro registrado» y «mensaje recibido».
- Pruebas: dos teléfonos, Bluetooth/Wi-Fi según transportes existentes, offline/outbox, mensajes duplicados, desordenados, versiones antiguas, bloqueo, consentimiento retirado y cuenta cambiada.

### Fase 13 — Iniciativa y actividades (P2)

- Con motor y memoria estabilizados, incorporar planes sencillos de varios pasos: explorar rincón, observar objeto, jugar animación, volver a zona favorita, descansar, sugerir partida y comentar actividad visible.
- El Michi puede generar un resumen ocasional con eventos relevantes, recordar un logro o avisar una novedad autorizada; presupuesto inicial: máximo 2–3 sugerencias proactivas por sesión, sin repetición de la misma fuente, configuración independiente de notificaciones del sistema.
- Sin presión por atención, sin publicar por cuenta propia, sin gasto automático, sin invitar a personas reales automáticamente. Los juegos se abren mediante confirmación de usuario. Acciones sugeridas son botones internos, no comandos generados libres.

### Fase 14 — Ambiente dinámico (P2)

- Revisar soporte `night` de escena y fondos; añadir transición por hora local cuando falte, luces de PC, respiración, parpadeo, plantas/partículas discretas y sonido ambiental opt-in. No confundir arte ambiental con cambios de necesidades.
- Personalizar por ambiente y temperamento, con reutilización de tilesets y capas. Respetar reducción de movimiento, silencio, batería y suspensión detrás de overlays. No requerir sensores nuevos.

## Bloque IV — Consolidación y entrega

### Fase 15 — Privacidad, datos, rendimiento (P0 transversal; auditoría final P1)

- Implementar permisos y aislamiento desde fase 06, no esperar a fase 15. Opciones separadas: memoria, chat, uso de datos sociales, intercambio entre Michis, avisos y proveedor generativo. Lo social nuevo y nube quedan desactivados por defecto hasta consentimiento. Respetar mecanismos de bloqueo y protección de menores; no sugerir contactos desconocidos ni encuentros privados. No retener localización precisa de personas.
- Cifrado/protección de almacenamiento según amenazas y mecanismos Android existentes; borrado por cuenta/personaje, cierre de sesión, migración verificable. Impedir acceso a otro propietario; no exportar conversaciones a logs de diagnóstico. Revocación inmediata cuando se conoce y caducidad para datos remotos.
- Pruebas de contenido adversarial, fuentes maliciosas, mensajes falsificados, permisos cambiantes, datos ausentes, fallos de red y generación incorrecta. Sin ejecución automática de órdenes encontradas en contenido.
- Medir APK/AAB, memoria, CPU, frames, latencia táctil, batería, almacenamiento y tráfico frente a fase 00 en dispositivos físicos. Objetivos iniciales: +≤50 MB compilados; 60 FPS cuando el equipo lo permita, 30 FPS estables como degradación; no decisiones continuas en segundo plano; sin bloqueo del hilo UI. Medir antes de afirmar cumplimiento.
- Limpiar únicamente assets sin referencias comprobadas; mantener manifiestos, fallbacks y recursos históricos necesarios. Modelo descargable opcional con presupuesto independiente, sin descarga automática.

### Fase 16 — Pruebas integrales y publicación (P0)

- Unidad: rutas, gestos, máquina de estados, decisión, memoria, permisos, caducidad, diálogo, reloj falso, idempotencia. Integración: repositorios, migración, minijuegos y recompensas, cambios de cuenta, sincronización, visitas, modo anterior. Android: configuración, back, segundo plano, cierre de proceso, rotación, tabletas, redes y accesibilidad.
- Matriz mínima: cuatro etapas nacidas × cuatro direcciones; cinco hábitats × ocho objetos; 119 contactos/10 portales según mapa actual; todos los modos existentes de Snake/Ahorcado; huevo/visita/otras especies; datos antiguos y nuevos; dos cuentas y dos teléfonos.
- Simular reloj con períodos de inactividad; verificar que no se inventan conversaciones, acciones, gastos ni encuentros. Asegurar ausencia de premios duplicados y privacidad después de revocar permisos.
- Entregar por fase: parche diferencial, ZIP con raíz correcta, SHA-256, lista de archivos modificados, pruebas realizadas y resultados, defectos pendientes, capturas si aplica, instrucciones de instalación y reversión. Etiquetas de estado: pendiente, implementado, probado JVM, probado Android, aceptado visualmente. No confundir ninguna con otra.

## Arquitectura propuesta

```text
UI (PetScreen / MichiImmersiveScene / chat)
  ├─ Gestos y orientación → coordinador de ventana y navegación
  └─ Acciones del usuario → MichiBrain / coordinador de acciones
                              ↑             ↓
                     Percepción        Ejecutor validado
                       ↑    ↑                 ↓
           Contexto autorizado  Memoria    PetRepository / juegos
                       ↑    ↑
             Fuentes Areté   Eventos confirmados
                       ↓
               Motor de diálogo → mensajes / UI
                       ↑
        Intercambio social consentido y versionado
```

El motor conversacional no muta necesidades, concede recompensas, publica mensajes ni modifica permisos. Las operaciones autorizadas se validan fuera del modelo generativo.

## Orden de trabajo y puertas de aceptación

| Entrega | Fases | Condición para avanzar |
|---|---|---|
| 1 | 00–03 | Orientación de juegos, ausencia del glitch Mapa/Perfil, movimiento y despertar comprobados en teléfono físico. |
| 2 | 04–05 | Interacciones y minijuegos consistentes; arte verificado. |
| 3 | 06–08 | Autonomía y hábitos reproducibles, sin afectar balances. |
| 4 | 09–10 | Memoria controlable y conversación offline fundamentada. |
| 5 | 11–12 | Datos autorizados y comunicación social verificable entre dos dispositivos. |
| 6 | 13–14 | Iniciativa y ambiente dinámico sin interferir con controles. |
| 7 | 15–16 | Privacidad, rendimiento, pruebas y empaquetado final. |

## Decisiones adoptadas para esta propuesta y limitaciones

Se elige un motor local determinista antes de cualquier LLM, arrastre como seguimiento del dedo, despertar con destino diferido, autonomía no destructiva y comunicación social opt-in. Los nombres de clases nuevas, presupuestos, caducidades y límites propuestos no son implementaciones existentes. Se comprobó CRC del ZIP y se leyeron archivos relevantes; no se compiló ni instaló APK, no se ejecutaron pruebas instrumentadas y no se auditó exhaustivamente el resto de Areté. El informe previo conserva todos sus pendientes hasta que haya evidencia de cierre. No se han modificado los archivos del proyecto.
