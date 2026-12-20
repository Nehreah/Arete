#!/usr/bin/env python3
"""Organiza los assets modulares de Michi en `michi-assets/` con nombres
descriptivos en español y genera un catálogo HTML en cada carpeta para
relacionar todo el ecosistema visual sin alterar los recursos de Android.
"""

from __future__ import annotations

import html
import json
import os
import re
import shutil
from dataclasses import dataclass
from pathlib import Path
from typing import Iterable

ROOT = Path(__file__).resolve().parent.parent
DRAWABLE_DIR = ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"
HABITATS_DIR = ROOT / "app" / "src" / "main" / "assets" / "michi" / "habitats"
AHORCADO_DIR = ROOT / "app" / "src" / "main" / "assets" / "ahorcado" / "pixel"
OUT_DIR = ROOT / "michi-assets"

STAGE_LABELS = {
    "huevo": "Huevo",
    "bebe": "Bebé",
    "nino": "Niño",
    "adult": "Adulto",
    "anciano": "Anciano",
}

STAGE_FOLDER = {
    "huevo": "huevo",
    "bebe": "bebe",
    "nino": "nino",
    "adult": "adulto",
    "anciano": "anciano",
}

DIR_ES = {
    "north": "norte",
    "south": "sur",
    "east": "este",
    "west": "oeste",
}

ACTION_ES = {
    "idle": "reposo",
    "blink": "parpadeo",
    "walk": "caminar",
    "eat": "comer",
    "drink": "beber",
    "scratch": "rascar",
    "terminal": "terminal",
    "sleep": "dormir",
    "rest": "descanso",
    "hatch": "eclosion",
}

MOOD_ES = {
    "feliz": "feliz",
    "triste": "triste",
    "cansado": "cansado",
    "hambriento": "hambriento",
    "enfermo": "enfermo",
    "sucio": "sucio",
}

GESTURE_ES = {
    "ear": "orejas",
    "tail": "cola",
    "drowsy": "somnoliento",
    "happy_ear": "orejas_feliz",
    "happy_tail": "cola_feliz",
    "tired_drowsy": "cansado_somnoliento",
}

ARCH_ES = {
    "corner_inner_a.png": "esquina_interior_a.png",
    "corner_inner_b.png": "esquina_interior_b.png",
    "corner_outer_a.png": "esquina_exterior_a.png",
    "corner_outer_b.png": "esquina_exterior_b.png",
    "door_closed.png": "puerta_cerrada.png",
    "wall_console.png": "pared_consola.png",
    "wall_neon.png": "pared_neon.png",
    "wall_pipe.png": "pared_tuberia.png",
    "wall_vent.png": "pared_ventilacion.png",
    "window_octagon.png": "ventana_octagonal.png",
    "window_rect.png": "ventana_rectangular.png",
    "window_round.png": "ventana_redonda.png",
    "window_square.png": "ventana_cuadrada.png",
}

PROPS_ES = {
    "bed.png": "cama.png",
    "bowl.png": "cuenco_base.png",
    "bowl_1.png": "cuenco_1.png",
    "bowl_2.png": "cuenco_2.png",
    "bowl_3.png": "cuenco_3.png",
    "cabinet.png": "gabinete.png",
    "fountain.png": "fuente_base.png",
    "fountain_1.png": "fuente_1.png",
    "fountain_2.png": "fuente_2.png",
    "fountain_3.png": "fuente_3.png",
    "fountain_4.png": "fuente_4.png",
    "fountain_5.png": "fuente_5.png",
    "hologram.png": "holograma.png",
    "kiosk_a.png": "quiosco_a.png",
    "lamp.png": "lampara.png",
    "medical_station.png": "estacion_medica.png",
    "plant.png": "planta.png",
    "planter.png": "maceta.png",
    "recovery_pod.png": "capsula_recuperacion.png",
    "scratch.png": "rascador.png",
    "server_a.png": "servidor_a.png",
    "snake_tunnel.png": "tunel_serpiente.png",
    "sun_food.png": "comida_sol_base.png",
    "sun_food_1.png": "comida_sol_1.png",
    "sun_food_2.png": "comida_sol_2.png",
    "sun_food_3.png": "comida_sol_3.png",
    "sun_food_4.png": "comida_sol_4.png",
    "sun_food_5.png": "comida_sol_5.png",
    "terminal.png": "terminal_base.png",
    "terminal_1.png": "terminal_1.png",
    "terminal_2.png": "terminal_2.png",
    "terminal_3.png": "terminal_3.png",
    "tropical.png": "planta_tropical.png",
    "workstation.png": "estacion_trabajo.png",
}

FACE_ES = {
    "face_normal.png": "cara_normal.png",
    "face_thinking.png": "cara_pensando.png",
    "face_correct.png": "cara_acierto.png",
    "face_error.png": "cara_error.png",
    "face_defeat.png": "cara_derrota.png",
    "face_victory.png": "cara_victoria.png",
}


@dataclass
class AssetEntry:
    filename: str
    rel_folder: str  # relative to OUT_DIR, e.g. "cuerpo-de-michi/adulto"
    source_path: str  # relative to ROOT
    category: str
    subcategory: str
    stage: str = ""
    direction: str = ""
    seq_key: str = ""
    frame_idx: int = 0
    note: str = ""


def translate_tokens(name: str) -> str:
    for en, es in DIR_ES.items():
        name = re.sub(rf"\b{en}\b", es, name)
    return name


def copy_asset(src: Path, dst: Path) -> None:
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)


def collect_and_copy() -> list[AssetEntry]:
    if OUT_DIR.exists():
        shutil.rmtree(OUT_DIR)
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    entries: list[AssetEntry] = []

    # 1. Drawables de Michi (cuerpo, emociones, UI)
    for src in sorted(DRAWABLE_DIR.iterdir()):
        if not src.is_file() or src.suffix != ".png":
            continue
        name = src.name
        if name == "ui_michi_nav_face.png":
            dst_folder = "emociones/retratos-y-caras"
            dst_name = "cara_navegacion_ui.png"
            copy_asset(src, OUT_DIR / dst_folder / dst_name)
            entries.append(AssetEntry(
                filename=dst_name,
                rel_folder=dst_folder,
                source_path=str(src.relative_to(ROOT)),
                category="emociones",
                subcategory="retratos",
                note="Icono facial de navegación UI",
            ))
            continue

        if name == "ui_michi_mapa_atlas.png":
            dst_folder = "partes-del-mapa/atlas-y-mapas"
            dst_name = "atlas_mapa_tactico_ui.png"
            copy_asset(src, OUT_DIR / dst_folder / dst_name)
            entries.append(AssetEntry(
                filename=dst_name,
                rel_folder=dst_folder,
                source_path=str(src.relative_to(ROOT)),
                category="partes-del-mapa",
                subcategory="atlas",
                note="Atlas visual del mapa táctico de Michi",
            ))
            continue

        if not name.startswith("michi_"):
            continue

        stem = src.stem  # without .png
        parts = stem.split("_")
        stage_raw = parts[1]  # huevo, bebe, nino, adult, anciano
        stage_folder = STAGE_FOLDER.get(stage_raw, stage_raw)
        stage_label = STAGE_LABELS.get(stage_raw, stage_raw)
        rest = "_".join(parts[2:])

        # Moods -> emociones/estados-de-animo
        if rest.startswith("mood_"):
            # mood_<emocion>_<dir>
            m_parts = rest.split("_")
            mood = m_parts[1]
            direction = DIR_ES.get(m_parts[2], m_parts[2]) if len(m_parts) > 2 else ""
            dst_folder = "emociones/estados-de-animo"
            dst_name = f"{stage_folder}_{MOOD_ES.get(mood, mood)}_{direction}.png"
            copy_asset(src, OUT_DIR / dst_folder / dst_name)
            entries.append(AssetEntry(
                filename=dst_name,
                rel_folder=dst_folder,
                source_path=str(src.relative_to(ROOT)),
                category="emociones",
                subcategory=MOOD_ES.get(mood, mood),
                stage=stage_label,
                direction=direction,
                note=f"Estado de ánimo '{mood}' ({stage_label})",
            ))
            continue

        # Gestures -> emociones/gestos
        if rest.startswith("gesture_"):
            g_rest = rest[len("gesture_"):]
            g_parts = g_rest.split("_")
            direction = ""
            if g_parts[-1] in DIR_ES:
                direction = DIR_ES[g_parts[-1]]
                g_key = "_".join(g_parts[:-1])
            else:
                g_key = g_rest
            g_es = GESTURE_ES.get(g_key, g_key)
            dst_folder = "emociones/gestos"
            dst_name = f"{stage_folder}_gesto_{g_es}_{direction}.png" if direction else f"{stage_folder}_gesto_{g_es}.png"
            copy_asset(src, OUT_DIR / dst_folder / dst_name)
            entries.append(AssetEntry(
                filename=dst_name,
                rel_folder=dst_folder,
                source_path=str(src.relative_to(ROOT)),
                category="emociones",
                subcategory=g_es,
                stage=stage_label,
                direction=direction,
                note=f"Gesto expresivo '{g_es}' ({stage_label})",
            ))
            continue

        # Body animations -> cuerpo-de-michi/<etapa>
        dst_folder = f"cuerpo-de-michi/{stage_folder}"
        a_parts = rest.split("_")
        action_raw = a_parts[0]
        action_es = ACTION_ES.get(action_raw, action_raw)

        direction = ""
        frame_idx = 0
        tail_tokens = []
        for tok in a_parts[1:]:
            if tok in DIR_ES:
                direction = DIR_ES[tok]
                tail_tokens.append(direction)
            elif tok == "transition":
                tail_tokens.append("transicion")
            elif tok.isdigit():
                frame_idx = int(tok)
                tail_tokens.append(tok)
            else:
                tail_tokens.append(tok)

        dst_name = "_".join([action_es] + tail_tokens) + ".png"
        seq_tokens = [t for t in tail_tokens if not t.isdigit()]
        seq_key = "_".join([action_es] + seq_tokens) if any(t.isdigit() for t in tail_tokens) else ""

        copy_asset(src, OUT_DIR / dst_folder / dst_name)
        entries.append(AssetEntry(
            filename=dst_name,
            rel_folder=dst_folder,
            source_path=str(src.relative_to(ROOT)),
            category="cuerpo",
            subcategory=action_es,
            stage=stage_label,
            direction=direction,
            seq_key=seq_key,
            frame_idx=frame_idx,
            note=f"Acción '{action_es}' ({stage_label})",
        ))

    # 2. Habitats: architecture, props, atlas & maps
    arch_src = HABITATS_DIR / "architecture"
    if arch_src.exists():
        for src in sorted(arch_src.iterdir()):
            if src.suffix != ".png":
                continue
            dst_folder = "partes-del-mapa/arquitectura"
            dst_name = ARCH_ES.get(src.name, src.name)
            copy_asset(src, OUT_DIR / dst_folder / dst_name)
            entries.append(AssetEntry(
                filename=dst_name,
                rel_folder=dst_folder,
                source_path=str(src.relative_to(ROOT)),
                category="partes-del-mapa",
                subcategory="arquitectura-habitat",
                note="Módulo arquitectónico de hábitat",
            ))

    props_src = HABITATS_DIR / "props"
    if props_src.exists():
        for src in sorted(props_src.iterdir()):
            if src.suffix != ".png":
                continue
            dst_folder = "partes-del-mapa/mobiliario-y-objetos"
            dst_name = PROPS_ES.get(src.name, src.name)
            m = re.match(r"^(.+)_(\d+)\.png$", dst_name)
            seq_key = m.group(1) if m else ""
            frame_idx = int(m.group(2)) if m else 0
            copy_asset(src, OUT_DIR / dst_folder / dst_name)
            entries.append(AssetEntry(
                filename=dst_name,
                rel_folder=dst_folder,
                source_path=str(src.relative_to(ROOT)),
                category="partes-del-mapa",
                subcategory="mobiliario",
                seq_key=seq_key,
                frame_idx=frame_idx,
                note="Objeto / mobiliario modular del mundo",
            ))

    # atlas.png y maps.json
    if (HABITATS_DIR / "atlas.png").exists():
        copy_asset(HABITATS_DIR / "atlas.png", OUT_DIR / "partes-del-mapa/atlas-y-mapas/atlas_habitats.png")
        entries.append(AssetEntry(
            filename="atlas_habitats.png",
            rel_folder="partes-del-mapa/atlas-y-mapas",
            source_path=str((HABITATS_DIR / "atlas.png").relative_to(ROOT)),
            category="partes-del-mapa",
            subcategory="atlas",
            note="Tileset principal de suelos y estructuras (32x32)",
        ))
    if (HABITATS_DIR / "maps.json").exists():
        copy_asset(HABITATS_DIR / "maps.json", OUT_DIR / "partes-del-mapa/atlas-y-mapas/mapas_habitats.json")

    # 3. Ahorcado pixel assets (complementan cuerpo adulto, caras y entorno)
    if AHORCADO_DIR.exists():
        for src in sorted(AHORCADO_DIR.iterdir()):
            if src.suffix != ".png":
                continue
            name = src.name
            if name == "michi_idle.png":
                dst_folder = "cuerpo-de-michi/adulto"
                dst_name = "reposo_ahorcado_64x64.png"
                copy_asset(src, OUT_DIR / dst_folder / dst_name)
                entries.append(AssetEntry(
                    filename=dst_name,
                    rel_folder=dst_folder,
                    source_path=str(src.relative_to(ROOT)),
                    category="cuerpo",
                    subcategory="reposo",
                    stage="Adulto",
                    direction="sur",
                    note="Sprite 64x64 usado en minijuego Ahorcado",
                ))
            elif name in FACE_ES:
                dst_folder = "emociones/retratos-y-caras"
                dst_name = FACE_ES[name]
                copy_asset(src, OUT_DIR / dst_folder / dst_name)
                entries.append(AssetEntry(
                    filename=dst_name,
                    rel_folder=dst_folder,
                    source_path=str(src.relative_to(ROOT)),
                    category="emociones",
                    subcategory="caras-minijuego",
                    note="Retrato expresivo 32x32 de Michi",
                ))
            elif name in ("floor.png", "floor_neon.png", "wall.png", "terminal.png"):
                map_names = {
                    "floor.png": ("partes-del-mapa/arquitectura", "suelo_metal_ahorcado.png", "arquitectura-minijuego"),
                    "floor_neon.png": ("partes-del-mapa/arquitectura", "suelo_neon_ahorcado.png", "arquitectura-minijuego"),
                    "wall.png": ("partes-del-mapa/arquitectura", "pared_metal_ahorcado.png", "arquitectura-minijuego"),
                    "terminal.png": ("partes-del-mapa/mobiliario-y-objetos", "terminal_ahorcado.png", "mobiliario"),
                }
                dst_folder, dst_name, subcat = map_names[name]
                copy_asset(src, OUT_DIR / dst_folder / dst_name)
                entries.append(AssetEntry(
                    filename=dst_name,
                    rel_folder=dst_folder,
                    source_path=str(src.relative_to(ROOT)),
                    category="partes-del-mapa",
                    subcategory=subcat,
                    note="Pieza modular del entorno de Ahorcado",
                ))
            elif name.startswith("corruption_"):
                dst_folder = "partes-del-mapa/atlas-y-mapas"
                dst_name = name.replace("corruption_", "efecto_corrupcion_")
                m = re.match(r"efecto_corrupcion_(\d+)\.png", dst_name)
                copy_asset(src, OUT_DIR / dst_folder / dst_name)
                entries.append(AssetEntry(
                    filename=dst_name,
                    rel_folder=dst_folder,
                    source_path=str(src.relative_to(ROOT)),
                    category="partes-del-mapa",
                    subcategory="efectos",
                    seq_key="efecto_corrupcion",
                    frame_idx=int(m.group(1)) if m else 0,
                    note="Overlay de corrupción progresiva",
                ))

    return entries


BASE_CSS = """
:root {
  --bg: #0f111a;
  --surface: #181b28;
  --surface-2: #222638;
  --border: #2e344d;
  --text: #e6e9f5;
  --muted: #98a1c0;
  --accent: #7c5cff;
  --accent-2: #38bdf8;
  --ok: #34d399;
}
* { box-sizing: border-box; }
body {
  margin: 0;
  font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
  background: var(--bg);
  color: var(--text);
  line-height: 1.5;
}
a { color: var(--accent-2); text-decoration: none; }
a:hover { text-decoration: underline; }
header {
  background: linear-gradient(135deg, #171a2b 0%, #1e1938 100%);
  border-bottom: 1px solid var(--border);
  padding: 1.25rem 1.5rem;
}
.wrap { max-width: 1280px; margin: 0 auto; padding: 1.25rem 1.5rem 3rem; }
.breadcrumbs { font-size: 0.88rem; color: var(--muted); margin-bottom: 0.5rem; }
.breadcrumbs a { color: var(--accent-2); }
h1 { margin: 0 0 0.35rem; font-size: 1.65rem; }
.subtitle { margin: 0; color: var(--muted); font-size: 0.95rem; }
.nav-pills {
  display: flex; flex-wrap: wrap; gap: 0.5rem; margin-top: 1rem;
}
.pill {
  display: inline-flex; align-items: center; gap: 0.4rem;
  padding: 0.4rem 0.8rem; border-radius: 999px;
  background: var(--surface-2); border: 1px solid var(--border);
  color: var(--text); font-size: 0.85rem; font-weight: 500;
}
.pill.active { background: var(--accent); border-color: var(--accent); color: #fff; }
.toolbar {
  display: flex; flex-wrap: wrap; gap: 0.75rem; align-items: center;
  background: var(--surface); border: 1px solid var(--border);
  border-radius: 12px; padding: 0.85rem 1rem; margin-bottom: 1.25rem;
}
.toolbar input, .toolbar select, .toolbar button {
  background: var(--surface-2); color: var(--text);
  border: 1px solid var(--border); border-radius: 8px;
  padding: 0.45rem 0.75rem; font-size: 0.88rem;
}
.toolbar button { cursor: pointer; }
.toolbar button.active { background: var(--accent); border-color: var(--accent); color: #fff; }
.stats { margin-left: auto; color: var(--muted); font-size: 0.85rem; }
.cards-nav {
  display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 1rem; margin-bottom: 1.75rem;
}
.nav-card {
  display: block; background: var(--surface); border: 1px solid var(--border);
  border-radius: 14px; padding: 1.1rem; transition: transform .15s, border-color .15s;
}
.nav-card:hover { transform: translateY(-2px); border-color: var(--accent); text-decoration: none; }
.nav-card h3 { margin: 0 0 0.35rem; color: var(--text); font-size: 1.1rem; }
.nav-card p { margin: 0 0 0.6rem; color: var(--muted); font-size: 0.88rem; }
.badge {
  display: inline-block; font-size: 0.75rem; padding: 0.15rem 0.55rem;
  border-radius: 999px; background: rgba(124,92,255,0.18); color: #c4b5fd;
  border: 1px solid rgba(124,92,255,0.35);
}
.section-title {
  font-size: 1.15rem; margin: 1.5rem 0 0.75rem;
  border-bottom: 1px solid var(--border); padding-bottom: 0.4rem;
}
.grid {
  display: grid; grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 0.9rem;
}
.asset-card {
  background: var(--surface); border: 1px solid var(--border);
  border-radius: 12px; overflow: hidden; display: flex; flex-direction: column;
}
.preview {
  height: 140px; display: flex; align-items: center; justify-content: center;
  padding: 0.75rem; border-bottom: 1px solid var(--border); position: relative;
}
.preview.bg-dark { background: #10131d; }
.preview.bg-grid {
  background-color: #1a1e2e;
  background-image: linear-gradient(45deg, #23283d 25%, transparent 25%),
    linear-gradient(-45deg, #23283d 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, #23283d 75%),
    linear-gradient(-45deg, transparent 75%, #23283d 75%);
  background-size: 16px 16px;
  background-position: 0 0, 0 8px, 8px -8px, -8px 0;
}
.preview.bg-light { background: #e8ecf5; }
.preview img {
  image-rendering: pixelated;
  image-rendering: crisp-edges;
  max-width: 100%; max-height: 100%;
  transform: scale(var(--zoom, 1));
  transition: transform .15s;
}
.meta { padding: 0.75rem; font-size: 0.82rem; flex: 1; display: flex; flex-direction: column; gap: 0.3rem; }
.meta .name { font-weight: 600; color: var(--text); word-break: break-word; }
.meta .orig {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 0.72rem; color: var(--muted); word-break: break-all;
}
.meta .tags { display: flex; flex-wrap: wrap; gap: 0.3rem; margin-top: auto; padding-top: 0.35rem; }
.tag {
  font-size: 0.7rem; padding: 0.1rem 0.45rem; border-radius: 6px;
  background: var(--surface-2); color: var(--muted); border: 1px solid var(--border);
}
.anim-grid {
  display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 0.9rem; margin-bottom: 1.5rem;
}
.anim-card {
  background: var(--surface); border: 1px solid var(--border);
  border-radius: 12px; padding: 0.85rem; text-align: center;
}
.anim-card img {
  image-rendering: pixelated; image-rendering: crisp-edges;
  width: 96px; height: 96px; object-fit: contain;
}
.anim-card .title { font-weight: 600; font-size: 0.88rem; margin-top: 0.4rem; }
.anim-card .info { font-size: 0.76rem; color: var(--muted); }
.map-canvas-wrap {
  background: var(--surface); border: 1px solid var(--border);
  border-radius: 12px; padding: 1rem; margin-bottom: 1.25rem; overflow-x: auto;
}
canvas.pixel-map {
  image-rendering: pixelated; image-rendering: crisp-edges;
  border: 1px solid var(--border); background: #090b12;
}
"""

GALLERY_JS = """
const searchInput = document.getElementById('search');
const filterSub = document.getElementById('filter-sub');
const filterDir = document.getElementById('filter-dir');
const countEl = document.getElementById('count');
const cards = Array.from(document.querySelectorAll('.asset-card'));

function applyFilters() {
  const q = (searchInput?.value || '').trim().toLowerCase();
  const sub = filterSub?.value || '';
  const dir = filterDir?.value || '';
  let visible = 0;
  for (const c of cards) {
    const matchQ = !q || c.dataset.name.includes(q) || c.dataset.orig.includes(q);
    const matchSub = !sub || c.dataset.sub === sub;
    const matchDir = !dir || c.dataset.dir === dir;
    const show = matchQ && matchSub && matchDir;
    c.style.display = show ? '' : 'none';
    if (show) visible++;
  }
  if (countEl) countEl.textContent = `${visible} / ${cards.length} assets`;
}

searchInput?.addEventListener('input', applyFilters);
filterSub?.addEventListener('change', applyFilters);
filterDir?.addEventListener('change', applyFilters);

document.querySelectorAll('[data-zoom]').forEach(btn => {
  btn.addEventListener('click', () => {
    document.querySelectorAll('[data-zoom]').forEach(b => b.classList.remove('active'));
    btn.classList.add('active');
    document.documentElement.style.setProperty('--zoom', btn.dataset.zoom);
  });
});

document.querySelectorAll('[data-bg]').forEach(btn => {
  btn.addEventListener('click', () => {
    document.querySelectorAll('[data-bg]').forEach(b => b.classList.remove('active'));
    btn.classList.add('active');
    document.querySelectorAll('.preview').forEach(p => {
      p.classList.remove('bg-dark', 'bg-grid', 'bg-light');
      p.classList.add(btn.dataset.bg);
    });
  });
});

// Animaciones por secuencia de frames
document.querySelectorAll('.anim-player').forEach(img => {
  const frames = JSON.parse(img.dataset.frames || '[]');
  if (frames.length <= 1) return;
  let i = 0;
  setInterval(() => {
    i = (i + 1) % frames.length;
    img.src = frames[i];
  }, 240);
});

applyFilters();
"""


def render_page(
    rel_folder: str,
    title: str,
    subtitle: str,
    breadcrumbs: list[tuple[str, str]],
    nav_cards: list[tuple[str, str, str, str]],
    entries: list[AssetEntry],
    extra_html: str = "",
) -> str:
    depth = 0 if rel_folder == "." else len(rel_folder.split("/"))
    root_prefix = "./" if depth == 0 else "../" * depth

    bc_html = " / ".join(
        f'<a href="{html.escape(href)}">{html.escape(label)}</a>' if href else f"<span>{html.escape(label)}</span>"
        for label, href in breadcrumbs
    )

    pills = [
        ("Inicio", f"{root_prefix}index.html", rel_folder == "."),
        ("Cuerpo de Michi", f"{root_prefix}cuerpo-de-michi/index.html", rel_folder.startswith("cuerpo-de-michi")),
        ("Emociones", f"{root_prefix}emociones/index.html", rel_folder.startswith("emociones")),
        ("Partes del Mapa", f"{root_prefix}partes-del-mapa/index.html", rel_folder.startswith("partes-del-mapa")),
    ]
    pills_html = "".join(
        f'<a class="pill {"active" if active else ""}" href="{html.escape(href)}">{html.escape(lbl)}</a>'
        for lbl, href, active in pills
    )

    nav_html = ""
    if nav_cards:
        cards = "".join(
            f'<a class="nav-card" href="{html.escape(href)}">'
            f'<h3>{html.escape(c_title)}</h3>'
            f'<p>{html.escape(c_desc)}</p>'
            f'<span class="badge">{html.escape(c_badge)}</span>'
            f"</a>"
            for c_title, c_desc, c_badge, href in nav_cards
        )
        nav_html = f'<h2 class="section-title">Subcarpetas y secciones relacionadas</h2><div class="cards-nav">{cards}</div>'

    # Animaciones agrupadas si existen secuencias en esta carpeta
    seq_groups: dict[str, list[AssetEntry]] = {}
    for e in entries:
        if e.seq_key and e.rel_folder == rel_folder:
            seq_groups.setdefault(e.seq_key, []).append(e)

    anim_html = ""
    multi_seqs = {k: sorted(v, key=lambda x: x.frame_idx) for k, v in seq_groups.items() if len(v) > 1}
    if multi_seqs:
        anim_cards = []
        for skey, frames in sorted(multi_seqs.items()):
            f_paths = [f.filename for f in frames]
            anim_cards.append(
                f'<div class="anim-card">'
                f'<img class="anim-player" src="{html.escape(f_paths[0])}" data-frames=\'{json.dumps(f_paths)}\' alt="{html.escape(skey)}">'
                f'<div class="title">{html.escape(skey)}</div>'
                f'<div class="info">{len(frames)} fotogramas</div>'
                f"</div>"
            )
        anim_html = f'<h2 class="section-title">Vista previa animada de secuencias</h2><div class="anim-grid">{"".join(anim_cards)}</div>'

    # Galería de assets
    gallery_html = ""
    if entries:
        subs = sorted({e.subcategory for e in entries if e.subcategory})
        dirs = sorted({e.direction for e in entries if e.direction})
        sub_opts = "".join(f'<option value="{html.escape(s)}">{html.escape(s)}</option>' for s in subs)
        dir_opts = "".join(f'<option value="{html.escape(d)}">{html.escape(d)}</option>' for d in dirs)
        dir_select = (
            f'<select id="filter-dir"><option value="">Todas las direcciones</option>{dir_opts}</select>'
            if dirs else ""
        )

        toolbar = f"""
        <div class="toolbar">
          <input id="search" type="search" placeholder="Buscar por nombre o recurso Android...">
          <select id="filter-sub"><option value="">Todas las categorías</option>{sub_opts}</select>
          {dir_select}
          <button type="button" data-zoom="1" class="active">1x</button>
          <button type="button" data-zoom="1.8">1.8x</button>
          <button type="button" data-zoom="2.6">2.6x</button>
          <button type="button" data-bg="bg-grid" class="active">Cuadrícula</button>
          <button type="button" data-bg="bg-dark">Oscuro</button>
          <button type="button" data-bg="bg-light">Claro</button>
          <span id="count" class="stats"></span>
        </div>
        """

        asset_cards = []
        for e in entries:
            if e.rel_folder == rel_folder:
                img_src = e.filename
            else:
                img_src = f"{root_prefix}{e.rel_folder}/{e.filename}"
            tags = [t for t in (e.stage, e.subcategory, e.direction) if t]
            tags_html = "".join(f'<span class="tag">{html.escape(t)}</span>' for t in tags)
            asset_cards.append(
                f'<div class="asset-card" data-name="{html.escape(e.filename.lower())}" '
                f'data-orig="{html.escape(e.source_path.lower())}" '
                f'data-sub="{html.escape(e.subcategory)}" data-dir="{html.escape(e.direction)}">'
                f'<div class="preview bg-grid"><img loading="lazy" src="{html.escape(img_src)}" alt="{html.escape(e.filename)}"></div>'
                f'<div class="meta">'
                f'<div class="name">{html.escape(e.filename)}</div>'
                f'<div class="orig" title="Ruta original en el proyecto">{html.escape(e.source_path)}</div>'
                f'<div class="tags">{tags_html}</div>'
                f'</div></div>'
            )
        gallery_html = f'<h2 class="section-title">Assets ({len(entries)})</h2>{toolbar}<div class="grid">{"".join(asset_cards)}</div>'

    return f"""<!doctype html>
<html lang="es">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>{html.escape(title)} — Michi Assets</title>
  <style>{BASE_CSS}</style>
</head>
<body>
  <header>
    <div class="wrap" style="padding:0;">
      <div class="breadcrumbs">{bc_html}</div>
      <h1>{html.escape(title)}</h1>
      <p class="subtitle">{html.escape(subtitle)}</p>
      <div class="nav-pills">{pills_html}</div>
    </div>
  </header>
  <main class="wrap">
    {nav_html}
    {extra_html}
    {anim_html}
    {gallery_html}
  </main>
  <script>{GALLERY_JS}</script>
</body>
</html>
"""


def write_html(rel_folder: str, content: str) -> None:
    target = OUT_DIR / "index.html" if rel_folder == "." else OUT_DIR / rel_folder / "index.html"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, encoding="utf-8")


def build_map_viewer_html() -> str:
    return """
<h2 class="section-title">Visor interactivo de habitaciones (<code>mapas_habitats.json</code> + <code>atlas_habitats.png</code>)</h2>
<div class="toolbar">
  <label for="map-select" style="font-size:0.88rem;color:var(--muted);">Habitación:</label>
  <select id="map-select"></select>
  <span id="map-info" class="stats"></span>
</div>
<div class="map-canvas-wrap">
  <canvas id="map-canvas" class="pixel-map"></canvas>
</div>
<script>
(async function initMapViewer() {
  const select = document.getElementById('map-select');
  const canvas = document.getElementById('map-canvas');
  const info = document.getElementById('map-info');
  if (!select || !canvas) return;
  try {
    const res = await fetch('./mapas_habitats.json');
    const data = await res.json();
    const atlas = new Image();
    atlas.src = './atlas_habitats.png';
    await new Promise((ok, err) => { atlas.onload = ok; atlas.onerror = err; });
    const cols = data.columns || 8;
    const ts = data.tileSize || 32;
    const mapNames = Object.keys(data.maps || {});
    mapNames.forEach(name => {
      const opt = document.createElement('option');
      opt.value = name;
      opt.textContent = name;
      select.appendChild(opt);
    });
    function drawMap(name) {
      const m = data.maps[name];
      if (!m) return;
      const scale = 2;
      canvas.width = m.width * ts * scale;
      canvas.height = m.height * ts * scale;
      const ctx = canvas.getContext('2d');
      ctx.imageSmoothingEnabled = false;
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      for (let y = 0; y < m.height; y++) {
        for (let x = 0; x < m.width; x++) {
          const tileId = m.tiles[y][x];
          if (!tileId) continue;
          const idx = tileId - 1;
          const sx = (idx % cols) * ts;
          const sy = Math.floor(idx / cols) * ts;
          ctx.drawImage(atlas, sx, sy, ts, ts, x * ts * scale, y * ts * scale, ts * scale, ts * scale);
        }
      }
      const propsCount = (m.props || []).length;
      const archCount = (m.architecture || []).length;
      info.textContent = `${m.width}x${m.height} tiles (${ts}px) · ${archCount} módulos arquitectura · ${propsCount} props`;
    }
    select.addEventListener('change', () => drawMap(select.value));
    if (mapNames.length) drawMap(mapNames[0]);
  } catch (e) {
    if (info) info.textContent = 'Abre este catálogo desde un servidor local (ej. python3 -m http.server) para renderizar mapas_habitats.json';
  }
})();
</script>
"""


def generate_all_htmls(entries: list[AssetEntry]) -> None:
    by_folder: dict[str, list[AssetEntry]] = {}
    for e in entries:
        by_folder.setdefault(e.rel_folder, []).append(e)

    cuerpo_entries = [e for e in entries if e.rel_folder.startswith("cuerpo-de-michi/")]
    emociones_entries = [e for e in entries if e.rel_folder.startswith("emociones/")]
    mapa_entries = [e for e in entries if e.rel_folder.startswith("partes-del-mapa/")]

    # Root index.html
    write_html(
        ".",
        render_page(
            rel_folder=".",
            title="Mundo Modular de Michi — Catálogo de Assets",
            subtitle="Organización modular por carpetas sin alterar los recursos compilados de Android (res/drawable-nodpi y assets/).",
            breadcrumbs=[("Michi Assets", "")],
            nav_cards=[
                ("Cuerpo de Michi", "Etapas de crecimiento: Huevo, Bebé, Niño, Adulto y Anciano con todas sus acciones y direcciones.", f"{len(cuerpo_entries)} sprites", "cuerpo-de-michi/index.html"),
                ("Emociones", "Estados de ánimo, gestos expresivos y retratos faciales para diálogos y minijuegos.", f"{len(emociones_entries)} sprites", "emociones/index.html"),
                ("Partes del Mapa", "Arquitectura de hábitats, mobiliario/props modulares, atlas de tiles y visor de mapas.", f"{len(mapa_entries)} assets", "partes-del-mapa/index.html"),
            ],
            entries=[],
        ),
    )

    # cuerpo-de-michi/index.html
    stage_cards = []
    for st_key, st_label in [("huevo", "Huevo"), ("bebe", "Bebé"), ("nino", "Niño"), ("adulto", "Adulto"), ("anciano", "Anciano")]:
        cnt = len(by_folder.get(f"cuerpo-de-michi/{st_key}", []))
        stage_cards.append((
            f"Michi {st_label}",
            f"Sprites modulares de movimiento, acciones y reposo para la etapa {st_label}.",
            f"{cnt} sprites",
            f"{st_key}/index.html",
        ))
    write_html(
        "cuerpo-de-michi",
        render_page(
            rel_folder="cuerpo-de-michi",
            title="Cuerpo de Michi",
            subtitle="Todas las etapas vitales de Michi y sus animaciones direccionales.",
            breadcrumbs=[("Inicio", "../index.html"), ("Cuerpo de Michi", "")],
            nav_cards=stage_cards,
            entries=cuerpo_entries,
        ),
    )

    for st_key, st_label in [("huevo", "Huevo"), ("bebe", "Bebé"), ("nino", "Niño"), ("adulto", "Adulto"), ("anciano", "Anciano")]:
        folder = f"cuerpo-de-michi/{st_key}"
        write_html(
            folder,
            render_page(
                rel_folder=folder,
                title=f"Cuerpo de Michi — {st_label}",
                subtitle=f"Sprites y animaciones de la etapa {st_label}.",
                breadcrumbs=[("Inicio", "../../index.html"), ("Cuerpo de Michi", "../index.html"), (st_label, "")],
                nav_cards=[],
                entries=by_folder.get(folder, []),
            ),
        )

    # emociones/index.html
    emo_cards = [
        ("Estados de Ánimo", "Feliz, triste, cansado, hambriento, enfermo y sucio por etapa y dirección.", f"{len(by_folder.get('emociones/estados-de-animo', []))} sprites", "estados-de-animo/index.html"),
        ("Gestos Expresivos", "Movimientos de orejas, cola y somnolencia.", f"{len(by_folder.get('emociones/gestos', []))} sprites", "gestos/index.html"),
        ("Retratos y Caras", "Caras 32x32 de expresión e icono facial de navegación UI.", f"{len(by_folder.get('emociones/retratos-y-caras', []))} sprites", "retratos-y-caras/index.html"),
    ]
    write_html(
        "emociones",
        render_page(
            rel_folder="emociones",
            title="Emociones de Michi",
            subtitle="Estados de ánimo, gestos autónomos y retratos faciales.",
            breadcrumbs=[("Inicio", "../index.html"), ("Emociones", "")],
            nav_cards=emo_cards,
            entries=emociones_entries,
        ),
    )

    for sub, title, desc in [
        ("estados-de-animo", "Estados de Ánimo", "Variaciones emocionales según etapa vital y orientación."),
        ("gestos", "Gestos Expresivos", "Micro-animaciones expresivas de orejas, cola y sueño."),
        ("retratos-y-caras", "Retratos y Caras", "Expresiones faciales para UI y minijuegos."),
    ]:
        folder = f"emociones/{sub}"
        write_html(
            folder,
            render_page(
                rel_folder=folder,
                title=f"Emociones — {title}",
                subtitle=desc,
                breadcrumbs=[("Inicio", "../../index.html"), ("Emociones", "../index.html"), (title, "")],
                nav_cards=[],
                entries=by_folder.get(folder, []),
            ),
        )

    # partes-del-mapa/index.html
    map_cards = [
        ("Arquitectura", "Esquinas, paredes, ventanas, puertas y suelos modulares.", f"{len(by_folder.get('partes-del-mapa/arquitectura', []))} piezas", "arquitectura/index.html"),
        ("Mobiliario y Objetos", "Camas, cuencos, fuentes, terminales, plantas y estación médica.", f"{len(by_folder.get('partes-del-mapa/mobiliario-y-objetos', []))} piezas", "mobiliario-y-objetos/index.html"),
        ("Atlas y Mapas", "Tilesets, atlas de mapa UI, efectos de corrupción y visor de habitaciones.", f"{len(by_folder.get('partes-del-mapa/atlas-y-mapas', []))} piezas", "atlas-y-mapas/index.html"),
    ]
    write_html(
        "partes-del-mapa",
        render_page(
            rel_folder="partes-del-mapa",
            title="Partes del Mapa",
            subtitle="Piezas modulares para construir hábitats, habitaciones y escenarios de Michi.",
            breadcrumbs=[("Inicio", "../index.html"), ("Partes del Mapa", "")],
            nav_cards=map_cards,
            entries=mapa_entries,
        ),
    )

    for sub, title, desc, extra in [
        ("arquitectura", "Arquitectura", "Módulos estructurales: esquinas, muros, ventanas y suelos.", ""),
        ("mobiliario-y-objetos", "Mobiliario y Objetos", "Props interactivos y decorativos para los hábitats de Michi.", ""),
        ("atlas-y-mapas", "Atlas y Mapas", "Atlas de tiles 32x32, mapas JSON y efectos visuales.", build_map_viewer_html()),
    ]:
        folder = f"partes-del-mapa/{sub}"
        write_html(
            folder,
            render_page(
                rel_folder=folder,
                title=f"Partes del Mapa — {title}",
                subtitle=desc,
                breadcrumbs=[("Inicio", "../../index.html"), ("Partes del Mapa", "../index.html"), (title, "")],
                nav_cards=[],
                entries=by_folder.get(folder, []),
                extra_html=extra,
            ),
        )


def main() -> None:
    entries = collect_and_copy()
    generate_all_htmls(entries)
    print(f"Organizados {len(entries)} assets en {OUT_DIR}")


if __name__ == "__main__":
    main()
