#!/usr/bin/env python3
"""Impide añadir dependencias contrarias a las capas mientras se migra la línea base."""

import re
from pathlib import Path


SCRIPTS = Path(__file__).resolve().parent
ROOT = SCRIPTS.parent
FUENTES_APP = ROOT / "app/src/main/java/com/renea/arete_social"
FUENTES_DOMINIO = ROOT / "core/domain/src/main/kotlin/com/renea/arete_social"
FUENTES_DATOS = ROOT / "core/data/src/main/kotlin/com/renea/arete_social"
FUENTES_CHAT = ROOT / "feature/chat/src/main/kotlin/com/renea/arete_social"
FUENTES_JUEGOS = ROOT / "feature/juegos/src/main/kotlin/com/renea/arete_social"
FUENTES_AHORCADO = ROOT / "feature/ahorcado/src/main/kotlin/com/renea/arete_social"
FUENTES_SNAKE = ROOT / "feature/miausnake/src/main/kotlin/com/renea/arete_social"
PAQUETE = "com.renea.arete_social."
IMPORT = re.compile(r"^[ \t]*import[ \t]+([^\s;]+)", re.MULTILINE)
REFERENCIA_COMPLETA = re.compile(r"\bcom\.renea\.arete_social(?:\.[A-Za-z_][\w]*)+")
LITERAL_DE_TEXTO = re.compile(r'"(?:\\.|[^"\\])*"')
REGLAS = {
    (FUENTES_DOMINIO, "domain"): ("android.", "androidx.", PAQUETE + "data.", PAQUETE + "feature.", PAQUETE + "gui."),
    (FUENTES_DATOS, "data"): (PAQUETE + "feature.", PAQUETE + "gui."),
    (FUENTES_DATOS, "util"): (PAQUETE + "feature.", PAQUETE + "gui."),
    (FUENTES_CHAT, "feature"): (PAQUETE + "data.", PAQUETE + "gui."),
    (FUENTES_JUEGOS, "feature"): ("android.", "androidx.", PAQUETE + "data.", PAQUETE + "gui.",
                                 PAQUETE + "feature.ahorcado.", PAQUETE + "feature.miausnake."),
    (FUENTES_AHORCADO, "feature"): ("android.", "androidx.", PAQUETE + "data.", PAQUETE + "gui.",
                                    PAQUETE + "feature.miausnake.", PAQUETE + "feature.tamagotchi."),
    (FUENTES_SNAKE, "feature"): ("android.", "androidx.", PAQUETE + "data.", PAQUETE + "gui.",
                                PAQUETE + "feature.ahorcado.", PAQUETE + "feature.tamagotchi."),
    (FUENTES_APP, "feature"): (PAQUETE + "data.",),
    (FUENTES_APP, "gui"): (PAQUETE + "data.",),
}

def dependencias(codigo):
    yield from IMPORT.findall(codigo)
    for linea in codigo.splitlines():
        if linea.lstrip().startswith(("import ", "package ", "//", "/*", "*")):
            continue
        yield from REFERENCIA_COMPLETA.findall(LITERAL_DE_TEXTO.sub("", linea))


def main():
    if not (FUENTES_DOMINIO / "domain").is_dir() or (FUENTES_APP / "domain").exists():
        print("El código de dominio debe vivir en :core:domain.")
        return 1
    if not (FUENTES_DATOS / "data").is_dir():
        print("No se encontraron las fuentes de :core:data.")
        return 1
    if not (FUENTES_CHAT / "feature").is_dir():
        print("No se encontraron las fuentes de :feature:chat.")
        return 1
    if not (FUENTES_JUEGOS / "feature").is_dir():
        print("No se encontraron las fuentes de :feature:juegos.")
        return 1
    if not (FUENTES_AHORCADO / "feature").is_dir():
        print("No se encontraron las fuentes de :feature:ahorcado.")
        return 1
    if not (FUENTES_SNAKE / "feature").is_dir():
        print("No se encontraron las fuentes de :feature:miausnake.")
        return 1

    actuales = set()
    for (fuentes, capa), prefijos in REGLAS.items():
        for archivo in (fuentes / capa).rglob("*.kt"):
            for dependencia in dependencias(archivo.read_text(encoding="utf-8")):
                if dependencia.startswith(prefijos):
                    ruta = archivo.relative_to(fuentes).as_posix()
                    actuales.add(f"{ruta}\t{dependencia.removeprefix(PAQUETE)}")

    permitidos = set((SCRIPTS / "direccion-dependencias-baseline.tsv").read_text(
        encoding="utf-8"
    ).splitlines())
    nuevos = sorted(actuales - permitidos)
    for importacion in nuevos:
        print(f"Dependencia fuera de su capa: {importacion}")
    print(f"Dirección de dependencias: {len(nuevos)} nuevos, {len(actuales & permitidos)} en línea base.")
    return 1 if nuevos else 0


if __name__ == "__main__":
    raise SystemExit(main())
