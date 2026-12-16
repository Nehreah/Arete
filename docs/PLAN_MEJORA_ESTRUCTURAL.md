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
| EST-ARQ-04 | B | **Dominio con dependencia Android.** `domain/util/SyncLogger.kt:3` importa `android.util.Log` (23 usos de `SyncLogger`). | Crear interfaz `Logger` en dominio e implementación Android en `data`/`core`; o sustituir por logger JVM mientras se inyecta. Mantener formato y prefijo `SYNC` de los mensajes. | Bajo |
| EST-ARQ-05 | A | **`ChatViewModel` (622 líneas) con demasiadas responsabilidades.** Constructor con 11 parámetros, 6 opcionales/nullables (líneas 31–42); mezcla E2EE, sondeo, moderación, estado UI, mapas mutables y jobs manuales. | Extraer casos de uso/colaboradores (`ObservarMensajes`, `EnviarMensaje`, `ResolverClaveE2ee`, `Moderar`, `SincronizarPendientes`) y reducer de estado. Contratos observables idénticos y mismas claves de deduplicación. | Medio |
| EST-ARQ-06 | A | **Funciones gigantes y baja legibilidad.** 66 funciones >100 líneas; p. ej. `PetCanvas` (848), `ChatScreen` (774), `EditorImagenPerfilDialog` (495), `MiauSnakeEnMichi` (451), `MichiImmersiveScene` (418). | Extracción pura de subcomposables/funciones privadas, una pantalla por tarea. No cambiar árbol de composición ni parámetros visuales. | Bajo–Medio |
| EST-ARQ-07 | B | **Frontera difusa entre `gui/` y `feature/`.** Existen `gui/auth` y `feature/auth`, ambos con lógica de auth; nombres mezclan español e inglés (`ChatScreen`, `ItemsListaChat`, `GestorLlamadasYAudio`). | Documentar y aplicar una convención: `feature/<área>` = estado/casos de uso/UI del área; `gui/theme` y `gui/navigation` = infraestructura de UI. Mover primero archivos sin dependencias cruzadas; renombrados en commits separados. | Medio |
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

---

## 4. Fases de ejecución

Orden pensado para maximizar seguridad y reducir riesgo acumulado. Cada fase termina con CI completo y revisión de métricas.

### Fase 0 — Red de seguridad y medición

- Objetivo: poder refactorizar sin miedo y medir el avance.
- Acciones:
  1. Ejecutar y registrar línea base real: `testDebugUnitTest`, `lintDebug`, validadores y conteo de pruebas.
  2. Añadir pruebas de caracterización para lo que se va a extraer primero: hex (longitudes pares/impares/vacío/inválido), formatos de fecha (cada patrón y locale), iconos/estados visuales si es viable, y lectura de prefs cifradas existentes (instrumentada/Robolectric).
  3. Configurar análisis estático no intrusivo (Detekt/ktlint o Konsist) con línea base para que solo fallen reglas nuevas; proponer reglas de dirección `domain` sin `android`, `feature`/`gui` sin `data` (activables cuando la fase 3 avance).
  4. Preparar medición de rendimiento mínima: benchmark unitario de `toHex`/`hexToByteArray`; perfiles de una pantalla de chat y una de radar.
- Criterio de salida: pruebas nuevas pasan en el código actual; métricas iniciales archivadas en el PR/issue del plan.
- Riesgo: bajo.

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

### Fase 2 — Componentización de UI y optimización medida

- Objetivo: reducir duplicación visual y mejorar legibilidad/rendimiento con paridad comprobada.
- Tareas: EST-DUP-01 (iconos), EST-DUP-02/10 (hubs y avisos), EST-DUP-03 (carga/error), EST-DUP-07 (tarjetas/cabeceras/chips/cartas), EST-DUP-08 (formularios/diálogos), EST-ARQ-06 (divisiones de pantallas prioritarias), EST-REN-02/04/05/06/07 según medición.
- Orden sugerido: componentes compartidos primero → migrar pantallas de una en una → medir rendimiento → optimizar solo lo justificado.
- Criterio de salida:
  - Cada componente reemplazado tiene comparación visual claro/oscuro (y día/noche donde aplique).
  - Reducción medible de bloques duplicados y de funciones >100 líneas en los archivos tocados.
  - Ninguna regresión de rendimiento en las métricas medidas; las mejoras quedan registradas.
- Riesgo: bajo–medio (visual y de recomposición).

### Fase 3 — Refactor SOLID de orquestación y presentación

- Objetivo: adelgazar el contenedor, invertir dependencias y ordenar ViewModels.
- Tareas: EST-ARQ-01 (`ContenedorApp` → módulos + orquestador), EST-ARQ-02 (singletons a interfaces inyectadas), EST-ARQ-03 (contratos de dominio para dependencias concretas de presentación), EST-ARQ-05 (`ChatViewModel` en casos de uso/colaboradores), EST-ARQ-09 (UI sin contenedor), EST-ARQ-10 (logging donde se toque).
- Orden: primero caracterizar `ChatViewModel` y creación de objetos del contenedor; luego extraer módulos sin cambiar el orden de inicialización; después interfaces.
- Criterio de salida:
  - `ContenedorApp` ≤250 líneas y sin lógica de negocio.
  - 0 imports `data.*` en `feature/` y `gui/`.
  - `ChatViewModel` ≤200 líneas con estado inmutable y colaboradores probados.
  - Suite de pruebas existente + nuevas pruebas de ViewModel/casos de uso en verde.
- Riesgo: medio–alto por concurrencia y orden de inicialización; mitigado con extracción incremental y pruebas de caracterización por flujo (envío, recepción, cifrado, pendientes, moderación).

### Fase 4 — Modularización y cierre

- Objetivo: que la arquitectura la imponga Gradle y cerrar deuda de consistencia.
- Tareas: EST-ARQ-07 (convención `gui`/`feature`), EST-ARQ-08 (módulos `:core:domain`, `:core:data`, `:core:common`, `:feature:*`), EST-LEG-01 (textos, si se aprueba), EST-LEG-02/03/04 (guía y documentación), EST-REN-08 (opcional).
- Criterio de salida:
  - Compilación y suite completas en la nueva estructura.
  - Reglas de arquitectura activas sin línea base en las direcciones ya migradas.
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

Metas orientativas al completar todo el plan (se revisan por fase):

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
