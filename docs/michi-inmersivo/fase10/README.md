# Fase 10 — Conversación bidireccional local

Aplicar sobre la fase 09 acumulada, en la raíz del proyecto (donde está `gradlew`). No hay carpeta exterior ni eliminaciones. Para revertir, restaurar reemplazos de la base anterior y retirar nuevos archivos; borrar el chat desde su menú antes de revertir si se desea eliminar su contenido local.

## Implementación
- `MichiConversation`: motor de reglas en español (15 categorías), normalización de mayúsculas/acentos, seis estilos de temperamento, consultas de estadísticas virtuales, estado, actividad favorita explícita, rutina actual y experiencias confirmadas. Filtros de hoy/ayer/anteayer, tipo de juego y último registro; continuación limitada del tema de partidas. No se afirma que no ocurrió una actividad por falta de registros; las rutinas se presentan como intención, no hechos.
- `MichiChatHistory`: 60 intercambios, retención de 30 días, entrada de hasta 400 caracteres. Por defecto el guardado persistente está desactivado y los turnos solo viven en el diálogo. Habilitarlo guarda únicamente los turnos posteriores; apagarlo borra el historial guardado. El borrado de chat es independiente de Recuerdos y Notas; las respuestas históricas no son una fuente de verdad para respuestas nuevas. Depuración al leer/escribir, no en segundo plano. No se añaden permisos, red ni servicios externos. El almacenamiento es SharedPreferences privado existente, no cifrado adicional.
- Repositorio: consulta la mascota actual bajo el mismo mutex, verifica propietario/personaje/nacimiento; ViewModel exige propietario. Persistencia confirmada antes de informar éxito; corrupción recuperable con borrado explícito. No cambia estadísticas, inventario, recompensas o actividades. No ejecuta comandos ni consulta información de terceros. La rutina se obtiene de la configuración actual del escenario, no del texto del usuario.
- `Conversar con Michi` en el menú inmersivo, diálogo horizontal con lista desplazable y teclado, botón a las notas existentes sin migrarlas ni duplicarlas; pausa movimiento, autonomía, caricias y despertar mientras está abierto. No se añade voz ni iniciativa conversacional espontánea en esta entrega. El diálogo muestra claramente que se trata de una mascota virtual y respuestas locales.

## Validaciones ejecutadas
- 4138 comprobaciones de dominio con kotlinc y stub de Serializable (no prueba serialización real).
- 6227 comprobaciones de memoria, 2005 de regresión original, 5 mapas/40 objetos/1009 casillas/119 contactos/10 portales/45 PNG.
- Ocho archivos Kotlin analizados por PSI sin errores sintácticos; no equivale a compilación Android.
- Gradle falló al descargar 9.5.0 por UnknownHostException services.gradle.org. No se generó APK. Dos pruebas Robolectric nuevas (opt-in, reapertura, aislamiento, borrado) preparadas pero no ejecutadas.

## Pendientes
- Ejecutar `bash gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`; comprobar teclado horizontal, scroll, interacción bloqueada, salida durante envío, reapertura, cambio de identidad y borrado en Android.
- Motor limitado a palabras clave y plantillas; no es un LLM ni comprende conversación libre general. No integra todavía información social, ubicación, eventos o comunidades: requiere fase 11 y validación de permisos. La iniciativa conversacional contextual se integra más adelante. El historial de notas permanece separado como decisión conservadora; no se migran datos anteriores. Se mantienen los pendientes artísticos de fase 05 y validaciones Android previas.
