# Aréte · Plan de implementación y auditoría técnica · Revisión 5

**22 de diciembre de 2026 · Android · Alcance exclusivo de planificación**

Base examinada: `Arete-Desarrollo.zip`, SHA-256 `a7d02c097cc2964771db63aa49e557f96b9ab9a7ae5b051794b3c0842d2ffa70`. Referencias de líneas relativas a esta copia. Revisión estática dirigida de código, recursos, documentos y configuración. No se compiló, ejecutó ni modificó la aplicación. Las hipótesis, metas y pruebas siguientes quedan pendientes de ejecución. Ninguna cifra de ahorro constituye un resultado medido en teléfonos.

## Criterio rector de la revisión 5

Conservar el diseño más sencillo que resuelva el comportamiento requerido, proteja los datos y permita cambiarlo con seguridad. La evidencia de mejora puede ser una prueba que antes requería un teléfono, una regla que ahora se modifica en un único sitio o una reducción de consumo medida. Evitar cambios cuyo único beneficio sea aumentar la cantidad de patrones aplicados.

**Orden de decisión.** Proteger primero la integridad de los datos, los permisos, el funcionamiento local y la compatibilidad. Resolver después el problema observado con el cambio más pequeño que tenga una prueba clara. Para optimizaciones, comparar el mismo recorrido antes y después. Cuando un diseño añade complejidad sin mejorar aislamiento, claridad, capacidad de prueba o rendimiento, conservar la solución más simple.

## 1. Orden de trabajo

La primera entrega debe permitir actualizar conservando los datos, elegir la conectividad y recuperar la fiabilidad de las funciones existentes. Separar el arreglo del avatar de la migración de módulos permitirá saber qué cambio resolvió el problema. Mantener cada fase en una rama corta y dividirla en cambios que puedan validarse y revertirse de forma independiente.

| Fase | Trabajo y responsable funcional | Condición para avanzar |
|---|---|---|
| 0 | QA y distribución. Congelar funciones nuevas, inventariar versiones, capturar métricas y reproducir fallos | APK de referencia identificado, actualización ensayada y matriz inicial con evidencia o bloqueo documentado |
| 1 | Plataforma. Pruebas de comportamiento, controles de calidad, aislamiento de cuenta y política de conexión | Arranque sin salidas remotas prematuras y migraciones sin pérdida |
| 2 | Datos y sincronización. Comunidades, eventos, Cartas, Cercanos, invitaciones y cambio de radio de Snake | Reproducción previa y prueba posterior de cada corrección, con dos y tres equipos según el caso |
| 3 | Arquitectura. Separar responsabilidades, extraer módulos y retirar duplicados por lotes | Grafo validado, revisión SOLID por lote, pruebas por módulo, recursos y contratos compatibles |
| 4 | Rendimiento. Incorporar tres perfiles de batería, Ahorro máximo por defecto y margen de cinco minutos. Ajustar memoria, almacenamiento y comunicaciones | Comparación repetible contra fase 0 y contra la versión previa a cada ajuste |
| 5 | Producto. Grupos temporales, chat y ubicación voluntaria | Privacidad, caducidad, particiones de red y consumo validados en tres teléfonos |
| 6 | Diseño. Compactar el hábitat y renovar el selector de mundos | Pruebas visuales, accesibilidad, progreso y partidas intactos |
| 7 | QA, seguridad y distribución. Auditoría independiente y candidato firmado | Matriz completa sobre el mismo binario y decisión de publicación registrada |

**Dependencias.** Iniciar la revisión externa en fase 0. Cerrar los P0 de los documentos antes de habilitar funciones nuevas en producción. La elección de conexión de fase 1 es un control de privacidad. Entregarla en la primera actualización de esta línea, sin esperar a grupos ni al rediseño. Las fases 5 y 6 pueden prepararse por separado tras estabilizar 0–4. Aplicar la puerta de fase 7 a cada publicación, incluidas las intermedias. Exigir siempre la regresión de funciones existentes. Marcar como no aplicables solo las pruebas de funciones todavía ausentes en ese binario, con motivo. Una dependencia externa ausente en una función ya incluida sigue siendo un bloqueo. Integrar en main y publicar son decisiones distintas.

## 2. Inventario comprobado y fase 0

Se contaron archivos Kotlin y líneas físicas, incluidos blancos y comentarios, en los siete módulos de `settings.gradle.kts`. Se excluyeron herramientas y pruebas del denominador de producción.

| Módulo | Archivos en src/main | Líneas |
|---|---:|---:|
| app | 434 | 94.169 |
| core/data | 72 | 14.224 |
| core/domain | 82 | 3.697 |
| feature/miausnake | 31 | 4.330 |
| feature/ahorcado | 23 | 2.577 |
| feature/chat | 11 | 1.321 |
| feature/juegos | 6 | 350 |
| Total | 659 | 120.668 |

**app contiene el 78,04 % de las líneas.** Existen además 242 archivos Kotlin de pruebas unitarias y 16 de instrumentación. Contar archivos no acredita cobertura. El documento anterior usa otras cifras. Conservarlo como antecedente y fijar este método para comparar revisiones.

### Actualización sin desinstalar

- `app/build.gradle.kts` declara Nika, código 1, paquete `com.renea.arete_social`, API mínima 26 y objetivo 36. El pendiente menciona códigos anteriores 2 y 4. Verificar el máximo real por canal, incluido Play, web y pruebas. Elegir un código superior a todos los distribuidos compatibles. Mantener paquete, firma compatible y rutas de datos. Retirar la excepción de reinicio de `.github/workflows/ci.yml` y comprobar el histórico también cuando el APK salga de Git.
- El APK incluido en `docs/web/arete.apk` pesa 26.526.326 bytes y su SHA-256 es `71f45da6bc13a65064e7ce45dd86185288f0b504d1578fc7ac5ddd4eb8360349`. El candidato R8 de `PENDIENTES_VALIDACION.md` figura como `ffc1b74799b48fcd2e3c2f41125af89ee0d5f1443d9142ad8886b3ceba8d4b9a`. Son binarios distintos. Comprobar certificados por separado. Ninguno hereda la validación del otro.
- Probar cada origen con sesión, identidad, amistades, conversaciones, archivos, comunidades, eventos y partidas precargados. Comparar identificadores, recuentos, apertura de adjuntos y capacidad de enviar y recibir después de migrar. Si una firma impide actualizar, detener ese canal y diseñar transferencia verificada antes de cualquier borrado.
- Registrar modelo, Android, permisos, versión de esquema, estado de radios, distancia, carga, temperatura, duración, red y hash del artefacto. Guardar solo datos de prueba. Medir arranque frío/caliente, memoria, energía, red y tiempos antes de tocar arquitectura.

## 3. Fase 1 · Elección única y controles transversales

### Decisión por instalación

Mostrar antes de cualquier conexión opcional **«¿Deseas estar conectado a internet o solo local?»**. Botones **Internet y red local** y **Solo local**. Explicar que Bluetooth y Wi-Fi de la misma red siguen disponibles según permisos y que internet permite servicios remotos configurados. Mantener una opción equivalente en Ajustes. No crear otra identidad al elegir.

| Situación | Resultado obligatorio |
|---|---|
| Instalación limpia o actualización desde una versión sin elección | Preguntar en el primer inicio, incluso con sesión existente y sin cobertura |
| Se omite esta versión y se actualiza directamente a otra posterior | Preguntar si la instalación nunca respondió |
| Rotación, cierre o muerte del proceso antes de guardar | Una sola pantalla activa. Volver a mostrarla al reabrir. Mantener internet bloqueado |
| Respuesta guardada, reinicio, cambios de cuenta o actualizaciones posteriores | Conservar la elección sin repetir la pregunta |
| Desinstalación y reinstalación, borrado de datos o instalación restaurada | Volver a preguntar. Excluir la marca de copias, restauración y transferencias |
| Cambio manual a local con envío activo | Cerrar conexiones externas, cancelar reintentos y conservar pendientes identificados sin reenviarlos por otra vía no autorizada |

Guardar un único estado atómico por instalación en almacenamiento privado excluido de copias, por ejemplo un DataStore en noBackupFilesDir. Valores pendiente, local e internet permitido. No comparar con versionCode ni usar un indicador por cuenta. Comprobar las reglas de transferencia aunque el manifiesto declare allowBackup=false. Si falla la escritura, avisar y mantener el bloqueo. Si se corrompe el estado, pedir una nueva elección.

**Puntos de integración observados.** `CicloTransportesMesh.kt:52` llama a internet.start() y detenerRed() cierra también LAN. Separar el apagado remoto. `SesionViewModel.kt:183–188` contempla reintentar el acceso de invitado cada 10 s en una ruta local. El campo soloLocal de la sesión representa el tipo de sesión y no basta para gobernar el tráfico. `ContenedorApp.kt:101,764,924` consulta conectividad, construye el puente y compone los transportes.

1. Cargar la política antes de inicializadores, servicios, tareas y clientes. Centralizar la autorización en la creación y en cada envío, incluido el reenvío de paquetes de terceros. Diferenciar permiso de uso, disponibilidad real y cuenta.
2. Inventariar relay, autenticación, mapas y teselas, imágenes externas, copias, diagnósticos, notificaciones y SDK. Bloquear resoluciones externas y conexiones indirectas en modo local. Conservar LAN, descubrimiento local, Bluetooth y contenido guardado. Si falta un mapa, mostrar lista de participantes y disponibilidad sin descargarlo.
3. Al volver a internet, revalidar cuenta, destino, membresía, vigencia y consentimiento. Descartar ubicaciones antiguas. Evitar duplicar colas. En dispositivos sin conexión seguir operando con almacenamiento local.
4. Verificar por UID en una red de laboratorio con salida disponible, desde arranque frío, reinicio, enlace profundo, notificación y segundo plano. Exigir cero intentos externos atribuibles a la app en pendiente/local, además de chat y descubrimiento locales funcionales. Probar internet permitido sin servidor y retorno de red.

### Auditoría defensiva y de fugas

| Superficie | Control y evidencia de cierre |
|---|---|
| Identidad y acceso | Verificar cuenta activa, destinatario, rol y pertenencia al recibir, guardar, mostrar y reenviar. Cambiar de cuenta a mitad de una transferencia y probar que no aparece en la otra |
| Transporte | Inventariar destinos, canales y datos visibles. Mantener validación TLS estándar en servicios externos y protección de extremo a extremo donde corresponda. Revisar límites de mensajes, vigencia y deduplicación al cambiar de radio |
| Datos privados | Revisar Room, preferencias, temporales, imágenes, caché, copias, notificaciones, informes de error y logs de release. Sin coordenadas, contenido, claves ni identificadores persistentes en diagnósticos. Verificar limpieza tras salida, revocación y borrado |
| Android | Revisar componentes exportados, permisos mínimos, URI compartidas, enlaces profundos, configuración de red, dependencias y material de firma. Validar que un adjunto solo se abra con autorización vigente |
| Recursos | Asignar propietario y cierre a cada scope, callback, escáner, socket, servicio, flujo, reproductor, micrófono, sensor y bitmap. Hacer 30 ciclos de abrir/cerrar, rotar y cambiar cuenta. Comparar heap, descriptores, trabajos y memoria nativa tras estabilizar |
| Revisión independiente | Documentar flujos, modelo de amenazas, garantías y límites. Encargar revisión especializada del protocolo, cifrado y registro de comunidades. Mantener aviso Alpha y bloquear salida estable hasta cerrar hallazgos críticos y altos |

Distinguir pérdida de datos, exposición de información y retención de memoria. El análisis estático no confirma una fuga. Cada caso requiere responsable, reproducción, impacto, corrección, prueba de regresión y segunda revisión.

## 4. Fase 2 · Auditoría de comunidades

**Síntoma reportado.** El líder ve la foto nueva y otros teléfonos conservan la anterior o no la reciben. La ruta ya contempla sincronización. La causa exacta requiere comparar el estado de los equipos.

| Punto observado | Riesgo a verificar | Acción planificada |
|---|---|---|
| `ComunidadDetalleViewModel.kt:454–471` y `RepositorioComunidadesLocalFirst.kt:617–659,708–745` | La foto se prepara y después se confirma una operación. Un fallo intermedio puede dejar archivos sin referencia. El repositorio local exige propietario | Probar dueño original, líder transferido y administrador. Definir qué rol puede editar según las reglas de comunidad y reflejarlo en UI y persistencia. Limpiar temporales sin borrar medios compartidos |
| `CommunityRepositoryLocal.kt:601–604` | La ruta se invalida cuando cambia el hash. Avatar ausente conserva el anterior | Verificar llegada y aplicación ordenada de cada revisión. Separar conservar, reemplazar y retirar con compatibilidad de versiones |
| `CommunityMeshSyncManager.kt:733–784` | La solicitud y la recepción pueden terminar si ya existe un archivo local. Existencia por sí sola no prueba que el contenido coincida | Comprobar correspondencia con el hash vigente al recuperar el archivo. Reparar faltantes o archivos obsoletos. Mantener verificación de contenido y escritura condicional por versión |
| Mismo gestor, líneas 99–126 y 781–784 | Se emite AvatarActualizado para lista y detalle. La solicitud al abrir usa la identidad del propietario. Si falla el guardado condicional, aquí no se ve limpieza del archivo recién escrito | Verificar resolución de identidad, recepción con líder ausente, invalidación de caché y limpieza segura. Observar estado persistido desde Room, usar versión de imagen en la clave de caché |
| `CommunityLedger.kt:43–51` y `MiniaturaPublicacionMuro.kt` | El avatar se prepara con presupuesto de 4.000 bytes y el descriptor y receptor admiten 6.000. No hay evidencia suficiente para atribuirlo al tamaño | Medir paquete serializado, fragmentación real y entrega BLE antes de cambiar el formato |

**Diagnóstico reproducible.** A crea con foto F0. B abre lista y detalle. C se desconecta. A sustituye por F1 y después F2. Registrar con identificadores efímeros los pasos de confirmación, anuncio, recepción, aplicación, solicitud, respuesta, verificación, escritura, lectura y renderizado. Identificar el primer paso ausente. Si B tiene revisión antigua, revisar inventario y reparación de operaciones. Si tiene la nueva sin archivo, revisar origen y transferencia. Si el archivo es correcto y la pantalla sigue antigua, revisar observación y caché.

**Cierre.** B debe ver F2 sin reabrir ni borrar caché. C debe converger al reconectar con una réplica autorizada disponible, incluso si A ya salió de cobertura. Probar BLE puro, LAN sin internet, relay permitido, reinicio y respuesta F1 tardía. Si falta la fuente, indicar pendiente y reintentar de forma acotada. Probar comunidad pública y privada, expulsión durante envío, bloqueo, disolución, cambios de líder, miembros, publicaciones, comentarios y adjuntos. Un equipo sin permiso no debe recibir contenido privado.

## 5. Fase 2 · Auditoría de eventos y comunicación

- **Portadas.** `GestorEventosBle.kt:534–565,735–825` solicita revisiones nuevas y recupera portadas incluso con versión igual. Mantiene hasta ocho descargas y aplica una espera de 15 s por evento antes de comparar la referencia previa. Si cambia la portada durante una descarga, verificar si la anterior retrasa la nueva. Invalidar inmediatamente la referencia obsoleta, priorizar la vigente, reanudar por tramo y evitar que el noveno evento quede sin turno. Preservar las comprobaciones de cuenta, acceso, versión, tamaño y hash al guardar.
- **Edición simultánea.** `RepositorioEventosLocalFirst.kt:385–415` retira portada y usa un bucle de guardado sin límite explícito. Medir conflictos con dos ediciones y una cancelación. Serializar por evento o limitar reintentos con cancelación y error recuperable. Comprobar que una edición vieja no restaura un evento cancelado. Revisar las rutas que conservan la firma anterior cuando no se genera la nueva y exigir coherencia antes de anunciar.
- **Asistencia y visibilidad.** Revisar solicitud, recibo, reintento, salida, expulsión, roles, denuncia y revocación en `GestorEventosBle.kt:324–534` y el repositorio. Probar respuestas repetidas, desconexión del organizador, evento privado y evento de comunidad tras abandonar esta. Comparar detalle, mapa, guardados, Mis eventos y listado de comunidad. Ocultar ubicación restringida y distinguir ubicación desconocida de coordenadas reales.
- **Matriz de cierre.** Crear, editar título/fecha/zona, reemplazar y quitar portada, confirmar asistencia, salir y cancelar. Interrumpir cada transferencia, alternar BLE/LAN, reiniciar y reconectar. Ejecutar con uno, ocho y nueve eventos. Exigir una asistencia por identidad, coincidencia de última revisión autorizada, cero regresiones de versión y cero archivos parciales visibles.
- **Mensajes y errores.** En Cartas, Cercanos, chat e invitaciones distinguir permiso ausente, radio apagada, enlace perdido, cola pendiente, acceso revocado y fallo de almacenamiento. Mostrar acción concreta. Una escritura local no acredita recepción remota. No ocultar fallos mediante resultados vacíos ni absorber cancelaciones de corrutinas.

## 6. Fase 3 · Arquitectura modular y limpieza

**Destino de app.** Mantener Application, Activity, composición de dependencias, navegación raíz, configuración de variante y puntos de entrada del sistema. Sacar persistencia, reglas de negocio, sincronización, pantallas, renderizado y máquinas de estado. El indicador principal será la ausencia de esas responsabilidades. La previsión al completar el plan es **2–5 % en app**, con **3 % como estimación central**. El porcentaje describe el reparto previsto y no condiciona la aprobación de un cambio. No mover código por cuota ni concentrarlo en core/data.

### Presupuesto de app verificado en la segunda revisión

| Bloque actual de app | Líneas Kotlin de producción | Tratamiento |
|---|---:|---|
| feature interno | 32.453 | Repartir por función y separar interfaces Android de motores JVM |
| data interno | 17.774 | Extraer por contrato, almacenamiento y transporte |
| gui sin navigation | 41.583 | Mover a interfaces de cada función y diseño compartido |
| ChatMediaLan y CatalogoInvitacionesMichi en la raíz | 71 | Asignar a chat y Michi |
| AreteApp, MainActivity, ContenedorApp y gui/navigation | 2.288 | Punto de partida para la capa de composición |
| **Total actual de app** | **94.169** | **78,04 % de 120.668** |

**Cómo se estima.** Al separar los cuatro primeros bloques quedan 2.288 líneas, el 1,90 % del total actual. Es una referencia por rutas. Parte del contenedor saldrá y aparecerán conexiones nuevas entre módulos, rutas, variantes y entradas del sistema. Para planificar, reservar alrededor de 1.300 líneas netas adicionales en el escenario central, unas 3.600 líneas en total. El margen de 2–5 % equivale aproximadamente a 2.400–6.000 líneas si se mantiene el volumen actual. Es un presupuesto de ingeniería, no una predicción estadística. Recalcular tras cada lote y después de añadir grupos y mundos.

**Medición en CI.** Dividir líneas físicas de archivos .kt de app/src/main entre las de todos los src/main de módulos Android y JVM de producción incluidos en Gradle. Excluir pruebas, herramientas, fuentes generadas y compilados. Registrar además cifras absolutas, archivos, dependencias y responsabilidades por módulo. Una caída causada solo por añadir líneas fuera de app no constituye una migración. Este porcentaje no mide tamaño de APK ni uso de batería.

### Correcciones de arquitectura antes de M1–M2

1. El validador de dirección ejecutado en esta revisión informó cero infracciones nuevas y una heredada. La excepción registrada es PetScreen.kt → data.local.ajustes.AjustesParche. Introducir un contrato de ajustes o estado de pantalla, conectar la implementación en composición, probar lectura y persistencia y retirar la excepción. El validador actual enumera rutas fijas. Incorporar los módulos nuevos y fallar si uno queda sin inspección. Comprobar también el grafo Gradle real.
2. Los módulos feature:juegos, feature:ahorcado y feature:miausnake usan java-library y Kotlin/JVM. Conservar motores, reglas y pruebas independientes de Android. Crear por ejemplo feature:miausnake-ui y feature:ahorcado-ui como bibliotecas Android con Compose para los anfitriones, gestos y selectores. La UI depende del motor. El motor no importa tipos Android. Revisar por separado la configuración Compose de feature:chat, que ya es biblioteca Android.
3. El recuento textual en app/src/main encuentra 30 archivos con importación directa de R de la aplicación, dos con importación de BuildConfig y doce que mencionan ContenedorApp. Los conjuntos se solapan. Inventariar también referencias calificadas y recursos dinámicos. Mover cada recurso con su consumidor o a diseño común, proporcionar configuración por contrato y sustituir el acceso al contenedor por dependencias explícitas. Verificar recursos con R8 y reducción activada.
4. Revisar el manifiesto fusionado por variante al mover MeshForegroundService, MuralCamaraFileProvider y ArchivosComunidadFileProvider. Preservar nombres resolubles, autoridades, permisos y URI. Probar cámara, adjuntos, notificaciones y reinicio de servicio en actualización real.
5. AreteApp.onCreate crea ContenedorApp antes de mostrar la pantalla de elección. Probar explícitamente el arranque desde Application, proveedores e inicializadores, con tráfico remoto bloqueado desde el inicio. Verificar mapas, carga de imágenes y relay antes y después de responder.

**Reglas.** Dominio sin Android. Funciones de interfaz dependen de contratos, dominio y diseño compartido. Implementaciones de datos dependen de contratos y adaptadores de almacenamiento o transporte. El ensamblado se realiza en app. Ningún módulo importa app. Evitar dependencias circulares entre funciones y compartir identificadores o contratos pequeños en vez de ViewModels, bases completas o el contenedor. Conservar la dependencia de los juegos en feature:juegos mientras sea cohesiva. Crear módulos Gradle cuando haya una frontera verificable, sin multiplicar módulos vacíos.

### Arquitectura limpia y SOLID · Criterios de aceptación por lote

Usar desde la fase 0 los principios pertinentes al problema que se resuelve. En la fase 3 se completa la migración de lo heredado. Las fronteras son lógicas y pueden convivir en un módulo mientras el compilador y las pruebas permitan protegerlas. Conservar contratos útiles de core:domain. Evitar crear una interfaz por clase o un caso de uso que solo reenvíe una llamada sin aportar una regla, coordinación o aislamiento.

| Principio | Aplicación en Aréte | Evidencia para cerrar el lote |
|---|---|---|
| S · Responsabilidad única | Separar política de caducidad de grupos, almacenamiento, entrega y representación del temporizador. En comunidades separar autorización, transferencia de imágenes y presentación | Cambiar la regla temporal en una prueba de dominio sin iniciar Android, Room ni radios. Verificar la representación por separado |
| O · Abierto a extensión y cerrado a modificación | Definir capacidades de transporte para las variaciones reales de BLE, LAN y relay. Dejar la selección de rutas y la política de internet fuera de las pantallas | Registrar un transporte de prueba en composición sin cambiar chat, grupos ni casos de uso. Comprobar que en modo local no puede habilitar una salida externa |
| L · Sustitución de Liskov | Una implementación debe respetar los resultados, errores y garantías del contrato que anuncia. Diferenciar aceptado en cola, enviado y confirmado. Declarar capacidades opcionales de forma explícita | Ejecutar la misma suite de contrato sobre cada adaptador y doble para las capacidades compartidas. Verificar cancelación, desconexión, repetición y recibos. Ningún adaptador puede simular una confirmación |
| I · Segregación de interfaces | RepositorioComunidades reúne consulta, liderazgo, miembros, avatar, muro y archivos. Separar las interfaces que consume cada función, conservando una implementación común si conviene | La pantalla de listado funciona con un doble de lectura sin implementar expulsión, edición ni subida de archivos. Revisar métodos opcionales que hoy devuelven false o null para distinguir operación no soportada de ausencia de datos |
| D · Inversión de dependencias | El núcleo define los contratos que necesita. Inyectar reloj, identidad, acceso a datos y transporte en los casos de uso. Los adaptadores concretos se eligen en la composición | Sustituir reloj y almacenamiento en JVM. Verificar que el dominio no importa tipos Android, Room, Compose ni clases de infraestructura y que ningún ViewModel necesita ContenedorApp completo |

#### Cuándo merece la pena separar código

| Situación de Aréte | Primera opción | Cuándo justificar una separación mayor |
|---|---|---|
| Calcular si un grupo lleva más de dos horas inactivo | Función pura que recibe tiempos y estado | Inyectar una fuente de tiempo si la coordinación necesita leer el reloj en varios puntos. Probar los límites sin esperas reales |
| Selección de mundos de Snake | Mantener los datos de estaciones junto al catálogo y la presentación en la UI | Añadir una nueva fuente de catálogo solo si existe otra forma real de obtener niveles. Añadir una estación debe preservar ID, récords y reglas existentes |
| Chat y sincronización | Utilizar los contratos existentes de transporte y extraer solo las capacidades que varían | Separar envío, descubrimiento o transferencia si los consumidores necesitan garantías distintas. Comprobar que cambiar de ruta no duplica entregas |
| Avatar comunitario y portada de evento | Compartir utilidades comprobadas de lectura, validación o limpieza | Unificar transferencia únicamente si límites, reanudación y permisos son compatibles. Preservar reglas propias de cada tipo de contenido |
| Pantallas o gestores grandes | Agrupar funciones cohesionadas, reducir estado compartido y extraer reglas probables de cambiar | Crear otro módulo Gradle si protege una frontera de plataforma o dependencia, permite pruebas aisladas o mejora compilación de forma medible |
| Renderizado, BLE, audio y ubicación | Medir primero el tramo costoso y mantener directo el recorrido frecuente | Añadir cachés, colas, conversiones o concurrencia solo si compensan su coste. Medir memoria, latencia, energía y liberación de recursos |

**Dos comprobaciones dirigidas para M4.** La lectura estática identifica contratos ambiguos. Falta verificar qué rutas usan efectivamente esos valores en ejecución.

- En RepositorioComunidades.kt, observarPublicacionesMuro y observarArchivosComunidad ofrecen por defecto una sola emisión. RepositorioComunidadesLocalFirst.kt también contempla rutas sin contexto que emiten una vez. Comprobar qué vistas esperan cambios en vivo. Mantener una suscripción abierta, editar desde otro dispositivo y comprobar que la pantalla cambia sin reabrirse. Si se requiere observación continua, garantizarla en todas las implementaciones de ese contrato. Si solo se necesita una instantánea, expresar esa operación directamente.
- En RepositorioComunidadesLocalFirst.kt, invitarMiembro devuelve false ante varios resultados, incluidos función inactiva, bloqueo o fallo. Revisar qué distinciones necesita realmente el llamador. Separar un fallo recuperable de una operación no disponible cuando cambie la acción de la pantalla. Preservar la privacidad de bloqueos, propagar cancelaciones y evitar reintentos sin sentido. Probar ambas rutas antes de ampliar la API.

**Prueba de extensibilidad.** Al finalizar cada extracción, elegir un cambio representativo de esa función y comprobar su alcance mediante una prueba o revisión del código. Por ejemplo, modificar la presentación del mundo de Snake debe dejar intacto el protocolo competitivo. Cambiar la frecuencia de localización debe preservar el consentimiento y el apagado al salir. Una nueva política de reintentos del relay debe respetar el modo local sin modificar cada pantalla. Si el cambio se propaga por partes ajenas, identificar la dependencia concreta antes de introducir otra capa.

#### Regla de dependencias y propiedad de datos

| Capa | Responsabilidad | Dependencias admitidas |
|---|---|---|
| Dominio | Entidades, permisos, vigencia e invariantes de cada función | Kotlin y tipos independientes de plataforma. Sin acceso directo a reloj del sistema, disco o red para tomar decisiones |
| Aplicación | Casos de uso, coordinación de operaciones, contratos de entrada y salida, resultados y errores de negocio | Dominio y contratos propios. Puede residir junto al dominio si no justifica otro módulo |
| Presentación | Compose, ViewModel, estado de pantalla y traducción de acciones | Casos de uso, modelos públicos y diseño. Sin DAO, sockets, clientes remotos ni acceso global al contenedor |
| Datos e infraestructura | Room, almacenamiento de medios, Bluetooth, LAN, relay y servicios Android | Contratos internos y bibliotecas de plataforma. Mapear entidades Room y paquetes a modelos internos en el límite |
| Composición | Seleccionar implementaciones, configurar alcances y conectar navegación | Módulos públicos necesarios. Evitar que app acumule decisiones de producto |

**Ejemplo de referencia para M4.** La pantalla envía la intención de cambiar el avatar. El caso de uso valida el rol y coordina preparación y actualización. El adaptador local conserva la revisión vigente y registra el trabajo de sincronización de forma recuperable. Si falla el anuncio, se reintenta sin crear una segunda revisión. En el receptor se verifica el contenido antes de asociar la ruta a la revisión. La pantalla observa el estado persistido mediante un contrato de lectura y muestra pendiente, disponible o error. La UI no decide permisos ni mantiene una segunda versión autoritativa. Probar interrupción entre guardado y anuncio, recepción tardía y reinicio de ambos equipos.

#### Mantenibilidad y revisión de cada cambio

1. **Antes de mover.** Documentar en el módulo su propósito, API pública mínima, dueño de cada estado, dependencias permitidas, ciclo de vida y pruebas. Hacer internos los detalles privados. Registrar decisiones con alternativas y consecuencias cuando afecten a esquemas, protocolos o varios módulos.
2. **Durante el cambio.** Conservar una fuente de verdad por dato. Evitar reglas duplicadas entre UI, repositorios y servicios. Usar validación compartida también al recibir eventos externos. Definir quién cancela tareas y libera recursos al cambiar de cuenta o salir de una pantalla.
3. **En CI.** Validar dependencias Gradle y referencias de código, detectar ciclos, impedir nuevas excepciones y ejecutar pruebas de dominio, contratos, migración e integración del lote. Probar compatibilidad de versiones y compilación R8 al cambiar límites entre módulos. Comprobar que cada módulo nuevo entra en el análisis.
4. **En revisión humana.** En cambios arquitectónicos, documentar brevemente el problema, la alternativa más simple y la evidencia obtenida. En correcciones locales basta con el cambio y su prueba de regresión. Revisar si una abstracción elimina acoplamiento real, si el patrón complica una operación simple y si una modificación local obliga a tocar capas sin relación. La revisión de imports por sí sola no acredita SOLID.
5. **Al cerrar.** Medir dependencias entrantes y salientes, superficie pública, duplicación de reglas y tiempo de compilación frente a la base. Investigar concentraciones nuevas en core:data o módulos compartidos. Cerrar la excepción PetScreen → AjustesParche en M6 como máximo. Registrar el porcentaje de app como información de seguimiento.

| Lote | Cambio propuesto | Prueba que protege la extracción |
|---|---|---|
| M1 | Dividir `ContenedorApp.kt` (1.214 líneas) en proveedores de aplicación, sesión y pantalla. Extraer diseño, formatos y contratos de medios | Arranque, cambio de cuenta, cierre, navegación profunda, una instancia activa por sesión |
| M2 | Completar `feature:chat`, `feature:juegos`, `feature:ahorcado` y `feature:miausnake`. Clasificar primero código homónimo interno. Extraer anfitrión, entradas y estado de `MiauSnakeEnMichi.kt` | Chat, invitaciones, reanudación, controles, ambos roles y persistencia del progreso |
| M3 | Separar almacenamiento, identidad y transporte. Dividir `GattMensajeriaManager.kt` en conexión, cola y envío. Separar enrutamiento de BLE, LAN y relay mediante interfaces | Mensajes antiguos y nuevos, cambios de radio, reenvío, recibos y arranque sin internet |
| M4 | Extraer funciones de comunidades y eventos con sus repositorios. Dividir `CommunityMeshSyncManager.kt` (2.393 líneas) en inventario, operaciones, membresía y medios. Separar `ComunidadDetalleScreen.kt` (2.354), `ComunidadesScreen.kt` y `RepositorioComunidadesLocalFirst.kt` por caso de uso | Repetir íntegra la matriz de fases 1 y 2. Misma base, historial y representación de paquetes |
| M5 | Extraer llamadas. Dividir `GestorLlamadasYAudio.kt` (2.605) en señalización, estado, audio y recursos. Separar mapa, ubicación y proximidad de `ContenidoRadar.kt` y `MapaScreen.kt` | Llamada entrante, interrupción, fin, micrófono liberado, mapa sin permisos y retorno desde segundo plano |
| M6 | Extraer Michi y personajes, separar tiempo, hábitat, sprites y gestos en `PetCanvas.kt`, `PixelHabitatBackground.kt` y `PetScreen.kt` | Capturas comparables antes del rediseño, estados, cuidados, visitas, orientación y minijuegos |
| M7 | Migrar autenticación, identidad visual y perfil, Cartas, biblioteca, descubrimiento, encuentros, lugares y moderación. Ubicar Bitácora según sus contratos reales | Cada destino abre, conserva estado y funciona con datos locales. Informe final de dependencias residuales |

**Secuencia de cada lote.** Caracterizar comportamiento actual → reutilizar el contrato actual o introducir uno mínimo si hace falta aislar una dependencia → mover lógica sin cambiar comportamiento → conectar por composición → probar debug y release con R8 → eliminar adaptador obsoleto. Separar cambios de esquema, protocolo, formato y estilo en revisiones distintas. Si se mueve Room, conservar nombres de archivo, tablas, migraciones, serializadores y esquemas exportados. Prohibir migraciones destructivas. Mantener compatibilidad de rutas de navegación y nombres persistidos.

**Automatización.** Extender `scripts/validar-direccion-dependencias.py` y `scripts/direccion-dependencias-baseline.tsv` para impedir nuevas infracciones y reducir el inventario anterior. Revisar dependencias api frente a implementation. Añadir cada módulo a `scripts/validar-proyecto.sh` y CI. El script actual incluye lintDebug, pruebas y ensamblado. Añadir lintRelease e instrumentación. En `app/build.gradle.kts` ya están activos reducción de código y recursos, pero checkReleaseBuilds está desactivado y las pruebas admiten valores Android predeterminados. Reactivar verificaciones por lote, justificar excepciones con fecha de retirada y reemplazar simulaciones implícitas por dobles, Robolectric o dispositivos.

### Espacio en repositorio, APK y dispositivo

| Evidencia del ZIP | Decisión y verificación |
|---|---|
| Agrupación por SHA-256 de archivos regulares con idéntico contenido. 87 conjuntos y 2.548.095 bytes redundantes contando una copia necesaria por conjunto | Emitir inventario de rutas, tamaño, propietario y usos. Es el máximo teórico de copias exactas en el árbol. No descontarlo del APK |
| Solo en app/src/main aparecen 26 conjuntos y 574.786 bytes redundantes | Comparar nombres de recursos, uso dinámico y animaciones. Por ejemplo, cuadros drink y scratch de Michi comparten bytes. Si son intencionales conservar ambos nombres con referencia común. Si hay un error artístico registrar el fotograma a corregir |
| El atlas ui_michi_mapa_atlas.png aparece también en originales de evolución visual. Hay iconos coincidentes en app y fastlane | Mantener una fuente maestra y generar las copias requeridas al distribuir. Archivar fuera del árbol de compilación los originales preservando procedencia, licencia y acceso. No borrar material de diseño por coincidencia |
| Imágenes de plazoleta día y noche suman 3.236.527 bytes de fuente | Comparar alternativas sin pérdida y resolución apropiada por pantalla. Verificar transparencia, nitidez del pixel art, memoria decodificada y tamaño comprimido con APK Analyzer |
| APK web y directorio de evolución visual | Publicar binario inmutable en Releases y actualizar web, huella y CI de forma coordinada. Verificar descarga antes de retirar la copia. No reescribir historial compartido |

Registrar por cambio tamaño del árbol, APK firmado, descarga por dispositivo, instalación limpia, datos tras uso y caché. Establecer cuotas para miniaturas y temporales, limpieza al finalizar o fallar una transferencia y barrido de huérfanos sin referencias. Proteger originales, adjuntos guardados, colas activas y última copia local válida. Probar disco lleno, cierre durante escritura y recuperación. No eliminar recursos por una búsqueda textual aislada.

### Calidad transversal

Extraer textos visibles a recursos por módulo, español base e inglés verificable, plurales y fechas locales. Revisar TalkBack, foco, contraste, escalado de letra, modo oscuro y áreas táctiles. Unificar nombres nuevos y aplicar ktlint/detekt gradualmente. Revisar usos de runCatching, commit síncrono, aserciones nulas y esperas bloqueantes. Migrar claves AntiRed con lectura compatible y escritura del nuevo formato antes de retirar las anteriores. Conservar identificadores externos y de almacenamiento necesarios. Medir tiempos de compilación limpia e incremental para detectar fragmentación excesiva.

## 7. Fase 4 · Batería, memoria y comunicaciones

### Configuración → Batería y conectividad

Añadir un selector de opción única en DialogoAjustesPerfil.kt junto a Ahorro de datos móviles y Mensajes por Internet. Mostrar una descripción debajo de cada opción, indicar la seleccionada con texto y control accesible, guardar al elegir y aplicar sin reiniciar. Si la escritura falla, conservar la última selección válida e informar del fallo.

| Perfil | Texto visible en Configuración | Comportamiento previsto |
|---|---|---|
| **Ahorro máximo · Predeterminado** | «Al salir de Aréte, mantendremos tus conexiones durante 5 minutos. Después solo usaremos Wi-Fi. Sin Wi-Fi, los mensajes pueden esperar hasta que vuelvas.» | Tras el margen, detener búsqueda y anuncios BLE, conexiones Bluetooth de Aréte y uso de datos móviles. Conservar LAN por Wi-Fi y, si está permitido, relay por Wi-Fi con consultas reducidas |
| Equilibrado | «Aréte reduce la actividad cuando no la estás usando y busca dispositivos cercanos de forma intermitente.» | Reducir progresivamente descubrimiento y consultas, agrupar tráfico diferible y permitir mensajes por las rutas autorizadas. Reservar los envíos multimedia automáticos para Wi-Fi |
| Máxima conectividad | «Mantén disponibles las conexiones autorizadas para recibir mensajes e invitaciones con menor demora. Puede consumir más batería.» | Mantener disponibles BLE, LAN y relay permitidos dentro de las restricciones de Android. Evitar trabajo duplicado y detener animaciones ocultas incluso en este perfil |

**Valor inicial.** Elegir Ahorro máximo en instalaciones nuevas y al actualizar desde una versión sin perfil. Guardar la preferencia por instalación, conservarla al cambiar de cuenta, reiniciar o actualizar y restablecer el valor inicial al reinstalar o borrar datos. Informar del valor predeterminado con un aviso breve y acceso a Configuración en la primera actualización. Evitar un segundo diálogo obligatorio.

**Prioridad de las preferencias.** La pregunta inicial de internet o solo local permanece independiente. El perfil solo restringe las rutas autorizadas. Mantener los controles existentes de relay, permisos, bloqueo, ubicación y solo texto en datos móviles. En Solo local, después del margen puede funcionar la LAN sin acceso a internet. En Internet y red local, el relay requiere habilitación y salida real por Wi-Fi. Con elección pendiente, seguir bloqueando tráfico externo. Ningún perfil enciende radios del teléfono ni cambia ajustes de otras apps.

### Ahorro máximo · Transición de cinco minutos

| Momento | Decisión |
|---|---|
| Aréte visible | Conectividad habitual según permisos y preferencias. No exigir Wi-Fi |
| La última pantalla deja de ser visible, incluido bloqueo de pantalla | Registrar una sola salida y fijar un plazo de 300 segundos. Conservar las rutas autorizadas sin activar canales que estaban apagados. Pausar animaciones y radar visual de inmediato |
| Del segundo 0 hasta antes del 300 | Permitir mensajes, invitaciones y reconexiones autorizadas. Un paquete recibido, una notificación, un cambio de radio o un servicio activo no reinician el margen |
| Desde el segundo 300 | Aplicar solo Wi-Fi para actividad ordinaria. Detener búsquedas, anuncios, conexiones y reintentos incompatibles. Sin Wi-Fi, esperar un cambio de red o el regreso de la persona sin sondear continuamente |
| Vuelve el Wi-Fi con la aplicación oculta | Reanudar únicamente las rutas Wi-Fi permitidas. Revalidar vigencia, identidad y permisos antes de reenviar. No abrir otro margen |
| Aréte vuelve a estar visible | Cancelar el vencimiento anterior y recuperar rutas autorizadas sin duplicar trabajos. La siguiente salida real inicia cinco minutos nuevos |
| Se revoca un permiso, se cierra sesión o se deshabilita internet | Aplicar la restricción inmediatamente, incluso durante el margen. Un cierre forzado no debe provocar un reinicio artificial del servicio |

**Ejemplo.** Si se minimiza a las 14:00 y se vuelve a las 14:04, el corte previsto para las 14:05 se cancela. Si se sale otra vez a las 14:06, el paso a solo Wi-Fi corresponde a las 14:11. Si solo se recibió una notificación a las 14:04 y la app siguió oculta, se mantiene el corte original de las 14:05.

**Excepción propuesta para sesiones en curso.** Si al vencer el plazo ya existe una llamada, partida multijugador o transferencia explícita iniciada por la persona, intentar continuar por Wi-Fi sin interrupción. Si no es viable, conservar exclusivamente la conexión necesaria hasta que termine, se cancele o falle la sesión. Mostrar esta excepción en la descripción ampliada del perfil y ofrecer finalizar la actividad. No iniciar otras sesiones por esa vía ni mantener el descubrimiento general. Al terminar, aplicar solo Wi-Fi inmediatamente si el margen venció. Una cola pendiente, una invitación sin aceptar o una sincronización automática no conceden excepción. Para trabajos reanudables, guardar el avance y diferirlos. El consentimiento y la revocación siempre prevalecen.

**Ubicación y privacidad.** Los cinco minutos se aplican a la conectividad. La ubicación de grupos se detiene al perder visibilidad. Para el resto, respetar la pausa configurada en GestorAutoPausaUbicacion y aplicar en Ahorro máximo el límite más restrictivo entre la preferencia existente y cinco minutos. Nunca reactivar GPS por recibir mensajes. En reposo, suspender el radar y liberar los recursos que ya no tengan consumidores.

### Integración mínima y pruebas V13

- Centralizar la decisión de rutas en una función comprobable que reciba perfil, visibilidad, tiempo transcurrido, autorizaciones, redes y sesiones activas. Reutilizar el ciclo de vida del proceso observado por GestorAutoPausaUbicacion. Rotar, navegar entre pantallas o mantener una ventana visible no cuenta como salir. Evitar un temporizador por pantalla o transporte.
- Usar tiempo monotónico que incluya suspensión y una sola tarea cancelable. Validar el plazo al despertar y antes de cada operación, incluso si una tarea anterior llega tarde. Al recrear el proceso en segundo plano, recuperar únicamente el tiempo restante verificable del mismo arranque. Si no se puede demostrar que hay margen, aplicar solo Wi-Fi. No impedir la suspensión ni pedir alarmas exactas para este fin. Los cinco minutos son una ventana de autorización, no una garantía de ejecución si Android suspende o mata el proceso.
- En CicloTransportesMesh separar la pausa del relay de la de LAN. En InternetMeshBridge comprobar la red efectiva de cada envío y reconexión, incluidas conexiones existentes y cambios automáticos a datos móviles. Evitar que una ruta predeterminada celular sustituya al Wi-Fi perdido. Cubrir también mapas, imágenes y trabajos diferidos. Revisar MeshForegroundService para detenerlo cuando ya no tenga trabajo justificado y que su aviso refleje los canales reales.
- Probar con reloj controlado a 0, 299, 300 y 301 segundos. Reabrir justo antes y después del corte, alternar perfiles, rotar y repetir diez salidas. Verificar un único vencimiento válido y ausencia de recursos duplicados. Ensayar suspensión, muerte del proceso, reinicio, pérdida de Wi-Fi con datos activos y Wi-Fi local sin internet.
- Cruzar los tres perfiles con Solo local e Internet y red local, con relay habilitado y deshabilitado. Registrar tráfico de la aplicación por interfaz y actividad BLE. Desde el vencimiento exigir cero tráfico móvil ordinario y cero descubrimiento BLE de Aréte. Probar por separado cada excepción y su liberación. Medir cuándo se recuperan mensajes tras volver, sin duplicados ni entrega de invitaciones vencidas.
- Comparar en los mismos teléfonos el comportamiento anterior y cada perfil durante ocho horas, con y sin Wi-Fi. Separar los cinco minutos iniciales del reposo restante e incluir una serie de salidas breves. Comparar en laboratorio el margen de cinco minutos con el corte inmediato para cuantificar su coste, sin añadir un cuarto perfil. Registrar consumo, disponibilidad, demora y sesiones interrumpidas.

### Medición y optimización por estado

**Primero medir.** `InternetMeshBridge.kt:184–186,505–521` utiliza esperas de 8 s por Wi-Fi y 12 s por datos, interrumpibles por señal. `ProximityManagerBle.kt:90,806,951` ya pasa de baja latencia a equilibrado tras 30 s y contiene una comprobación cada 5 s. `ContenedorApp.kt:385–386` espera canales locales en intervalos de 250 ms en una ruta concreta. Estos intervalos orientan la medición. No demuestran consumo sostenido ni justifican alargar todos los tiempos.

| Estado | Intervención a ensayar | Protección funcional |
|---|---|---|
| Reposo y pantalla apagada | Agrupar trabajo diferible, reducir sondeos sin novedades, aplicar espera progresiva con variación y tope. Cancelar animaciones invisibles | Probar recepción, invitaciones y recuperación al despertar en Doze y ahorro de batería |
| Cercanos visible | Compartir escáner, comprobar si las recomposiciones reinician la ventana rápida y adaptar intensidad al uso | Medir tiempo hasta detectar ambos equipos, estabilidad de presencia y reencuentros |
| Chat, llamadas y partidas | Priorizar control, audio, gestos y recibos sobre imágenes. Activar intervalos rápidos solo durante actividad. Liberar al finalizar | Medir entrega, cortes de audio, gesto a giro y pausas de renderizado por separado |
| Medios y sincronización | Enviar diferencias por versión, reutilizar archivos verificados, continuar tramos faltantes, limitar concurrencia y memoria por par. Evitar transferencias paralelas redundantes | Alternar LAN y BLE sin duplicados. No depender de LAN para mensajes o controles compatibles con BLE |
| Ubicación | Compartir una fuente por sesión. Adaptar frecuencia a movimiento y visibilidad. Detener al revocar, salir o caducar | Medir antigüedad visible y consumo. Nunca presentar una posición antigua como actual |
| Sin red o servidor caído | Sustituir sondeos de disponibilidad por cambios observables cuando sea viable. Límites de cola por tipo, reintento con tope y caducidad explícita | Pendientes durables para mensajes y descartables para presencia. Evitar tormenta al reconectar |

**Ruta de entrega.** Puntuar rutas permitidas por disponibilidad, calidad, tamaño, coste y latencia. Aplicar estabilidad mínima antes de cambiar para evitar oscilaciones. Mantener identificador lógico entre reintentos, una sola entrega visible, recibos diferenciados y deduplicación persistente acotada. Limitar memoria de inventarios, operaciones pendientes y descargas. Comprobar que el cierre de un transporte no interrumpa otro autorizado.

**Protocolo de comparación propuesto.**

1. En cada modelo ejecutar al menos tres pares alternados de referencia y candidato con condiciones equivalentes. Reposo de 8 h, Cercanos de 30 min, 100 mensajes por transporte, llamada de 15 min, partida de 15 min, sincronización de fotos y ubicación de grupo durante 30 min. Separar local de internet y comparar las funciones nuevas activadas y desactivadas.
2. Usar Batterystats, trazas Perfetto y medidor de energía disponible. Registrar consumo por hora y por tarea, tiempo CPU, activaciones, radio, GPS, memoria PSS, bytes por entrega, reintentos, errores, duración de fotograma y latencias p50/p95. Comparar medianas por modelo y dispersión. Repetir si la diferencia cabe en el ruido. No basar el dictamen solo en el porcentaje de batería.
3. **Metas iniciales sujetas a la línea base.** Reducir al menos 25 % el consumo de reposo atribuible a Aréte y 15 % el del recorrido mixto existente. En Ahorro máximo explorar un ahorro del 50–70 % en reposo como hipótesis experimental, sin prometer ese resultado. Al comparar rutas habilitadas equivalentes, no aceptar más de 5 % de deterioro en latencia p95 de chat y descubrimiento, ni regresión perceptible en llamadas, jugabilidad o llegada de invitaciones. Exigir cero pérdidas silenciosas y cero duplicados visibles en la serie controlada con enlace disponible. Registrar por separado la espera prevista sin una ruta permitida. Si se degradan funciones que deberían seguir disponibles, revertir el ajuste.
4. Registrar por separado las limitaciones del sistema en reposo. No forzar exenciones generales de batería. Ejecutar tareas diferibles con planificación del sistema y reservar servicios visibles para funciones activas justificadas.

## 8. Fase 5 · Grupos temporales

**Experiencia.** Desde Chats, Crear grupo → nombre → Amigos o Cercanos → selección → invitación. El receptor ve identidad del líder, duración y opciones de aceptar o rechazar. Tras aceptar entra al chat, con pestaña de mapa, miembros y tiempo restante. La invitación no activa ubicación. Reutilizar chat, identidad, mapa y transportes mediante contratos. Mantener ciclo de vida independiente de comunidades permanentes.

| Acción | Creador y líder | Integrante | Invitado pendiente |
|---|---|---|---|
| Invitar amigos o cercanos | Sí | No, como decisión inicial | No |
| Leer y enviar mensajes, ver ubicaciones compartidas | Sí | Sí | No |
| Compartir o detener ubicación propia | Voluntario | Voluntario | No |
| Salir | Cerrar el grupo con confirmación | Sí, sin autorización | Rechazar |
| Expulsar a otra persona | Sin función de expulsión en esta primera versión | No | No |
| Eliminar para todos | Sí | No | No |

Las restricciones de invitación, salida del líder y ausencia de expulsión por el líder son decisiones propuestas para los casos no definidos. Mantener bloqueo personal, silencio y salida inmediata. Verificar permisos en la capa de datos y en cada receptor, además de ocultar acciones no permitidas.

### Estado, privacidad y caducidad

- Guardar identificador único no reutilizable, creador inmutable, miembros aceptados, versión de membresía, fecha de creación, última actividad válida, estado y motivo de cierre. Invitaciones con destino y vencimiento. Proteger el contenido con una solución de mensajería grupal revisada, sin diseñar criptografía propia. Aislar miembros salientes de mensajes futuros y no entregar historial previo a nuevos miembros por defecto.
- **Regla propuesta de actividad.** Crear inicia el contador. Reinician el contador un mensaje nuevo válido de un miembro o una incorporación aceptada. No lo reinician lecturas, contactos automáticos, posiciones, duplicados, sincronizaciones, reintentos ni invitaciones pendientes. Mostrar el criterio en el grupo. Un mensaje solo en cola local se muestra como pendiente. Cuenta al confirmarse entre integrantes, sin exigir confirmación del líder.
- **Más de dos horas.** Con última actividad a las 10:00, a las 12:00 exactas sigue activo. En la primera comprobación posterior vence si no hubo actividad. Comparar tiempo transcurrido también antes de leer, enviar, admitir miembros, compartir posición y procesar paquetes. Usar reloj monotónico durante la sesión y plazo persistido para reinicios. Detectar saltos de reloj y suspender exposición si la vigencia es incierta. Sin temporizador que despierte el dispositivo cada minuto.
- **Sin conexión.** El líder administra el grupo. Su presencia no es necesaria para que cuente un mensaje válido entre miembros. Cada réplica conserva la última actividad válida conocida, sin prorrogar el plazo por la mera recepción tardía de mensajes antiguos. Si A queda aislado y B y C siguen conversando, B y C conservan el grupo activo. A oculta su copia al vencer el plazo local y purga su contenido privado. Un vencimiento local por aislamiento no envía una orden global de borrado. Al reconectar, primero aplicar cierres explícitos y salidas. Solo si se acredita actividad válida continuada durante la separación y membresía vigente podrá A recuperar el estado activo desde una réplica autorizada. Rechazar actividad posterior a un intervalo ya vencido de más de dos horas. Un cierre explícito del líder siempre prevalece. En una red dividida la eliminación global instantánea no se puede garantizar. Probar estas diferencias con tres teléfonos y con relojes desfasados.
- **Eliminación.** Al cerrar o vencer, distinguir la marca local de expiración del cierre definitivo del líder. Al cerrar o vencer, ocultar de inmediato, cancelar trabajos, invalidar invitaciones, purgar chat temporal, ubicaciones, caché, notificaciones, adjuntos internos y colas. Conservar solo marca mínima de cierre sin contenido hasta superar la vida máxima de paquetes e invitaciones. Rechazar referencias vencidas aun después de purgarla. Repetir limpieza al iniciar si Android suspendió el proceso. La eliminación no puede retirar copias que alguien exportó fuera de la aplicación.
- **Ubicación.** Apagada por defecto por persona y grupo. Consentimiento explícito, precisión aproximada inicial, duración visible y botón Detener. Solicitar permiso solo al activar. Primera versión limitada al uso visible. No conservar rutas ni historial. Enviar solo el último punto vigente, caducarlo tras 2 minutos como valor inicial y retirarlo al salir, bloquear, cambiar composición del grupo o perder permiso. Pedir confirmación antes de compartir con nuevos miembros. Sin permiso, el chat sigue disponible. Sin mapa local, mostrar estado y antigüedad sin descargar teselas externas.

**Pruebas obligatorias.** A crea, B llega por amistad y C por cercanía. Probar identidad duplicada por ambos canales, rechazo, invitación caducada, salida sin líder conectado, intento de gestión de B, borrado de A, líder desconectado, cambio de cuenta, proceso muerto, reinicio y reloj alterado. Simular 1:59:59, 2:00:00 y 2:00:01, mensajes válidos y duplicados alrededor del límite, solo GPS durante dos horas y llegada tardía de un cierre. Verificar que un cuarto usuario o un exmiembro no reciba datos nuevos. Probar con redes locales aisladas y relay opcional. Medir energía y almacenamiento residual después del cierre.

## 9. Fase 6 · Michi y MiauSnake

### Hábitat compacto

En Compañero, el escenario de Michi debe ocupar **un tercio de su anchura actual y conservar toda su altura actual**. La reducción de superficie resultante es de dos tercios. No cambia el tamaño de los archivos, del mundo lógico, de la pantalla de juego ni de las vistas de Casa, Visitas y Ambientes.

1. Capturar el rectángulo actual de PetScene con los mismos márgenes y orientación por tamaño de pantalla. En `PetScreen.kt:579–604` el contenedor y la escena usan weight(1f). El peso dentro de Column regula la altura. Preservar esa dimensión y sustituir fillMaxWidth() de la escena por una restricción horizontal de W/3, donde W es el ancho previo del escenario tras márgenes. Ejemplo ilustrativo, de 330 × 420 dp a 110 × 420 dp.
2. En `PetScene.kt`, `PetCanvas.kt` y `PixelHabitatBackground.kt`, mantener proporciones y centrar la cámara en Michi. Reubicar indicadores, globos y cuidados fuera del lienzo si tapan al personaje. Recalcular coordenadas táctiles y conservar acceso a cama, rascador y terminal con botones equivalentes. Aprovechar los dos tercios laterales liberados para acciones y progreso sin agrandar de nuevo la escena.
3. Validar ancho 320, 360, 411 y 600 dp, vertical y horizontal, tipografía al 100 % y 200 %, huevo, sueño, movimiento, visita y alertas. Comparar capturas y límites medidos. Exigir ancho nuevo = ancho anterior / 3 y altura nueva = altura anterior, con tolerancia de redondeo de un píxel. Sin estiramiento, recortes de Michi, controles inaccesibles ni animaciones activas al ocultarse. Verificar retorno desde juego y política de orientación.

### Snake · Travesía de cuatro mundos

`feature/miausnake/ui/maps/MapSelector.kt` dentro de app usa dos columnas. `MapPacks.kt` define cuatro paquetes y el selector ofrece 20 mapas desde el inicio. Sustituir las tarjetas por una ruta ilustrada original en pixel art, con cinco estaciones por mundo y un pequeño explorador felino. Mantener la libertad de elegir cualquier mapa. El recorrido sugerido se distingue del progreso obligatorio.

| Mundo existente | Diseño y lectura del terreno | Paso al siguiente |
|---|---|---|
| Primeros pasos | Pradera azul con senderos que salen y reaparecen en el borde | Ferry de hojas hacia una isla de piedra |
| Geometría | Terrazas violetas y muros que anticipan bordes sólidos | Escalera entre prismas |
| Dibujos secretos | Jardines nocturnos con claros que evocan las aperturas parciales | Puente de luciérnagas |
| Ideas retorcidas | Cavernas con túneles luminosos conectados por parejas | Mirador con el recorrido completo y acceso al inicio |

**Interacción.** Abrir centrado en la última selección válida o el siguiente pendiente. Deslizar entre mundos, tocar una estación para ver nombre, miniatura, borde, récord y medalla, y confirmar Jugar. Mostrar siempre mundo y posición, por ejemplo «Geometría · 3 de 5». Al terminar, regresar a la estación con el récord actualizado. Saltar directamente a cualquier mundo. Usar forma, texto y color para distinguir seleccionado, pendiente y completado.

**Implementación futura.** Derivar estaciones de LevelCatalog y ProgressBook, conservar identificadores, récords, medallas, modos y callback onSelect. Desacoplar el mundo del sufijo numérico del ID mediante una tabla explícita compatible. Precargar solo el mundo vecino si cabe en memoria. Animar una transición breve al cambiar de isla, detener al ocultarse y ofrecer movimiento reducido y vista de lista accesible. Mantener intactos el motor, las reglas de bordes y el protocolo competitivo.

**Cierre.** Abrir los 20 mapas desde una partida nueva y una migrada. Comparar progreso antes y después, probar Atrás, rotación, restauración, selección rápida, lector de pantalla, conexión perdida y ambos roles multijugador. Verificar que el selector deja de renderizar al empezar la partida.

## 10. Fase 7 · Matriz de regresiones y auditoría final

Ejecutar contra el APK firmado y optimizado exacto. Reutilizar la matriz de `docs/seguridad/auditoria/PLAN_IMPLEMENTACION_AUDITORIA.md`. Equipos de referencia que figuran en el documento: Motorola Edge 50 Neo con Android 16 y Moto G86 Power 5G con Android 15. Invertir papeles. Añadir tercer teléfono y cubrir API mínima 26, permisos BLE de Android 12 y cambios de Wi-Fi de Android 13 mediante equipos adicionales o emulación para lo que no requiera radios reales.

| ID | Casos pendientes de docs/PENDIENTES_VALIDACION.md | Criterio de aceptación |
|---|---|---|
| V1 | Snake competitivo, invertir anfitrión e invitado y repetir curvas | Registrar gesto a giro visible y duración de fotograma por separado, con distribución y pausas |
| V2 | Snake con corte Wi-Fi y BLE activo. Iniciar también en BLE puro | El invitado recibe tableros y gira antes de restaurar Wi-Fi. Registrar intervalo de paso, incluida comparación con los 300 ms documentados al volver |
| V3 | Cartas desde el perfil en ambos sentidos | Aparece una vez en bandeja y persiste tras reabrir |
| V4 | BLE aislado, LAN sin internet, datos/relay y cambios de radio en ambos sentidos | Cercanos, amistades, encuentros, mensajes y recibos correctos. Medir latencia y descartar falsos positivos debidos a otra radio |
| V5 | Michi, invitaciones bidireccionales, rechazo, expiración y segundo plano. Snake y Ahorcado BLE/LAN | La notificación abre la decisión sin aceptar automáticamente. Partidas operativas en ambos sentidos |
| V6 | Cambio, borrado y transferencia de cuenta, archivos LAN interrumpidos, adjuntos y denuncia no disponible | Reanudación sin corrupción, aislamiento de cuentas, permisos correctos y aviso honesto de indisponibilidad |
| V7 | Tercer equipo, publicación, edición, foto y reenvío de archivos con autor desconectado | Réplica autorizada actualizada. Repetir con tercero sin acceso y comprobar ausencia de contenido |
| V8 | Servidor activo y baja remota de Bitácora | El documento indica que falta repositorio remoto en la composición. Verificarlo y conectar el adaptador en laboratorio antes de probar. Registrar bloqueo si falta servidor. Local permanece funcional |
| V9 | Claridad de errores en Cartas, Cercanos, mensajes e invitaciones | Probar permiso, desconexión y almacenamiento por separado. La causa y la acción mostradas corresponden al fallo real |

Añadir V10 actualización y elección por instalación, V11 avatar y liderazgo, V12 eventos, V13 batería, recursos, tres perfiles y transición a solo Wi-Fi a los 300 segundos, V14 grupos y privacidad, V15 hábitat y veinte mapas. Usar los criterios de las secciones anteriores. Los controles de radio se ensayan con equipos físicos. Los simuladores sirven para tiempo, estado, migraciones y fallos deterministas.

### Trazabilidad del documento PENDIENTES_POR_OPTIMIZAR.md

| Prioridad e ID original | Resultado exigido | Fases |
|---|---|---|
| P0-1 | Dividir archivos extensos por responsabilidad con pruebas previas | 1, 3 |
| P0-2 | Versionado creciente, continuidad de firma, paquete y datos, migración de nombres heredados | 0, 1, 3 |
| P0-3 | Auditoría independiente y aviso Alpha hasta cierre | 0, 1, 7 |
| P0-4 | Hardware y perfiles de energía repetibles | 0, 4, 7 |
| P1-5 | Completar módulos y validar dirección de dependencias | 3 |
| P1-6 | Recursos de texto, idiomas y accesibilidad | 3, 6 |
| P1-7 | Lint de release, simulaciones explícitas y revisión de reglas desactivadas | 1, 3 |
| P1-8 | Duplicación, estilo, nombres y errores ocultos | 2, 3 |
| P1-9 | Congelar expansión y priorizar recorridos existentes | 0–4 |
| P2-10 | Ramas cortas, revisiones pequeñas, historial preservado y CI obligatorio | Todas |
| P2-11 | Pruebas de comportamiento de llamadas, comunidades, contenedor y otras áreas críticas | 1–3 |
| P2-12 | Distribución externa del APK, enlace web y comprobación de firma y huella | 0, 7 |

### Evidencia, bloqueo y reversión

- **En cada cambio** registrar ID, hipótesis, responsable, revisión, dispositivo, precondiciones, pasos, esperado, observado, métricas antes/después y evidencia sin datos personales. Estados permitidos: pendiente, aprobado, fallido o bloqueado con motivo. Un bloqueo no cuenta como aprobado.
- **En cada integración** ejecutar pruebas de dominio, repositorios, serialización, migración, Compose y navegación. Validar arquitectura, lint, ensamblado debug/release, integridad de entrega y compatibilidad con la última versión distribuida. Usar los validadores existentes de scripts y actualizar los que dependan de la ruta antigua del APK.
- **En cada candidato** comprobar certificado, versión y SHA-256 con `scripts/verificar-apk-distribucion.sh`, revisar compilación reproducible con `scripts/verificar-compilacion-reproducible.py` y registrar pruebas físicas. Si cambia el binario, generar una nueva ficha y repetir las pruebas aplicables al candidato final.
- **Bloquean la publicación** pérdida de identidad o historial, tráfico externo en local, acceso indebido, posición compartida sin permiso, regresión de avatar o eventos, grupos que reviven, fallos de radio, cierres inesperados, consumo fuera de presupuesto sin resolver o casos obligatorios sin evidencia. No presentar el producto como estable mientras queden pendientes externos críticos.
- **Despliegue propuesto** en canal interno y después 5 %, 25 % y 100 % donde el canal lo permita. Observar al menos 48 h y una muestra representativa por etapa. Para web usar candidato privado previo a publicación. Recoger únicamente diagnósticos consentidos, sin telemetría remota en local.
- **Reversión** por función mediante interruptores locales y última implementación validada. Mantener redes externas cerradas ante incertidumbre. Si se desactivan grupos, detener ubicación y conservar procesamiento de cierres. Usar migraciones aditivas compatibles con la versión anterior. Ante fallo distribuido, pausar despliegue y emitir una compilación correctiva con código de versión superior. Nunca pedir desinstalar para corregir la actualización.

## Referencias técnicas

- [Seguridad de aplicaciones Android](https://developer.android.com/privacy-and-security/security-best-practices)
- [Doze y App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby)
- [Permisos de ubicación](https://developer.android.com/develop/sensors-and-location/location/permissions)
- [Versionado Android](https://developer.android.com/build/versioning)

Los umbrales de consumo, reglas de actividad, permisos de invitación, política de desconexión del líder y dirección visual son propuestas de planificación. El criterio de cierre es evidencia reproducible sobre el artefacto que se vaya a distribuir.
