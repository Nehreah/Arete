# Plan de implementación — Redistribución del perfil público de Aréte

**Revisión 1.1 — Redistribución visual sin regresiones funcionales.**

**Alcance:** exclusivamente presentación y organización de controles del perfil de otra persona. Referencia: `image.png`. Base revisada: `Arete-main.zip` (código Kotlin/Jetpack Compose). No se ha modificado ni compilado el proyecto.

## 1. Objetivo y restricciones

Simplificar el perfil visitado, especialmente el de un amigo, reduciendo filas de botones y aprovechando el espacio para la bitácora, cartas y librería. Replicar la distribución de la referencia, **no sus colores, ilustraciones, tipografía ni tratamiento gráfico**. Mantener el tema original, sus variantes, componentes, recursos, bordes y estilos. No cambiar el perfil propio ni otras pantallas. No modificar servicios, protocolos, permisos, repositorios, ViewModels, autenticación, privacidad, llamadas, Bluetooth, encuentros, moderación o reglas de negocio. Solo se permite estado efímero de presentación (por ejemplo, abrir un menú) y reubicar callbacks existentes.

### 1.1. Regla no negociable

**El cambio termina en la capa de presentación.** Cada acción debe conservar su destinatario, callback, argumentos, condiciones de acceso y habilitación, confirmaciones, efectos, resultado y tratamiento de errores. No cambiar cómo se realizan las operaciones ni crear implementaciones paralelas. Los únicos cambios de recorrido autorizados son abrir el menú superior de amistad para elegir sus acciones y entrar en Cartas para escribir, en lugar del botón duplicado. Cambiar un icono no cambia su función.

- No modificar chat, videollamadas, multimedia, Bluetooth/BLE, Wi-Fi/LAN, comunicaciones con servidor, sincronización, modo offline, cifrado, privacidad, autenticación, datos, esquemas, API, permisos, notificaciones, gestores ni políticas de seguridad.
- No modificar la lógica de amistad, ubicación/encuentros, edición de perfil, Michi, bitácora, librería, cartas ni moderación. No aprovechar este trabajo para refactorizar, optimizar o corregir problemas ajenos.
- Conservar rutas, pila de navegación, ciclo de vida del ViewModel, número y claves de observadores/efectos. No disparar operaciones al recomponer, abrir el menú o cambiar de pestaña salvo las existentes.
- Si alguna propuesta visual exige editar lógica, agregar dependencias, alterar componentes compartidos o cambiar permisos, detener esa parte y solicitar autorización. La equivalencia funcional tiene prioridad.
- Límite de producción: `PerfilPublicoScreen.kt`, exclusivamente el caso de perfil público en `PantallaSecundariaHost.kt` y, si hace falta, un componente visual local del perfil público. Se permiten pruebas adicionales fuera de producción.

## 2. Diagnóstico del código actual

Rutas relativas a `app/src/main/java/com/renea/arete_social/`:

| Archivo | Hallazgo y alcance |
|---|---|
| `gui/auth/perfil/PerfilPublicoScreen.kt` | `CabeceraPerfil` ya integra portada, foto, nombre, insignia, descripción, gustos y pestañas. `AccionesPerfil` reúne amistad, mensaje, carta, vídeo, mascota, encuentro y moderación. `BloqueBluetooth` es independiente. Principal archivo a intervenir. |
| `gui/mapa/PantallaSecundariaHost.kt` | Envuelve el perfil en `RadarScaffold(titulo = "Perfil", onAtras = onAtras)` y conecta callbacks reales de chat, vídeo, habitación y encuentro. Reorganizar únicamente la composición de este caso, conservando las conexiones. |
| `gui/theme/RadarComponents.kt` | `RadarScaffold` y `RadarTopBar` ya admiten un slot `acciones: @Composable RowScope.() -> Unit`. Reutilizarlo sin cambiar el diseño global. |
| `gui/auth/perfil/TacticalPerfilComponents.kt` | `BarraPestanasSocial` ya soporta iconos, selección y contadores. Reutilizar sin modificar el comportamiento compartido. |
| `gui/auth/perfil/CartasPerfilPublico.kt` | La pestaña ya ofrece escritura, lectura y recarga según disponibilidad y permisos. Permite retirar el acceso duplicado de la fila social. |
| `feature/auth/PerfilPublicoUiState.kt`, `PerfilPublicoViewModel.kt` | Fuentes de estado y acciones existentes; consultar, no editar. |

## 3. Distribución objetivo

```text
┌───────────────────────────────────────────┐
│ ←  Perfil             Amistad  Bloq. Rep. │  Cabecera fija
├───────────────────────────────────────────┤
│ Portada actual                            │
│ Foto    Nombre                            │
│         Insignia, descripción e intereses │
├───────────────────────────────────────────┤
│      Bitácora      Cartas      Librería   │  Pestañas actuales
├───────────────────────────────────────────┤
│   Chat   Llamada   Michi   Mapa   Bluetooth│  Acciones compactas
├───────────────────────────────────────────┤
│ Avisos contextuales (solo si existen)      │
│ Bitácora                     Esta semana  │  Solo en Bitácora
│ Contenido de la pestaña seleccionada      │
│ ...                                       │
├───────────────────────────────────────────┤
│ Navegación inferior existente             │
└───────────────────────────────────────────┘
```

La cabecera superior queda fija; portada, pestañas, acciones y contenido conservan el desplazamiento existente. La navegación inferior permanece bajo control del host actual; no crear una segunda barra ni alterar sus destinos. El esquema representa el caso de amistad con contenido visible. Otros estados tendrán únicamente los controles autorizados actualmente.

## 4. Correspondencia de controles

| Posición | Icono | Acción existente que debe conservarse |
|---|---|---|
| Superior izquierda | Flecha atrás | `onAtras` del host |
| Superior derecha 1 | Personas/amistad | Menú contextual con las acciones actuales de amistad |
| Superior derecha 2 | Prohibición | Abrir diálogo de bloquear o desbloquear según estado |
| Superior derecha 3 | Bandera | Abrir diálogo de reporte existente |
| Barra social 1 | Burbuja con tres puntos | `viewModel.abrirChatDirecto(onAbrirChat)`; no menú de opciones |
| Barra social 2 | Auricular telefónico | `onIniciarVideollamada(usuario.id, usuario.nombre, usuario.foto)`; sigue siendo videollamada, no llamada de voz |
| Barra social 3 | Huella | `onVisitarHabitacion(usuario.id, usuario.nombre)` |
| Barra social 4 | Mapa | `onEncontrarnos(usuario.id, usuario.nombre, usuario.ubicacion)`; conservar solicitud de encuentro y aceptación |
| Barra social 5 | Bluetooth | `viewModel.buscarPorBluetooth()`; conservar búsqueda de perfil cercano por Bluetooth |
| Pestaña Cartas | Sobre | Acceso a correspondencia y botón existente de escribir carta; retirar únicamente el botón duplicado de la barra social |

**Distinción importante:** el Bluetooth actual consulta una copia textual del perfil cercano, no inicia un encuentro físico. El encuentro en mapa solicita autorización mediante `GestorEncuentros`; el host no utiliza directamente la ubicación del perfil. No fusionar estas acciones ni ampliar sus capacidades. El auricular debe tener descripción accesible «Iniciar videollamada» para evitar confusión.

## 5. Fases de implementación

### Fase 0 — Línea base

- Crear rama de trabajo y capturas del perfil visitado en estados amigo, no amigo, solicitud pendiente/recibida, privado y bloqueado.
- Inventariar callbacks, diálogos, permisos, estados de carga y avisos. Registrar comportamiento de atrás, navegación inferior y retorno desde chat, llamada, habitación y mapa.
- Ejecutar pruebas existentes y registrar fallos previos; no corregir problemas ajenos al alcance.

### Fase 1 — Cabecera y acciones de amistad

- Aprovechar `RadarScaffold.acciones` para situar tres botones a la derecha del título. Trasladar únicamente el envoltorio visual `RadarScaffold` del caso de perfil en `PantallaSecundariaHost` al interior de `PerfilPublicoScreen`, pasando `onAtras`. El host conserva exactamente la creación, factoría, clave e instancia del ViewModel y las lambdas originales de navegación/comunicación. No modificar `RadarScaffold` ni `RadarTopBar` globales.
- Mantener un solo scaffold, una sola colección de cada estado y un solo `PullToRefreshBox` dentro del contenido. No duplicar modificadores, desplazamiento, insets ni efectos. La cabecera queda fuera del scroll y del área de recarga. Mantener título «Perfil» y atrás en todos los estados. Si se abre el propio perfil por esta ruta, conservar su apariencia y comportamiento anteriores.
- Crear un componente local `AccionesCabeceraPerfilPublico` (nombre propuesto) que reciba estado y callbacks. Reutilizar estilo de iconos y controles del tema vigente.
- Amistad: un solo botón superior abre un menú contextual. No ejecutar ninguna operación al abrir o cerrar el menú. Mantener la insignia informativa de amistad/privacidad junto al nombre, que no es un botón duplicado.
- Reflejar mediante etiqueta accesible y, si procede, indicador visual del tema existente que hay una solicitud pendiente o recibida. No agregar botones permanentes.
- Derivar las opciones del estado observado, con la misma prioridad del código: bloqueo, amistad, recibida, enviada, sin amistad. Cerrar el menú al salir, cambiar de perfil o cambiar el estado de amistad que lo originó; no conservar una copia obsoleta del usuario. Enviar/reintentar → `enviarSolicitudAmistad()`; cancelar → `cancelarSolicitudAmistad()`; aceptar → `aceptarSolicitudAmistad()`; rechazar → `rechazarSolicitudAmistad()`; eliminar → confirmación existente, luego `eliminarAmigo()`. Una selección invoca una sola vez la acción anterior.

| Estado | Opciones del menú |
|---|---|
| Amigo | Estado «Amigos» y «Eliminar amistad» con confirmación existente |
| Solicitud recibida | Aceptar y rechazar |
| Solicitud enviada y entregada | Estado entregado y cancelar (sin reenvío automático) |
| Solicitud enviada sin entregar | Estado enviando/pendiente, reintentar y cancelar |
| Sin amistad | Enviar solicitud |
| Bloqueado | Ocultar amistad y conservar desbloqueo y reporte |
| Perfil propio | Ocultar las tres acciones de terceros |

- Conservar `confirmarEliminarAmistad`, `mostrarDialogoReportar`, `mostrarDialogoBloquear`, `mostrarDialogoDesbloquear` y sus diálogos actuales. El reporte debe mantener la opción de bloquear también cuando corresponda.
- En carga/error, mantener título y atrás; no habilitar acciones sin usuario válido.

### Fase 2 — Barra social compacta

- Sustituir las filas de `AccionesPerfil` por un componente local de cinco iconos, en orden chat, llamada, huella, mapa, Bluetooth. Usar una sola superficie del tema actual, distribución equitativa y separadores discretos si ya existen en el sistema visual.
- Objetivo orientativo: iconos 20–24 dp, superficie de 52–56 dp de alto y área táctil mínima 48 × 48 dp por acción. En pantallas estrechas, reducir márgenes antes que áreas táctiles; permitir adaptación o desplazamiento horizontal si es imprescindible.
- Conservar `abriendoChat` de forma estricta: el código original sustituye **toda la fila de mensaje, carta, vídeo y mascota** por `RadarLoading` mientras abre un chat. Mostrar progreso en el espacio de chat/vídeo/huella y ocultar temporalmente vídeo y Michi (se pueden reservar sus espacios sin zonas táctiles ni foco). No permitir acciones adicionales de ese grupo mientras se abre el chat. Mapa, Bluetooth, amistad y moderación mantienen sus condiciones anteriores. No alterar el mecanismo de apertura de chat ni crear nuevas solicitudes.
- Las pestañas y la escritura desde Cartas permanecen con los mismos controles y reglas que ya tenían durante `abriendoChat`; no desactivar toda la pantalla.
- Mostrar mapa solo si `actual.esAmigo` y es un tercero no bloqueado, como hoy. Mantener chat, vídeo y mascota con las condiciones actuales (incluido `abriendoChat`), incluso en perfiles privados no amigos cuando hoy estén disponibles. Bluetooth solo si `!actual.esPropio && actual.contenidoVisible`. No mostrar acciones sociales para bloqueados ni perfil propio. No introducir nuevos permisos por conveniencia visual.
- No sustituir los iconos por emoji de texto si hay recursos vectoriales existentes apropiados. Cada botón debe tener etiqueta semántica en español y estado habilitado/deshabilitado accesible.

#### Matriz de equivalencia funcional obligatoria

La matriz refleja las ramas de presentación del ZIP. Reutilizar las condiciones originales, no crear un sistema de autorización.

| Estado | Amistad | Bloqueo / reporte | Chat / vídeo / Michi | Mapa | Bluetooth | Pestañas y contenido |
|---|---|---|---|---|---|---|
| Amigo no bloqueado | Menú de amistad | Bloquear y reportar | Sí* | Sí | Sí** | Las tres existentes |
| No amigo público | Menú según solicitud | Bloquear y reportar | Sí* | No | Sí** | Las tres existentes |
| No amigo privado | Menú según solicitud | Bloquear y reportar | Sí* | No | No | No; candado y mensaje actuales |
| Bloqueado | No | Desbloquear y reportar | No | No | No | No; aviso original |
| Perfil propio | No | No | No | No | No | Bitácora y Librería, sin Cartas |
| Carga/error | No | No | No | No | No | Estados existentes |

\* Si `abriendoChat`, conservar el progreso en lugar del grupo de chat/vídeo/Michi.
\** Si `bluetoothEstado.buscando`, conservar el progreso y protección contra repetición. No añadir filtros por conectividad o sistema operativo desde la vista; mantener las condiciones internas del ViewModel.

### Fase 3 — Bluetooth y avisos

- Separar el botón de `BloqueBluetooth` de sus mensajes de estado. Mover el disparador a la quinta posición de la barra; mantener debajo una zona de avisos condicional.
- Durante `bluetoothEstado.buscando`, mostrar progreso y bloquear repetición igual que hoy. Mantener `copiaRecibidaEn`, `tiempoDesde`, mensaje de copia textual y advertencia de que fotos/PDF requieren internet según el comportamiento existente.
- Mantener `consumirMensajeBluetooth` (4 s), `consumirAvisoModeracion` (4 s) y `consumirError` (3,5 s), con las claves y alcance originales de sus `LaunchedEffect`. Los avisos de moderación/error deben seguir mostrándose antes de la salida por perfil bloqueado/privado; los de Bluetooth solo en la rama de contenido visible de un tercero. No ocultar avisos ni reiniciar temporizadores por cambiar de pestaña o abrir/cerrar el menú. No modificar escaneo, permisos o transporte.

### Fase 4 — Portada, pestañas y contenido

- Mantener `CabeceraPerfil`, portada personalizada/ambiental, foto, nombre, insignia de amistad/privacidad, descripción y gustos. La referencia no muestra todos estos datos, pero no deben perderse. No añadir un sprite de Michi ni sustituir fondos: son cambios gráficos fuera del alcance; si ya existe en la versión instalada, conservarlo.
- Mantener el solape actual de pestañas con la portada y su orden Bitácora, Cartas, Librería. Conservar selección por ID y contadores existentes; no reinterpretar el número de cartas como no leídas.
- Eliminar únicamente el acceso duplicado `onCarta` de la fila social tras verificar que `CartasPerfilPublico` mantiene `onEscribir`, lectura, recarga, borrado y mensajes. El antiguo botón abría directamente el redactor cuando había amistad y cartas disponibles; el recorrido solicitado será Cartas → «Escribirle una carta». No eliminar callbacks del ViewModel: `enviarCarta`, `cargarCartas`, `abrirCarta`, `eliminarCarta`, `consumirMensajeCartas` y sus diálogos permanecen.
- Mantener `redactando`, `cartaAbierta` y disponibilidad: si `!cartasEstado.disponible`, mostrar el estado existente; el botón de escribir mantiene `(!perfilPrivado || esAmigo) && !estado.enviando`. No cambiar acceso público/privado, envío, apertura que marca lectura, borrado condicionado por recepción/lectura, errores ni destinatario. Se elimina un atajo, no la correspondencia.
- En la Bitácora visible del perfil de otra persona, situar «Bitácora» a la izquierda y «Esta semana» a la derecha. Es una etiqueta informativa del filtro existente; no añadir un chevrón que simule menú ni implementar otros intervalos. No mostrarla en Cartas, Librería, perfil propio, carga, error o contenido no visible.
- Conservar el filtro semanal `estaVigenteSemanal()`, validación de autor, orden descendente, likes, miniaturas, reintentos y estados vacíos actuales. No cambiar la vigencia de publicaciones.
- Mantener librería de solo lectura, apertura de PDF, recarga, estados vacíos y errores. Mantener `PullToRefreshBox` y scroll existente.

### Fase 5 — Adaptación y revisión de alcance

- Verificar ancho pequeño, orientación horizontal, texto ampliado, TalkBack, insets y barras del sistema. Evitar solapes entre título y acciones superiores. Mantener orden de foco coherente.
- Usar colores y estilos de `MaterialTheme` y recursos actuales. No copiar el violeta, neón ni fondos de la captura. No cambiar `AreteBottomBar`, tema global, dimensiones globales ni perfil propio.
- Revisar diff: cambios de producción limitados al perfil público y su integración visual en el host; si se añade un componente local, ubicarlo en `gui/auth/perfil/`. No tocar capas `data`, `domain`, `feature`, servicios ni configuración de red. `CartasPerfilPublico.kt`, `RadarComponents.kt`, `TacticalPerfilComponents.kt`, `MapaScreen.kt` y `AreteBottomBar` son referencias a reutilizar, no a modificar.
- Auditar cada bloque del diff: solo distribución, iconos/semántica, estado local del menú o traslado del envoltorio visual. Verificar que la creación del ViewModel y cada lambda del host son idénticas a la línea base, que no se añadieron llamadas ni efectos y que siguen las mismas ramas y diálogos. Revertir cualquier cambio funcional introducido por esta tarea antes de entregar.
- Conservar trabajo ajeno existente en la rama; no revertir cambios no causados por esta tarea.

### Fase 6 — Pruebas y aceptación

| Caso | Resultado exigido |
|---|---|
| Amigo | Tres acciones superiores y cinco iconos sociales; pestañas intactas |
| No amigo público | Solicitud disponible; mapa no visible; demás acciones según reglas previas |
| Privado sin amistad | Contenido oculto; acciones permitidas previamente conservadas; Bluetooth no visible |
| Solicitudes | Aceptar, rechazar, cancelar, reintentar y estados entregado/pendiente accesibles |
| Bloqueado | Desbloquear y reportar disponibles; contenido y barra social ocultos |
| Perfil propio | Sin acciones de terceros; cartas ocultas como antes |
| Chat | Abre la conversación correcta una sola vez; durante la apertura se ocultan vídeo y Michi como antes; mapa/Bluetooth conservan sus reglas; retorno intacto |
| Llamada | Inicia la videollamada existente, no una nueva modalidad |
| Michi | Abre la habitación correcta |
| Mapa | Solicita encuentro y abre mapa; no expone ubicación sin aceptación |
| Bluetooth | Misma consulta, permisos, progreso, copia textual y errores |
| Cartas | Escribir desde su pestaña, leer, enviar, recargar y eliminar según reglas anteriores; comprobar envío en curso, indisponibilidad, lectura y perfil privado |
| Moderación | Diálogos, confirmaciones, avisos y cancelación intactos; bloquear oculta acciones correspondientes |
| Menú de amistad | Abrir/cerrar no invoca operaciones; cambiar de perfil/estado no deja acciones antiguas |
| Transiciones | Recarga, carga/error, solicitudes que cambian en vivo y bloqueos no duplican observadores ni callbacks |
| Sin conexión | Conservar rutas y estados existentes; ninguna operación de red nueva al renderizar |
| Bitácora | «Esta semana» informativa solo en la pestaña correspondiente; datos y vigencia iguales |
| Accesibilidad | Todas las acciones permitidas accesibles, sin solapamientos ni falsos controles |
| Contenido | Likes, miniaturas, PDF, recarga y vigencia semanal intactos |
| Navegación | Atrás, barra inferior y retorno conservados; sin barras duplicadas |
| Tema | Sin diferencias de paleta ni recursos; solo distribución e iconografía funcional |

Añadir pruebas Compose de visibilidad, semántica y callbacks con estados representativos; usar dobles de prueba sin iniciar llamadas o escaneos reales. Revisar `app/src/androidTest/java/com/renea/arete_social/gui/navigation/AreteNavigationTest.kt` y `CapturasEstructuraTest.kt` como referencia. Ejecutar `./gradlew :app:assembleDebug :app:testDebugUnitTest` y, con dispositivo/emulador configurado, `./gradlew :app:connectedDebugAndroidTest` (ajustar tareas a variantes reales del proyecto). Comparar capturas antes/después con el mismo tema y datos. Validar acciones de comunicación con cuentas/dispositivos de prueba autorizados. No declarar completado hasta superar regresiones.

**Barrera de aceptación:** ejecutar los mismos recorridos antes/después, con los mismos estados y cuentas de prueba. Verificar argumentos, número de llamadas y efectos iguales a la línea base, excepto los dos cambios de recorrido visual autorizados. Confirmar que los controles ocultos no puedan pulsarse y ninguna acción aparezca antes de recibir el estado que la autoriza. Para chat, llamada, Bluetooth, amistad y encuentro, verificar ambos extremos con cuentas/dispositivos de prueba, sin tocar su implementación. Registrar fallos previos separadamente. Si falta entorno o dispositivos para una validación, consignarla como pendiente; no afirmar que la equivalencia quedó demostrada.

## 6. Elementos que no conviene omitir

La simplificación propuesta es suficiente para el caso de amigos. Lo que falta en el pantallazo son los estados alternativos de amistad, los avisos de Bluetooth y moderación, la descripción/intereses, el acceso a escribir cartas y la representación de perfiles privados o bloqueados. Todos deben conservarse mediante los menús, avisos y pestañas descritos. No recomiendo agregar nuevos botones permanentes. Tampoco recomiendo añadir un filtro temporal interactivo o una mascota decorativa nueva solo por aparecer en la referencia: no forman parte de la redistribución solicitada.

## 7. Definición de terminado

- [ ] Cabecera superior con amistad, bloqueo/desbloqueo y reporte, sin duplicados.
- [ ] Barra social compacta en el orden solicitado y con accesibilidad.
- [ ] Cartas accesibles desde su pestaña, sin acceso redundante.
- [ ] Todos los estados y funciones originales preservados, incluida la indisponibilidad temporal durante apertura de chat.
- [ ] Datos, permisos, destinatarios, efectos y callbacks coinciden con la línea base.
- [ ] Ningún cambio de comunicación, seguridad, almacenamiento, red o negocio; ninguna dependencia nueva.
- [ ] Tema, recursos gráficos y navegación global sin modificaciones.
- [ ] Diff auditado y pruebas de regresión superadas.

## 8. Resultado de la revisión del plan

Se contrastó el documento anterior con el código de `PerfilPublicoScreen.kt`, `CartasPerfilPublico.kt`, `PerfilPublicoUiState.kt`, `PerfilPublicoViewModel.kt`, `RadarComponents.kt`, `PantallaSecundariaHost.kt` y la integración de navegación inferior de `MapaScreen.kt`.

El planteamiento general es viable como cambio de interfaz. La revisión corrige un riesgo concreto: la propuesta anterior podía mantener vídeo y Michi habilitados al abrir el chat, cuando el código original oculta ese grupo. También se han precisado el menú de amistad, la conservación de cartas, los avisos, la etiqueta «Esta semana» y los límites del diff. La cabecera utiliza un slot existente; el host conserva las funciones reales. No se ha identificado necesidad de modificar comunicaciones ni agregar capacidades.

**Decisiones de presentación:** «Esta semana» será un texto estático, no un filtro nuevo; preservar el tema activo en todas sus variantes y la barra inferior con su selección actual. Las dimensiones son recomendaciones, no medidas de la captura. El icono telefónico conserva la videollamada, no añade audio. Bluetooth sigue siendo la consulta textual del perfil, no un encuentro nuevo.

**Limitación:** comprobación estática del ZIP y de la referencia visual, no implementación validada. No se han modificado, compilado ni ejecutado archivos del proyecto. La aprobación definitiva depende de las pruebas de regresión especificadas. Si el repositorio vigente cambió desde el ZIP analizado, verificar la versión real y conservar sus funciones, sin restaurar una versión antigua.
