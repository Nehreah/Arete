# Registro de Cambios (Changelog)

Todas las modificaciones notables a este proyecto se documentarán en este archivo.

El formato se basa en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/),
y este proyecto se adhiere a [Semantic Versioning](https://semver.org/lang/es/).

## Sin publicar

- Sitio web: barra superior compartida en todas las páginas (con grupo Legal), barra propia de secciones por página, diseño unificado, EULA y política de privacidad integrados al sitio y vinculados desde la portada, icono con respaldo (`assets/icono-192.png`) y enlaces a `.md`/`LICENSE` corregidos para GitHub Pages.
- Sitio web ampliado en `docs/`: nuevas páginas `sombras.html`, `problema-algoritmo.html`, `salud-mental.html`, `escandalos.html`, `software-libre.html`, `red-local.html` y `que-hacer.html`, organizadas en las secciones *Entender* y *Actuar*, con menú, pie, recorrido y mapa de la red generados desde `docs/assets/arete.js`.
- Nueva portada `docs/index.html` con bloque «Explora por tema», descarga del APK, preguntas frecuentes y enlaces a las páginas nuevas. La portada anterior se conserva en `docs/index_anterior.html`.
- Nuevos recursos compartidos `docs/assets/arete.css` y `docs/assets/pages.css`.
- Documentación del sitio en `docs/INSTRUCCIONES_WEB.md`; `README.md` y `docs/INDICE.md` actualizados con la sección del sitio web.
- Nota editorial: `escandalos.html` cita hechos de prensa y los juicios de 2026 pueden tener novedades; `red-local.html` contiene visualizaciones conceptuales, no pruebas de conectividad.
- La cancelación de un encuentro retira la invitación pendiente; una confirmación en curso no vuelve a activar una sesión que ya se cerró.
- Pruebas de regresión para rutas locales antes del relay, recibos y deduplicación de mensajes directos y cancelación de encuentros.
- Documentación técnica centralizada en `docs/`, con [guía de pruebas](../seguridad/PRUEBAS.md) y [resultados de campo](../seguridad/auditoria/PLAN_IMPLEMENTACION_AUDITORIA.md#matriz-de-validación-y-medición).

## Nika (versionCode 1) — 2026-12-14

- APK de descarga recompilado como release firmado con el certificado de distribución. Se reinicia el `versionCode` a 1 con el nombre `Nika`; requiere desinstalar compilaciones previas por cambio de firma o por tratarse de una versión superior.

## Genesis (versionCode 4) — 2026-12-13

- APK de descarga firmado con el certificado de distribución. La actualización de código 2 a 4 conservó el historial visible en el Moto G86.
- Cierres de la [auditoría de comunidades, conectividad y datos](../seguridad/auditoria/INFORME_AUDITORIA_GENERAL_2026-12-12.md#cierre-de-las-brechas-de-persistencia-y-acceso), incluidos el alta privada, la réplica de chats restringidos y la transferencia por tramos en LAN.

## [1.1.1] - 2026-11-26

### Corregido
- **Crear comunidad**: El campo `tipo` se guardaba vacío en Room cuando el usuario no seleccionaba categoría; ahora se aplica `"ABIERTA"` como valor por defecto antes de persistir.
- **Miembros de eventos**: Al unirse o salir de un evento, la lista de participantes no se actualizaba visualmente porque `cargar()` lanzaba una corutina independiente que podía ejecutarse antes de que Room confirmara la escritura. Ahora `cargar()` es `suspend` y se ejecuta secuencialmente dentro de la misma corutina, garantizando que los datos leídos son los ya escritos.

## [1.1.0] - 2026-11-25


### Añadido
- Manifiesto de autoría y visión emancipadora comunitaria en `README.md`, `docs/index.html`, `docs/CONTRIBUTING.md`, `docs/EULA.md` y `docs/INDICE.md`.
- Documento de especificación `docs/COMUNICACION_MESH.md` que detalla la red de malla híbrida (BLE, Wi-Fi LAN, pasarelas de enlace y mulas de datos).
- Nueva compilación de instalación directa `docs/arete.apk` generada desde código fuente limpio.

### Modificado
- `README.md` e `index.html`: Inclusión de secciones de autoría (estudiante de Tecnología en Desarrollo de Software en colaboración con IA), proyecto colectivo de Software Libre al servicio de la comunidad sin algoritmos ni recolección de datos.
- `EULA.md` y `eula.html`: Actualización de términos reafirmando la naturaleza de software libre emancipador y no comercial.
- `GUIA_FUNCIONAL.md` y `ARQUITECTURA.md`: Ajustes de alcance de radar de cercanía y enrutamiento con amigos a distancia.

## [1.0.0] - 2026-11-20

### Añadido
- Licencia oficial GNU General Public License v3.0 (GPL-3.0-or-later).
- Metadatos Fastlane para publicación en F-Droid (`fastlane/metadata/android/es-ES` y `en-US`).
- Implementación de `ModuloLocal` para soporte 100% autónomo y offline sin servidores centrales.
- Repositorios locales en memoria y almacenamiento protegido para salas, lugares, regiones, amistades, encuentros, moderación y autenticación.
- Posicionamiento GPS nativo mediante Android `LocationManager` respetuoso con la privacidad sin depender de Google Play Services.
- Señalización de llamadas y audio P2P directo a través de la malla local.
- Guías de contribución (`CONTRIBUTING.md`) y documentación técnica actualizada.

### Modificado
- `RepositorioMensajesHibrido`: Adaptado a arquitectura local-first con desacoplamiento total de backend remoto.
- `GestorPerfilBle`: Soporte para perfiles públicos y privados en descubrimiento y entrega modular v2.
- `CartasViewModel`: Envío de cartas a perfiles públicos sin necesidad de amistad previa, manteniendo privacidad en perfiles privados.
- `MessageRouterMesh`: Verificación TOFU robusta que preserva estados verificados y admite reconexión de pares locales tras reinstalación.

### Eliminado
- Eliminadas todas las dependencias y código de Supabase (`io.github.jan-tennert.supabase:*`).
- Eliminadas dependencias de Google Play Services (`play-services-location`, `play-app-update`, `play-services-code-scanner`).
- Eliminadas dependencias de red externa innecesarias (`ktor-client-android`).
- Eliminadas credenciales y variables de entorno de servidores remotos en `build.gradle.kts`.
