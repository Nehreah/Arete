# Manual de cambios · sitio web de Aréte (`docs/`)

Solo se entregan los archivos modificados. Cópialos sobre tu carpeta `docs/` (respetando rutas). `assets/icono.png`, `pages.css`, `index_anterior.html` y los `.md` técnicos no se tocan. No se quitó ningún texto (verificado palabra por palabra en las 10 páginas) y no se modificó información.

## Archivos entregados
| Archivo | Cambio |
|---|---|
| `assets/arete.js` | Nueva barra superior común, barra propia por página, grupo Legal, pie con Legal, icono con respaldo |
| `assets/arete.css` | Sistema de diseño unificado (reemplaza al anterior; conserva todas las clases `sn-*`, `mapx`, `chk`) |
| `assets/icono-192.png` | **Nuevo**: icono liviano (51 KB, antes 1,6 MB) |
| `index.html`, `sombras.html`, `problema-algoritmo.html`, `escandalos.html`, `software-libre.html`, `red-local.html`, `que-hacer.html` | Solo cabecera (`<head>`): icono, fuentes, tema, y `arete.css` al final; índices `data-nav` |
| `salud-mental.html` | Pasa al menú común; sus enlaces propios son ahora su barra de página |
| `eula.html`, `politica_privacidad.html` | Integradas al sitio (mismo menú, diseño y pie) |
| `INSTRUCCIONES_WEB.md`, `CHANGELOG.md` | Solo se añadieron notas |
| `diagrama-sitio-web.puml` | Diagrama de clases/componentes actualizado |

## Qué se cambió y por qué
1. **Barra superior compartida.** `salud-mental.html` tenía su propia barra y no cargaba `arete.js`; ahora todas las páginas usan `<nav id="sn">`, generada en `arete.js` (bloque `/* NAV */`). Etiquetas más cortas (`NL`) para que quepan las 8 páginas + **Legal ▾** + Descargar; en móvil pasa a menú desplegable.
2. **Barra propia de cada página.** `<div data-toc>` (bloque `/* BARRA PROPIA */`) muestra el nombre de la página y sus secciones con resaltado al desplazarse. Los textos salen de `data-nav="..."` (añadido a las secciones). En salud mental se conservaron exactamente sus 7 enlaces originales. Se añadió `data-toc` a `red-local.html`, `index.html`, `salud-mental.html` y legales, que no lo tenían. Se agregó una línea fina de progreso de lectura.
3. **Icono que no se veía.** El zip no traía `assets/icono.png` y el respaldo apuntaba a una URL externa. Ahora: `icono-192.png` → `icono.png` → imagen incrustada en `arete.js` (3 KB). Mismo orden para el favicon.
4. **Diseño nuevo y normalizado.** Tipografías Bricolage Grotesque + Instrument Sans; cada grupo con su color (Entender violeta, Actuar lima, Aréte menta, Legal cian); portada de cada página con curvas de nivel (red/radar) y resplandor del color del grupo; tarjetas, avisos, botones, secciones y pie con el mismo lenguaje; la portada comparte contenedor, radios y tipografía. Tema oscuro/claro y móvil revisados.
5. **EULA y privacidad vinculados al index.** Ahora tienen el menú común, barra propia (10 y 13 secciones), pie con enlaces y quedan en: barra superior (**Legal**), pie de todas las páginas y el bloque "La propuesta" de la portada (`Términos y privacidad`). Se corrigió `../LICENSE` (roto en GitHub Pages) → enlace a GitHub; su texto íntegro se conservó. Los pies originales (contacto y "Última actualización: 13 de diciembre de 2026") se conservan encima del pie común.
6. **Enlaces rotos.** En `index.html` los `.md` relativos (`ARQUITECTURA.md`, etc.) se veían como texto plano en Pages; ahora apuntan a GitHub (`/blob/main/docs/...`). Revisados todos los enlaces y anclas internos (incluidos los de `arete.js`): 0 rotos.
7. **Móvil.** Corregido desbordamiento horizontal de `.deep-grid` en salud mental.

## Partes de código tocadas (para revisar)
- `arete.js`: bloques `/* NAV */`, `/* BARRA PROPIA... */`, `/* FOOTER */`; `if(!cur)return;` en el recorrido; un enlace más en el hub de la portada. `P`, `G`, `R` y el resto, intactos.
- `salud-mental.html`: se eliminó solo el arranque del script que manejaba el menú/tema viejo (`const d=document...l.addEventListener(...)`), ya cubierto por `arete.js`; gráficos y test siguen igual. Footer propio → `#sf`; se añadió el bloque de recorrido/relacionadas/mapa como en las demás.
- Legales: se retiró su `<style>` interno (reemplazado por estilos en `arete.css`).

Nota: las fuentes se cargan desde Google Fonts; sin conexión se usan las del sistema.
