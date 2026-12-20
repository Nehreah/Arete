# Aréte --- Plan de implementación de chat multimedia y contenido compartido

**Versión 1.1 \| Alcance funcional incremental \| Documento independiente del rebranding visual**

## 1. Objetivo y límites

Ampliar el chat para enviar emojis Unicode, fotos y, en una fase posterior, vídeos mediante LAN; compartir eventos y comunidades mediante tarjetas interactivas que funcionen también fuera de la zona geográfica del remitente cuando exista una ruta de comunicación autorizada. Mantener intactas las funcionalidades actuales de texto, llamadas, audio PTT, salas, amistades, bloqueo, reportes, eliminación, identidad, cifrado y estados de entrega.

A diferencia del plan visual anterior, esta ampliación sí requiere nuevas funciones de dominio y posiblemente persistencia y transporte. Se autorizan únicamente extensiones necesarias, aisladas y compatibles; no se propone sustituir los protocolos, modificar el enrutamiento existente, debilitar E2EE, introducir servidores externos ni cambiar el funcionamiento de Michi. Si una extensión no puede hacerse con las interfaces existentes, documentar el cambio mínimo y solicitar aprobación antes de alterar infraestructura. No confundir una red LAN con comunicación a distancia: dos usuarios alejados necesitan una ruta existente (directa, retransmitida o diferida, según las capacidades reales). No prometer entrega sin conectividad.

## Requisito transversal obligatorio: privacidad multimedia desde el diseño

**Bloqueante de lanzamiento para las fases 5–8.** Las fotos, vídeos, miniaturas y metadatos sensibles del chat privado son exclusivos de los participantes autorizados. Una LAN compartida no constituye una frontera de confianza. No se permite reutilizar endpoints públicos o comunitarios para servir estos archivos sin aislamiento y autorización verificables.

- Antes de enviar, cifrar el contenido y las miniaturas de extremo a extremo mediante mecanismos criptográficos auditados y compatibles con la identidad y el cifrado existentes. Utilizar claves de contenido independientes por adjunto, autenticación de integridad y distribución de claves únicamente a dispositivos autorizados mediante el canal seguro existente. No diseñar criptografía propia ni degradar a texto claro si falta una capacidad.
- Vincular criptográficamente adjunto, conversación, mensaje, remitente y destinatario. Autenticar cada solicitud LAN y comprobar autorización, expiración y revocación; conocer el ID, URL, IP o hash no concede acceso. Impedir reutilización de ofertas por terceros y verificar integridad antes de mostrar el archivo. Retransmisores solo pueden manejar contenido cifrado.
- Guardar archivos y miniaturas cifrados en almacenamiento privado de la aplicación, con claves protegidas mediante mecanismos de Android adecuados. Excluir multimedia y claves de copias de seguridad no autorizadas; no indexar en MediaStore ni exportar automáticamente a la galería. La exportación, si se ofrece, requiere una acción explícita y advertencia de pérdida de control.
- Eliminar GPS y otros metadatos sensibles por defecto, también en vídeos; verificar el resultado tras procesar. No registrar contenido, claves, rutas sensibles ni tokens en logs o telemetría. No mostrar miniaturas privadas en notificaciones por defecto.
- Evitar archivos temporales en claro; si un componente de reproducción exige una copia temporal, mantenerla en almacenamiento privado, minimizar su duración y limpiarla también tras fallos o reinicios. Evitar cachés públicas de bibliotecas de imágenes. No publicar automáticamente ni compartir con comunidades, murales o perfiles.
- Respetar bloqueo, eliminación y revocación existentes. Cancelar transferencias pendientes cuando se retire la autorización. No prometer borrado remoto de copias ya recibidas ni impedir absolutamente capturas de pantalla o grabaciones por el destinatario.
- **Pruebas negativas obligatorias:** tercer dispositivo en la misma LAN intenta descargar con ID/URL conocidos; usuario de otra conversación intenta acceder; oferta expirada o repetida; captura de tráfico verifica ausencia de contenido legible; archivo manipulado se rechaza; inspección de galería, cachés, logs, backups y notificaciones; desconexión y reinicio no dejan copias públicas ni autorizaciones abiertas. Verificar también envío y reproducción correctos entre dos participantes autorizados.
- Si el transporte o la gestión de claves actuales no permiten estas garantías, detener la entrega de fotos/vídeos y solicitar aprobación para la extensión mínima necesaria. No modificar los mecanismos de comunicación existentes fuera de ese alcance. La revisión de la capa gráfica por sí sola no demuestra seguridad del transporte.

## 2. Diagnóstico del código disponible

Se inspeccionó `gui.tar.gz`, que contiene la capa gráfica Kotlin/Jetpack Compose. No incluye las implementaciones completas de dominio, repositorios, protocolos, base de datos ni configuración Gradle; por ello los contratos nuevos de este documento son propuestas, no APIs confirmadas. No se compiló ni se modificó código.

  ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------
  Archivo bajo gui/                                                                       Hallazgo comprobado                                                                                                                                             Intervención
  --------------------------------------------------------------------------------------- --------------------------------------------------------------------------------------------------------------------------------------------------------------- ----------------------------------------------------------------------------------------------------------
  `mensajeria/ChatScreen.kt`                                                              Usa `ChatViewModel.enviar(txt)`; ya adjunta tarjetas `[CARD_COMUNIDAD:...]` y `[CARD_EVENTO:...]`.                                                              Conservar envío textual y añadir acciones de adjuntos y estados.

  `mensajeria/BarraEntradaMensaje.kt`                                                     `BarraEntradaMensaje` tiene clip; `DialogoAdjuntarContenido` recibe listas de comunidades y eventos.                                                            Añadir selector emoji, fotos y vídeos, búsqueda y estados vacíos.

  `mensajeria/BurbujaMensaje.kt`                                                          Reconoce tarjetas por prefijo, separa campos con `split(":")`, abre callbacks de detalle; muestra E2EE, entrega y PTT.                                          Parser compatible, tarjetas enriquecidas, renderizadores multimedia; conservar ramas actuales.

  `mapa/PantallaSecundariaHost.kt`                                                        Conecta `onVerComunidad` y `onVerEvento` a `VerComunidad` y `VerEvento`; pasa `listaComunidades` pero no `listaEventos` a la instancia de chat inspeccionada.   Proveer eventos compartibles desde fuente autorizada; resolver contenido remoto antes de navegar.

  `mapa/MapaScreen.kt`, `navigation/Rutas.kt`, `navigation/AreteNavHost.kt`               Existen navegación secundaria y rutas de detalle por ID.                                                                                                        Reutilizar navegación y pila de regreso, sin crear otro sistema.

  `evento/EventoDetalleScreen.kt`                                                         `EventoDetalleViewModel.unirse()` y `salir()`; estado `asistenciaElegida`.                                                                                      Guardado/importación separado de asistencia; reutilizar flujo existente de participación.

  `comunidad/ComunidadDetalleScreen.kt`                                                   `toggleMembresia()`, solicitudes privadas, invitaciones, archivos LAN y progreso (`ProgresoArchivoLan`).                                                        Reutilizar membresía y evaluar transferencia LAN existente para chat, sin exponer archivos comunitarios.

  `comunidad/ComunidadesScreen.kt`                                                        Área social con navegación a eventos y comunidades.                                                                                                             Mostrar elementos guardados/recibidos autorizados, sin romper filtros de cercanía.

  `media/ImportarImagen.kt`                                                               Importación JPEG con límites de bytes/píxeles, escalado y corrección EXIF.                                                                                      Reutilizar para fotos comprimidas; revisar privacidad y consumo de memoria.

  `comunidad/DescargarFotoComunitaria.kt`, `comunidad/ArchivosComunidadFileProvider.kt`   Descarga de fotos por Wi-Fi y soporte de archivos comunitarios.                                                                                                 Referencias para transferencia y apertura segura; verificar servicios subyacentes.
  ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------

Problemas concretos: el selector de eventos puede quedar vacío en el chat abierto desde el host indicado; el formato delimitado por dos puntos rompe campos con horas, URLs o descripciones que contienen ese carácter; la tarjeta de evento actualmente dice «Evento en tu zona» aunque el evento compartido pueda estar lejos. Abrir un ID no garantiza que exista en el repositorio del receptor. Ninguno de estos hallazgos demuestra que el transporte remoto esté disponible.

## 3. Experiencia de usuario propuesta

### 3.1 Compositor

Mantener campo de texto, clip y enviar. Añadir botón de emoji con área táctil de 48 dp y apariencia coherente con el rebranding. El clip abre una hoja inferior: Foto, Vídeo (LAN), Evento y Comunidad. Cada opción permite cancelar sin perder el borrador. Previsualizar adjunto y texto opcional antes de enviar; mostrar límites, disponibilidad LAN y progreso real. No reemplazar controles de audio o llamadas. Los iconos pueden ser pequeños, pero no sus zonas táctiles.

### 3.2 Eventos

A comparte desde el chat o desde el detalle de un evento, eligiendo conversación existente. B recibe tarjeta con nombre, fecha/zona horaria, descripción breve, estado y ubicación solo si es pública/autorizada. Al tocar «Ver evento», resolver ID y permisos, guardar automáticamente una referencia en **Parche → Eventos → Compartidos/Guardados**, y abrir el detalle. No confirmar asistencia automáticamente: «Unirme al evento» sigue siendo una acción explícita. Si el producto ya tiene un guardado equivalente, reutilizarlo. Un evento lejano aparece en guardados aunque no esté dentro del radio del mapa; no alterar el descubrimiento geográfico global. Si falta información, mostrar tarjeta provisional y estado pendiente; no crear un evento falso ni confirmar guardado completo. Si está cancelado, vencido, eliminado o restringido, indicar estado y deshabilitar acciones no permitidas.

### 3.3 Comunidades

A comparte una comunidad que tiene permiso de divulgar. B toca «Ver comunidad» y abre su detalle aunque esté lejos, si puede resolverla. Puede unirse mediante el flujo actual, solicitar acceso si es privada, o aceptar una invitación válida. Una tarjeta compartida no equivale a invitación ni otorga acceso. La comunidad aparece en «Mis comunidades» únicamente cuando la membresía se confirma. Si ya es miembro, abrir directamente; si la solicitud está pendiente, no duplicarla. Para privadas, mostrar solo datos autorizados y usar el mecanismo existente de invitación/aprobación. Ofrecer «Compartir por chat» en detalles de evento/comunidad además del clip.

### 3.4 Fotos y vídeos

Fotos: selector Android, miniatura, vista previa, envío, estado, visor a pantalla completa, guardado explícito. Vídeos: seleccionar archivo local, miniatura, duración, tamaño, botón de descargar/reproducir, progreso, pausa/cancelación si el servicio lo admite. No reproducir automáticamente ni descargar vídeos grandes sin consentimiento. Si no hay LAN disponible, mostrar «Esperando conexión local» y permitir cancelar/reintentar; no marcar como entregado el archivo solo por haber enviado su tarjeta. Si el transporte actual admite fotos pequeñas a distancia de manera segura, habilitarlo tras verificar límites; de lo contrario, fotos por LAN y metadatos por el canal existente. No introducir subida a nube por defecto.

## 4. Arquitectura incremental propuesta

Separar presentación, caso de uso y transporte. La UI no abre sockets, no valida membresías por sí sola ni decide que un envío está confirmado. Reutilizar el contenedor de dependencias, repositorios, autenticación y colas existentes. Nuevos nombres siguientes son ilustrativos y deben ajustarse al código real:

-   `ContenidoChat`: Texto, ReferenciaEvento, ReferenciaComunidad, ReferenciaMultimedia, Desconocido.
-   `CodecContenidoChat`: codifica/decodifica, límites y compatibilidad con tarjetas históricas.
-   `ResolverContenidoCompartido`: consulta caché/repositorio, solicita información por canal autorizado, verifica procedencia y permisos, devuelve estado resoluble/no disponible.
-   `GestorAdjuntosChat`: prepara archivos, registra referencias, coordina servicio LAN existente y expone progreso; no sustituye al gestor de mensajes.
-   `RepositorioEventosGuardados`: solo si no existe equivalente, asociación usuario/evento con origen y fecha de guardado; sin duplicar entidad Evento ni asistencia.

### Contrato lógico versionado (ejemplo, no protocolo aprobado)

``` json
{"v":1,"type":"event_ref","entityId":"id-estable","issuerId":"id-remitente","preview":{"title":"Encuentro","startsAt":"2027-01-15T19:00:00-05:00"}}
```

``` json
{"v":1,"type":"media_ref","attachmentId":"id-unico","mime":"image/jpeg","bytes":250000,"sha256":"hash-del-archivo","width":1280,"height":720}
```

El sobre debe vincularse al mensaje, conversación, identidad autenticada y destinatarios mediante el mecanismo existente. `issuerId` por sí solo no prueba identidad ni autoridad. Metadatos de vídeo: duración y dimensiones opcionales. No incluir rutas locales, URI de dispositivo, IP privada, claves ni secretos en mensajes. Una referencia no es una autorización. Usar serialización estructurada y límites; si el protocolo solo acepta texto, estudiar un prefijo versionado inequívoco y codificación segura dentro del contenido cifrado existente, con negociación de capacidades o fallback legible. No enviar archivos enteros en Base64 dentro de mensajes. No imponer JSON al transporte si ya existe un formato tipado adecuado.

Compatibilidad: leer tarjetas antiguas, conservar historial, tolerar campos faltantes, no reinterpretar texto ordinario como acción privilegiada. El formato antiguo es ambiguo; no inventar campos cuando no se puedan recuperar. Los clientes antiguos deben seguir recibiendo texto y tarjetas compatibles o un aviso legible; nunca enviar dos mensajes visibles para simular compatibilidad. Probar versiones mixtas y no migrar destructivamente conversaciones.

## 5. Fases de implementación

### Fase 0 --- Auditoría y línea base (bloqueante)

1.  Obtener proyecto completo y localizar `ChatViewModel`, `MensajeUi`, repositorios de mensajes/eventos/comunidades, almacenamiento, gestores LAN, E2EE, descubrimiento y DI. Inventariar tipos de chat y capacidades por enlace.
2.  Documentar tamaño máximo de mensaje, codificación Unicode, autenticación, confirmaciones, reintentos, rutas remotas reales, descubrimiento LAN, restricciones Android y políticas de acceso.
3.  Ejecutar compilación y pruebas actuales; capturar comportamiento con dos dispositivos, chats directos/grupales, PTT, llamadas, bloqueo, entrega y reconexión. Registrar métricas de memoria y latencia.
4.  Definir contratos y límites según evidencia; decidir si el guardado de eventos ya existe. No iniciar cambios de transporte sin revisión.

**Salida:** matriz de capacidades por tipo de chat/enlace, inventario de archivos reales, pruebas base y decisión sobre compatibilidad. Si no hay canal remoto, documentar que compartir a distancia queda condicionado a una ruta futura, fuera de este alcance.

### Fase 1 --- Emojis Unicode (MVP)

-   Verificar primero si teclado Android y envío de texto ya admiten emoji; no crear un tipo de mensaje nuevo para ello.
-   Añadir selector integrado con categorías, recientes locales y búsqueda opcional; usar biblioteca compatible con Compose/EmojiCompat solo si hace falta y verificar licencias/dependencias. Mantener teclado nativo y borrador.
-   Insertar en posición del cursor, reemplazar selección, preservar secuencias ZWJ, tonos de piel, banderas, selectores de variación y caracteres suplementarios. No truncar por unidades UTF-16; respetar límite real en bytes sin romper grafemas.
-   Conservar `viewModel.enviar(txt)` y cifrado existente. Probar copiar, pegar, borrar, combinar texto y emoji, rotación, teclado y dispositivos con fuentes distintas.

**Aceptación:** emoji solo o mezclado llega y se muestra íntegro en dos dispositivos y tras reinicio; texto, entrega y E2EE sin regresión. Reacciones y stickers quedan fuera del MVP.

### Fase 2 --- Referencias compartidas y compatibilidad

-   Implementar codec y renderizadores con pruebas unitarias; mantener lectura de `CARD_EVENTO`, `CARD_COMUNIDAD` y `VOZ_PTT`.
-   Corregir suministro de `listaEventos` en `PantallaSecundariaHost.kt`; fuente autorizada no limitada al viewport cuando corresponda. Revisar otras instancias de `ChatScreen`.
-   Añadir buscador y selector de destinatario reutilizando chats existentes; confirmar qué contenido puede compartirse.
-   Incorporar resolución por ID estable, caché y estados de error; nunca confiar en descripción recibida como registro oficial. Solicitar snapshot mínimo autorizado por mecanismo existente si el receptor no tiene entidad local. Validar origen, versión y permisos antes de persistir; evitar sobrescribir información más reciente con una tarjeta antigua.
-   Si el canal no permite resolver entidad remota, mostrar vista previa y opción de reintento; no generar IDs alternativos ni entidades inventadas.

**Aceptación:** tarjetas con dos puntos, saltos de línea, Unicode y URLs no se corrompen; historial antiguo sigue visible; ID inexistente, contenido manipulado y versión desconocida se manejan sin caída.

### Fase 3 --- Eventos a distancia

-   Reutilizar rutas `VerEvento(id)` y `EventoDetalleViewModel`; adaptar carga de detalle para entidad remota autorizada si es necesario, sin alterar búsqueda geográfica existente.
-   Al tocar tarjeta, resolver y registrar guardado idempotente por usuario+evento; abrir detalle. Si falla, ofrecer reintento y mostrar estado provisional. Persistir guardados tras reinicio, permitir quitar de lista sin borrar evento ni cancelar asistencia.
-   Añadir sección/filtro Compartidos/Guardados en Eventos; distinguir eventos cercanos, guardados y asistencia. Usar estado oficial de fecha/cancelación; actualizar cuando exista conexión.
-   Reutilizar `unirse()`/`salir()` para asistencia explícita; respetar solicitudes, restricciones y capacidad si existen. No registrar asistencia por recibir o abrir mensaje.

**Aceptación:** A comparte evento fuera del radio de B; B lo abre y aparece en guardados una sola vez, incluso al pulsar repetidamente; B puede unirse por flujo existente; evento privado no accesible sigue protegido; al volver se conserva chat y borrador.

### Fase 4 --- Comunidades a distancia

-   Reutilizar `VerComunidad(id)` y `ComunidadDetalleViewModel`; resolver entidad por ID fuera del radio, sin cambiar visibilidad global.
-   Mostrar CTA según estado real: Ver, Unirme, Solicitar acceso, Solicitud pendiente, Aceptar invitación (solo válida), No disponible. Ejecutar acción existente y esperar confirmación; no duplicar solicitudes ni conceder roles.
-   Para compartir desde detalle, validar permisos y seleccionar conversación. No incluir miembros, archivos, mensajes internos ni ubicación privada en tarjeta.
-   Actualizar listas de comunidades al confirmar membresía mediante repositorio/estado observable existente; conservar moderación, expulsiones, bloqueos y notificaciones.

**Aceptación:** comunidad pública accesible desde otra zona con ruta válida; privada requiere aprobación/invitación según reglas; doble toque no duplica membresía; salida/revocación conserva controles de acceso.

### Fase 5 --- Fotos (MVP multimedia)

-   Usar Android Photo Picker (o selector de documentos compatible) sin permisos amplios innecesarios. Copiar a almacenamiento privado si se requiere conservar tras cierre; liberar URI y temporales según ciclo de vida.
-   Reutilizar `ImportarImagen.jpeg` para foto comprimida, respetando límites existentes de 32 MiB de entrada y 120 millones de píxeles; verificar memoria en dispositivos modestos. Propuesta inicial: lado máximo 1600 px, JPEG hasta 1 MiB; ajustar tras auditoría. Eliminar EXIF sensible de derivados y no enviar original sin autorización explícita.
-   Crear referencia y miniatura limitada; guardar archivo privado, validar tipo real, tamaño, dimensiones y hash. No confiar en extensión ni MIME declarado. Procesar fuera del hilo principal.
-   Si canal existente soporta foto pequeña cifrada y autenticada, usarlo dentro de límites. En caso contrario, reutilizar servicio LAN para bytes; enviar solo referencia por canal autorizado. No enviar miniatura por canal menos seguro que el mensaje.
-   Renderizar burbuja con estados: preparando, pendiente, disponible, descargando, verificada, error, cancelada. Visor, reintento, guardado explícito mediante mecanismo Android apropiado. Respetar eliminación y bloqueo.

**Aceptación:** foto válida se visualiza en receptor autorizado; imagen corrupta, enorme, cancelación y falta de espacio no causan caída; reinicio recupera estado; no hay archivo accesible a terceros.

### Fase 6 --- Transferencia LAN reutilizable y vídeo (condicional)

Esta fase depende de verificar el gestor que soporta archivos comunitarios. No asumir que el servicio permite adjuntos privados ni que sus controles de acceso son adecuados. Si no se puede reutilizar con aislamiento y seguridad, dejar vídeo deshabilitado y proponer extensión separada para aprobación.

-   Adaptador de transferencia específico de chat sobre servicio existente; separar espacio de nombres de archivos comunitarios, permisos y destinatarios. Descubrimiento y conexión mediante mecanismos actuales, sin escaneo indiscriminado, puertos públicos ni servidores nuevos.
-   Asociar oferta de archivo con ID de mensaje/adjunto y destinatario autenticado; autorización de descarga por conversación, expiración y revocación. Cifrar bytes en tránsito con garantías equivalentes a las del chat; verificar integridad y autenticidad. No enviar datos sensibles por LAN sin cifrado ni desactivar verificaciones TOFU.
-   Transferir en bloques por streaming, no cargar vídeo entero en memoria. Límites iniciales propuestos: MP4 H.264/AAC, hasta 30 s y 25 MiB; validar soporte real y ajustar. Evitar transcodificación automática en MVP; informar si formato no compatible. Miniatura y duración extraídas localmente.
-   Progreso basado en bytes verificados; cancelación, timeout, reintento y reanudación solo si servicio soporta offsets seguros. Archivo parcial privado; renombrar/publicar al completar verificación. Control de concurrencia (inicialmente una transferencia grande por dispositivo), cuotas, espacio libre y limpieza de parciales.
-   Receptor decide descargar; si remitente sale de LAN, conservar referencia y mostrar pendiente. Misma Wi-Fi no garantiza conectividad (aislamiento AP, firewall, permisos). No presentar Wi-Fi Direct, hotspot o Mesh como soportados sin verificar. No hacer fallback a Internet sin decisión explícita y canal seguro existente.
-   Reproducción local mediante reproductor ya disponible o Media3 si el proyecto lo admite; liberar recursos al salir, sin autoplay. Revisar permisos de red local según SDK/target y ejecución en segundo plano según Android.

**Aceptación:** dos dispositivos LAN autorizados completan vídeo y verifican hash; tercero no autorizado no descarga; desconexión a mitad no marca entregado; reintento no duplica archivo; memoria y llamadas simultáneas no sufren regresiones relevantes. A distancia sin LAN, tarjeta puede llegar por ruta existente, pero vídeo permanece pendiente.

### Fase 7 --- Integración, seguridad y accesibilidad

-   Unificar estados, miniaturas, tarjetas y compositor con el sistema visual negro/rojo y color secundario configurable; no duplicar tokens del rebranding. Mantener contraste, etiquetas accesibles, áreas táctiles 48 dp, texto escalable y navegación de retorno.
-   Revisar E2EE para cada tipo de chat: no mostrar candado si el adjunto no cumple la misma garantía; no degradar silenciosamente. Validar identidad, pertenencia, bloqueo y revocación antes de enviar, resolver o descargar. Aplicar límites de tamaño, frecuencia, almacenamiento y campos de preview. No registrar mensajes, claves, ubicaciones privadas o rutas sensibles en logs.
-   Definir retención de archivos, eliminación local y semántica de borrado remoto según sistema existente; no prometer retirar copias descargadas. No guardar automáticamente en galería. Limpiar temporales al cancelar/cerrar sesión según política.
-   Introducir flags independientes para referencias nuevas, fotos y vídeo; rollback deshabilita nuevas acciones sin borrar historial ni impedir lectura de mensajes previos. Migraciones aditivas, transaccionales y probadas si son necesarias.

### Fase 8 --- Validación y despliegue gradual

Ejecutar pruebas unitarias del codec, validadores y estados; integración de repositorios, persistencia, permisos y transferencias; pruebas Compose del compositor, tarjetas y navegación; pruebas físicas con al menos dos dispositivos y un tercero no autorizado. Desplegar primero emojis y referencias, luego fotos, finalmente vídeo tras aprobar auditoría LAN. No activar funcionalidades incompletas en producción. Comparar métricas con fase 0 y revisar diff por módulo.

## 6. Matriz mínima de pruebas

  -----------------------------------------------------------------------------------------------------------------------------------------
  Caso                                                              Resultado esperado
  ----------------------------------------------------------------- -----------------------------------------------------------------------
  Texto, emoji, secuencias ZWJ y mensajes históricos                Envío/lectura íntegros, sin cambios de entrega

  Cliente antiguo y nuevo                                           Compatibilidad o fallback legible, sin pérdida de historial

  Evento lejano desconocido localmente, ruta disponible             Resolución autorizada, detalle y guardado único

  Evento sin ruta, cancelado o restringido                          Pendiente/error explícito, sin asistencia automática

  Comunidad pública/privada, miembro/no miembro                     CTA correcto y reglas de membresía intactas

  Invitación inválida, bloqueo, expulsión o revocación              Acceso denegado según política existente

  Foto pequeña, enorme, corrupta, URI revocada                      Validación, error recuperable y limpieza

  Vídeo LAN, sin LAN, AP aislado, corte a mitad                     Progreso real, espera o error, reintento seguro

  Archivo alterado, tercero no autorizado, referencia falsificada   Rechazo sin exposición ni archivo final

  Reinicio, rotación, proceso destruido, poco espacio               Estado coherente, sin duplicados ni pérdida de borrador injustificada

  PTT, llamada, salas, reportes, bloqueo, eliminación               Comportamiento de línea base conservado

  Tema secundario distinto, texto grande, lector de pantalla        Controles legibles y accesibles
  -----------------------------------------------------------------------------------------------------------------------------------------

## 7. Dependencias y orden de entrega

F0 → F1 y F2 → F3/F4 → F5 → F6 → F7/F8. Seguridad y pruebas se aplican desde cada fase, no solo al final. F1 puede entregarse independientemente. F3/F4 dependen de resolución remota y permisos; F6 depende de transporte LAN verificado. Estimación temporal se hará tras F0, no hay base para comprometer fechas. Prioridad: emojis y tarjetas sociales primero, fotos después, vídeo opcional al final.

## 8. Definición de terminado

-   [ ] No se sustituyeron sistemas de comunicación ni se alteraron funcionalidades existentes fuera de extensiones aprobadas.
-   [ ] Emojis se envían como texto Unicode y selector funciona sin perder borrador.
-   [ ] Eventos compartidos se abren y guardan al tocar, sin confirmar asistencia involuntariamente.
-   [ ] Comunidades compartidas permiten acceso/membresía según permisos y aprobación existentes.
-   [ ] Contenido lejano funciona cuando existe ruta y resolución autorizada; ausencia de ruta se comunica claramente.
-   [ ] Fotos funcionan en los canales verificados; vídeo LAN solo se activa si supera pruebas de seguridad y rendimiento.
-   [ ] Estados de mensaje y archivo son independientes y veraces.
-   [ ] Compatibilidad con historial, clientes antiguos y migraciones no destructivas comprobada.
-   [ ] Pruebas de seguridad, regresión, accesibilidad y rendimiento aprobadas en dispositivos físicos.
-   [ ] Documentación de contratos, límites, archivos modificados, resultados y rollback entregada.

## 9. Decisiones pendientes y exclusiones

Se propone guardar eventos al abrir la tarjeta, pero no unir automáticamente; para comunidades, unión explícita. Se propone fotos comprimidas y vídeo LAN bajo demanda, sin nube. Los límites multimedia, formato de serialización y nombres de nuevos componentes son iniciales, no requisitos confirmados del proyecto. No se incluyen stickers, GIF animados, reacciones, edición de vídeo, streaming remoto, llamadas nuevas, cambios de infraestructura ni rediseño general. El proyecto completo es necesario para confirmar las capacidades reales de transporte y los archivos de dominio. Este documento es planificación, no implementación ejecutada.
