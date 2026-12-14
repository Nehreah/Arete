# Aréte — Plan maestro de rediseño y control de Michi

**Versión 1.0 · 13 de diciembre de 2026 · Plan de implementación**

## 1. Objetivo y alcance

Convertir Aréte en una aplicación social de estética RPG pixel art, fiel a las referencias aprobadas: escenas nocturnas moradas, fondos lavanda, Michi tecnológico, ilustraciones temáticas, controles modernos y navegación inferior de cuatro destinos. Integrar dos cambios funcionales delimitados: gatos pixel art con colores individuales en el mapa y control de Michi mediante joystick invisible en todo el escenario de su hábitat.

Se conserva el funcionamiento de la aplicación. No reescribir comunicaciones, cifrado, almacenamiento, identidad, sincronización, progresión de la mascota ni reglas de los juegos. No utilizar imágenes de pantalla como UI; las capturas son guías visuales, no contratos de interacción. No implementar automáticamente características ficticias de los mockups (edificios, nombres, distancias, estados o acciones no existentes).

**Entregables:** sistema de diseño, catálogo de recursos originales/reutilizados, navegación renovada, migración de pantallas, controlador de movimiento, paletas del mapa, pruebas y comparación visual antes/después.

## 2. Auditoría del repositorio y base verificable

Fuente: `Arete-main (2).zip`, raíz `Arete-main/`. Se inspeccionó el archivo ZIP y se identificaron 796 archivos Kotlin. Las rutas siguientes son relativas a `app/src/main/java/com/renea/arete_social/`, salvo indicación contraria.

| Archivo o recurso existente | Hallazgo | Acción |
|---|---|---|
| `gui/theme/Theme.kt`, `Color.kt`, `Type.kt`, `Dimens.kt`, `CicloDia.kt` | Tema Material 3, colores, modos claro/oscuro y ciclo ambiental | Ampliar los tokens sin duplicar la infraestructura |
| `gui/navigation/AreteBottomBar.kt` | Recorre `TabNavegacion.values()` | Mostrar cuatro destinos mediante una lista explícita |
| `gui/mapa/MapaScreen.kt` | Pager de cinco páginas indexadas por ordinal; lógica de historial, juego y orientación | Desacoplar visibilidad de navegación y destino interno |
| `gui/mapa/MimiMapaSprite.kt` | Canvas geométrico, seis colores por hash, animación de patas y cola | Sustituir por sprites con recoloración selectiva |
| `gui/mapa/CapaMimisMapa.kt` | Tamaño actual 34 dp, varios usos del sprite, simulación y amigo GPS | Compartir renderer y resolver identidad/paleta en la capa |
| `gui/tamagotchi/HabitatTouchGestures.kt` | Arrastre notificado por cambios de posición, cancelación multitáctil y `finally` | Mantener semántica de cancelación; emitir vector y estado de pulsación |
| `gui/tamagotchi/HabitatTouchPolicy.kt` | `HabitatDragTargets` limita destinos a 70 ms; `HabitatRouteCursor` sigue rutas | Retirar selección de destinos del control manual, conservar utilidades donde sean necesarias |
| `gui/tamagotchi/HabitatNavigation.kt` | Rejilla de colisiones, rutas cardinales y cámara | Añadir coordenadas continuas y colisión sobre la rejilla existente |
| `gui/tamagotchi/PixelHabitatBackground.kt` | Pasos animados de 140 ms, acciones, autonomía y estados de despertar | Separar controlador manual de ruta automática y render |
| `gui/tamagotchi/PetScreen.kt` | Mascota, juegos, cuidados y dock | Mantener superficies, controles y transiciones |
| `app/src/main/res/drawable-nodpi/` | Sprites Michi adulto idle y walk en cuatro direcciones; otros estados disponibles | Reutilizar originales, no redibujar sin necesidad |
| `app/src/main/assets/michi/` | Recursos del hábitat | Inventariar mapas, objetos, colisiones y manifiestos antes de cambiar |

No se ha ejecutado Gradle ni modificado el código. Los nombres de archivos nuevos, presupuestos y parámetros de este documento son propuestas, no resultados de pruebas.

## 3. Dirección artística

| Token | Claro | Oscuro |
|---|---|---|
| Fondo | `#F6F0FC` | `#171129` |
| Superficie | `#FFFAFF` | `#281D40` |
| Texto principal | `#29154F` | `#F0E7FA` |
| Primario | `#6D28D9` | `#C3A1FF` |
| Selección | `#DEC3FA` | `#54347D` |
| Contorno decorativo | `#B58ADF` | `#9873CE` |
| Energía de Michi | `#49DDF2` | `#49DDF2` |
| Luz de escenario | `#FFE6A0` | `#FFE6A0` |

- Texto sans serif redondeado, inicialmente reutilizando las fuentes disponibles. Tipografía de lectura opcional para cuentos y cartas; no pixelar textos de uso funcional.
- Retícula de 4 dp, márgenes habituales 16 dp, espacios 8–16 dp, tarjetas con radio 16–24 dp. Táctiles de al menos 48 dp; los iconos pueden ser menores dentro de su zona táctil.
- Bordes pixelados en tarjetas destacadas y paneles, no en cada elemento. Sombras ligeras y separaciones claras.
- Michi mantiene ojos, patrón facial, zonas blancas, silueta y detalles cian del diseño original. El color de piel/pelaje de los gatos de mapa es una variación deliberada, no un rediseño de su anatomía.
- Portadas con ilustración ambiental, texto real superpuesto y scrim de contraste. No ocultar portadas de usuario. Ciclo diurno/nocturno independiente de claro/oscuro. No forzar la noche como modo oscuro.
- Verificar contraste de texto (4,5:1 normal y 3:1 grande), escala de fuente hasta 200 %, navegación por lector de pantalla, movimiento reducido, idiomas y textos largos.

## 4. Sistema de diseño y arquitectura de presentación

Extender `gui/theme/`; crear `gui/designsystem/` únicamente para componentes realmente reutilizables. Mantener interfaces y ViewModels existentes; separar los datos y callbacks de la decoración.

| Componente propuesto | Uso |
|---|---|
| `AreteScaffold`, `AreteBottomBar` | Insets, navegación, contenido, teclado |
| `AreteHeader`, `AmbientHeader` | Encabezado simple y portada con capas |
| `AreteCard`, `PixelBorder` | Tarjetas y esquinas decorativas |
| `AreteButton`, `AreteIconButton` | Acciones principales, secundarias y destructivas |
| `AreteSegmentedControl`, `AreteTabs` | Pestañas y contadores |
| `AreteEmptyState`, `AreteStatus` | Vacío, carga, fallo, offline y permisos |
| `AreteTextField`, `AreteSearchField` | Entrada y búsqueda |
| `AreteBottomSheet`, `AreteDialog` | Paneles acoplados, modales, confirmaciones |
| `MichiSprite`, `PixelImage`, `AmbientBackground` | Sprites y fondos reutilizables |

Cada componente tendrá previews con claro/oscuro, estados habilitado/deshabilitado, texto largo y pantalla pequeña. Los estados semánticos (error, éxito, conexión, cifrado) deben conservar significado independiente del color. Evitar dependencias nuevas sin justificación.

## 5. Navegación y acceso a Michi

Barra inferior: **Perfil · Mapa · Parche · Chat**. El icono de Mascota desaparece de esa barra, no del sistema de destinos. En el mapa, el acceso principal a Michi será el rostro pixel art superior izquierdo con Aréte y ALPHA; mantener un acceso consistente en otras pantallas principales sin sustituir el avatar del usuario en sus publicaciones o perfil. El módulo Michi completo se abre desde ese acceso. Mantener el dock de cuidados acoplado abajo.

Implementar una colección de destinos visibles explícita, conservar `MASCOTA` interno y adaptar la selección de la barra. Cuando Michi esté abierto no simular que otra pestaña está seleccionada. Auditar `ordinal`, `values()`, índices del pager, historial, gestos horizontales, orientación de juegos, retorno, enlaces internos y notificaciones. No eliminar la página del pager sin migrar sus referencias. El gesto de caminar jamás debe activar un cambio de pestaña.

## 6. Migración por pantallas

| Área | Diseño y tareas | Condición de aceptación |
|---|---|---|
| Perfil/Bitácora | `PerfilScreen.kt`, `CabeceraSocialPerfil.kt`, `PublicacionesPerfilComponents.kt`: azotea, avatar real, selector de visibilidad, pestañas superpuestas, editor y notas | Publicar, editar, reaccionar y caducidad sin cambios |
| Amigos y solicitudes | `TarjetasSocialPerfil.kt`: tarjetas compactas, avatar, mensaje, video, eliminar/aceptar | Acciones reales, confirmaciones y estados correctos |
| Cartas, mensajes y librería | Sobres, libro abierto, cuentos/poemarios, formularios y lectura | Conservar PDF, enlaces, edición y estados de conexión existentes |
| Perfil público | `PerfilPublicoScreen.kt`: portada, amistad, acciones sociales, bloqueo y reporte | No ocultar seguridad, privacidad ni procedencia Bluetooth |
| Parche | `ComunidadesScreen.kt`, `MuralesScreen.kt`: portada de campus y cuatro pestañas | Mismo encabezado en todas las pestañas, sin duplicar recursos |
| Comunidades | Ilustración de gatos reunidos y caja; detalle y creación | Membresía, roles y liderazgo intactos |
| Eventos | Ilustraciones de calendario; detalle, creación, lista | Fechas, asistencia, ubicación y chat existentes |
| Salas | Ilustración de puerta/conversación; general, regional y propias | Entrar, crear y abandonar según permisos existentes |
| Murales | Tablón, libro abierto, tarjetas de espacios y publicaciones | Selección y publicación según acceso real |
| Chat | `ChatScreen.kt`, `ItemsListaChat.kt`: Activos, Amigos, Cercanos, búsqueda y filtros | Estado vacío solo cuando no haya resultados; sin botón Agregar amigo en el estado vacío de Chat Amigos |
| Conversación | `BurbujaMensaje.kt`, `BarraEntradaMensaje.kt`: burbujas y compositor; gato asomado opcional | E2EE/PTT/entrega reales; adjuntos, scroll y teclado correctos |
| Mapa | `ContenidoRadar.kt`, `ControlesNavegacionMapa.kt`, `CapaMimisMapa.kt`: colores, marcadores, controles y panel inferior | Cartografía funcional, atribución, permisos y acciones intactos |
| Michi | `PetScreen.kt`, hábitat, cuidados, progreso, inventario y juegos | Control invisible, dock inferior, continuidad de partida y orientación |
| Resto de app | Bienvenida, registro, login, ajustes, diálogos, videollamadas, lugares, errores y permisos | Ninguna pantalla queda con el tema anterior sin justificación |

No añadir textos o estados de los mockups como si fueran datos reales. No mostrar mensajes vacíos simultáneamente con listas no vacías. Mantener acceso a las acciones actuales aun si no aparecen en el ejemplo.

## 7. Mapa: gatos de colores y animaciones

### 7.1 Renderer y assets originales

Los recursos `michi_adult_idle_{east,north,south,west}.png` y `michi_adult_walk_{east,north,south,west}_{00..03}.png` son la base inicial (20 imágenes). Reutilizar también los sets de otras etapas si esa etapa ya está disponible en datos; si no, usar el adulto como avatar genérico, sin inventar información del perfil.

Crear `MichiMapSprite`, `MichiMapPalette`, `MichiMapPaletteResolver` y una caché de fotogramas. Mantener temporalmente la interfaz de `MimiMapaSprite` o adaptarla con pruebas. Revisar los cinco puntos de uso de `MimiMapaSprite` en `CapaMimisMapa.kt`, incluidos paneles y diálogos. Renderizar PNG sin suavizado; conservar un anclaje en las patas. Probar 34, 40 y 48 dp según zoom y densidad; el tamaño final será el menor que preserve legibilidad y selección.

### 7.2 Paletas individuales

| Paleta | Base | Paleta | Base |
|---|---|---|---|
| Amatista | `#7950BD` | Zafiro | `#3875CF` |
| Esmeralda | `#329878` | Rubí | `#C94B65` |
| Ámbar | `#E3A044` | Obsidiana | `#44435B` |
| Perla | `#C9C5DA` | Turquesa | `#2BBDC1` |
| Rosa | `#CB70AB` | Índigo | `#454AA5` |
| Cobre | `#B57651` | Lavanda | `#AB8AD7` |

No aplicar un tinte global. Crear máscaras de pelaje y una tabla de sombras, medios y luces por paleta; preservar alpha, contorno, zonas blancas, ojos, nariz y detalles tecnológicos. Verificar todos los frames, no solo el reposo. Usar nombres de usuario, selección y patrones secundarios para distinguir personas sin depender del color.

Asignar paleta determinista por identificador estable disponible (`usuarioId` si es apropiado y estable en el flujo, de lo contrario el ID existente), sin divulgar IDs ni añadir seguimiento. Reserva de paletas por grupo visible: conservar la asignación mientras el gato siga visible, elegir otro color libre si hay colisión y mantener ese color también en el panel. Si hay más gatos que colores, añadir variantes de patrón y contorno; no prometer colores perceptualmente únicos para una multitud ilimitada. No recalcular colores en cada frame. La asignación local por colisiones puede diferir entre dispositivos; no requiere modificar protocolos de red.

### 7.3 Movimiento y cartografía

Derivar orientación de la variación de posición visual, con histéresis para evitar parpadeos entre direcciones. Animar en función de velocidad real del sprite o de la simulación existente. Si está quieto, usar idle; evitar que un indicador GPS estacionario camine indefinidamente. Un reloj compartido y desfases por gato, no una animación pesada por marcador. Pausar fuera de pantalla; limitar caché y agrupar marcadores cuando sea necesario.

Conservar OSMDroid, filtros de teselas existentes, atribución, precisión, permisos, selección, acercamiento y zoom. La maqueta de campus pixel art es una dirección estética; no sustituir cartografía real por edificios dibujados ni presentar posiciones simuladas como coordenadas exactas. Los gatos de proximidad son representaciones visuales según el modelo actual. No ampliar la visibilidad de ubicación, mostrar distancias exactas no autorizadas ni añadir un historial de trayectorias.

## 8. Hábitat: joystick invisible dinámico

**Requisito central:** apoyar el dedo en cualquier parte libre del escenario, deslizarlo y mantenerlo desplazado debe producir movimiento continuo en esa dirección. El gato no persigue la posición del dedo ni un destino por celdas. No hay joystick visible ni obligación de tocar al personaje. El origen se crea en cada nuevo contacto, permanece fijo durante ese gesto y desaparece al levantar el dedo.

### 8.1 Contrato de entrada

| Gesto | Resultado |
|---|---|
| Contacto inicial en escenario | Capturar ID y origen en coordenadas de pantalla; velocidad cero |
| Desplazamiento fuera de zona muerta | Activar control manual; cancelar acercamiento/ruta pendiente |
| Dedo quieto pero desplazado | Mantener dirección y velocidad cada frame |
| Cambio de vector | Cambiar dirección sin reiniciar la ruta ni teletransportarse |
| Regreso al origen | Velocidad cero; no producir toque al soltar |
| Soltar/cancelar/segundo dedo | Detener inmediatamente, liberar propietario y limpiar vector |
| Toque breve a objeto o Michi | Mantener acción contextual existente |
| Toque breve al suelo | No caminar automáticamente |
| Botones, dock, diálogos | Consumir su gesto; no activar joystick |

Un arrastre que nace sobre un objeto no interactivo del escenario puede pasar a joystick al superar el umbral si la interacción contextual no ha reclamado el gesto. Resolver esta política mediante pruebas; las zonas interactivas y los cuidados tienen prioridad. Las acciones de dormir/despertar, transiciones de puerta y actividades bloqueantes deben respetar sus reglas actuales; no interrumpir transacciones persistentes.

### 8.2 Vector y simulación

- Origen y posición en el mismo espacio de coordenadas, independientes de la cámara. Convertir dp a px con densidad; dead zone inicial 8 dp, radio de saturación 48 dp. Ajustar con pruebas.
- `d = current - origin`; `r = length(d)`; si `r <= deadZone`, velocidad cero. En otro caso `strength = clamp((r - deadZone)/(maxRadius - deadZone), 0, 1)` y `velocity = normalize(d) * strength * maxSpeed`.
- Dirección física continua, con ocho direcciones principales y cuatro orientaciones gráficas existentes. En diagonales, orientar por componente dominante con histéresis; no multiplicar velocidad por raíz de dos. Probar velocidad máxima de 3–5 celdas/s como hipótesis inicial, sin fijarla hasta probar.
- Integrar posición en unidades del mundo con reloj monotónico (`withFrameNanos` o equivalente). Limitar delta tras pausa (p. ej. 50 ms) y subdividir pasos para evitar atravesar obstáculos. Sin bucles activos cuando no hay movimiento ni animación necesaria.
- Respetar rejilla de colisión con una huella pequeña centrada en las patas, no el rectángulo transparente del sprite. Validar límites y esquinas; resolver ejes por separado para deslizar junto a muebles sin cruzarlos. Mantener la última posición válida.
- La cámara sigue posición continua mediante zona muerta y suavizado, sin alterar origen del joystick. Reutilizar `HabitatCamera` y limitar a bordes; render y hit-test deben compartir transformación inversa.

### 8.3 Integración y autoridad de movimiento

Crear clases puras testeables `InvisibleJoystick`, `MichiMovementController`, `MichiCollisionResolver` y adaptadores de entrada/cámara/animación. Extender `HabitatNavigation` sin retirar su API cardinal. Reemplazar únicamente el uso manual de `HabitatDragTargets` y los objetivos por celda en `PixelHabitatBackground`.

Autoridad exclusiva: `IDLE`, `MANUAL`, `AUTONOMOUS`, `INTERACTION`, `TRANSITION` (nombres orientativos). El manual cancela ruta pendiente cuando sea permitido. La autonomía no compite con el joystick mientras el dedo esté activo; al soltar, aplicar una pausa de autonomía configurable para que el gato no salga corriendo solo. No forzar un snap a celda al soltar. Para las rutas existentes, derivar una celda válida desde posición continua, evitando saltos visibles. Persistir posición respetando el formato existente; si se requiere migración, documentarla y probarla antes de cambiar datos. No escribir a disco por frame.

### 8.4 Animaciones y pruebas específicas

Usar walk/idle de cada etapa, ritmo ligado al desplazamiento efectivo, no a la intensidad cuando hay colisión. Mantener orientación al parar. Anclar sombra y profundidad a las patas; el sprite pasa por delante/detrás de muebles según su posición. No animar pasos si está bloqueado. Cancelar control al cambiar de habitación, abrir diálogo, iniciar juego, rotar, perder foco o salir de la pantalla.

Pruebas: dedo inmóvil desplazado durante 5 s; regreso al origen; arrastres desde cuatro esquinas; ocho direcciones; diagonal a misma velocidad; pared y esquina; transición entre habitaciones; doble toque/segundo dedo; botón en dock; sueño y cuidados; rotación y background; autonomía; 30/60/120 Hz con desplazamiento equivalente. Validar que al soltar no se acepte un destino residual y que no se cambie pestaña.

## 9. Catálogo de producción gráfica

Los siguientes IDs son propuestas. Cada pieza se aprueba antes de generar variantes. Las ilustraciones no se incluyen aún como recursos listos para producción.

| Grupo | Inventario inicial | Entrega |
|---|---|---|
| Escenarios | `ui_rooftop_day/night`, `ui_campus_day/night`, `ui_skyline`, `ui_atmosphere` | Capas base, cielo, edificios, vegetación; día/noche con composición común |
| Michi | `ui_michi_head`, `sit`, `back`, `peek`, `paw_tail`, `sleep`, variantes necesarias | PNG alpha individual; reutilizar sprite original cuando sea suficiente |
| Perfil | `ui_book_open`, `ui_letter`, `ui_diary`, `ui_friend` | Objeto independiente o ilustración específica |
| Parche | `ui_group_cats`, `ui_group_calendar`, `ui_room_door`, `ui_noticeboard`, `ui_empty_community`, `ui_empty_event`, `ui_empty_room`, `ui_empty_wall` | Composiciones de cabecera y vacío, sin texto |
| Chat | `ui_chat_laptop`, `ui_chat_books`, `ui_chat_radar`, `ui_chat_peek`, `ui_chat_tail` | Una identidad de Michi, recursos reutilizables |
| Mapa | Máscaras/recolor de sprites, marcadores de categorías, sombra, selección | Sin duplicar cada PNG para cada usuario |
| Decoración | Estrellas, esquinas, huellas, nubes, brillos | Piezas separadas con alpha |
| Autenticación | Portada, bienvenida, ilustraciones de estado | Reutilizar escenarios y objetos |

Presupuesto provisional: hasta unas 82 piezas nuevas base si fuera necesario, no una cuota de generación. Reducir mediante reutilización; no regenerar cientos de assets del hábitat ni de los videojuegos. Primero una portada de Perfil, una de Parche y un set mínimo de Michi; aprobar apariencia, luego producir el resto.

### Especificación de archivos y QA gráfico

- Sprite de mapa: base original 64 × 64 (verificar dimensiones por set); avatar de interfaz 64–128 px; poses 128 × 128; ilustraciones 256 × 192 o mayor según uso; portada 640 × 360 o mayor según recorte, con zona segura central. PNG alpha para pixel art; WebP sin pérdida para fondos cuando convenga. No interpolar sprites.
- Nombres snake_case, ID semántico, versión, origen, dimensiones, anclaje, paleta, orden de capa, estado de revisión y licencia/procedencia en `docs/design/assets_manifest.json` propuesto. Cada pieza aislada, sin texto, sin fondo involuntario, sin otros assets incrustados ni bordes de recorte. No cortar cola, orejas, pies ni sombra.
- Revisar a resolución nativa, escala 2x/3x, fondo claro/oscuro y en dispositivo. Los frames deben mantener mismo canvas y anclaje, sin cambios de silueta no intencionales. Para recoloración, comprobar alpha idéntico y regiones protegidas sin cambios.
- Reutilizar recursos de `assets/michi`, `assets/miausnake`, `assets/ahorcado`; no cambiar lógica de juegos por razones decorativas. Auditar la unión de segmentos y la animación de bugs solo si se detectan problemas en el módulo correspondiente.

## 10. Fases ejecutables y puertas de aprobación

| Fase | Trabajo | Salida comprobable |
|---|---|---|
| 0 — Línea base | Rama de trabajo, inventario, capturas originales, pruebas existentes, métricas y copia de referencia | Informe de baseline y lista de pantallas/recursos |
| 1 — Diseño | Tokens, portada Perfil/Parche, avatar, catálogo y prototipo estático | Una pantalla piloto y sprite original aprobado |
| 2 — Componentes | Tema, tarjetas, botones, tabs, estados, diálogos, previews | Pruebas visuales de componentes en ambos temas |
| 3 — Navegación | Cuatro destinos visibles y acceso a Michi, historial/orientación | Todas las rutas actuales pasan regresión |
| 4 — Perfil | Bitácora, amigos, cartas, librería, perfil público | Comparativa de capturas y acciones funcionales |
| 5 — Parche | Comunidades, eventos, salas, murales y detalles | Cuatro pestañas consistentes, reglas intactas |
| 6 — Chat | Listas, conversación, compositor, adjuntos y estados | Pruebas de teclado, E2EE, BLE/Wi-Fi y PTT |
| 7 — Mapa | Recolor, renderer, animación, panel acoplado, filtros | Pruebas de colores, posición, permisos y FPS |
| 8 — Joystick | Control puro, colisiones, autoridad, cámara, animación e integración | Suite de movimiento y pruebas táctiles en dispositivo |
| 9 — Michi y restantes | Dock, juegos, autenticación, ajustes, lugares, llamadas | Sin pérdida de funcionalidades ni pantallas antiguas |
| 10 — QA final | Accesibilidad, consumo, rendimiento, compilación, regresión y release | Evidencias, informe de fallos, APK de prueba si procede |

Fase 8 puede desarrollarse en paralelo tras la línea base y la definición de navegación, pero integrarse después de estabilizar gestos. Hacer commits pequeños por componente, activar migraciones solo al validar. No mezclar una reestructuración general de backend con este trabajo. No borrar recursos antiguos hasta comprobar referencias estáticas y dinámicas.

## 11. Verificación, rendimiento y entrega

Ejecutar desde la raíz (según entorno y variantes reales): `./gradlew :app:testDebugUnitTest`, `./gradlew :app:assembleDebug`, `./gradlew :app:lintDebug` y, con emulador/dispositivo preparado, `./gradlew :app:connectedDebugAndroidTest`. Si una tarea no existe o falla por SDK/JDK/dependencias, registrar el error real, sin declarar éxito.

Extender pruebas existentes: `HabitatTouchPolicyTest`, `HabitatNavigationRegressionTest`, `HabitatAutonomyTest`, `HabitatImmersiveCameraTest`, `HabitatWakeSequenceTest`, `MichiOrientationPolicyTest`, `SelectorMimisVisiblesTest`, `SimulacionMimisTest`, `ResolutorCicloDiaTest`. Añadir pruebas unitarias para vector, colisión, asignación determinista, conflictos de paletas, conservación de canales de color y cancelación; pruebas de UI de navegación y gestos. Confirmar que las pruebas se ejecutan, no solo que compilan.

Objetivos provisionales: 60 FPS en dispositivo de referencia cuando sea viable, sin regresión significativa frente al baseline; tamaño adicional de assets objetivo 4,5 MB comprimidos (medir APK, no inferirlo del ZIP); ausencia de nuevas escrituras por frame o solicitudes de red; detener animaciones fuera de vista. Medir CPU, memoria, jank, batería y tiempo de inicio en dispositivos reales. No habilitar minificación o reducción de recursos sin validar reflection y carga dinámica de sprites.

### Lista de aceptación final

- [ ] Coincidencia visual con referencias: colores, portadas, proporciones, tipografía y Michi.
- [ ] Cuatro destinos inferiores; acceso a Michi y juegos intacto; dock acoplado.
- [ ] Mapa con sprites originales, colores diferenciados y coherencia entre marcador y panel.
- [ ] Joystick invisible con origen libre, dirección continua y parada inmediata.
- [ ] Colisiones, cámara, autonomía, cuidados y persistencia sin regresiones.
- [ ] Claro/oscuro y día/noche, accesibilidad y escalado de fuente.
- [ ] Estados de carga/vacío/error/offline coherentes con datos reales.
- [ ] BLE, Wi-Fi, cifrado, permisos, privacidad y atribución cartográfica preservados.
- [ ] Assets verificados, sin recortes ni duplicados innecesarios; licencias documentadas.
- [ ] Build, pruebas y métricas registradas; cambios revisables y reversibles.

## 12. Primer paquete de trabajo

Crear rama `redesign/pixel-ui` (nombre propuesto) a partir del estado entregado; registrar baseline; inventariar colores, componentes y assets reales; implementar tokens y una pantalla piloto de Perfil sin alterar ViewModels; definir la API pura del joystick y las pruebas de mantener dedo desplazado/soltar. El primer resultado gráfico se aprueba antes de migrar todas las pantallas. No modificar directamente la rama principal ni publicar una versión sin validación.

**Decisiones abiertas:** fuente definitiva, tamaño de marcadores, colores exactos, velocidad del joystick, alcance visual de la cámara y presupuesto final. Todas se validarán con pruebas y revisión gráfica. Este documento es el plan consolidado, no una implementación ya ejecutada.
