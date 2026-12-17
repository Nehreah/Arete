# Plan de mejora estructural

**Fecha:** 15 de diciembre de 2026
**Estado:** Planificatorio — no implica cambios de código todavía.
**Principio rector:** **integridad funcional primero.** Toda reestructuración debe preservar el comportamiento observable (mensajes, red, criptografía, persistencia y apariencia) o mejorarlo sin cambiar contratos. "Igual o mejor", nunca "distinto".

Este plan complementa la [arquitectura](ARQUITECTURA.md), la [guía de pruebas](PRUEBAS.md) y el [plan de implementación de auditoría](PLAN_IMPLEMENTACION_AUDITORIA.md). No reabre hallazgos de seguridad ya cerrados; se centra en estructura, duplicación, reutilización y eficiencia.

---

## 0. Reglas de oro

1. **Refactor y cambio funcional no se mezclan.** Cada tarea es un cambio de estructura con el mismo comportamiento. Si aparece una mejora funcional, va en otro commit/PR.
2. **Zonas congeladas.** No se modifican en este plan: formatos de paquetes mesh (`PaqueteMesh`, envelopes de operación), algoritmos criptográficos, derivación de claves/AAD, nombres de archivos y claves de `EncryptedSharedPreferences`, esquema/versión de Room y SQLite, IDs de notificación, deep links, `versionCode`/`versionName` ni la firma del APK. Extraer código alrededor de estas zonas sí, cambiarlas no.
3. **Primero pruebas de caracterización, luego extracción.** Antes de mover una función duplicada o un componente, se añade una prueba que fije su salida actual; esa prueba debe pasar también con el código antiguo.
4. **Medir antes de optimizar.** Ninguna optimización de rendimiento entra sin medición previa (test de tiempo, macrobenchmark, Compose compiler reports o perfilador). Las animaciones intencionales (`while (true)` con `withFrameNanos`, partículas, sonido ambiental) no se tocan salvo que la medición demuestre problema.
5. **Cambios atómicos y reversibles.** Una tarea por commit/PR, con posibilidad de revertir sin arrastrar otras.
6. **La suite manda.** CI verde (pruebas, lint, validadores, compilación reproducible) y chequeo manual/emulado cuando el cambio sea visual o de ciclo de vida.

### 0.1 Arquitectura objetivo y criterios SOLID

**La organización principal es por capacidad del producto.** Perfil y bitácora, chat, comunidades, eventos y cercanía tienen fronteras propias. Dentro de cada capacidad, las dependencias apuntan hacia sus reglas y contratos; la composición en `:app` conecta las implementaciones concretas.

| Frontera | Responsabilidad | Dependencias permitidas |
|---|---|---|
| **Dominio** | Modelos, invariantes y políticas de negocio. Define los contratos de salida que necesita para persistir, sincronizar o consultar el entorno. | Kotlin y tipos de dominio. Android, Compose, Room, serialización de red y Keystore quedan en sus adaptadores. |
| **Aplicación** | Coordina operaciones con reglas, como publicar y confirmar el guardado o sincronizar una revisión. Declara sus contratos de entrada y compone los contratos de salida. | Dominio y contratos necesarios para la operación. Una lectura directa puede usar un contrato existente sin añadir un caso de uso que solo delegue. |
| **Presentación** | Renderiza estado, recoge acciones y gestiona navegación o permisos de UI. El ViewModel traduce entre acciones, operaciones y estado visible. | Contratos de aplicación, tipos de dominio y componentes de UI. `gui` conserva el tema, los componentes compartidos y la navegación transversal; la UI específica vive con su capacidad. |
| **Infraestructura** | Implementa persistencia, BLE/LAN/relay, cifrado y acceso a Android. Convierte entidades Room y paquetes de red en tipos del contrato. | Contratos de aplicación/dominio y SDK necesarios. No depende de la UI ni de su ciclo de composición. |
| **Composición (`:app`)** | Construye el grafo, define la vida de cada instancia y coordina arranque, cambio de cuenta y cierre. | Puede conocer implementaciones concretas para conectarlas. Las pantallas reciben sus dependencias sin buscar servicios en un contenedor global. |

- **Responsabilidad única:** cada estado mutable tiene un dueño explícito y un alcance (proceso, cuenta, enlace o pantalla). Antes de extraer un coordinador, identificar quién crea y cancela sus trabajos y qué callbacks no pueden sobrevivir al cambio de sesión.
- **Abierto/cerrado:** una variante de transporte o almacenamiento se agrega detrás de un contrato cuando comparte su semántica. Los límites reales —audiencia, alcance y confirmación remota— se expresan en el contrato.
- **Sustitución:** reutilizar casos de prueba de contrato entre implementaciones cuando las haya. Fijar significado de resultados, errores, cancelación y reintentos; por ejemplo, aceptar un paquete en un enlace no equivale a guardarlo en el destinatario.
- **Segregación e inversión de dependencias:** las interfaces se diseñan desde su consumidor y exponen solo la capacidad necesaria. Reutilizar los contratos existentes antes de crear otros; extraer una interfaz cuando desacople un efecto externo, represente variantes reales o permita probar una frontera. El código puro de una sola implementación puede permanecer concreto.
- **Modularización gradual:** primero hacer cumplir la dirección dentro de `:app`. Separar módulos Gradle cuando haya una frontera estable y un beneficio verificable de aislamiento, pruebas o compilación. Mantener el grafo sin ciclos; evitar un módulo «común» que acumule utilidades específicas. Las integraciones entre capacidades usan contratos públicos o se coordinan en la composición.

**Revisión por capacidad:** un cambio es mantenible si se puede localizar el dueño de la regla, seguir la operación desde su entrada hasta su resultado y probarla sin levantar capas ajenas. La verificación arquitectónica empieza por imports; al separar módulos, las dependencias de Gradle hacen cumplir la frontera. Revisar también las referencias calificadas y el uso de singletons: un chequeo de imports por sí solo no detecta todos los acoplamientos.

---

## 1. Línea base medida (15-dic-2026)

Datos obtenidos del árbol actual; sirven para comparar avance. Los conteos heurísticos (duplicación, colores) son indicadores de magnitud, no defectos uno a uno.

| Métrica | Valor actual |
|---|---|
| Archivos Kotlin de producción / líneas | 571 / ≈107.200 (`app/src/main/java`) |
| Archivos de prueba | 210 (`test` + `androidTest`) |
| Última cifra de pruebas JVM registrada | 1.335 pruebas en 194 suites ([PRUEBAS.md](PRUEBAS.md), 13-dic-2026; reconfirmar al iniciar) |
| Módulos Gradle | 1 (`:app`) |
| Funciones de nivel superior >100 líneas | 66 de 490 |
| Duplicación: bloques de 8 líneas no triviales idénticos en ≥2 archivos | 297 |
| Definiciones `@Composable` / nombres únicos | 433 / 416 (17 nombres repetidos) |
| Colores `Color(0x…)` fuera de `gui/theme` | 196 |
| Llamadas `RoundedCornerShape(...)` | 474 (15+ valores distintos) |
| `collectAsState()` / `collectAsStateWithLifecycle` | 61 en 26 archivos / 0 |
| `Text("…")` literales / `stringResource` | ≈484 / 0 (`strings.xml` solo tiene `app_name`) |
| `runCatching` en producción | 764 |
| `object` de nivel superior en `feature` + `data` | ≥100 |
| Archivos `feature/` que importan `data.*` | 15 |
| Archivos `gui/` que importan `data.*` | 4 |
| Imports Android en `domain/` | 1 (`SyncLogger.kt:3`) |
| Bucles `while (true)` | ≈37 (mezcla de animaciones y sondeo) |
| Formateo de fechas | 10 puntos ad-hoc + 1 helper compartido, con al menos 3 patrones distintos |
| Constructores de `EncryptedSharedPreferences` | 5 archivos |

### 1.1 Archivos más grandes (candidatos a división)

| Líneas | Archivo |
|---:|---|
| 2596 | `feature/llamadas/GestorLlamadasYAudio.kt` |
| 2083 | `gui/comunidad/ComunidadDetalleScreen.kt` |
| 1895 | `gui/tamagotchi/PetCanvas.kt` |
| 1786 | `data/mesh/sync/CommunityMeshSyncManager.kt` |
| 1478 | `gui/mapa/ContenidoRadar.kt` |
| 1441 | `feature/miausnake/ui/host/MiauSnakeEnMichi.kt` |
| 1433 | `data/mesh/GattMensajeriaManager.kt` |
| 1296 | `gui/comunidad/ComunidadesScreen.kt` |
| 1261 | `gui/tamagotchi/PixelHabitatBackground.kt` |
| 1118 | `gui/tamagotchi/PetScreen.kt` |
| 1093 | `gui/mapa/MapaScreen.kt` |
| 1089 | `ContenedorApp.kt` |

### 1.2 Cómo se midió

- Líneas y conteos: `wc -l`, `grep -rn`, `find` sobre `app/src/main/java` (excluyendo `gui/theme` en colores).
- Duplicación: normalización de espacios y detección de secuencias idénticas de 8 líneas no triviales (sin imports, comentarios ni llaves sueltas) compartidas por ≥2 archivos. Es una cita inferior: no detecta duplicación semántica con nombres distintos.
- Funciones largas: emparejamiento de llaves desde la firma de cada `fun`.
- Composables: extracción de nombres de funciones anotadas con `@Composable`.
- Tamaño de la suite: [PRUEBAS.md](PRUEBAS.md); el conteo exacto se fijará al ejecutar la fase 0.

---

## 2. Hallazgos y acciones

Severidad: **A** = alto impacto estructural, **B** = medio, **C** = mejora acotada.
La columna "Riesgo" mide el riesgo de **romper comportamiento** al ejecutar la acción.

### 2.1 Arquitectura y SOLID

| ID | Sev. | Hallazgo y evidencia | Acción propuesta | Riesgo |
|---|---|---|---|---|
| EST-ARQ-01 | A | **`ContenedorApp.kt` (1089 líneas) concentra DI, infraestructura, red, permisos, cifrado y sincronización.** Instancia BLE/LAN/relay/Room, registra `NetworkCallback` e `init` con bucles y sincronizaciones (p. ej. líneas 527–700) y contiene lógica de cifrado/audiencia de chats restringidos (158–275). | Extraer módulos de composición (`ModuloLocal`, `ModuloIdentidad`, `ModuloMesh`, `ModuloProximidad`) y un orquestador de arranque/sincronización. `ContenedorApp` queda como fachada estable que delega. Mantener exactamente los mismos objetos únicos y su orden de creación. | Medio |
| EST-ARQ-02 | A | **Service locator / singletons ocultos.** `ContenedorApp` y otros puntos usan objetos globales (`GestorSesionLocal`, `GestorAmistades`) y hay ≥100 `object` en `feature`/`data`; dificulta pruebas y sustitución. | Introducir interfaces de dominio para sesión/amistades y pasar instancias desde el contenedor. Empezar por los consumidores del contenedor, sin cambiar firmas públicas de objetos hasta migrar todos los usos. | Medio |
| EST-ARQ-03 | A | **Inversión de dependencias incompleta.** 15 archivos de `feature/` y 4 de `gui/` importan implementaciones concretas de `data/`. Ejemplos: `ChatViewModel` recibe `data.mesh.GestorPerfilMediaBle`; `MuralesScreen` importa `RepositorioMuralesLocal`. | Definir contratos en `domain/repository` para capacidades usadas por presentación (medios de perfil, murales, etc.) e inyectar implementaciones desde el contenedor. Nombres y comportamiento idénticos. | Medio |
| EST-ARQ-04 | B | **Dominio con dependencia Android.** El `SyncLogger` original importa `android.util.Log`, pero sus consumidores son todos de infraestructura. | Ubicar el logger en `data/diagnostico`. No hace falta un contrato en dominio mientras no tenga consumidores allí. Mantener formato y prefijo `SYNC` de los mensajes. | Bajo |
| EST-ARQ-05 | A | **`ChatViewModel` (622 líneas) con demasiadas responsabilidades.** Constructor con 11 parámetros, 6 opcionales/nullables (líneas 31–42); mezcla E2EE, sondeo, moderación, estado UI, mapas mutables y jobs manuales. | Extraer casos de uso/colaboradores (`ObservarMensajes`, `EnviarMensaje`, `ResolverClaveE2ee`, `Moderar`, `SincronizarPendientes`) y reducer de estado. Contratos observables idénticos y mismas claves de deduplicación. | Medio |
| EST-ARQ-06 | A | **Funciones gigantes y baja legibilidad.** 66 funciones >100 líneas; p. ej. `PetCanvas` (848), `ChatScreen` (774), `EditorImagenPerfilDialog` (495), `MiauSnakeEnMichi` (451), `MichiImmersiveScene` (418). | Extracción pura de subcomposables/funciones privadas, una pantalla por tarea. No cambiar árbol de composición ni parámetros visuales. | Bajo–Medio |
| EST-ARQ-07 | B | **Frontera difusa entre `gui/` y `feature/`.** Existen `gui/auth` y `feature/auth`, ambos con lógica de auth; nombres mezclan español e inglés (`ChatScreen`, `ItemsListaChat`, `GestorLlamadasYAudio`). | Organizar por capacidad según la §0.1. Separar presentación y reglas de sus adaptadores aunque pertenezcan al mismo área. Mover primero archivos sin dependencias cruzadas; renombrados en cambios separados. | Medio |
| EST-ARQ-08 | B | **La arquitectura no está impuesta por el compilador.** Un solo módulo Gradle; nada impide que `domain` importe Android o que `feature` importe `data`. | Fase 0: reglas automáticas (Konsist/Detekt) sobre el módulo actual con línea base. Fase 4: modularización Gradle (`:core:domain`, `:core:data`, `:feature:*`) cuando el código ya respete las direcciones. | Bajo (reglas) / Medio (módulos) |
| EST-ARQ-09 | C | **Acoplamiento de UI al contenedor.** `AreteNavHost` y pantallas reciben `ContenedorApp` como parámetro. | Tras ARQ-01/03, inyectar solo ViewModels/factorías; mantener el grafo de navegación igual. | Medio |
| EST-ARQ-10 | C | **Manejo de errores silencioso.** 764 `runCatching` y varios `catch { /* ignorar */ }`. | No cambiarlos en bloque. Donde se toque una zona, registrar fallo con el logger existente sin alterar el valor de retorno ni el flujo. Un cambio de política de errores sería otro plan. | Bajo |

### 2.2 Duplicación y reutilización

| ID | Sev. | Hallazgo y evidencia | Acción propuesta | Riesgo |
|---|---|---|---|---|
| EST-DUP-01 | A | **Iconografía duplicada.** `PetIcons.kt`, `SnakeIcons.kt` y `AhorcadoIcons.kt` (952 líneas en total) redefinen `Play`, `Back`, `Close`, `Trophy`, `Cat`, `Star`, `Pause`; varios nombres aparecen en 2–3 archivos. | Extraer un catálogo único de iconos (`gui/theme/icons` o módulo de diseño) con los mismos trazos y tamaños por defecto. Conservar alias si algún módulo externo los usa. Verificar con capturas antes/después en claro/oscuro. | Bajo visual |
| EST-DUP-02 | A | **Hubs de minijuego casi idénticos.** `Inicio` repetido en `MatchHub`, `ChallengeHub` y `DueloHub`; `TabCercano`, `Aviso` y `CajaAviso` repetidos entre `ahorcado` y `miausnake`; misma columna con scroll y mismos contenedores de tarjeta. | Crear componentes compartidos de hub (`HubScaffold`, `HubHeader`, `HubCard`, `AvisoBanner`) y adoptarlos pantalla por pantalla. Mantener textos, tamaños y orden de elementos. | Bajo |
| EST-DUP-03 | B | **Estados de carga/error duplicados.** `PantallaCargando` y `PantallaError` existen por separado en `MapaScreen.kt` y `PantallaIdentidad.kt`. | Unificar en `gui/theme` (`EstadoCargando`, `EstadoError`) con parámetros para las dos variantes actuales; sustituir usos sin cambiar diseño. | Bajo |
| EST-DUP-04 | A | **Creación de `EncryptedSharedPreferences` duplicada en 5 archivos:** `CifradorE2eeAndroid.kt`, `GestorIdentidadEcdsa.kt`, `PinesIdentidad.kt`, `IdentityManager.kt`, `DeviceKeyManager.kt` (dos bloques). | Factoría única `PreferenciasCifradasFactory` que reproduzca **exactamente** nombres de archivo, `MasterKey`, esquemas y manejo de error de cada llamada. Prueba instrumentada/Robolectric que abra prefs creadas con la lógica anterior y lea claves existentes. | **Alto** (datos cifrados) |
| EST-DUP-05 | B | **Utilidades hexadecimales duplicadas e ineficientes.** `EpochKeyStorageProtector.kt:119` y `HttpRelayTransport.kt:225` reimplementan decodificación; `CommunityRepositoryLocal`, `RepositorioComunidadesLocalFirst` y `CommunityMeshSyncManager` envuelven `toHex`/`hexToByteArray`. `HexExtensions.toHex()` usa `"%02x".format(it)` por byte y `hexToByteArray()` hace `substring` por byte. | Unificar en `HexExtensions`, preservando el comportamiento actual (incluido el trato de longitud impar) con pruebas de equivalencia. Optimizar con tabla de conversión y prueba de rendimiento; comparar resultados con la implementación antigua para entradas válidas, vacías e impares. | Bajo |
| EST-DUP-06 | A | **Formateo de fechas disperso.** 10 puntos con `SimpleDateFormat` propio y patrones distintos (`EventoDetalleScreen:527`, `CrearEventoScreen:270`, `VisitasScreen:197`, `ItemsListaChat:681`, `MichiMemoryDialog:111`, `PetSuperPanel:112`, `DialogoChatMichi:153`, `MuralesScreen:480`, `ComunidadesScreen:1201`, `ComunidadDetalleViewModel:541`) más `formatearFechaCorta` en `ComponentesSociales.kt:138`. | Centralizar en `domain/util/FormatoFecha` (o `gui/theme`) con un formateador nombrado por patrón. **No unificar patrones distintos**: cada llamada debe producir el mismo texto que antes, incluido idioma/locale. Pruebas con fechas fijas y zonas horarias. | Bajo–Medio (texto visible) |
| EST-DUP-07 | A | **Tarjetas, cabeceras y filas repetidas entre pantallas.** Bloques idénticos de 8 líneas en `ComunidadesScreen`, `ComunidadDetalleScreen` y `EventoDetalleScreen`; también entre `MiauSnakePlayScreen` y `MiauSnakeCompetitiveScreen` (chip superior), y entre `CartasPerfilPublico` y `CartasContenido`. | Inventariar cada bloque con captura; crear `TarjetaTactica`, `CabeceraSeccion`, `FilaMeta`, `ChipFlotante` en el sistema de diseño y sustituir solo donde el resultado sea idéntico. Si una variante difiere en un `dp` o color, parametrizar o dejar fuera. | Bajo visual |
| EST-DUP-08 | B | **Formularios y diálogos parecidos.** `LoginScreen`/`RegistroScreen` repiten estructura de campos; `DialogoEulaNormas`/`DialogoConfirmarEliminarCuenta` repiten diálogo; `DialogoPergaminoObra`/`DialogoChatMichi` comparten estructura. | Extraer `CampoFormulario`, `DialogoConfirmacion` y `DialogoPergamino` reutilizables, manteniendo textos, validaciones y botones exactos. | Bajo–Medio |
| EST-DUP-09 | A | **Tokens visuales dispersos.** 196 `Color(0x…)` fuera de `gui/theme`; valores de radio repetidos (474 usos: 14.dp, 8.dp, 12.dp, 10.dp, 16.dp…); decenas de `copy(alpha = …)` repetidos; conviven `Arete_SocialTheme`, `PetGameTheme` (no-op), `PetPalette`, `RadarPalette`, `GamePalette`, `MichiMapPalette` y paletas locales de minijuegos. | Definir tokens semánticos de color, forma, espaciado y opacidad en `gui/theme` (mismos valores hexadecimales). Migrar pantalla por pantalla; los colores propios de juegos se mueven a su archivo de paleta, no al tema global. No cambiar el valor de ningún token. | Bajo visual |
| EST-DUP-10 | C | **Patrones repetidos de UI/estado.** Misma columna con `verticalScroll` + `padding` + `spacedBy(12.dp)` en hubs de juego; mismos `Box` con `clip`/`border`/`background` en chips de juego. | Incluir en los componentes de EST-DUP-02/07; no crear abstracciones de una sola línea que reduzcan legibilidad. | Bajo |
| EST-DUP-11 | C | **Envoltorios triviales de hex.** `bytesToHex`/`hexToBytes` privados que solo delegan en `HexExtensions` en 3 clases de `data/`. | Eliminar los envoltorios y llamar directamente a las extensiones cuando se toque cada archivo. Sin cambio de comportamiento. | Bajo |

### 2.3 Eficiencia y optimización

| ID | Sev. | Hallazgo y evidencia | Acción propuesta | Riesgo |
|---|---|---|---|---|
| EST-REN-01 | A | **Colección de flujos sin ciclo de vida.** 61 `collectAsState()` en 26 archivos; 0 `collectAsStateWithLifecycle()`; `lifecycle-runtime-compose` no está en dependencias. | Añadir `androidx.lifecycle:lifecycle-runtime-compose` y migrar las colecciones de UI a `collectAsStateWithLifecycle()`. Mismo `StateFlow`/`State` resultante en primer plano; en segundo plano deja de recolectar. Verificar pantallas con estado compartido y navegación. | Bajo |
| EST-REN-02 | B | **Sondeo por `delay` en bucles.** ≈37 `while (true)`; varios son animación legítima (`PetScene`, `PixelHabitatBackground`, `MichiImmersiveScene`, `EstadoCamaraOsm`), pero hay sondeos fijos en `ContenedorApp.kt:590` (15 s), `PerfilViewModel.kt:120`, `PetViewModel.kt:120`, `MatchCoordinator.kt:184`, entre otros. | Clasificar cada bucle en "animación" (no tocar) o "sondeo". Solo en sondeos: sustituir por flujos/eventos existentes cuando los haya; si no, centralizar intervalo y cancelación estructurada. No reducir intervalos sin prueba; comparar consumo y latencia antes/después. | Medio |
| EST-REN-03 | B | **Expresiones regulares compiladas en llamadas.** `Regex(...)` dentro de funciones o bucles: `AlmacenMediaPerfil.kt:75`, `GestorArchivosLan.kt:256`, `CommunityMeshSyncManager.kt:1118`, `RecoveryManager.kt:103`, `PixelHabitatBackground.kt:63/118/141`, `ValidadorTextoSocial.kt:74`. | Elevar a `private val` en el companion/archivo cuando la expresión sea constante. Pruebas de equivalencia con casos válidos e inválidos. Solo priorizar las que estén en rutas calientes según medición. | Bajo |
| EST-REN-04 | B | **Coste por llamada en utilidades calientes.** `toHex()` con `String.format` por byte; `SimpleDateFormat` nuevo por render en varios componentes; `RoundedCornerShape(...)` y `Color(0x…)` recreados en composición. | Formateadores reutilizables (como el `ThreadLocal` de `ComponentesSociales`) o `DateTimeFormatter`; `toHex` optimizado (EST-DUP-05); tokens/`remember` para formas y colores. Medir con benchmark unitario/macrobenchmark donde aplique. | Bajo |
| EST-REN-05 | B | **Listas y recomposición sin medición.** 47 `LazyColumn`/`LazyRow`; 339 `remember {}`; 0 `derivedStateOf`. No se sabe cuántas listas carecen de `key` estable ni cuántas lambdas inestables provocan recomposición. | Activar Compose compiler metrics/reports y Macrobenchmark (o perfilador) en una pantalla representativa (chat, radar, mural). Añadir `key` en listas sin clave donde el orden pueda cambiar; usar `derivedStateOf` solo en estados derivados costosos. Cambios guiados por medición. | Medio |
| EST-REN-06 | B | **Posibles accesos N+1 en datos.** Bucles con llamadas a DAO/repositorio: `CommunityRepositoryLocal.kt:206`, `GestorEventosBle.kt:351/407`, `RepositorioMensajesHibrido.kt:492/718`, `CommunityMeshSyncManager.kt:445/696`. No se ha medido si son rutas calientes. | Perfilar primero con datos representativos. Si procede, sustituir por consultas por lote o transacciones manteniendo resultados idénticos; si implica cambiar consultas Room, pruebas de migración/resultado antes de tocar. | Medio |
| EST-REN-07 | C | **Lienzos grandes y animación.** `PetCanvas` (848 líneas), `PixelHabitatBackground` (1261), `MichiImmersiveScene` redibujan con bucles de frames; pueden ser costosos en dispositivos modestos. | No refactorizar animaciones por estética. Medir jank/CPU con macrobenchmark o perfilador; si hay problema, optimizar solo lo medido (caché de paths/bitmaps, `drawWithCache`, `graphicsLayer`), comparando visualmente. | Medio |
| EST-REN-08 | C | **Compilación y entrega.** Release ya usa R8 (`isMinifyEnabled`, `isShrinkResources`). | Opcional y fuera de fases iniciales: baseline profiles/macrobenchmark de arranque si se decide invertir en rendimiento medible. No cambiar firma, versión ni pipeline sin necesidad. | Bajo |

### 2.4 Consistencia, legibilidad e intuitividad

| ID | Sev. | Hallazgo y evidencia | Acción propuesta | Riesgo |
|---|---|---|---|---|
| EST-LEG-01 | B | **Textos literales en toda la UI.** ≈484 `Text("…")` y solo `app_name` en `strings.xml`. | Opcional y en fase tardía: mover a `stringResource` conservando el texto exacto. Al ser un cambio masivo y puramente de recursos, se hará por lotes con verificación visual; si no se necesita multi-idioma, puede quedarse fuera sin afectar al resto. | Bajo–Medio |
| EST-LEG-02 | B | **Funciones largas difíciles de seguir** (ver EST-ARQ-06). | Regla de estilo para código nuevo/tocado: funciones ≤80 líneas salvo justificación; extraer bloques con nombres en español coherentes con el archivo. No reformatear archivos completos en el mismo commit que un cambio lógico. | Bajo |
| EST-LEG-03 | C | **Nombres y ubicaciones poco predecibles** (ver EST-ARQ-07). | Guía breve en `docs/ARQUITECTURA.md` o `CONTRIBUTING.md` con convención de paquetes y nombres; aplicar solo al mover archivos. | Bajo |
| EST-LEG-04 | C | **Comentarios y documentos desactualizados** respecto al árbol (p. ej. `ARQUITECTURA.md` afirma dominio sin Android). | Al cerrar EST-ARQ-04 y la modularización, actualizar `ARQUITECTURA.md` con el estado real. | Bajo |

---

## 3. Estructuras reutilizables propuestas

Sin crear módulos nuevos todavía; primero carpetas/objetos dentro de `:app`, luego se extraen en la fase 4.

| Destino | Contenido | Origen de duplicación |
|---|---|---|
| `gui/theme/tokens/` | Colores semánticos, formas (`Radii`), espaciados, opacidades | EST-DUP-09 |
| `gui/theme/components/` | `Radar*` existentes + `TarjetaTactica`, `CabeceraSeccion`, `FilaMeta`, `EstadoCargando`, `EstadoError`, `EstadoVacio`, `DialogoConfirmacion`, `ChipFlotante`, `CampoFormulario`, `AvisoBanner`, `HubScaffold` | EST-DUP-02, 03, 07, 08, 10 |
| `gui/theme/icons/` | Catálogo único de iconos Canvas (mascota, snake, ahorcado) | EST-DUP-01 |
| `domain/util/` | `HexExtensions`, `FormatoFecha`, validadores puros | EST-DUP-05, 06 |
| `data/local/prefs/` | `PreferenciasCifradasFactory` | EST-DUP-04 |
| `core` futuro | Logger, utilidades comunes, sistema de diseño | EST-ARQ-04, fase 4 |

**Criterio de reutilización:** extraer solo lo que se repite en ≥2 lugares reales y tiene el mismo comportamiento. Si dos usos difieren en texto, tamaño o formato visible, se parametriza explícitamente o no se unifica.

### 3.1 Reutilizar primero lo que ya funciona

Para cada extracción, identificar la implementación existente que sirve de base, los consumidores reales y qué parte del comportamiento comparten. Conservar las diferencias que respondan al producto o a un contrato de seguridad.

| Área | Base existente y mejora concreta | Límite de lo compartido |
|---|---|---|
| **Imágenes de perfil, Mural y portadas** | `EditorImagenPerfil` ya decodifica con muestreo; `AlmacenMediaPerfil` calcula SHA‑256, genera miniaturas y escribe de forma atómica. Aprovechar esas piezas al unificar la importación desde URI y el almacenamiento verificado. | Cada medio conserva sus límites, variantes, retención y audiencia. Aplicar límites nuevos, mover trabajo fuera del hilo de UI o cambiar el tratamiento de errores pertenece a `DAT-01`/`DAT-02`. |
| **Perfil y bitácora** | Reutilizar `ResolverPerfiles`, `RepositorioPublicacionesPerfil` y el reemplazo transaccional de `PeerSectionDao`. Dar a presentación una sola fuente observable para cada sección en lugar de volver a mezclar copias heredadas. | La cuenta local, el autor y la revisión forman parte del alcance del dato. Cambios de comportamiento de baja o migración corresponden a `BIT-04`/`BIT-05`. |
| **Mural, Gaceta y Archivos** | Reusar `PublicacionMural` si representa el mismo contenido y consultar `CommunityRepositoryLocal` como base de autoridad. Extraer operaciones comunes de almacenamiento y lectura verificable donde tengan los mismos requisitos. | Conservar las reglas de autoría, rol y visibilidad por canal. Un modelo de contenido compartido no implica el mismo permiso para leer, publicar o replicar. |
| **Transferencia de medios** | `GestorPerfilMediaBle` y `GestorArchivosLan` ofrecen dos casos para comparar. Compartir validación de tamaño/hash y resultados de transferencia donde coincidan; usar `ProteccionMesh` como referencia para medir el tamaño final de los sobres protegidos. | Mantener independientes el reensamblado BLE y la reanudación LAN. Cambios en fragmentación, confirmaciones o reintentos se prueban como correcciones de `RED-01`–`RED-04` o de los hallazgos de medios correspondientes. |
| **UI y utilidades** | Extender los componentes de `gui/theme` y las utilidades existentes antes de crear otro catálogo. Candidatos iniciales: hex, formateo de fechas, estados de carga/error y tarjetas que ya tengan variantes conocidas. | Unificar salidas equivalentes con pruebas. Dos iconos con el mismo nombre no tienen necesariamente el mismo trazo; tampoco se deben unificar dos formatos de fecha distintos. |

**Qué mejorar aunque no haya duplicación:** separar operaciones que hoy mezclan persistencia, transporte y presentación; acortar el alcance de estado y trabajos que viven más de lo necesario; dar nombres explícitos a resultados que hoy se confunden, como «aceptado por el enlace» y «guardado por el destinatario». La extracción conserva los resultados actuales; corregir un resultado incorrecto requiere una prueba de regresión y un cambio funcional separado.

### 3.2 Extensibilidad comprobable: agregar un juego a Michi

**Todos los juegos de Michi deben tener juego con pares cercanos y un modo multijugador.** Pueden ofrecer además práctica individual. `PetScreen` conoce directamente los coordinadores, los diálogos y los resultados de Miau Snake y Ahorcado. Ya existen dos bases que conviene conservar: los contratos de transporte `MatchTransport` y `AhorcadoTransport`, y las sesiones de `PetRepository`, que registran la actividad de cuidado y evitan reclamar una recompensa dos veces.

- **Anfitrión común:** Michi se encarga de abrir y cerrar el juego seleccionado, gestionar retroceso e interrupciones y mostrar el resultado. Un catálogo explícito, definido en la composición, registra cada juego con una clave estable, su nombre, cómo se presenta y desde qué entradas existentes puede abrirse (por ejemplo, Comer, Analizar o el túnel). Las entradas temáticas conservan su comportamiento y no se exige que todos los juegos aparezcan en todos los lugares.
- **Cada juego es dueño de sus reglas:** conserva su pantalla, coordinador, guardado y política de resultado. El adaptador de cada juego traduce al anfitrión el resultado que necesita la UI. Las recompensas se tramitan por el contrato actual de sesiones; ni la pantalla del juego ni el catálogo escriben directamente en el estado de Michi.
- **Servicios sociales compartidos:** reutilizar descubrimiento de pares cercanos y rutas verificadas, invitación/aceptación, estado de conexión y cierre de partida. El juego recibe esos servicios por contrato, sin implementar escaneo ni hablar directamente con BLE o Wi‑Fi LAN. La presencia de un par y la existencia de una ruta apta para jugar se muestran por separado. Cada juego conserva sus reglas y decide si la partida es cooperativa, competitiva o ambas; una partida por Internet sin cercanía no sustituye al modo cercano.
- **Compatibilidad de la migración:** partir de los adaptadores y protocolos existentes; conservar recompensas y recuerdos persistidos. Si un juego no cumple el requisito social en alguna ruta prevista, registrar la brecha y resolverla como corrección funcional separada del refactor. El acceso directo desde el hábitat o los retos remotos pueden variar por juego.
- **Criterio de aceptación:** migrar Miau Snake y Ahorcado con paridad y comprobar sus rutas actuales, incluido el túnel de Miau Snake, la interrupción por llamada y el cierre sin doble recompensa. Registrar un tercer juego ficticio y probar con dos pares simulados el descubrimiento, invitación, aceptación, intercambio de jugadas y desconexión. Para darlo de alta solo se añaden su implementación y su registro, sin tocar `PetScreen`, los otros juegos ni el almacén de sesiones. La verificación física de los juegos existentes se hace con el APK R8 final.

**Avance del anfitrión:** el catálogo inicial de pantallas vive en `gui/tamagotchi/JuegosMichi.kt`. `PetScreen` monta la pantalla por ID y recibe un resultado común de presentación. Las dos entradas conservan sus coordinadores y claves de ViewModel; el giro, el túnel y la apertura del hábitat siguen en la pantalla hasta su siguiente extracción. Pasaron **1.356 pruebas JVM en 202 suites**, con las comprobaciones de las entradas Comer, Túnel y Analizar actualizadas al catálogo, y **una prueba instrumentada** de montaje y cierre de un juego ficticio registrado en Android 14. Aún falta la API social compartida y la partida entre dos pares simulados.

**Primer servicio social compartido:** `feature/juegos/mesh/CanalLocalJuegoMichi.kt` reúne el envío y el filtro de destinatario de Miau Snake y Ahorcado. Firma una vez, usa solo rutas BLE/LAN y conserva el reenvío local en modo automático. Cada juego mantiene su canal, codec, acuerdos de partida y política de preparación de enlace. Pasaron **609 pruebas JVM en 67 suites**, incluidas cuatro pruebas específicas del canal y las regresiones de ambos juegos.

**Descubrimiento compartido:** `feature/juegos/mesh/DescubrimientoJuegosMichi.kt` normaliza identidades y separa lo observado por BLE/LAN de los enlaces que informa el router. Miau Snake reutiliza la fusión y mantiene su orden y sus etiquetas; Ahorcado reutiliza la proyección del detector híbrido y mantiene su exclusión de pares solo por GPS. Pasaron **612 pruebas JVM en 68 suites**, incluidas las regresiones de ambos juegos y tres pruebas nuevas de fusión, identidad y filtrado GPS. Aún falta integrar el ciclo compartido de invitación, partida y desconexión.

**Invitaciones fuera de Michi:** con sesión y transporte activo, una invitación recibida debe generar un aviso aunque la persona esté en otra pantalla de Aréte o la app esté en segundo plano y Android permita las notificaciones. El receptor de sesión filtra por cuenta y remitente, omite bloqueados y muestra un solo aviso por partida; lo retira al recibir la salida, al cerrar sesión o al caducar. El aviso abre el juego en la invitación, donde la persona puede aceptar o rechazar; abrir el aviso por sí solo no acepta nada. El intent lleva un identificador opaco, que se resuelve solo contra una invitación vigente de la cuenta actual.

**Verificación:** Android 14 confirmó que se publica y retira el aviso sin abrir Michi. Tras agregar la navegación directa, compilaron los APK de depuración y de pruebas y pasaron **14 pruebas JVM**. La regresión del duelo comprueba que restaurar la invitación abre la fase de invitado y que el coordinador no envía la aceptación hasta invocar «Aceptar». El recorrido completo desde el aviso se mantiene en la matriz final con teléfonos.

**Apertura de un reto concreto:** el canal se suscribe antes de entregar la invitación guardada, para poder recibir una cancelación mientras se monta el juego. Los adaptadores de acceso directo reciben únicamente la sesión y el remitente seleccionados; si ya no hay una invitación activa, la pantalla ofrece volver en lugar de abrir el vestíbulo general. Las regresiones de este lote comprueban cancelación durante la apertura y retos simultáneos. La prueba en Android 14 también confirmó que dos avisos simultáneos tienen destinos distintos y que retirar uno deja intacto el otro; tras el bloqueo de la instalación por streaming, el reintento con `adb install --no-streaming` completó la prueba en 2,3 s.

**Registro de invitaciones:** `CatalogoInvitacionesMichi.kt` registra lectores por canal. Los adaptadores de Snake y Ahorcado interpretan sus propios sobres e identifican el juego y el modo; el receptor aplica las comprobaciones comunes y la notificación y la pantalla usan esos datos directamente. Para agregar un juego, su lector y su pantalla se registran en la composición. Pasaron **1.371 pruebas JVM en 205 suites**, sin fallos ni omisiones, incluidos cuatro casos del receptor y el registro de un lector ficticio. Se generaron los APK de depuración y de pruebas.

**Canales de juego en mesh:** la lista exacta de `ProtocoloCanalesMesh` alimenta la clasificación como control P2P y la consultan el enrutador, GATT y Wi‑Fi LAN. Registrar un canal adicional allí evita repetir su ID en cada transporte. Snake y Ahorcado conservan los identificadores de sus protocolos; la vía HMAC y las reglas para giros y snapshots de Snake siguen limitadas a su canal. Pasaron **1.377 pruebas JVM en 207 suites**, sin fallos ni omisiones, y se generó el APK de depuración. Las nuevas pruebas verifican que los lectores de producción usen canales registrados y que el enrutador tolera el desfase de reloj en los canales de juego existentes, sin aplicar esa regla a un identificador parecido.

**Verificación del registro en Android 14:** con los APK reconstruidos, pasaron por separado la publicación y retirada independiente de dos avisos con `PendingIntent` distintos, el montaje y cierre del juego ficticio y la lectura de los sprites empaquetados. El primer arranque agotó el tiempo antes de que el ejecutor emitiera un resultado. En el reintento se esperó a que las colas de difusión del sistema quedaran inactivas antes de reinstalar y ejecutar las pruebas.

**Cierre compartido:** `feature/juegos/partida/SesionesCerradas.kt` reúne el historial de los 20 cierres recientes que usan Miau Snake y los modos duelo y cooperativo de Ahorcado. Cada coordinador conserva su propio historial y sus reglas de partida. Pasaron **27 pruebas JVM en cinco suites**, incluida la regresión que comprueba que una invitación tardía no reaparece tras rechazarla y cerrar la pantalla.

**Admisión compartida:** `feature/juegos/partida/AdmisionRetosMichi.kt` usa ese historial para decidir si se presenta el reto al usuario, se ignora o corresponde responder «ocupado». Los tres coordinadores conservan su propio candado de partida y el código de respuesta de su protocolo. Pasaron **622 pruebas JVM en 70 suites**, sin fallos ni omisiones, incluidas las regresiones de los dos juegos y las comprobaciones de repetición, cierre y límite de respuestas «ocupado» por remitente.

**Partida con dos pares simulados:** `PartidaMichiSimuladaTest` añade un juego ficticio con su propio canal y lector. Pasaron los recorridos por BLE y LAN simulados: descubrimiento mutuo, aviso, recuperación de la invitación sin enviar una aceptación, aceptación explícita, intercambio de dos jugadas y cierre con retirada del aviso. Tras cortar el enlace, el par deja de aparecer y no se puede enviar otra jugada. La suite completa pasó **1.375 pruebas JVM en 207 suites**, sin fallos ni omisiones. Los routers del ensayo simulan las radios; las rutas físicas y la apertura por toque del aviso siguen en la matriz del APK R8 final.

### 3.3 Identidad compartida: recursos y componentes de Michi

Los nuevos juegos y escenas deben poder usar la identidad de Michi sin copiar archivos ni depender del código privado de otra pantalla. La referencia visual es el [sistema pixel art de Michi](diseno/SISTEMA_MICHI_PIXEL_ART.md). Se parte de los recursos y comportamientos actuales, incluidos los manifiestos de arte de los juegos y el renderizado con filtrado desactivado de `PetCanvas` y `PixelHabitatBackground`.

- **Catálogo público de Michi:** identificar los sprites, retratos, expresiones, iconos, animaciones, sonidos y elementos del hábitat que ya sean reutilizables. Exponerlos por significado —por ejemplo, retrato en reposo, reacción de celebración o icono de recompensa—, sin que el consumidor conozca rutas de archivo ni coordenadas de spritesheets. Usar referencias de recursos o manifiestos existentes donde ya resuelvan esa función; no convertir cada archivo en parte de la API. Mantener origen y créditos de cada recurso compartido.
- **Presentación común:** ofrecer paleta semántica, tamaños, escala de píxel entero, tiempos de animación y componentes como cabecera, botones y tarjeta de resultado. El anfitrión facilita una representación de Michi con los rasgos que ya muestra (por ejemplo, pelaje, expresión o etapa, cuando correspondan), sin entregar al juego acceso al estado mutable de la mascota. Los sonidos y animaciones compartidos respetan los ajustes aplicables de Michi y se detienen al cerrar el juego.
- **Propiedad de los recursos:** lo común vive en la capa de presentación compartida de Michi; tableros, niveles y variantes artísticas propias quedan en cada juego. No se duplican archivos idénticos ni se fuerza una sola paleta sobre juegos existentes. En la primera migración se conservan las rutas y los manifiestos que consumen los validadores; cualquier traslado posterior se verifica en el APK R8.
- **Criterio de aceptación:** el tercer juego de prueba muestra a Michi, un icono y una tarjeta de resultado usando el catálogo y los componentes compartidos, sin copiar recursos ni cargar archivos privados de Miau Snake o Ahorcado. Comprobar que todos los recursos que declara el catálogo resuelven en el APK y comparar capturas de los dos juegos existentes antes y después. Verificar también escala sin desenfoque, ajustes de audio/movimiento y cierre de la escena.

**Primeros recursos compartidos:** `gui/tamagotchi/theme/SpritesMichi.kt` expone la ilustración de reposo por etapa y orientación, extraída de la transición de evolución de `PetCanvas`. La comparación con el código previo conserva las **17 referencias** y confirma que los archivos existen. El acceso de Michi en el mapa y la cabecera del chat usan el mismo rostro de marca de `PixelUiArt`; conservan el tamaño y el filtrado anteriores. Ese lote pasó **46 pruebas JVM en 13 suites**.

**Consumo del catálogo:** el arte de acceso y el juego ficticio utilizan `RetratoMichiEnReposo`; el arte de acceso conserva el recurso del adulto de frente, los 68 dp y `ContentScale.Fit`. El juego ficticio usa además el icono de trofeo y una tarjeta compartida. Tras un primer intento fuera de tiempo, pasaron por separado las dos pruebas en Android 14: lectura de los 17 sprites empaquetados y montaje y cierre del juego ficticio con los componentes compartidos. La comparación de capturas sigue pendiente.

### 3.4 Extensión funcional propuesta: recompensas y trofeos de Michi

Michi ya concede XP mediante las sesiones de juego y muestra logros sociales en el Mundo Social. La extensión aprovecharía esas piezas: la **recompensa** es lo que se obtiene por una partida válida; el **trofeo** queda guardado al alcanzar un hito. Se implementa en un cambio funcional separado, después de estabilizar el anfitrión y probar partidas entre dos pares simulados.

- **Una galería en Progreso:** mostrar trofeos conseguidos y pendientes, de cada juego y de todo Michi, con iconos del catálogo compartido. Empezar por hitos que refuercen el juego social, como «Primera partida cercana» y «Completa una partida en dos juegos distintos». Reutilizar la presentación de logros sociales donde encaje y conservar los logros existentes.
- **Un solo lugar que concede recompensas:** cada juego aporta el resultado; la lógica de Michi decide si concede XP o desbloquea un trofeo. La celebración de la pantalla solo muestra lo concedido. El juego no escribe directamente en el saldo, los trofeos ni el progreso de Michi.
- **Registro por cuenta:** identificar de forma estable el juego, la sesión y el trofeo. Repetir el cierre, reconectar o reiniciar no debe conceder lo mismo dos veces. Guardar el resultado antes de anunciar el premio; una invitación aceptada o una partida sin resultado confirmado no basta para conceder un trofeo de partida completada.
- **Primera entrega:** reutilizar el XP de juegos con sus límites actuales y añadir trofeos locales. Verificar desbloqueo, cierre duplicado, abandono, reinicio y cambio de cuenta. Si se incluye en el APK final, añadir estos casos a las regresiones del candidato.

---

## 4. Fases de ejecución

Orden pensado para maximizar seguridad y reducir riesgo acumulado. Cada fase termina con CI completo y revisión de métricas.

Las fases 0–4 se completan antes de la [verificación final con teléfonos](PLAN_IMPLEMENTACION_AUDITORIA.md#verificación-final-con-dos-teléfonos-del-release-con-r8). Las correcciones de auditoría pueden avanzar entre fases, en cambios separados de los refactors. Las comprobaciones automatizadas y en emulador se hacen durante la implementación; la validación física se reserva para un único release firmado con R8 que integre ambos planes.

### Fase 0 — Red de seguridad y medición

- Objetivo: poder refactorizar sin miedo y medir el avance.
- Acciones:
  1. Ejecutar y registrar línea base real: `testDebugUnitTest`, `lintDebug`, validadores y conteo de pruebas.
  2. Añadir pruebas de caracterización para lo que se va a extraer primero: hex (longitudes pares/impares/vacío/inválido), formatos de fecha (cada patrón y locale), iconos/estados visuales si es viable, y lectura de prefs cifradas existentes (instrumentada/Robolectric).
  3. Validar en CI los imports de `domain` hacia `android`/`androidx` y de `feature`/`gui` hacia `data`. El script `scripts/validar-direccion-dependencias.py` permite los imports ya inventariados en su línea base y falla solo ante nuevas entradas. Al migrar un import, retirarlo de la línea base.
  4. Preparar medición de rendimiento mínima: benchmark unitario de `toHex`/`hexToByteArray`; perfiles de una pantalla de chat y una de radar.
- Criterio de salida: pruebas nuevas pasan en el código actual; métricas iniciales archivadas en el PR/issue del plan.
- Riesgo: bajo.

**Avance del 16 de diciembre:** la suite base pasó con **1.346 pruebas JVM en 197 suites** (sin fallos, errores ni omisiones). `lintDebug` terminó con **0 errores y 344 avisos** en SARIF; el generador omitió algunas correcciones automáticas de `UseKtx`. Los validadores registraron integridad **10/10**, descentralización **4/4** y Miau Snake **13 OK**, con el aviso de cercanía pendiente de validación física. El validador de dirección de dependencias partió de **23 imports heredados y 0 nuevos**. Las **5 pruebas JVM de caracterización** de hexadecimal y del formateador compartido de fecha pasaron contra el código anterior a la extracción, por separado de la línea base. La prueba instrumentada de lectura de pines cifrados pasaba antes de la extracción en un emulador Android 14 con un AVD nuevo y aislado.

### Fase 1 — Utilidades, tokens y desacoplamientos de bajo riesgo

- Objetivo: eliminar duplicación pura y mejorar eficiencia sin tocar flujos.
- Tareas: EST-ARQ-04 (logger de dominio), EST-DUP-04 (factoría de prefs), EST-DUP-05/11 (hex), EST-DUP-06 (fechas), EST-DUP-09 (tokens de color/forma/opacidad), EST-REN-03 (regex constantes), EST-REN-01 (`collectAsStateWithLifecycle`).
- Criterio de salida:
  - 0 imports Android en `domain`.
  - 1 sola factoría de `EncryptedSharedPreferences`, con prueba de compatibilidad de lectura.
  - 0 `Color(0x…)` en pantallas (todos en tokens/paletas); mismos hex.
  - 0 `collectAsState()` en UI.
  - Pruebas de equivalencia de hex y fechas pasan; capturas de pantallas tocadas sin diferencias.
- Riesgo: bajo–alto solo en EST-DUP-04; mitigado con prueba de compatibilidad y revisión manual de nombres de prefs.

**Primer cambio (EST-DUP-05):** el codificador hexadecimal usa una tabla de dígitos y el decodificador evita cortar una cadena por cada byte válido. Inventarios mesh, lectura heredada de claves de época y relay HTTP reutilizan el decodificador. Se conservan sus políticas distintas ante longitudes impares: completar a la izquierda, ignorar el último dígito y devolver vacío, respectivamente. Pasaron **14 pruebas JVM en 6 suites**, incluidas las regresiones de hex, claves de época y sincronización comunitaria. Como medición local orientativa (JDK 21, mediana de siete muestras de 2.000 operaciones por caso), a 256 bytes la codificación pasó de **317 a 2,5 µs/op** y la decodificación de **11,4 a 3,1 µs/op**. La medición tuvo variación entre muestras y no representa latencia en Android.

**EST-DUP-11 (comunidades):** `RepositorioComunidadesLocalFirst`, `CommunityRepositoryLocal` y `CommunityMeshSyncManager` usan directamente las extensiones hexadecimales compartidas. Pasaron **32 pruebas JVM en 13 suites** del lote de comunidades, claves de época y hexadecimal.

**EST-DUP-09 (tema de Michi):** las acciones de cuidado y el aviso de enfermedad reutilizan la paleta de Michi. Las tarjetas y opciones de cuidado comparten la forma de 16 dp. Pasaron **34 pruebas JVM en 10 suites**, incluidas la equivalencia ARGB de las acciones y la forma de las tarjetas; queda pendiente la comparación de capturas.

**EST-ARQ-04:** `SyncLogger` pasa de dominio a `data/diagnostico`; se conserva su implementación y el prefijo `SYNC`. El control estático registra **0 imports de Android en dominio y 22 imports heredados** de presentación o aplicación hacia adaptadores.

**EST-DUP-04:** `PreferenciasCifradasFactory` centraliza la apertura. Los consumidores mantienen nombres de archivo, claves internas, reintentos y comportamiento ante fallos. La prueba instrumentada leyó pines escritos con el formato anterior tanto antes como después de la extracción en Android 14. Con la factoría nueva pasaron **1.351 pruebas JVM en 199 suites** y se generaron ambos APK de depuración.

**EST-DUP-06 (horas):** la lista de chat y el panel de Michi comparten el formato `HH:mm`, que conserva el idioma y la zona horaria vigentes. La prueba de caracterización pasó antes y después de la extracción, con tres combinaciones de idioma y zona; también pasó la prueba de fecha corta.

**EST-DUP-06 (fechas de pantalla):** los formatos inventariados de eventos, comunidades, visitas, Mural, cartas y Michi están reunidos en `domain/util/FormatoFecha.kt`. Cada salida conserva su patrón y su zona: el selector y el detalle de eventos siguen usando UTC y español de España; los formatos locales conservan los ajustes del dispositivo. Pasaron **4 pruebas JVM en 3 suites**, incluidos casos donde la fecha UTC y la local caen en días diferentes.

**EST-REN-01 (piloto):** el detalle de lugar recoge su `StateFlow` visible con `collectAsStateWithLifecycle()`. Pasó la prueba instrumentada en Android 14: al detener la colección se mantiene la última vista y al regresar se muestra el estado actualizado. El mismo patrón se aplicó a la vista de identidad y al detalle de evento; el lote compiló en debug y pasó **1.354 pruebas JVM en 201 suites**, sin fallos, errores ni omisiones. La prueba instrumentada cubre Detalle de lugar; la migración de estados que disparan navegación o efectos de sesión requiere sus propias pruebas.

**EST-REN-01 (segundo lote):** perfil propio, lista y detalle de comunidades y diálogo de descarga de mapa recogen su estado visible con ciclo de vida. Sus trabajos y colectores de avisos siguen a cargo de los mismos componentes. Pasaron **1.354 pruebas JVM en 201 suites**, sin fallos ni omisiones, y se generó el APK debug. El estado que dispara `iniciarMesh()` en navegación, los efectos de audio/recepción del chat y los efectos de sesión de juego requieren una migración separada: primero identificar el dueño del efecto, después separar su ejecución de la colección visual.

### Fase 2 — Componentización de UI y optimización medida

- Objetivo: reducir duplicación visual y mejorar legibilidad/rendimiento con paridad comprobada.
- Tareas: EST-DUP-01 (iconos), EST-DUP-02/10 (hubs y avisos), EST-DUP-03 (carga/error), EST-DUP-07 (tarjetas/cabeceras/chips/cartas), EST-DUP-08 (formularios/diálogos), EST-ARQ-06 (divisiones de pantallas prioritarias), EST-REN-02/04/05/06/07 según medición. Preparar el catálogo de recursos y los componentes visuales compartidos del anfitrión de juegos de Michi (§3.2–3.3).
- Orden sugerido: componentes compartidos primero → migrar pantallas de una en una → medir rendimiento → optimizar solo lo justificado.
- Criterio de salida:
  - Cada componente reemplazado tiene comparación visual claro/oscuro (y día/noche donde aplique).
  - Reducción medible de bloques duplicados y de funciones >100 líneas en los archivos tocados.
  - Ninguna regresión de rendimiento en las métricas medidas; las mejoras quedan registradas.
- Riesgo: bajo–medio (visual y de recomposición).

### Fase 3 — Refactor SOLID de orquestación y presentación

- Objetivo: adelgazar el contenedor, invertir dependencias y ordenar ViewModels.
- Tareas: EST-ARQ-01 (`ContenedorApp` → módulos + orquestador), EST-ARQ-02 (singletons a interfaces inyectadas), EST-ARQ-03 (contratos de dominio para dependencias concretas de presentación), EST-ARQ-05 (`ChatViewModel` en casos de uso/colaboradores), EST-ARQ-09 (UI sin contenedor), EST-ARQ-10 (logging donde se toque). Integrar los dos juegos existentes al anfitrión y comprobar el alta del juego ficticio (§3.2).
- Orden: primero caracterizar `ChatViewModel` y el grafo de arranque y cierre; luego extraer una capacidad de extremo a extremo sin cambiar el orden de inicialización. Introducir o reutilizar contratos en las fronteras de esa capacidad y comprobar la cancelación al cambiar de cuenta. Repetir por capacidad.
- Criterio de salida:
  - `ContenedorApp` compone dependencias y delega el ciclo de vida; la lógica de negocio tiene un dueño identificable.
  - Presentación y aplicación consumen contratos, sin referencias directas a adaptadores de `data`; las excepciones heredadas se retiran al migrar cada capacidad.
  - `ChatViewModel` expone estado inmutable y delega operaciones; los colaboradores y los efectos observables tienen pruebas.
  - Suite de pruebas existente + nuevas pruebas de ViewModel/casos de uso en verde.
- Riesgo: medio–alto por concurrencia y orden de inicialización; mitigado con extracción incremental y pruebas de caracterización por flujo (envío, recepción, cifrado, pendientes, moderación).

### Fase 4 — Modularización y cierre

- Objetivo: que la arquitectura la imponga Gradle y cerrar deuda de consistencia.
- Tareas: EST-ARQ-07 (convención `gui`/`feature`), EST-ARQ-08 (módulos `:core:domain`, `:core:data`, `:core:common`, `:feature:*`), EST-LEG-01 (textos, si se aprueba), EST-LEG-02/03/04 (guía y documentación), EST-REN-08 (opcional).
- Criterio de salida:
  - Compilación y suite completas en la nueva estructura; el grafo Gradle queda sin ciclos y las dependencias públicas son explícitas.
  - Reglas de arquitectura activas sin excepciones en las fronteras migradas. Antes de extraer cada módulo, registrar qué dependencia impide, qué código posee y qué prueba demuestra su independencia.
  - APK de release con mismas garantías de firma/versión y verificación reproducible.
- Riesgo: medio (módulos y recursos); se hará cuando las fases previas estén estables.

---

## 5. Protocolo de integridad funcional

### 5.1 Invariantes que nunca deben cambiar

- Formato y contenido de paquetes mesh, protocolos GATT/LAN/relay y sincronización de comunidades.
- Algoritmos, etiquetas, AAD, derivación y almacenamiento de claves y pines.
- Nombres de archivos/preferencias cifradas y claves internas; esquema y versión de bases de datos.
- Textos visibles, formato de fechas/horas, tamaños, colores y comportamiento de animaciones (salvo mejora aprobada).
- Comportamiento en segundo plano, permisos, notificaciones y navegación.
- `versionCode`, `versionName`, firma y contenido de `docs/arete.apk`.

### 5.2 Verificación por tipo de cambio

| Tipo de cambio | Verificación mínima |
|---|---|
| Extracción de utilidad pura | Pruebas de equivalencia contra la implementación antigua (entradas válidas, límite, inválidas) + benchmark si se optimiza |
| Factoría de prefs/cifrado | Prueba que abra prefs existentes con los mismos nombres y lea valores; revisión de que el archivo físico no cambia |
| Componente visual | Captura antes/después de cada pantalla afectada en claro y oscuro; revisión de textos y espaciados |
| Tokens de tema | Comparación de valores hexadecimales y capturas; sin cambios de contraste |
| Colección con ciclo de vida | Prueba/verificación de primer plano y segundo plano; sin estados vacíos falsos al volver |
| Refactor de ViewModel/contenedor | Pruebas de caracterización de flujos existentes + nuevas pruebas de los colaboradores |
| Optimización de rendimiento | Medición antes/después (tiempo, frames, memoria); sin empeorar métricas ni cambiar salida |
| Modularización | Build debug/release, suite completa, validadores y verificación de APK |

### 5.3 Comandos de comprobación (raíz del repositorio)

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
./gradlew :app:lintDebug
python3 scripts/validar-integridad-entrega.py
python3 scripts/validar-descentralizacion-soberana.py
python3 scripts/validar-direccion-dependencias.py
python3 scripts/miausnake/phase7_check.py . --ci
```

Cuando el cambio lo justifique, añadir pruebas instrumentadas en dispositivo/emulador y la verificación de APK descrita en [PRUEBAS.md](PRUEBAS.md).

---

## 6. Riesgos y mitigaciones

| Riesgo | Impacto | Mitigación |
|---|---|---|
| Romper lectura de datos cifrados existentes al centralizar prefs | Pérdida de identidad/llaves para el usuario | No cambiar nombres ni esquemas; prueba de lectura con datos creados por la versión anterior; tarea aislada y revisión específica |
| Cambiar sin querer un formato visible al unificar fechas o componentes | Regresión funcional/visual | Pruebas de salida exacta por llamada; capturas antes/después; no unificar patrones distintos |
| Alterar concurrencia/orden de inicialización al dividir `ContenedorApp` | Fallos intermitentes de mesh/sync | Extraer preservando orden y singletons; pruebas de arranque; cambios pequeños y reversibles |
| Optimizar a ciegas y degradar rendimiento | Peor experiencia en dispositivos modestos | Medir antes/después; animaciones fuera de alcance hasta tener evidencia |
| Que la suite no cubra UI | Refactor visual rompe algo sin detectarse | Pruebas de caracterización y verificación visual manual/emulada por pantalla tocada |
| Alcance creciente (mover todo a módulos de golpe) | Bloqueo prolongado y conflictos | Fases cerradas con criterios de salida; modularización solo al final y cuando el código ya cumple direcciones |

---

## 7. Métricas de éxito

Metas orientativas al completar todo el plan (se revisan por fase). El tamaño de los archivos y la cantidad de duplicación son señales para investigar; no justifican fragmentar código ni crean criterios de aprobación por sí solos:

| Métrica | Actual | Meta |
|---|---:|---:|
| `EncryptedSharedPreferences` construidos fuera de factoría | 5 archivos | 0 |
| Imports Android en `domain/` | 1 | 0 |
| Archivos `feature/` + `gui/` importando `data.*` | 19 | 0 |
| `collectAsState()` en UI | 61 | 0 |
| `Color(0x…)` fuera de tema/paletas | 196 | 0 en pantallas (centralizados) |
| Formateadores de fecha ad-hoc | 10 | 0 (todos vía helper con patrones existentes) |
| Iconos duplicados entre juegos | 7 nombres repetidos | 1 catálogo |
| `PantallaCargando`/`PantallaError` duplicadas | 2 pares | 1 componente cada uno |
| `ContenedorApp` | 1089 líneas | ≤250 líneas, sin lógica de negocio |
| `ChatViewModel` | 622 líneas, 11 parámetros | ≤200 líneas, dependencias por contrato |
| Funciones >100 líneas | 66 | Reducción ≥50% en archivos tocados; ninguna nueva >80 sin justificar |
| Bloques duplicados (heurística 8 líneas) | 297 | Reducción ≥40% |
| Suites de prueba | 1.335 JVM registradas | Sin disminución; nuevas pruebas por extracción |

---

## 8. Fuera de alcance

- Rediseño visual o cambios de copy.
- Cambios en protocolos de red, criptografía o formato de datos.
- Nuevas funcionalidades o corrección de hallazgos de seguridad (tienen su propio [plan](PLAN_IMPLEMENTACION_AUDITORIA.md)).
- Sustitución de librerías principales (Compose, Room, Coil) o actualización mayor de dependencias.
- Migración forzosa de DI manual a un framework (Hilt/Koin): solo se valoraría al final de la fase 3 si el grafo extraído lo justifica.
- Cualquier cambio que altere la firma, versión o reproducibilidad del APK.

---

## 9. Próximo paso sugerido

Ejecutar la **Fase 0** en un primer PR pequeño: registrar línea base real, añadir las pruebas de caracterización de hex/fechas/prefs y la configuración de análisis estático con línea base. Sin ese paso, no conviene iniciar extracciones de código.
