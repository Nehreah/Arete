#!/usr/bin/env python3
"""Impide añadir imports contrarios a las capas mientras se migra la línea base."""

import re
from pathlib import Path


SCRIPTS = Path(__file__).resolve().parent
FUENTES = SCRIPTS.parent / "app/src/main/java/com/renea/arete_social"
PAQUETE = "com.renea.arete_social."
IMPORT = re.compile(r"^[ \t]*import[ \t]+([^\s;]+)", re.MULTILINE)
REGLAS = {
    "domain": ("android.", "androidx."),
    "feature": (PAQUETE + "data.",),
    "gui": (PAQUETE + "data.",),
}


def main():
    actuales = set()
    for capa, prefijos in REGLAS.items():
        for archivo in (FUENTES / capa).rglob("*.kt"):
            for dependencia in IMPORT.findall(archivo.read_text(encoding="utf-8")):
                if dependencia.startswith(prefijos):
                    ruta = archivo.relative_to(FUENTES).as_posix()
                    actuales.add(f"{ruta}\t{dependencia.removeprefix(PAQUETE)}")

    permitidos = set((SCRIPTS / "direccion-dependencias-baseline.tsv").read_text(
        encoding="utf-8"
    ).splitlines())
    nuevos = sorted(actuales - permitidos)
    for importacion in nuevos:
        print(f"Import fuera de su capa: {importacion}")
    print(f"Dirección de dependencias: {len(nuevos)} nuevos, {len(actuales & permitidos)} en línea base.")
    return 1 if nuevos else 0


if __name__ == "__main__":
    raise SystemExit(main())
