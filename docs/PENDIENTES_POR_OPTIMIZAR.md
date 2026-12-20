# Pendientes por optimizar — Aréte

Revisión estática del repositorio (20 de diciembre de 2026). Recoge hallazgos de mantenibilidad, arquitectura, calidad y distribución que conviene atacar antes de considerar la app lista para producción. No sustituye a la [matriz de validación física](PENDIENTES_VALIDACION.md) ni a las [auditorías de seguridad](seguridad/auditoria/README.md).

> **Nota:** esta revisión se hizo leyendo código, tests, CI y documentación; no se ejecutó la compilación ni la suite de pruebas.

## Contexto medido

| Indicador | Valor |
|---|---|
| Archivos Kotlin | 926 |
| Líneas de producción | ~148.700 |
| Líneas en `app` | ~117.800 (~79 % del total) |
| Archivos en `app/feature` interno | 200 |
| Archivos en módulos `feature:*` | 88 |
| Tests unitarios | 238 archivos, ~30.000 líneas, ~1.326 `@Test` |
| Tests instrumentados | 16 archivos |
| Pantallas / `@Composable` | 104 pantallas, 495 composables |
| ViewModels | 24 |
| `Text("...")` con texto fijo | 511 |
| Líneas de `strings.xml` | 2 |
| Referencias al nombre antiguo `AntiRed`/`antired` | 92 archivos |
| Líneas de más de 120 caracteres | 2.554 |

---

## P0 — Bloqueantes para producción

### 1. Archivos-dios difíciles de mantener
Varios archivos superan con holgura el tamaño razonable para revisión y test:

- `app/.../feature/llamadas/GestorLlamadasYAudio.kt` — 2.605 líneas
- `app/.../gui/comunidad/ComunidadDetalleScreen.kt` — 2.329 líneas
- `app/.../data/mesh/sync/CommunityMeshSyncManager.kt` — 2.324 líneas
- `app/.../gui/tamagotchi/PetCanvas.kt` — 1.870 líneas
- `app/.../gui/mapa/ContenidoRadar.kt` — 1.454 líneas
- `core/data/.../mesh/GattMensajeriaManager.kt` — 1.435 líneas
- `feature/miausnake/.../MiauSnakeEnMichi.kt` — 1.431 líneas
- `app/.../gui/comunidad/ComunidadesScreen.kt` — 1.266 líneas
- `app/.../data/community/RepositorioComunidadesLocalFirst.kt` — 1.237 líneas
- `app/.../ContenedorApp.kt` — 1.185 líneas

**Acción:** dividir por responsabilidad (UI vs. estado vs. efectos; en los gestores, extraer sesión, cola, cifrado y transporte) y añadir tests de comportamiento sobre las piezas extraídas.

### 2. Versionado y flujo de actualización rotos
- El APK publicado (`versionCode = 1`, `Nika`) reinicia la línea de versiones frente a releases anteriores documentados (`versionCode 2`, `4`/`Genesis`). El README pide desinstalar, y el CI incluso permite explícitamente volver a `versionCode 1` si cambia el nombre.
- Un `versionCode` menor impide la actualización normal de Android y obliga a perder datos locales.
- El paquete todavía es `com.renea.arete_social` (nombre personal) y la app conserva identificadores internos `AntiRed`/`antired` (92 archivos).

**Acción:** fijar una política de `versionCode` estrictamente creciente, retirar la excepción del CI y documentar el plan de migración de firma/datos. Unificar nombres internos y logs al nombre actual.

### 3. Seguridad y criptografía sin auditoría externa
El cifrado E2EE (ECDH P‑256 + HKDF‑SHA256 + AES‑256‑GCM con AAD), el ledger de comunidades y el protocolo mesh están implementados a medida. Existen tests y auditorías internas, pero no una auditoría independiente.

**Acción:** antes de recomendar su uso para amenazas reales, someter protocolo y cripto a revisión externa; mientras tanto, mantener la advertencia Alpha visible.

### 4. Validación en hardware pendiente
El comportamiento crítico (BLE, Wi‑Fi LAN, cambio de radios, entrega de mensajes, llamadas, batería) no se puede cubrir de verdad en JVM con mocks. La matriz de dos teléfonos sigue abierta y el propio README admite consumo de batería no óptimo.

**Acción:** completar la matriz de [PENDIENTES_VALIDACION.md](PENDIENTES_VALIDACION.md) y medir batería con perfiles repetibles antes de un release estable.

---

## P1 — Deuda de arquitectura y calidad

### 5. Arquitectura modular solo parcial
La documentación describe Clean Architecture por capas, pero ~79 % del código está en `app` y existen features duplicadas entre `app/feature` (200 archivos) y los módulos `feature:*` (88 archivos; solo chat, juegos, ahorcado y miausnake).

**Acción:** migrar las features restantes a módulos propios, dejar `app` como capa de composición y navegación, y vigilar la dirección de dependencias con el validador ya existente.

### 6. Internacionalización y accesibilidad ausentes
- 511 `Text("...")` con cadenas fijas y un `strings.xml` de 2 líneas.
- Texto exclusivamente en español; no hay recursos multi-idioma.
- No se observan estrategias sistemáticas de accesibilidad (content descriptions, tamaños mínimos, contraste) en las pantallas revisadas.

**Acción:** extraer cadenas a `strings.xml`, revisar `contentDescription` y soportar al menos es/en si el proyecto quiere alcance comunitario.

### 7. Configuración de calidad relajada
En `app/build.gradle.kts`:
- `lint { checkReleaseBuilds = false }`.
- Reglas de lint desactivadas (incluidas `UnsafeOptInUsageError`/`Warning`).
- `unitTests.isReturnDefaultValues = true` en todos los módulos, lo que enmascara llamadas a APIs Android no simuladas.

**Acción:** activar lint en release, justificar cada regla desactivada y reducir el uso de `returnDefaultValues` sustituyéndolo por Robolectric donde haga falta.

### 8. Duplicación e inconsistencia de estilo
- Mezcla de nomenclatura español/inglés (`CifradorE2eeAndroid`, `MessageRouterMesh`, `CommunityMeshSyncManager`).
- Restos de refactor (`antired_*` en claves de preferencias, tags de log, comentarios).
- 2.554 líneas de más de 120 caracteres y comentarios muy extensos que a menudo repiten lo que dice el código.
- Anti-patrones menores detectados: `runCatching` que puede ocultar errores, `commit()` síncrono en preferencias, 55 usos de `!!`/`Thread.sleep`/`runBlocking` (mayoría en tests).

**Acción:** aplicar ktlint/detekt con reglas acordadas, limpiar identificadores heredados y reducir comentarios a lo que aporte contexto.

### 9. Alcance sobredimensionado para una alpha
Conviven llamadas con audio, mapas, biblioteca, cartas, comunidades, eventos, tamagotchi y dos juegos P2P compitiendo por atención y pruebas. Esto explica parte de la deuda y el consumo de batería.

**Acción:** congelar nuevas funciones hasta cerrar los P0; priorizar fiabilidad y claridad de errores en los recorridos existentes.

---

## P2 — Proceso y mantenimiento

### 10. Historial de git y revisión
El proyecto entra en 3 commits (uno de ellos con 176.000 líneas), sin PRs ni evolución revisable. Dificulta atribución, bisect y auditoría de cambios.

**Acción:** trabajar por ramas y PRs pequeños con CI obligatorio; conservar el historial a partir de ahora.

### 11. Cobertura desigual
Hay buena cobertura en cifrado, protocolo, mesh, comunidad y juegos, pero las áreas más grandes y delicadas (`GestorLlamadasYAudio`, `ComunidadDetalleScreen`, `ContenedorApp`) tienen poca o ninguna prueba directa.

**Acción:** añadir tests de comportamiento (no solo unitarios de utilidades) a los archivos-dios antes de partirlos.

### 12. APK versionado en el repositorio
`docs/web/arete.apk` (~16,7 MB) está en git. Es comprensible para distribución por GitHub Pages, pero engorda el repo y mezcla código con binarios.

**Acción:** valorar publicar el APK como release de GitHub y enlazarlo desde la web, manteniendo la verificación de firma/huella en CI.

---

## Orden sugerido

1. Congelar funciones nuevas y cerrar la matriz física + política de versiones (P0 2 y 4).
2. Partir los archivos-dios con tests de comportamiento (P0 1, P2 11).
3. Activar lint en release y limpiar legado `AntiRed` (P0 2, P1 7 y 8).
4. Completar migración de features a módulos e i18n/accesibilidad (P1 5 y 6).
5. Auditoría externa de protocolo y cripto antes de salir de Alpha (P0 3).
