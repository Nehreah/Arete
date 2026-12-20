# Plan de implementación visual — Aréte y Michi
**Versión 3.0 final · Plan integral por fases · 20 de diciembre de 2026**

## 1. Objetivo y alcance

Transformar TODAS las pantallas de Aréte para acercarlas a las cinco referencias visuales aportadas: un HUD inmersivo y compacto para Michi, y una aplicación social nocturna, negra con destellos rojo neón y un acento secundario personalizable (violeta por defecto). El rebranding incluye pantallas principales, secundarias, diálogos, modales, componentes internos, estados vacíos/carga/error y accesos que no se muestran en las capturas. No se limita a la barra de navegación ni a cinco pantallas. La barra de navegación inferior deberá ser más baja y visualmente ligera que la actual, con iconos más pequeños sin reducir la superficie de interacción.

**Regla contractual de alcance (no negociable): exclusivamente presentación visual; las funciones que ya están bien hechas no se tocan.** Se admite como única ampliación la preferencia local de apariencia solicitada, aislada de toda lógica funcional de la aplicación.

| Permitido | Prohibido, incluso si aparece en un archivo de GUI |
|---|---|
| Colores, pinceles, contornos, iluminación, fondos, iconografía, tipografía, espaciado, formas y organización/adaptación visual de componentes ya existentes. | Modificar cualquier función de envío/recepción/sincronización de mensajes, chats, salas, llamadas, voz/video, tráfico de red, descubrimiento/proximidad BLE/Wi-Fi, conexiones mesh, reintentos, notificaciones, identidad, cifrado, almacenamiento o transporte. |
| Reordenar únicamente la composición visual manteniendo exactamente los callbacks, parámetros, habilitaciones, estado y navegación existentes. | Refactorizar, reescribir, mover o sustituir eventos de negocio, efectos de lifecycle, corrutinas, timers, listeners, suscripciones, estados internos, ViewModels, repositorios, casos de uso, datos, modelos, validaciones, autenticación, permisos o reglas de Michi. |
| Extraer composables de presentación sin estado funcional ni dependencias de IO, que reciben datos y acciones existentes; aplicar semántica accesible de UI. | Cambiar proveedores de mapas, SDK, políticas de descarga/caché, posición, movimiento, geometría, reglas de visibilidad, minijuegos, premios, orientación o historial de navegación. |
| Añadir un selector de acento secundario y persistencia exclusiva de esta opción visual en almacenamiento local separado. | Cambiar preferencias de sesión o perfil existentes, enviar el tema por red, guardarlo en modelos de usuario o utilizarlo como condición de habilitación para acciones. |

No se debe modificar ningún módulo de comunicación, negocio ni infraestructura. Que un archivo como ChatScreen o LlamadaVideoScreen sea parte de gui/ no autoriza a tocar sus bloques funcionales: limitar el diff a presentación. Si un defecto previo o dependencia obliga a tocar lógica protegida, detener esa parte, documentarla y solicitar autorización; no "aprovechar" para corregirla. Tampoco se permiten módulos o dependencias nuevos de comunicación.

**Fuentes revisadas:** archivo `gui.tar.gz` (153 archivos Kotlin; paquete `com.renea.arete_social.gui`) y las cinco imágenes de referencia: hábitat, mapa, Parche, perfil y chat. Todas las rutas de código de este documento son relativas a `gui/`. Los nombres de archivos nuevos son sugerencias, no archivos existentes.

**Limitación de la revisión:** el paquete contiene la capa GUI, no el proyecto Android completo, Gradle, módulos feature/domain, pruebas ni los recursos `res/` y `assets/` referenciados. No se compiló ni ejecutó la aplicación. La primera etapa debe completar estas comprobaciones en el repositorio real. No se modificó el archivo original.

## 2. Diagnóstico técnico y decisión de arquitectura

| Hallazgo en el código actual | Consecuencia visual | Decisión |
|---|---|---|
| `theme/PixelUiArt.kt`: `PixelUiTokens.DarkBackground = #171129`, superficie #281D40, acento principal #C3A1FF. `Color.kt` y `Theme.kt` consumen estos tokens. | Predominancia violeta en toda la app, poca separación entre fondo y tarjetas. | Fondo casi negro fijo, rojo neón fijo para selección/acciones y profundidad del color secundario configurable (violeta inicial). |
| `theme/RadarPalette.kt`, `RadarComponents.kt` y `ComponentesSociales.kt` contienen componentes compartidos; existen nombres heredados como `verde` que representan el acento de marca. | Distintos componentes pueden quedar incoherentes si se recolorean manualmente, o cambiar significado por error. | Unificar roles semánticos y migrar componentes reutilizables. No convertir estados de éxito/visibilidad en rojo por simple sustitución de color. |
| `navigation/AreteBottomBar.kt` muestra cuatro destinos; su fila declara `heightIn(min = 68.dp)`, las pestañas `heightIn(min = 56.dp)` y `BottomBarIcon` usa 24 dp. La enumeración `TabNavegacion` contiene cinco destinos: PERFIL, MASCOTA, MAPA, COMUNIDAD y CHAT. `MapaScreen.kt` usa sus ordinales en el pager. | La barra ocupa más espacio vertical del deseado y los iconos son relativamente grandes. | Cápsula flotante compacta (56–60 dp, iconos 18–20 dp), selección iluminada y objetivos táctiles de al menos 48 dp; sin modificar enumeración, orden, ordinales ni historial. |
| `tamagotchi/MichiImmersiveScene.kt` implementa actualmente un HUD superior de ancho completo, sin retrato, y otro panel inferior de ancho completo. Tiene seis indicadores y menús funcionales. | Se tapa más paisaje, jerarquía débil y poco protagonismo de Michi. | Extraer exclusivamente el HUD visual y dividirlo en paneles por esquinas. Conservar acciones, condiciones y estado donde se encuentran. |
| `mapa/osm/ProveedorTeselas.kt` define filtros de teselas ráster para cuatro combinaciones tema/ciclo. `EstiloMapaFactory.kt` solo resuelve el tema. | El mapa se aproxima a una cartografía gris; no se puede estilizar cada clase de vía desde una paleta Compose. | Ajustar únicamente filtro visual existente y UI. No cambiar proveedor ni motor; registrar las diferencias que el ráster impide reproducir. |
| Perfil, Chat y Parche ya incluyen iconos propios, estados vacíos pixel art, pestañas y componentes ilustrados. | No es necesario rediseñar sus flujos ni importar imágenes completas de las referencias. | Reutilizar arte y composición existentes y transformar estilos, dimensiones y fondos. |

**Arquitectura propuesta:** un sistema de diseño Aréte Nocturno con un núcleo invariable (negro, rojo neón, texto y estados semánticos) y acento secundario intercambiable, aplicado a todo el chrome visual de la app. Violeta es la opción original; el usuario podrá elegir magenta, azul, rosa, turquesa, entre otras paletas predefinidas. El HUD de Michi comparte el acento para superficies/bordes/botones/XP, conservando su composición, el arte original del hábitat, colores de necesidades, personaje y efectos funcionales. Una única fuente de verdad para cada rol visual. Los componentes reciben estado y callbacks, nunca duplican ViewModels ni repositorios.

Mantener `ModoTema.CLARO/OSCURO`, `PreferenciaTemaApp` y `LocalCicloDia` independientes del nuevo acento. Todas las nuevas variantes temáticas Aréte Nocturno comparten negro y rojo neón; cambiar el acento no cambia el modo claro/oscuro ni la hora ambiental. El selector claro/oscuro existente se conserva como opción independiente de compatibilidad para no perder una función; no hay que sustituirlo, forzar otro valor ni sobrescribir preferencias de usuarios actuales. Si el producto decide retirar el modo claro o cambiar el modo inicial, requerirá decisión separada. El rebranding de todas las pantallas debe ser completo en el modo oscuro, y el modo claro existente debe seguir siendo legible y funcional.

## 3. Sistema visual propuesto

Los valores son puntos de partida para probar en dispositivo, no muestras exactas de las imágenes. La tabla muestra el tema violeta por defecto; los roles marcados como derivados cambian de matiz en las demás variantes manteniendo la superficie oscura. El negro y el rojo neón de marca no se parametrizan por el usuario.

| Rol | Color propuesto | Uso |
|---|---|---|
| Fondo principal social · fijo | #060509 | Base nocturna común a TODAS las variantes oscuras y todas las pantallas. |
| Superficie profunda · derivada | #110B1C | Negro con matiz del acento elegido; tarjetas, navegación, menús, paneles. |
| Superficie elevada · derivada | #1A1128 | Modales, campos, superficies diferenciadas sin aclarar el fondo principal. |
| Borde discreto · derivado | #39234C | Separaciones y contornos en reposo. |
| Rojo neón · fijo | #FF1757 | Borde activo, focos y detalle luminoso permanente. |
| Rojo de relleno · fijo | #C20C42 | Inicio de degradado de acciones principales; validar contraste del texto. |
| Acento secundario · variable | #7839C8 | Final de degradado, selección secundaria, acentos decorativos. |
| Texto principal · fijo | #F7F2FF | Títulos, contenido e iconos activos. |
| Texto secundario · derivado | #C2B0D5 | Descripciones, horarios, etiquetas; mantener contraste. |
| HUD Michi · derivado | #21132F con 82–92 % de opacidad | Cápsulas sobre el hábitat, no toda la escena. |
| XP Michi · derivado | #B477F0 | Progreso, botones y acentos del HUD. |

Mantener colores semánticos diferenciados para peligro, advertencia, éxito, proximidad real y cada necesidad de Michi. Rojo de selección no debe confundirse con error. Usar indicador de estado y etiqueta/icono, no solamente color.

**Geometría:** espaciados base 4/8/12/16/24 dp; píldoras con radio de 24–30 dp o CircleShape según altura; barra inferior compacta con radio de 20–24 dp (ver H3), selección interna con radio de 14–18 dp; tarjetas 20–24 dp; botones circulares de 48 dp táctiles como mínimo; bordes base de 1 dp y de 1,5–2 dp en selección. Tipografía de sistema: títulos 22–28 sp, tarjetas 16–18 sp, contenido 14–16 sp, secundarios 12–14 sp. HUD: nombre 16–18 sp, nivel/XP 11–13 sp, números 12–14 sp cuando haya espacio. Adaptar a escala de fuente, sin tamaño fijo que corte contenido.

**Neón con moderación:** degradado de borde rojo neón fijo al acento secundario elegido, destello localizado en una esquina, halo tenue alrededor de elementos seleccionados (dibujado por capas de baja opacidad, no halo grueso en todos los elementos). Fondos de tarjetas casi negros con suave gradiente. La legibilidad y la jerarquía prevalecen; botones no seleccionados conservarán contornos discretos. Evitar animaciones infinitas del brillo y fondos pesados.

**Motivos originales:** silueta del gato, estrellas, arcos y diagonales en baja opacidad alrededor de las esquinas, detrás del contenido, sin parecer controles. Reutilizar los recursos existentes `ui_michi_nav_face`, `ui_profile_*`, `ui_parche_*`, `ui_chat_*` y arte del hábitat, verificándolos en `res/`. Si es necesario, crear recursos originales adicionales (máscaras y pixel art sin texto, compatibles con densidad y escalado). No utilizar capturas de referencia como fondo interactivo, no rasterizar texto, nombres o datos.

### Componentes sugeridos (nuevos, abstraer una vez)

- `theme/AreteNeonTokens.kt`: roles fijos negro/rojo, roles derivados del acento, superficies, estados, bordes, glow, estilos claro/oscuro. Proveer tokens reactivos con CompositionLocal para roles no expresables por Material3.
- `theme/AreteAccentPreference.kt`: nueva preferencia local estrictamente visual para acento. Enum con IDs estables, lectura/escritura aislada y estado observable Compose; no tocar GestorSesionLocal, perfil ni comunicaciones.
- `theme/AreteAccentPicker.kt`: selector visual con miniatura de cada paleta, nombre, estado seleccionado, botón de restablecer violeta; reutilizable desde el único acceso solicitado en Ajustes de Perfil.
- `theme/AreteNeonComponents.kt`: `NeonSurface`, `NeonPrimaryButton`, `NeonIconButton`, `NeonSegmentedBar`, `NeonTab`, `NeonChip`, `NeonTextField`. Todos aceptan Modifier, estado enabled/selected/loading y callbacks según corresponda; semánticas y foco preservados.
- `theme/AreteNightBackground.kt`: fondo base y variantes decorativas Perfil, Parche, Chat, secundarias; sin capturar gestos ni cobrar lógica de navegación.
- `tamagotchi/MichiHud.kt`: presentación de HUD por regiones con modelo de datos inmutable y callbacks existentes. Paleta local, sin dependencias de VM, almacenamientos ni navegación.

Integrar los wrappers con `RadarCard`, `RadarButton`, `RadarOutlinedButton`, `RadarTextField`, `RadarChip`, `SelectorPildoras`, `BotonPildora`, `AvatarUsuario`, `AreteIllustratedEmptyState`. No es obligatorio sustituir cada composable Material: usar el esquema M3 para controles nativos y estados comunes.

## 4. Plan de implementación por fases (hitos H0–H7)

Cada fase se integra de forma incremental, con objetivos, tareas, archivos de referencia, invariantes y criterios de aceptación (gate de salida). Las fases H1a/H1b, H4a–c y H6a–k son subfases. El gate de salida exige compilación del proyecto completo en su entorno, estados funcionales equivalentes y revisión visual. Las ramas/commits son sugeridos. No arrancar una fase dependiente si falla la anterior.

| Fase | Objetivo principal |
|---|---|
| 0 (H0) | Inventario y línea base funcional; proteger comunicación y lógica. |
| 1 (H1a–b) | Sistema de diseño negro/rojo + acento local personalizable desde Ajustes. |
| 2 (H2) | HUD de Michi inmersivo, separado y reactivo. |
| 3 (H3) | Barra inferior flotante, compacta, con iconos pequeños. |
| 4 (H4a–c) | Rebranding de Perfil, Parche y Chat. |
| 5 (H5) | Rebranding del mapa actual sin cambiar servicios ni motor. |
| 6 (H6a–k) | Rebranding integral de todas las pantallas, diálogos y estados restantes. |
| 7 (H7) | Auditoría de diffs, regresión, accesibilidad, rendimiento y entrega. |

### H0 — Inventario y línea base (obligatorio)

**Tareas:** recuperar el proyecto Android completo, confirmar módulos, versión Android/Compose, recursos y assets existentes; ejecutar build y pruebas disponibles, guardar capturas propias de todas las pantallas y estados; identificar errores previos. Levantar una matriz con pantalla, evento, habilitación, destino, persistencia y estado de vuelta. Incluir pantallas secundarias, diálogos, flujos de error, permisos y sin conexión. Usar usuarios ficticios para capturas de prueba.

**Archivos guía:** `navigation/AreteNavHost.kt`, `Rutas.kt`, `PantallaProtegida.kt`, `mapa/MapaScreen.kt`, `PantallaSecundaria.kt`, `PantallaSecundariaHost.kt`, `tamagotchi/PetScreen.kt`, `MichiImmersiveScene.kt`, `theme/AreteDesignPreviews.kt`.

**Gate H0:** inventario de acciones y capturas base versionados; build y pruebas de línea base documentados; recursos faltantes identificados. No se adjudican errores anteriores al rediseño.

### H1a — Núcleo visual y componentes reutilizables (prioridad crítica)

**Archivos:** `theme/PixelUiArt.kt`, `Color.kt`, `Theme.kt`, `RadarPalette.kt`, `Dimens.kt`, `Type.kt`, `RadarComponents.kt`, `ComponentesSociales.kt`, `AreteDecorations.kt`, `AreteDesignPreviews.kt`, `DisenoConfig.kt`; nuevos archivos propuestos en §3.

**Tareas:**
1. Centralizar colores y roles. Mantener aliases compatibles y auditar usos explícitos de Color, especialmente `AntiredVerde/Ambar/Rojo`, `AntiredOnlineDot`, pines, alias `RadarGreen`, `Tab*Color` y nombres heredados `verde`. Separar colores de marca de estados funcionales.
2. Construir superficies, botones, pestañas, campos y decoraciones con borde degradado. Implementar dibujo reutilizable con caché de pinceles/paths dependientes del tamaño y recorte correcto (halo exterior antes del clip). No aplicar desenfoque sobre la pantalla completa.
3. Revisar contraste de texto/iconos y estados normal, enfocado, activo, presionado, deshabilitado y error. La selección debe conservar `selectableGroup`, `Role.Tab`, etiquetas y foco.
4. Extender previews claro/oscuro a 320/360/411 dp y escalas 1x, 1.3x, 2x. Aprovechar previews actuales de fuente al 200 %. Probar fondos de diálogos y barras de sistema.
5. Mantener el tema claro existente funcional; no cambiar su persistencia. La única nueva persistencia será la preferencia local de acento de H1b. Usar un flag adicional únicamente visual y temporal por hito si se necesita reversión; `DisenoConfig.NUEVO_DISENO` ya está en true y no constituye por sí solo una estrategia de rollback del nuevo aspecto.

**Gate H1a:** paleta y componentes aprobados por comparación con referencias; modo claro, contraste, disabled y escalado correctos; no se han tocado reglas de dominio. Diseñar desde el principio con roles fijos y acento variable; no consolidar violeta fijo para luego volver a migrar todos los componentes.

### H1b — Personalización de tema desde Ajustes de Perfil (prioridad crítica)

**Punto de entrada confirmado:** `auth/perfil/DialogoAjustesPerfil.kt`, en `SeccionAjustes.PERFIL` → `SeccionCardAjustes(titulo = "Apariencia")`. Actualmente contiene un switch de modo claro/oscuro que llama a `PreferenciaTemaApp.establecer`. Conservar ese bloque y sus callbacks sin modificarlos. Añadir debajo un elemento «Color del tema» o «Acento secundario» con muestra de la opción actual. No modificar las secciones de privacidad, Bluetooth, identidad ni guardado de perfil.

**Experiencia requerida:**
1. Perfil → Ajustes → Apariencia → Color del tema.
2. Mostrar muestras seleccionables con los nombres Violeta (original), Magenta, Azul eléctrico, Rosa y Turquesa. El negro y rojo neón se ven en todas.
3. Al elegir una variante, actualizar el chrome visual en todas las pantallas de forma inmediata en la misma instancia de la app, incluidas navegación, menús, selector, HUD de Michi, botones, tarjetas, formularios y diálogos abiertos. No recrear Activity, NavHost, ViewModel, pager, escena o sesión. El usuario vuelve al mismo lugar y conserva textos no enviados, scroll, composición de formularios, modales y estado del juego.
4. Guardar la elección exclusivamente en el dispositivo, independientemente de guardar cambios del perfil. Añadir «Restablecer violeta» para volver a la configuración original. Tras cerrar/abrir app y sin conexión debe conservarse el acento. No se envía, sube, sincroniza ni comparte la elección con otros usuarios ni cambia su perfil público.

Paletas iniciales propuestas (el rojo #FF1757, el negro #060509, el texto y colores semánticos no cambian):

| Tema | ID persistente sugerido | Acento saturado | Acento claro (icono/XP) | Superficie oscura derivada |
|---|---|---|---|---|
| Violeta (original) | violet | #7839C8 | #B477F0 | #110B1C |
| Magenta | magenta | #C329BD | #F18CDE | #190B1B |
| Azul eléctrico | electric_blue | #2866DB | #77AEFF | #0B101F |
| Rosa | pink | #B94E8C | #FFADD8 | #1A0D16 |
| Turquesa | teal | #128C9C | #6CE1DF | #09181B |

Los valores son candidatos a calibrar: cada paleta debe tener roles de superficie, borde de baja intensidad, acento luminoso, acento de relleno, texto legible y parada secundaria del degradado. No usar el acento saturado como fondo de texto sin verificar contraste. Evitar elegir un color a dedo para todos los roles. Dejar posibilidad de incorporar más variantes mediante una tabla de datos, sin crear nuevas funciones por pantalla. No añadir selector de color RGB arbitrario mientras no haya validación automática de contraste: las paletas curadas son la base.

**Contratos para implementación:**
- Sugerencia de tipo: `enum class AreteAccent(val storageId: String)`, con `VIOLET`, `MAGENTA`, `ELECTRIC_BLUE`, `PINK`, `TEAL`. No persistir ordinales. Tipo inmutable `AreteAccentColors` con roles definidos; función pura de paleta y fallback a VIOLET si ID ausente o desconocido.
- Nueva preferencia, p. ej. `AreteAccentPreference` en gui/theme, con namespace local exclusivo de apariencia (archivo de SharedPreferences privado de GUI, clave versionada `arete_ui_accent_v1`, o equivalente del proyecto disponible que NO interfiera con sesión/negocio). No modificar GestorSesionLocal ni esquemas de almacenamiento existentes; usar applicationContext sin conservar Activity. Un único estado observable inicializado al cargar la capa visual, sin IO por frame ni llamadas de red.
- En `theme/Theme.kt`, mantener contrato de `Arete_SocialTheme`, `PreferenciaTemaApp`, `LocalCicloDia` y efectos de barras del sistema. Proveer paleta mediante LocalAreteNeonColors (nombre sugerido); construir/recordar el ColorScheme y RadarColors a partir de modo + variante. El rediseño de tokens debe evitar colores violetas hardcodeados en componentes y no debe alterar estados semánticos. El nuevo selector solo escribe la nueva preferencia visual.
- Reaccionar mediante recomposición normal. No utilizar `key(accent)` envolviendo NavHost, HorizontalPager, ChatScreen, MapaScreen o PetScreen. No disparar una petición de red, nuevo login, escaneo BLE, reconexión, reenvío de mensajes, sincronización, reinicio del hábitat ni recarga de mapa por cambiar color. Revisar que ninguna función de negocio, efecto, timer, estado de llamada, mapa o motor dependa del acento. El filtro del mapa, si se ajusta por acento, solo debe recolorear teselas ya disponibles usando la ruta de presentación existente, sin recrear proveedor ni solicitar teselas de nuevo.
- En Michi, cambiar únicamente HUD, contornos y decoraciones de UI que actualmente usen el violeta de presentación; no aplicar filtro a sprite, escenario, texturas, objetos, pelaje, partículas de cuidado semánticas, indicadores de salud ni arte auténtico. No colorear fotos, videos, iconos de estado, rótulos funcionales ni contenido facilitado por usuario.
- Selector accesible: swatch, nombre, marca de selección, `Role.RadioButton` o semántica equivalente, descripción para TalkBack, área táctil mínima 48 dp; si fuente grande, rejilla adaptable o lista vertical. Incluir mini preview negra con trazo rojo y color secundario. Sin perder modo claro/oscuro ni acceso a otros ajustes.
- Si está activo el modo claro legado, la nueva preferencia puede guardarse y conservarse para Aréte Nocturno; queda independiente del switch y no fuerza cambio de modo. Las cinco variantes oscuras siempre comparten negro y rojo. La compatibilidad clara no se elimina.

**Archivos candidatos:** `theme/Theme.kt`, `Color.kt`, `PixelUiArt.kt`, `RadarPalette.kt`, `AreteDesignPreviews.kt`, nuevos `AreteNeonTokens.kt`, `AreteAccentPreference.kt`, `AreteAccentPicker.kt`, y únicamente el bloque Apariencia de `auth/perfil/DialogoAjustesPerfil.kt`. No cambiar callbacks de ajustes restantes ni módulos auth/feature.

**Gate H1b:** selección/restablecimiento inmediato en las cinco variantes; negro/rojo permanecen constantes en los tokens y en la representación; persistencia local tras reinicio/modo avión con valor desconocido → violeta; continuidad de foco, formularios, conversación, mapa, escena y navegación; modo claro/oscuro y ciclo día/noche intactos. Comprobar ausencia de llamadas a funciones funcionales al cambiar acento y demostrar visualmente que los tokens se propagan. H2–H6 deben consumir los mismos roles reactivos, no colores locales fijos.

### H2 — HUD inmersivo de Michi (prioridad crítica)

**Archivos:** `tamagotchi/MichiImmersiveScene.kt` (HUD superior, inferior, `HudStat`, menus, propuesta), `PetScreen.kt` (selección de escena y callbacks), `PetComponents.kt` (`PetThinBar`, estados, anillos, dock), `PetIcons.kt`, `theme/PetTheme.kt`, `theme/SpritesMichi.kt`; crear `MichiHud.kt` si conviene. `PixelHabitatBackground.kt`, `PetView.kt`, `MichiWindowMode.kt`, `MichiOrientationPolicy.kt`, `HabitatTouchGestures.kt` y políticas asociadas son áreas de protección, no de refactor funcional.

**Diseño objetivo en horizontal:**

    [←] [retrato · nombre / nivel / XP]      [🍲  ⚡  ♥  💧  ✦  +] [☰]
                                               6 porcentajes

                       HÁBITAT LIBRE
                  sprite, objetos y ambiente

    [♥ Cuidados de Michi · estado]                         [✦ Minijuegos]

Los símbolos del esquema solo explican posición; usar PetIcons reales. No dibujar dos Michis interactivos: el retrato del HUD es imagen estática, sin iniciar un segundo PetView animado.

- Arriba izquierda: botón Atrás independiente en círculo; tarjeta de identidad con retrato pixel art (40–48 dp, usar resolución por etapa, p. ej. `spriteMichiEnReposo`, o resolver existente si hay apariencia personalizada), nombre real, nivel/etapa reales, barra XP con pista y cifra actual/máxima. Usar `xpParaSubir(pet.nivel)`, proteger presentación de fracciones fuera de rango sin cambiar valores del modelo.
- Arriba derecha: seis necesidades con iconos de mayor tamaño y cifras proporcionales. Orden actual: comida (`hunger`), energía (`energy`), ánimo (`happiness`), agua (`hydration`), limpieza (`hygiene`), salud (`health`). Conservar etiquetas accesibles `label: value por ciento`. Menú circular independiente (no quitar fichas ni añadir acciones ficticias).
- Abajo izquierda: cápsula pequeña con icono de corazón/estado, título y estado dinámico de atención. Preservar prioridad exacta: corrupta, sueño, interacción, aviso, enfermedad/medicina, sed, ánimo, emoción, exploración según condiciones existentes. Mensajes largos deben envolver o quedar accesibles sin ocultar información relevante.
- Abajo derecha: cápsula Minijuegos con el acento secundario elegido (violeta por defecto); si está corrupta, botón Reiniciar. Mantener Snake (alimentación activa) y Hangman (desfragmentación), disponibilidad y entrada mediante túnel/terminal. No hacer jugables los botones bloqueados.
- Propuesta opcional: mantener el componente separado y situarlo respecto a la altura real del HUD inferior; no fijar un offset que colisione al aumentar fuente. Mantener «Ahora no», «Abrir», validez, TTL y consumo único de la propuesta.
- Menús: conservar todas las opciones existentes: Espacios, Progreso, Renombrar, Estado público, Conversar con Michi, Notas, Personalidad y autonomía, Rutinas y hábitos, Recuerdos, Ambiente/movimiento/sonido, activar/desactivar Parche, Recargar y Volver a Aréte.
- HUD con zonas independientes, transparente en el espacio vacío (sin `clickable` o `pointerInput` en un contenedor gigante). Solo las áreas de controles interceptan toques. Conservar área y geometría de interacción del hábitat. Usar `WindowInsets.safeDrawing` y ancho disponible real; horizontales compactos deben cambiar a diseño de dos niveles o grupos comprimidos sin sacrificar los seis indicadores. Para letra grande, reflow y máximo de altura razonable. No introducir una orientación nueva.
- El arte existente de Michi y del hábitat se conserva. Si las referencias muestran un hábitat más exuberante, registrar esa diferencia sin recolorear los sprites ni cambiar atlas, texturas, mapas del hábitat, geometría, navegación, colisiones o hitboxes. El objetivo de esta intervención es el chrome del HUD.

**Invariantes:** no cambiar feed/play/drink/analyze/sleep/heal, cooldowns, tickets y confirmación de cuidados, autonomía, rutinas, aprendizaje, propuestas, vida útil de sesión, memoria, sonidos, animaciones ni interruptores. Mantener exactamente guardas `available/awake/free` y `ambientVisible`, lifecycle, overlays, `windowReady` y `MichiRotationCover`. La escena solo corresponde al gato nacido, propio y elegible; huevo, visitas, corrupción, espacios, progreso y juegos conservan sus presentaciones y caminos. No trasladar `remember`, efectos o estado de lógica al HUD puramente visual.

**Gate H2:** se verifican los seis indicadores y XP con datos vivos, cielo/escenario despejado, menú completo, ambos juegos y reinicio cuando corresponde, interacciones con cama, bol, fuente, terminal, túnel y demás props, caricias y movimiento incluso junto a límites del HUD; regreso paisaje → app y juego vertical → hábitat sin pérdida de estado ni doble premio; bloqueo durante llamada/overlay y pausa de decoraciones/sonido en background/ahorro de batería.

### H3 — Barra de navegación inferior flotante y compacta (prioridad alta)

**Objetivo solicitado:** reducir moderadamente la altura visible de la barra inferior y el tamaño de sus iconos frente a la interfaz actual y a las referencias, manteniendo su estética neón, legibilidad, facilidad de pulsación y cuatro destinos. No cambiar ni recrear la navegación funcional.

**Archivos:** `navigation/AreteBottomBar.kt`, integración estrictamente visual en `mapa/MapaScreen.kt`, `navigation/HistorialNavegable.kt` (referencia protegida; no editar lógica), `AccesoMichiMapa.kt` (parte visual se completa con mapa).

**Presupuesto de tamaño para escala de fuente normal (propuesta inicial en dp/sp, no pixeles de captura):**

| Elemento | Código actual confirmado | Meta de rediseño |
|---|---|---|
| Altura mínima de fila/contenedor visible (sin insets de Android) | 68 dp | 56–60 dp, objetivo de base 56 dp; ~12 dp menos que el mínimo actual. |
| Altura mínima de cada zona pulsable | 56 dp | 48 dp mínimo, buscando 48–52 dp dentro de la cápsula. |
| Icono de destino (`BottomBarIcon`) | 24 dp | 18–20 dp, valor base 20 dp; mantener trazo nítido. |
| Separación del icono y texto | 3 dp | 2 dp. |
| Etiqueta | 12 sp | 11–12 sp, preferir 11 sp si se mantiene legibilidad; no menor de 11 sp en escala normal. |
| Padding vertical de fila | 6 dp por lado | 4 dp por lado; ajustar suma de padding y alto de zona pulsable para no forzar crecimiento artificial. |
| Padding vertical interno de pestaña | 5 dp por lado | 2–3 dp por lado; alinear el conjunto al centro. |
| Forma y márgenes | Redondeo solo superior, ancho completo | Radio uniforme 20–24 dp, margen lateral 8–12 dp e inferior 4–6 dp además del inset real. |
| Selección de destino | Radio 16 dp | Cápsula interna compacta 14–18 dp, halo localizado y sin incrementar altura ni influir el layout. |

Estas medidas son criterios de diseño propuestos para validar en dispositivo. No fijar una altura rígida que recorte contenido: cuando se aumente el tamaño de fuente, el contenedor puede expandirse cuanto sea necesario. El alto de la cápsula visible y el margen exterior son distintos del área reservada para navegación del sistema. **Medir el ahorro total real incluyendo el margen y excluyendo el inset obligatorio:** 56 dp + 4–6 dp de margen da 60–62 dp antes del inset, frente a un mínimo anterior de 68 dp; ajustar la altura para mantener ahorro real en la escala normal. No bajar la zona táctil a la del icono, ni superponer zonas de pestañas distintas.

**Composición y acciones visuales:**
- Cápsula flotante de fondo negro con matiz secundario configurable, borde discreto y destellos rojos. Cuatro opciones Perfil, Mapa, Parche y Chat, con los iconos vectoriales propios existentes en tamaño reducido. Mantener etiquetas visibles y orden; no sustituir texto por iconos únicamente.
- Pestaña activa: degradado rojo fijo hacia el acento secundario elegido (violeta por defecto), borde luminoso fino y texto claro; pestañas inactivas: iconos y texto de contraste suficiente en color neutro/derivado, sin glow excesivo. Evitar ornamentos o divisores altos.
- Cada pestaña completa sigue pulsable (incluidos espacios alrededor de icono y etiqueta) y conserva `selectableGroup`, `Role.Tab`, estado selected y callback. No reducir áreas de toque por disminuir tamaño del dibujo, no colocar el clickable solo en el icono, no superponer controles. Usar peso iguales o la distribución actual de manera que quepan todas las etiquetas; reflow accesible si fuera necesario.
- Mantener los cinco destinos internos, cuatro visibles, el enum `TabNavegacion`, orden y ordinales, `destinoTab`, `navegar()`, historial y callback de selección. No exponer una quinta pestaña ni crear otro NavHost. Mantener la misma política de barra durante hábitat inmersivo/pantallas secundarias y sus retornos. La personalización de color no podrá cambiar ninguna de estas reglas.
- En `MapaScreen.kt`, ajustar solo la distribución para reservar el alto medido de la barra y el margen exterior. Consumir insets una sola vez: no duplicar `navigationBarsPadding()` ni invadir el gesto de sistema. No convertir la barra en overlay que tape el mapa o una lista. Asegurar que chats, formularios, teclado, atribución, listas, botones inferiores y ventanas secundarias mantienen el espacio real disponible. No tocar cambios de enfoque, rutas o lógica de teclado de dominio.

**Gate H3:** en escala normal, aprobar captura/medición antes y después en el mismo dispositivo (cápsula visiblemente más baja, objetivo 56–60 dp sin insets; iconos 18–20 dp, ideal 20 dp), ahorro vertical neto respecto a 68 dp, zonas pulsables independientes ≥48 dp, cuatro etiquetas completas y sin cambios de posición de contenido al seleccionar tema. Si 56 dp no alcanza por accesibilidad, permitir crecimiento según texto sin sacrificar el mínimo táctil ni legibilidad, contabilizando la desviación. Verificar fuente 100/130/200 %, pantallas estrechas, paisaje, teclado abierto, gesto Atrás, navegación por tres botones, notch, chat enfocando entrada, cinco destinos internos intactos/cuatro visibles, acceso Michi desde mapa, salida, historial, pantallas secundarias y retorno. Comparar todas las paletas; verificar que el alto de navegación de sistema no se cuenta dos veces. No cerrar la fase solo porque la barra se vea pequeña: funcionalidad y accesibilidad son condición obligatoria.

### H4 — Pantallas sociales de referencia (prioridad alta)

Puede dividirse en tres ramas sucesivas. Usar los componentes H1a/H1b y barra H3.

#### H4a Perfil

**Archivos:** `auth/perfil/PerfilScreen.kt`, `CabeceraSocialPerfil.kt` (`CabeceraSocialPerfil`, `TiraGustosPerfil`, `TarjetaInteresesPerfil`), `TacticalPerfilComponents.kt` (`BarraPestanasSocial`, botones de portada), `PublicacionesPerfilComponents.kt` (`CajaEscribirNotaRetro`, tarjetas y botones), `TarjetasSocialPerfil.kt`, `PortadaAmbientalPerfil.kt`, `PerfilPublicoScreen.kt`, `DialogoAjustesPerfil.kt`, `VisibilidadSelector.kt`, editores.

- Portada existente sin filtro exagerado; scrim oscuro graduado para legibilidad. Avatar, nombre real y visibilidad real; botones circulares neón de edición/quitar (solo si proceden), Ajustes y cambio de foto. No sustituir foto/portada ni datos de usuario por referencias fijas.
- Cinco opciones Bitácora, Amigos, Mensajes, Cartas y Librería con contador e insignias reales. Si texto grande, pestañas desplazables o adaptación de filas; no eliminar destinos.
- Intereses como chips oscuros con iconos rojos; permitir scroll existente/ajustado para todos los campos (no truncar serie/libro/signo de forma permanente).
- Compositor: tarjeta oscura con borde activo rojo–acento secundario, campo con icono lápiz, Imagen secundario, Publicar principal, nota de siete días. Mantener `rememberSaveable`, id de borrador, guardando, coroutine y callback `onPublicar`; deshabilitar vacío/en proceso y no limpiar borrador ante fallo.
- Estado vacío ilustrado con recursos `ui_profile_note` y demás; conservar variantes de amigos, mensajes y tarjetas de contenido real. Aplicar al perfil público respetando restricciones de visibilidad, solicitud de amistad, moderación y permisos. Mantener los editores de imágenes y ajustes.

**Gate H4a:** publicar texto/foto, editar/eliminar, likes e interacciones existentes, estados vacíos, cambiar avatar/portada, amigos/solicitudes, mensajes, cartas, librería, ajustes y visibilidad; invitado/público/privado, sesión y errores. La caducidad real de publicación sigue siendo la misma.

#### H4b Parche

**Archivos:** `comunidad/ComunidadesScreen.kt` (`ComunidadesContenido`), `ComunidadComponents.kt` (`HeroParcheIntegradoCard`, chips y listas), `ParcheVisualComponents.kt` (`ParcheInfoCard`), `CategoryIcons.kt`, `ComunidadDetalleScreen.kt`, `MuralesScreen.kt`, `nueva/CrearComunidadScreen.kt`.

- Hero independiente visualmente de pestañas, fondo ilustrado pixel art con gato (reusar arte existente tras comprobar recursos), oscurecimiento a la izquierda para título dinámico y subtítulo. Mantener título contextual y Atrás al abrir sala/mural.
- Selector Comunidades, Eventos, Salas, Murales con iconos de línea, cápsula neón activa y contraste. Etiquetas e índices intactos. Separar hero y selector solo visualmente, con un mismo controlador.
- Tarjeta Tus espacios de parche con ilustración existente y texto, borde de luz focal. Si se añade flecha como en referencia, únicamente cuando tenga una acción existente y respaldada por callback; si la tarjeta sigue siendo informativa, no dibujar flecha engañosa ni crear navegación arbitraria.
- Crear comunidad como círculo grande con + y comunidades reales como avatares circulares. Separar borde de selección/acento de notificación real: no añadir punto rojo de no leídos si no hay estado que lo respalde. Mantener scroll, vacíos, acciones de administración, selección de regiones y rutas de salas/murales.
- Fondo casi negro con arcos/silueta en esquinas de bajo contraste, sin tapar textos ni barra.

**Gate H4b:** crear/abrir comunidad, eventos, chat regional y general, salas, murales, publicaciones y archivos, cambios de pestañas, acceso externo a sala y volver. Conservar clasificación y filtros, vacío/carga/error, permisos y acciones de pertenencia/administración.

#### H4c Chat

**Archivos:** `mensajeria/ChatScreen.kt`, `ItemsListaChat.kt` (`BarraSuperiorChat`, `BarraPestanasChats`, `ItemPestanaChat`, `ItemChatActivo`, `ItemPersonaCercana`, `ItemAmigoChat`, `ItemSalaChat`, `CabeceraInterlocutor`), `ChatVisualComponents.kt`, `BurbujaMensaje.kt`, `BarraEntradaMensaje.kt`, `moderacion/DialogosModeracion.kt`.

- Fondo negro; motivos diagonales y silueta del gato en cabecera y esquinas, de baja opacidad. Título y botón regreso con iconos actuales.
- Activos/Amigos/Cercanos como selector compartido con la pestaña activa neón.
- Filas de conversación redondeadas, gradiente oscuro, contorno discreto con ligero rojo a la izquierda, avatar, nombre, último mensaje, hora, botón borrar y chevrón. El indicador verde significa proximidad cuando `estaCercano` es true; no presentarlo como estado de conexión/online global. Preservar onClickAvatar, onClick, onEliminar por separado y confirmaciones.
- Extender estética a conversaciones abiertas, cabeceras, adjuntos, burbujas y entrada de mensaje. Asegurar contraste de mensajes propios/recibidos, estados de envío y errores. El teclado y la lista deben comportarse igual. No eliminar videollamada, perfil, bloqueo, reporte, menús ni acciones que no aparecen en las referencias.

**Gate H4c:** listas Activos/Amigos/Cercanos, abrir/volver, enviar contenido, adjuntar, borrar conversación y mensaje con sus confirmaciones, moderar, ver perfil, invitar/llamar y recuperar tras pérdida de red; no alterar cifrado, outbox ni presencia/proximidad.

### H5 — Mapa nocturno y controles flotantes (prioridad alta; ningún cambio de motor o comunicación)

**Archivos:** `mapa/ContenidoRadar.kt`, `MapaScreen.kt` (integración), `ControlesNavegacionMapa.kt`, `SelectorCapaMapa.kt`, `EstiloMapaFactory.kt`, `osm/ProveedorTeselas.kt` (`ParametrosFiltro`, `EstilosTemaMapa`, proveedores), `osm/OsmMapa.kt` (`aplicarTema`), `osm/AtribucionMapa.kt`, `CapaMimisMapa.kt`, `MichiMapaPixel.kt`, `MimiMapaSprite.kt`, `MichiMapPalette.kt`, `navigation/AccesoMichiMapa.kt`.

**H5, controles y aproximación cartográfica exclusivamente visual, con el mismo motor/proveedor:**
- Acceso Michi arriba izquierda: tarjeta vertical con rostro de marca y Aréte/ALPHA existente, borde rojo iluminado; clic conserva `onIrMichi`. Centro: cápsula Alejar / brújula-centrar / Acercar con anillo activo al seguir usuario; ampliar objetivos táctiles reales de los controles (actualmente 34/38 dp en partes). Derecha: + de creación y accesos apilados, selector de capas según composición existente. Los cuatro accesos rápidos actuales deben mantenerse; no reducirlos a un botón aparente sin menú funcional.
- Fondo cartográfico cercano a negro con matiz secundario tenue si el filtro visual existente lo permite; calles y etiquetas legibles, edificios ligeramente elevados, POI y marcadores distinguibles. Ajustar tema oscuro día/noche sin perder claro ni capa topográfica/satélite. Probar filtros con teselas representativas y no tintar todo el AndroidView ni los overlays indiscriminadamente.
- Radar, sprite del usuario, otros Mimis, zonas, eventos/lugares y colores de identidad conservados. No modificar cálculos de cámara ni `MichiMapPalette.assign`; estilizar anillos/contorno conservando geometría.
- Mantener controles GPS/Bluetooth, diagnósticos, atribución visible/clicable, modo seleccionar evento/lugar, capas, chat general, zonas, accesos, paneles, foco de cámara, descargas y caché offline, decoraciones estacionales existentes. Evitar que el glow/cápsulas se solapen con avisos.
- Ajustar únicamente parámetros o valores de color del filtro visual existente, sin alterar su algoritmo, proveedores, solicitudes, caché, cálculo de cámara ni matriz de proyección. Si la ruta existente no permite colorear sin intervenir en conectividad, dejar la cartografía actual y aplicar solo estilo a los controles. Verificar calibración visual sin ocultar fallos con cambios en pruebas.

**Límite de fidelidad:** las teselas ráster actuales son imágenes con calles y edificios ya dibujados. El filtro global puede oscurecer/teñir, pero no personalizar cada capa. Comparar con la referencia sobre la misma zona y distintos zooms. Si queda una diferencia visual, documentarla como límite del actual alcance. Queda expresamente excluido cambiar proveedor, SDK, motor OSMDroid, red, caché u offline: no hay un hito de migración cartográfica en esta versión del plan.

**Gate H5:** zoom, giro/centrado, pan, gestos, ubicación, pines, capas, selección de evento/lugar, acceso a Michi, proximidad y offline funcionan; atribución visible; etiquetas legibles y distinción semántica de marcadores. Evaluar varias áreas y zooms, no solo captura favorable.

### H6 — Rebranding integral de las demás pantallas, diálogos y estados (prioridad alta, obligatorio)

No se trata de una fase decorativa opcional ni de una selección de ejemplos. El objetivo es que el 100 % de las superficies de interfaz propias de Aréte accesibles en la versión a implementar estén contempladas. Las pantallas sin referencia deberán seguir el mismo sistema visual y utilizar los mismos tokens reactivos. No rediseñar el sistema Android, lectores externos, contenido multimedia ni controles que pertenecen a otra aplicación. El inventario H0 determinará qué archivos legados son accesibles sin reactivar rutas retiradas.

Cada familia tendrá una lista verificable de pantalla/diálogo/estado, ruta de acceso, archivo, captura antes/después, variante violeta + variantes alternativas, resultado de prueba y motivo documentado si no aplica. Una familia no se cierra hasta revisar todas sus superficies, incluidos formularios y fallos. Para archivos que contienen lógica, separar bloques de estilo con máximo aislamiento; los bloques funcionales quedan idénticos.

| Subhito / familia | Superficies y acciones cuya PRESENTACIÓN se rebrandea | Archivos GUI orientativos |
|---|---|---|
| H6a Autenticación y bienvenida | Bienvenida, elección/creación visual del compañero si existe en el flujo, login, registro, avisos, condiciones y normas, carga/error; tarjetas, campos y botones del diseño oscuro. | auth/BienvenidaScreen.kt, LoginScreen.kt, RegistroScreen.kt, AreteAuthArt.kt, AvisoFormulario.kt, DialogoEulaNormas.kt |
| H6b Perfil completo | Perfil propio, público, estado inicial, edición de avatar/portada/recorte, selectores de visibilidad, gustos, configuración, confirmación de eliminación, tarjetas de solicitudes/amistades/mensajes y notas/fotos. | auth/perfil/PerfilScreen.kt, PerfilPublicoScreen.kt, PerfilInicialDialog.kt, EditorImagenPerfil.kt, EditorPortadaDialog.kt, EditorRecorteFotoDialog.kt, CabeceraSocialPerfil.kt, PortadaAmbientalPerfil.kt, DialogoAjustesPerfil.kt, DialogoConfirmarEliminarCuenta.kt, VisibilidadSelector.kt, SeccionInteresesUsuario.kt, TacticalPerfilComponents.kt, PublicacionesPerfilComponents.kt, TarjetasSocialPerfil.kt, CartasPerfilPublico.kt |
| H6c Comunidad / Parche ampliado | Creación y detalle de comunidad; miembros, eventos, posts, editar publicación, archivos, murales y sus listas, tarjetas, vacíos, carga/error. UI de sala abierta y acceso contextual. | comunidad/nueva/CrearComunidadScreen.kt, ComunidadDetalleScreen.kt, ComunidadesScreen.kt, ComunidadComponents.kt, ParcheVisualComponents.kt, MuralesScreen.kt, EditarPublicacionComunitaria.kt, CategoryIcons.kt |
| H6d Eventos y lugares | Formularios, creación, detalle, selectores y acciones existentes; vista de evento/lugar, información, fecha, ubicación y selección de mapa. | evento/nuevo/CrearEventoScreen.kt, EventoDetalleScreen.kt, lugar/nuevo/CrearLugarScreen.kt, LugarDetalleScreen.kt, mapa/ContenidoRadar.kt (selector visual existente) |
| H6e Chat, moderación y llamadas | Hub, chat privado/grupal/regional/comunitario, encabezados, botones, listas, burbujas, composer, adjuntos, moderación, reportes, bloqueos y papelera; chrome de videollamada y estados nativos de UI propios. No intervenir absolutamente en comunicación, grabación, captura, streaming, signaling, estados ni permisos. El contenido de audio/video queda intacto. | mensajeria/ChatScreen.kt, ItemsListaChat.kt, ChatVisualComponents.kt, BurbujaMensaje.kt, BarraEntradaMensaje.kt, moderacion/DialogosModeracion.kt, llamadas/LlamadaVideoScreen.kt |
| H6f Cartas y librería | Cartas, listados, lectura/escritura, tarjetas, diálogos, librería, lector PDF (solo controles propios, no documento), acciones existentes. Mantener legibilidad y tipografía de lectura. | cartas/CartasContenido.kt, auth/perfil/CartasPerfilPublico.kt, libreria/LibreriaContenido.kt, LectorArchivoPdf.kt |
| H6g Identidad, privacidad y seguridad | Configuración visual de identidad, presentación de claves/semilla y confirmaciones existentes, sin modificar protección de captura ni mecanismos de seguridad. | identidad/PantallaIdentidad.kt, auth/perfil/DialogoAjustesPerfil.kt, navigation/PantallaProtegida.kt (SOLO referencia protegida, no editar) |
| H6h Michi fuera del hábitat inmersivo | PetScreen no inmersivo, huevo, vistas propietario/visitante, interfaces de progreso y cuidado, diálogos de acciones/análisis, estados de invitación, rutina, recuerdos, conversación, disposición social y configuraciones existentes. Solo wrappers de escena y UI, no motores, lógica, sprite ni transferencia. | tamagotchi/PetScreen.kt, PetComponents.kt, PetDialogs.kt, PetSuperPanel.kt, PetScene.kt, DialogoChatMichi.kt, MichiChatDialog.kt, MichiRoutineDialog.kt, MichiMemoryDialog.kt, MichiSocialReadinessDialog.kt, PantallaInvitacionMichi.kt, ModalidadAnalizarDialog.kt, PetIcons.kt, MichiImmersiveScene.kt, theme/PetTheme.kt, theme/SpritesMichi.kt (retrato cuando proceda) |
| H6i Espacios de Michi y minijuegos | Mundo social, casas propias/visitadas, decoración/edición visual de espacio, visitas, ambientes y presentación de juegos y resultados; HUD y botones coherentes, sin cambiar hitboxes, física, reglas, interacción, lógica de premios ni motor de minijuegos. | personajes/CasaScreen.kt, CasaVisitaScreen.kt, AmbienteScreen.kt, MundoSocialScreen.kt, VisitasScreen.kt, tamagotchi/JuegosMichi.kt (solo chrome visual existente), theme/AvisoJuego.kt, theme/icons/IconosJuegos.kt |
| H6j Mapa secundario | Diagnóstico de red, invitación de encuentro, obra/pergamino, descarga offline, selección de capa, controles, alertas GPS/BLE, paneles de personas/lugares; aplicar estilos sin cambiar servicios ni rutas. Atribución visible. | mapa/DialogoDiagnosticoRedCercanos.kt, DialogoInvitacionEncuentro.kt, DialogoPergaminoObra.kt, SelectorCapaMapa.kt, ControlesNavegacionMapa.kt, ContenidoRadar.kt, osm/DialogoDescargaMapaOffline.kt, osm/AtribucionMapa.kt, osm/IconosMapa.kt |
| H6k Elementos transversales | Top bars, bottom bar, banners de notificación (solo visual), tarjetas, estados vacíos, errores, carga, permisos mostrados por la propia app, confirmaciones, sheets, menús, tooltips si existen. Revisar todas las rutas/hosts sin cambiar su lógica. | theme/RadarComponents.kt, ComponentesSociales.kt, AreteDecorations.kt, BannerNotificacionTactica.kt, AvisoJuego.kt, AreteDesignPreviews.kt, navigation/AreteBottomBar.kt, AccesoMichiMapa.kt; AreteNavHost.kt y mapa/PantallaSecundariaHost.kt como referencias de cobertura, no tocar implementación de navegación |

**Archivos que pueden estar en GUI pero son de lógica/infraestructura (protección explícita, no rebranding del código):** navegación Rutas/HistorialNavegable/HistorialPantallas/PantallaProtegida; `mapa/BrujulaDispositivo.kt`, `mapa/osm/EstadoCamaraOsm.kt`, `ProyeccionMapa.kt`, `ModeloMapa.kt`, `GestorDescargaMapaOffline.kt`, métodos de proveedor/cámara/red en OsmMapa y ProveedorTeselas; `media/CargadorFotosProtegidas.kt`, `ImportarImagen.kt`; file providers, descarga de archivos/fotos y persistencia de publicaciones; políticas, stores y controladores de Michi (HabitatAutonomy, HabitatBrainNavigation, HabitatInteraction, HabitatNavigation, HabitatTouchGestures, HabitatTouchPolicy, HabitatWakeSequence, MichiAmbientPolicy, MichiAmbientSettings, MichiAudioPolicy, MichiGesturePolicy, MichiHabitatAudio, MichiMovementController, MichiOrientationPolicy, MichiPersonalityStore, MichiRoutineStore, MichiWindowMode, SelectorAnalizar). Las funciones de comunicación quedan intocables incluso cuando están dentro de archivos listados para cambiar UI.

Uniformar color, botones, campos, superficies y estética de la presentación de la navegación sin modificar navegación. No teñir fotos, PDF, video ni cartas de forma que afecte legibilidad. No modificar reglas de juegos, video/llamadas, semillas, mecanismos de seguridad, ni habilitar capturas en identidad. No añadir controles ficticios ni adornos innecesarios. Tener una lista de superficies revisadas por familia: accesibles, verificadas, no aplicables con motivo. **Cobertura objetivo: 100 % de rutas y superficies propias accesibles identificadas en H0.** No se exige modificar cada uno de los 153 archivos; muchos implementan lógica protegida.

**Gate H6:** todas las superficies accesibles inventariadas tienen captura y validación visual; ninguna pantalla o diálogo conserva incoherencias accidentales de la identidad anterior; todos los caminos mantienen acciones existentes. Revisar todas las variantes desde Perfil/Ajustes, con operaciones offline y estado de formularios conservados. No cerrar con familias pendientes.

### H7 — Regresión, rendimiento y entrega

1. Ejecutar build y pruebas existentes del repo (p. ej. tasks assemble/test/lint e instrumentadas que estén realmente definidas para su módulo/variante).
2. Añadir pruebas de UI Compose y capturas reproducibles con fixtures, sin datos de cuentas reales. Comparar interacción y ruta con línea base; las pruebas funcionales no dependen de color ni de diffs de píxeles.
3. Verificar 320/360/411 dp vertical, paisajes 640×360/800×360 dp y tablet, notch, barras del sistema/teclado, tipografía 100/130/200 %, tema claro/oscuro, cinco acentos nocturnos, día/noche, TalkBack, estados ocupado y sin red. Usar layouts adaptables, no dimensiones copiadas de imágenes de 1869/841 px.
4. Contraste objetivo: 4.5:1 para texto normal, 3:1 para texto grande y gráficos esenciales, medido incluso sobre fondo semitransparente; áreas táctiles ≥48 dp. Selección accesible sin depender de color; sin textos cortados ni elementos fuera de pantalla.
5. Rendimiento: comparar con la app base en el mismo dispositivo/recorrido, con especial atención a scroll de listas, movimiento de Michi, FPS/jank, memoria y batería en mapa. Usar herramientas disponibles en el proyecto; objetivo orientativo: sin regresión perceptible, sin incremento injustificado de cuadros lentos o memoria, y sin nuevos bucles decorativos activos fuera de pantalla. Ajustar si el dispositivo de referencia es bajo rendimiento.
6. Capturas finales de las cinco referencias y de todas las superficies/estados accesibles inventariados en H0 y H6, checklist funcional y reporte de desviaciones. Validar cada variante con cobertura de los componentes comunes y captura de cada pantalla en el violeta original y al menos una variante alternativa; inspeccionar todas las variantes en pantallas principales, ajustes, HUD y muestras de cada familia. No dejar casos sin comprobar/documentar. Evaluación lado a lado por jerarquía, espacio libre, contraste, color, componentes y fidelidad (sin exigir datos y nombres iguales a la referencia).
7. Activar el estilo aprobado para el modo oscuro, conservar el modo claro y fallback temporal hasta finalizar QA. Violeta por defecto si no existe elección de acento; nunca sobrescribir preferencia persistida. No borrar ramas que contengan comportamiento, aunque sean legadas. Entregar lista exacta de archivos tocados/nuevos, commits, recursos, pruebas y limitaciones.
8. Auditoría de diffs obligatoria por hito y final: baseline de git/archivo y allowlist de cambios exclusivamente UI; revisar `git diff --name-only`, `git diff --stat` y los hunks de cada archivo mixto. No aprobar si se editaron funciones de comunicación, repositorios, rutas, transporte, estados funcionales, efectos, servicios, dependencias, modelos o persistencias existentes. Los bloques y firmas de callbacks funcionales deben quedar intactos; el nuevo selector de acento es la única excepción de estado/persistencia y no tiene dependencia de red. No modificar tests de negocio para "hacerlos pasar". Cualquier fallo de comunicación se reporta; se revierte el cambio visual causante, no se modifica comunicación.
9. Prueba de no efectos secundarios del selector: cambiar de variante en modo avión y estando en una sesión normal; confirmar únicamente recomposición y persistencia local de apariencia, el mismo estado funcional, sin solicitudes/reconexiones inducidas. Si existen mecanismos de instrumentación del proyecto, verificar ausencia de nuevas llamadas; no añadir instrumentación que altere la implementación de comunicaciones.

**Criterio de cierre:** cero acciones existentes perdidas, cero cambios en comunicación o lógica funcional, ninguna alteración de datos/reglas/seguridad/persistencia preexistente, cobertura del 100 % de superficies GUI accesibles, cinco variantes oscuras con negro y rojo invariables y persistencia de acento aislada, barra inferior más baja con iconos pequeños y accesibilidad conservada, sin regresiones bloqueantes ni problemas de contraste, superposición o rendimiento que obliguen a revertir.

## 5. Matriz mínima de regresión funcional

| Área | Escenarios obligatorios antes de cerrar |
|---|---|
| Tema y sistema | Claro/oscuro + día/noche independiente; Violeta/Magenta/Azul eléctrico/Rosa/Turquesa con negro/rojo invariantes; cambiar/restablecer, reiniciar, modo avión, valor inválido → violeta; insets, teclado, fuente grande, estado funcional intacto. |
| Comunicación (regresión, no desarrollo) | Comparar con línea base sin cambiar código: mensajes entrantes/salientes, salas, llamadas, conexión/reconexión, BLE/Wi-Fi/mesh, sesión, cifrado y offline. Cambiar tema no dispara nuevas comunicaciones. |
| Navegación | 4 tabs visibles / 5 destinos internos; historial, deep links/invitación, pantallas secundarias, botón Atrás, llamada durante hábitat; medir barra 56–60 dp sin insets y 18–20 dp de iconos a fuente normal, objetivo táctil ≥48 dp, alto dinámico con fuente grande, sin tapar contenido/teclado ni duplicar insets. |
| Michi | Nacimiento, etapas, visita/propietario, dormir/despertar, cuidados y cooldowns; corrupción/reinicio; seis valores, XP, estado público, menú, autonomía, notas/chat, memoria/rutinas, configuración sonora, propuestas y ambos juegos. |
| Hábitat | Movimiento y colisión, toques/caricias, props, transición entre habitaciones, pausa durante menús/juegos/llamadas, giro horizontal/vertical, reanudación segura, sin tapar zonas interactivas. |
| Mapa | GPS/BLE y permisos, cámara/zoom/brújula, capas, selección, marcadores y proximidad, atribución, descarga/caché offline, accesos a chat/creación/Michi. |
| Perfil | Foto/portada, visibilidad, editar datos, intereses, borrador y publicar, errores, edición/borrado, amigos, mensajes, cartas, librería, privado y ajustes. |
| Parche | Comunidades y eventos, salas y murales, acceso externo y retorno, creación, acciones de miembro/administrador, listas, carga/error/offline. |
| Chat | Activos/amigos/cercanos, avatar y chat, historial, envío/adjuntos, borrado y confirmación, llamadas, bloqueo/reporte, proximidad y mensajes offline. |
| Secundarias | Formularios, identidad y protección, login/onboarding, invitados, permisos, librería/PDF, casas/visitas/ambientes, invitaciones y llamadas. |

## 6. Orden de trabajo y control del riesgo

| Hito | Dependencia | Entregable |
|---|---|---|
| H0 | Proyecto completo | Inventario, build/pruebas y capturas base. |
| H1a | H0 | Tokens fijos y variables, primitivas neón y previews de tema. |
| H1b | H1a | Selector de acento en Perfil/Ajustes/Apariencia y persistencia visual local. |
| H2 | H1a/b | HUD Michi separado y probado, con acento reactivo. |
| H3 | H1a/b | Barra flotante compacta (56–60 dp; iconos 18–20 dp), sin migración de navegación, prueba de altura neta y accesibilidad. |
| H4a/b/c | H1a/b, H3 | Perfil, Parche y Chat con su lenguaje nocturno. |
| H5 | H1a/b, H3 | Mapa actual recoloreado y controles neón, sin cambiar motor/red/proveedor. |
| H6a–k | Hitos principales | Rebranding integral de TODAS las superficies accesibles, no opcional; acta de cobertura. |
| H7 | Todos los hitos aplicables | Compilación, regresión, capturas y entrega de cambio. |

Commits pequeños por hito; no mezclar refactor de negocio con estilos. La duración exacta depende de recursos, versión de Compose, cobertura de pruebas y fidelidad cartográfica; estimar tras H0, no prometer plazos antes de compilar. Revisiones visuales recomendadas tras H1a/H1b/H2, H4, H5 y cada familia de H6.

**Riesgos y mitigaciones:** colores duplicados → tokens semánticos; HUD cubre gestos → capas independientes y test de hitboxes; cambio de orientación/pager → no cambiar políticas ni enum; barra compacta reduce pulsabilidad o tapa controles/teclado → objetivo táctil ≥48 dp, alto adaptable al escalado de fuente, medida e insets; imagen demasiado oscura o ilegible → scrim localizado y pruebas de contraste; brillo caro → dibujo cacheado y sin animación continua; mapa ráster limitado → documentar desviación, sin cambiar motor/proveedor; pérdida de acciones ocultas en referencias → matriz de equivalencia y verificación de callbacks; modo claro degradado → mantener previews y tests; acentos hardcodeados → roles reactivos y test de las cinco paletas; cambio de tema que reinicia sesión/comunicación → no cambiar claves de composición ni lifecycle, persistencia local aislada; recursos faltantes → verificar/crear arte propio sin sustituir lógica.

## 7. Definición de alcance para el implementador

Implementar la propuesta usando la arquitectura y los activos de Aréte, no crear una segunda app ni reproducir las capturas como imágenes estáticas. Rediseñar layout, tokens, arte decorativo y componentes de UI con las cinco referencias como objetivo visual. En cada cambio, conservar contrato de los composables, los estados y callbacks, IDs, persistencia, permisos, seguridad y semánticas. Si aparece una funcionalidad ausente en una referencia, mantenerla; si un adorno de la referencia implica acción que no existe, no convertirlo en un botón ficticio. Prohibido modificar lógica de comunicación (mensajes, llamadas, salas, descubrimiento, red, sincronización), negocio, dominio, repositorios, motores de minijuegos y hábitat, reglas de cuidados, proyección cartográfica, rutas, historial, permisos, seguridad y persistencia existente. La única ampliación es el selector de color visual secundario desde Perfil/Ajustes/Apariencia. Negro y rojo neón son los rasgos invariables de Aréte Nocturno. Todas las pantallas y diálogos accesibles deben quedar rebrandeados; las capturas de referencia son el criterio estético de las principales, no el límite del alcance. Prohibido cambiar proveedores de mapa o servicios de infraestructura, por más atractivo que resulte visualmente. No entregar un hito con funcionalidad simulada o sin documentar lo que no pudo ser comprobado.

**Entrega requerida por el implementador:** diff y commits por hito con lista de archivos y justificación UI; matriz de cobertura por cada pantalla/diálogo y sus estados, capturas comparativas, pruebas de los cinco acentos, build y regresión funcional sin modificación de comunicación/negocio. La presente versión 3.0 final consolida todas las decisiones solicitadas, incluyendo la barra inferior de menor altura e iconos más pequeños. Es un plan técnico, no una implementación ni certificación de que los cambios ya funcionan.
