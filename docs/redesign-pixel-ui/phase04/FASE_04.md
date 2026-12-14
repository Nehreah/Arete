# Fase 04 — Perfil y secciones sociales

- Portada ambiental común para perfiles propio y público, basada en las cuatro portadas de la fase 01 y el Michi original. Se conserva la portada personalizada y su procesamiento.
- Estados vacíos ilustrados de Bitácora, Amigos, Solicitudes, Mensajes, Cartas y Librería (incluidos los estados públicos ordinarios). Los estados bloqueados, privados, de error y no disponibles conservan su tratamiento anterior.
- Tarjetas y pestañas con esquinas pixeladas; estados de selección semánticos; acciones de amistad, publicación y ajustes con mejoras táctiles. Se conservan los contadores, callbacks, filtros y navegación existentes.
- Ajustes reciben decoración de tarjetas, sin cambiar preferencias ni permisos. Lectores, editores, manejo PDF y almacenamiento conservan su lógica. No se rediseñan completamente esos diálogos en esta fase.
- Los seis PNG son ilustraciones independientes de 64×64, creadas para UI (amistades reutiliza el sprite original). Son recursos iniciales, no reproducciones exactas de las referencias generadas.
- El mapa queda sin cambios desde fase 03; su integración estética está pendiente de decisión. No hay cambios en motores de juegos, comunicación, persistencia, dependencias, identidad o seguridad.

## Validación
Pruebas estáticas y comparación SHA-256 respecto del original y de fase 03. Kotlin PSI verifica sintaxis, no resolución de tipos ni compilación. No hay SDK Android; se requiere prueba real de tamaños, escalado tipográfico, superposición de cabecera, privacidad y operaciones de interfaz. Continúa el aviso previo de MiauSnake por proximidad en modo CI.

## Aplicación
Extraer el ZIP acumulativo en el directorio padre de `Arete-main`. No contiene archivos intactos; no elimina archivos. Las políticas de fases anteriores son registros históricos: el verificador de esta fase es el vigente.
