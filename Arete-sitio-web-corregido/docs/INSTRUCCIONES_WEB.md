# Arquitectura de navegación de Aréte

## Qué cambió
- **Un solo lugar para editar la red**: `assets/arete.js` contiene el mapa del sitio (`P`), los grupos (`G`) y las relaciones entre páginas (`R`). Menú, pie, recorrido, «Esta página se conecta con», mapa de la red e índice de cada página se generan desde ahí. Para añadir una página: agrégala a `P` y a `R`, y crea el HTML con `<body data-page="id">`.
- **Dos secciones diferenciadas**: *Entender* (2.400 años de sombras · El algoritmo · Salud mental · Lo que sabían) y *Actuar* (Software libre · Qué podemos hacer). La portada tiene un bloque «Explora por tema».
- **Páginas nuevas**: `sombras.html`, `escandalos.html`, `que-hacer.html`.
- **Enlaces internos reutilizables**: `<a data-go="escandalos#juicios"></a>` (el texto sale solo del título si lo dejas vacío) y `<aside class="sn-xref" data-x="id#ancla" data-why="motivo"></aside>` para llamadas contextuales.
- **Estilos**: `assets/pages.css` (estilo de las subpáginas) y `assets/arete.css` (módulos compartidos).

## Cómo instalar
Copia todo sobre la carpeta actual conservando `assets/icono.png`, `eula.html`, `politica_privacidad.html` y los `.md`. Las páginas necesitan JavaScript para el menú.

## Mapa
Inicio → Caverna → Algoritmo → Salud mental → Lo que sabían → Software libre → Qué podemos hacer → Inicio (recorrido circular; cada página además enlaza a las otras con motivo).

## Revisar antes de publicar
`escandalos.html` cita hechos de prensa (NPR, TechCrunch, Tech Policy Press) y de memoria histórica (2014, 2018, 2021): verifica cifras y fuentes. Los juicios de 2026 pueden tener novedades (apelaciones, segunda fase).


## Nueva página: red local

- `red-local.html`: visión de red universitaria, escenarios interactivos de 100 a 1.000 personas y casos de uso.
- El menú, pie, mapa de páginas y recorrido se actualizan desde `assets/arete.js`.
- `index.html` incluye un enlace adicional en Documentación.
- Ninguna página original fue eliminada ni se sustituyó su contenido.
- Las visualizaciones son conceptuales; no son pruebas de conectividad.


## Navegación v2: barra común + barra propia
- **Barra superior compartida** (`#sn`): se genera en `assets/arete.js` y es idéntica en las 11 páginas (portada, 8 subpáginas, EULA y privacidad). Incluye el grupo **Legal** (Términos y EULA · Política de privacidad), el cambio de tema y el botón Descargar.
- **Barra propia de cada página** (`<div data-toc>`): lista las secciones de esa página. Etiquetas cortas con `data-nav="Texto"` en la sección o encabezado; si no existe, usa el eyebrow o el `h2`.
- **Páginas legales**: usan `<body data-page="eula">` y `<body data-page="privacidad">`; sus enlaces viven en el arreglo `L` de `arete.js`.
- **Icono**: `assets/icono-192.png` (ligero). Si falta, se prueba `assets/icono.png` y, en último caso, una imagen incrustada en `arete.js`, de modo que el icono siempre se ve.
- **Diseño**: todo el aspecto compartido está en `assets/arete.css` (se carga al final de cada `<head>`).
