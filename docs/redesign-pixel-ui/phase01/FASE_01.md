# Fase 01 — Identidad y piloto de portadas

## Implementación
- Cuatro fondos pixel art procedurales independientes (azotea/campus, día/noche), 640×360, con composición reproducible y sin textos ni personajes incrustados. Se conservan las fotografías originales y todos los sprites originales.
- `PixelUiArt.kt`: tokens de color y renderer de pixel art con muestreo nearest-neighbor. No se activa aún el tema global; corresponde a la fase 02.
- `AmbienteAssets.kt`: selecciona los fondos por ciclo ambiental existente.
- `CabeceraSocialPerfil.kt`: portada predeterminada de azotea con sprite adulto original de espaldas y capa de contraste. Las fotos y portadas personalizadas y sus callbacks no cambian.
- `ComunidadComponents.kt`: ambos encabezados de Parche usan el fondo nuevo cuando no hay portada personalizada, y un velo violeta. No cambian pestañas, reglas ni acciones.
- `piloto.html`: maqueta independiente, con recursos reales y colores de destino, no una captura ejecutada. Ilustra navegación y componentes futuros que aún no se han migrado. `assets_manifest.json` registra el origen, dimensiones y SHA-256 de cada pieza. Los sprites de frente y espalda se muestran sin alterar.

## Validación y alcance
Tres archivos Kotlin originales modificados, únicamente presentación. Cuatro imágenes y un Kotlin nuevos en `app/`; documentación, arte reproducible y verificación bajo `phase01/`. No se modifica el APK preexistente ni se compila uno nuevo. Se mantienen byte a byte todos los demás archivos originales y la documentación de fase 00. El código de comunicación, cifrado, almacenamiento, identidad y juegos no se modifica.

Pruebas existentes: entrega 10/10; descentralización 4/4; MiauSnake 13 OK, 1 aviso preexistente, 0 bloqueos; gate de assets 9/9. Nuevas comprobaciones de arte: ver `tests.log`. `verify_phase01.py` valida el alcance acumulado exacto contra la línea base y la documentación previa. El verificador de fase 00 permanece intacto y no debe utilizarse para aceptar los cambios de fase 01 (su política es de cero cambios).

Limitaciones: fondos originales de producción inicial, deliberadamente más simples que las referencias detalladas. Su fidelidad artística requiere revisión y refinamiento posterior. No se ha compilado Compose ni ejecutado Android: SDK no disponible. No se ha medido accesibilidad de la interfaz en dispositivo, rendimiento o comunicaciones físicas. Los tokens de texto se han comprobado matemáticamente, no todos los controles reales. El prototipo estático no prueba funcionamiento. Fase 01 implementada en alcance parcial/estático, pendiente validación de compilación y aprobación artística. La navegación, mapa multicolor, joystick y migración global quedan para sus fases respectivas.

## Reproducción
Desde la raíz: `python3 docs/redesign-pixel-ui/phase01/verify_phase01.py`; para probar el ZIP, pasar su ruta como argumento. Con Pillow instalado, `python3 docs/redesign-pixel-ui/phase01/test_art.py`. Los fondos pueden regenerarse con `python3 docs/redesign-pixel-ui/phase01/generate_art.py` (no ejecutar para sustituir assets aprobados sin actualizar el manifiesto y revisar resultados). Abrir `piloto.html` en navegador. En Android, compilar y verificar ambos ciclos, portadas propias y botones, incluyendo texto largo y distintas densidades.
