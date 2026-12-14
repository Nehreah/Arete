# Fase 03 — Navegación y acceso independiente a Michi

## Implementación
- `AreteBottomBar.kt`: lista explícita de cuatro destinos visibles (Perfil, Mapa, Parche, Chat), selección lavanda del tema, iconos vectoriales existentes, etiquetas con mayúscula inicial, semántica de pestaña y altura mínima de 56 dp. No se elimina `MASCOTA` del enum ni se altera su orden. Se mantienen los cinco destinos del pager y su mecanismo de navegación.
- `ContenidoRadar.kt`: sustituye exclusivamente la cápsula de avatar de perfil del mapa por `AccesoMichiMapa`. No se cambia la foto personal en Perfil. Se preserva la lectura de visibilidad que controla las teselas online, las acciones, el panel inferior y los controles cartográficos.
- `MapaScreen.kt`: cambia un único callback para que el acceso abra el destino interno `MASCOTA`. El historial, las rutas secundarias, la política de orientación, la salida al mapa y el cierre de juegos conservan su implementación.
- `AccesoMichiMapa.kt`: componente superior izquierdo con rostro circular y las etiquetas Aréte / ALPHA debajo. Es un botón con etiqueta accesible, no un avatar de sesión. No incorpora nuevos permisos, operaciones de red ni estado de mascota.
- `ui_michi_nav_face.png`: retrato de 36 × 36 RGBA, derivado sin interpolación del original `michi_adult_idle_south.png` (64 × 64); rectángulo de recorte (15, 12, 48, 39), pegado en (1, 4) sobre transparencia. Se preserva el sprite original íntegro. Se dibuja con `PixelArtImage` y `FilterQuality.None`.

## Pruebas
- Seis pruebas estáticas nuevas (`test_navigation.py`), comprobaciones históricas de entrega, arquitectura, MiauSnake, recursos y sistema de diseño, y análisis PSI de cinco archivos Kotlin. El resultado se conserva en `tests.log`.
- Dos pruebas de instrumentación nuevas en `AreteNavigationTest.kt` para comprobar selección y callbacks reales de los componentes. No ejecutadas: falta SDK Android / emulador. Ejecutar `./gradlew connectedDebugAndroidTest` en un entorno Android configurado. La sintaxis no garantiza resolución de tipos ni compilación.
- Validar en dispositivo: entrada desde mapa, acceso al perfil mediante barra, regreso desde Michi, rotación, regreso desde juego, llamada entrante, evento en selección, aviso GPS, escala de fuente y tamaños estrechos. Se conserva el comportamiento previo de ocultar barra durante Michi inmersivo; en sus pantallas no inmersivas solo aparecen las cuatro pestañas sociales, sin selección cuando el destino sea MASCOTA.
- La fase no modifica el movimiento de Michi, gatos del mapa, módulo acoplado, pantallas sociales, dependencias, datos o comunicación. Se harán en las fases correspondientes. Los colores históricos de marca usados fuera de la barra no se cambian globalmente para evitar afectar otras pantallas.
- Aviso preexistente de MiauSnake en modo CI continúa. En modo estricto es bloqueo físico de distribución.

## Entrega
ZIP de diferencias acumuladas respecto al original, con prefijo `Arete-main/`; descomprimir sobre la carpeta que contiene el proyecto original. No incluye archivos originales intactos ni eliminaciones. Los verificadores previos se conservan como evidencia de aquellas entregas, no como políticas para fases posteriores. `verify_phase03.py` valida la fase 03 frente a la 02 y la línea base sobre el árbol completo reconstruido. La compilación y ejecución siguen pendientes.
