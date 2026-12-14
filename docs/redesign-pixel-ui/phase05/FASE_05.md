# Fase 05 — Parche

- Cabecera de campus diurna/nocturna compartida, con Michi original de espaldas, gradiente para contraste y cuatro pestañas semánticas con objetivos táctiles de 48 dp. Se conserva el título dinámico y el acceso atrás en chats y murales abiertos; cabecera compacta en esos casos.
- Comunidades: tarjeta informativa, estado vacío ilustrado y botón de creación conectado a `onCrearComunidad`; se conserva el carrusel de comunidades cuando hay datos.
- Eventos: tarjeta informativa y estado vacío desplazable; se conservan carga, chat y detalle. No se inventa un callback para explorar eventos: se indica usar el radar existente.
- Salas: accesos General y Regional conservados; tarjeta informativa y estado vacío exclusivo de chats de comunidad. No se añade creación de salas sin un destino existente.
- Murales: tarjeta informativa, selector de mural general/comunidades y estado vacío ilustrado. Se conservan filtrado de pertenencia, cámara, galería, permisos, publicación, reportes y recarga.
- Siete ilustraciones independientes RGBA de 96×72, compuestas a partir de Michi original y objetos dibujados; reutilización del libro de fase 04. Recursos preliminares, no equivalentes a una reproducción exacta de los mockups.
- Se elimina un import duplicado de AsyncImage en ComunidadComponents.kt. No se cambian pantallas de detalle o creación fuera del alcance de esta fase, mapa, comunicación, seguridad, persistencia, dependencias ni motores de juego.

## Validación
Se comparan las huellas de todos los archivos contra fase 04 y el original; comprobación estática de llamadas y bloques no visuales. Kotlin PSI comprueba sintaxis, no compilación, resolución de tipos ni renderizado. No hay SDK Android disponible; pruebas reales de interfaz y comunicación pendientes. Se conserva el aviso previo de MiauSnake.

## Aplicación
Extraer el ZIP acumulativo en el directorio padre de `Arete-main`, sustituyendo únicamente los archivos incluidos. No contiene archivos intactos ni elimina archivos. Las políticas anteriores son históricas; el verificador de esta fase es el vigente.
