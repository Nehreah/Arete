# Sitio web de Aréte (`docs/web/`)

Todo el contenido público del sitio web (GitHub Pages) vive en esta carpeta, incluyendo el APK de descarga directa (`arete.apk`), los estilos, scripts, iconos y páginas HTML.

## Publicación en GitHub Pages

El workflow [`.github/workflows/pages.yml`](../../.github/workflows/pages.yml) publica automáticamente el contenido de `docs/web/` cuando hay cambios en esta carpeta.

Para activarlo en GitHub:
1. Ve a **Settings → Pages → Build and deployment → Source**.
2. Selecciona **GitHub Actions** (en lugar de *Deploy from a branch*).

---

## Arquitectura de navegación

- **Un solo lugar para editar la red (`assets/arete.js`):** contiene el mapa del sitio (`P`), los grupos (`G`), los enlaces legales (`L`) y las relaciones entre páginas (`R`). La barra superior (`#sn`), barra propia (`[data-toc]`), pie (`#sf`), recorrido, «Esta página se conecta con» y el mapa de la red se generan desde ahí.
- **Para añadir una página:** agrégala a `P` y a `R` en `assets/arete.js`, y crea el HTML con `<body data-page="id">`.
- **Dos secciones principales:**
  - *Entender*: 2.400 años de sombras (`sombras.html`) · El algoritmo (`problema-algoritmo.html`) · Salud mental (`salud-mental.html`) · Lo que sabían (`escandalos.html`).
  - *Actuar*: Software libre (`software-libre.html`) · Red local (`red-local.html`) · Qué podemos hacer (`que-hacer.html`).
  - *Legal*: Términos y EULA (`eula.html`) · Política de privacidad (`politica_privacidad.html`).
- **Enlaces internos reutilizables:** `<a data-go="escandalos#juicios"></a>` y `<aside class="sn-xref" data-x="id#ancla" data-why="motivo"></aside>`.
- **Barra propia de cada página (`<div data-toc>`):** lista las secciones de esa página usando `data-nav="Texto"` (o el eyebrow / `h2` si no existe).
- **Diseño:** `assets/arete.css` (sistema de diseño unificado y módulos compartidos) y `assets/pages.css` (estilos de subpáginas).
- **Icono con respaldo:** `assets/icono-192.png` (51 KB) → `assets/icono.png` → imagen incrustada en `assets/arete.js`.
- **Diagrama del sitio:** [`diagrama-sitio-web.puml`](diagrama-sitio-web.puml).

## Notas editoriales

- `escandalos.html` cita hechos de prensa (NPR, TechCrunch, Tech Policy Press) y memoria histórica (2014, 2018, 2021): verificar cifras y novedades de juicios de 2026 antes de publicar actualizaciones.
- `red-local.html` presenta visualizaciones conceptuales de red universitaria (100 a 1.000 personas), no pruebas de conectividad.
- Las fuentes tipográficas (*Bricolage Grotesque* e *Instrument Sans*) se cargan desde Google Fonts; sin conexión se usan las fuentes del sistema.
