#!/usr/bin/env python3
"""Compara todos los archivos originales con la línea base. Solo biblioteca estándar.
Uso: python3 docs/redesign-pixel-ui/verificar_integridad.py [directorio o ZIP]
La política de fase 0 no permite modificar ni retirar archivos originales.
"""
import argparse, hashlib, json, sys, zipfile
from pathlib import Path, PurePosixPath

HERE = Path(__file__).resolve().parent
PREFIX = "docs/redesign-pixel-ui/"

def digest(data):
    return hashlib.sha256(data).hexdigest()

def snapshot(target):
    result = {}
    if target.is_file():
        with zipfile.ZipFile(target) as z:
            for entry in z.infolist():
                if entry.is_dir():
                    continue
                p = PurePosixPath(entry.filename)
                if p.is_absolute() or ".." in p.parts or not p.parts or p.parts[0] != "Arete-main":
                    raise ValueError(f"Ruta ZIP no esperada: {entry.filename}")
                name = str(PurePosixPath(*p.parts[1:]))
                if name in result or ((entry.external_attr >> 16) & 0o170000) == 0o120000:
                    raise ValueError(f"Duplicado o enlace: {name}")
                result[name] = digest(z.read(entry))
    else:
        for p in target.rglob("*"):
            name = p.relative_to(target).as_posix()
            if name.split("/")[0] == ".git":  # solo metadatos Git locales
                continue
            if p.is_symlink():
                raise ValueError(f"Enlace no permitido: {name}")
            if p.is_file():
                result[name] = digest(p.read_bytes())
    return result

def compare(original, current, allowed_new):
    removed = sorted(original.keys() - current.keys())
    changed = sorted(p for p in original.keys() & current.keys() if original[p] != current[p])
    added = sorted(current.keys() - original.keys())
    unexpected = sorted(set(added) - set(allowed_new))
    missing_docs = sorted(set(allowed_new) - set(added))
    return removed, changed, added, unexpected, missing_docs

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", nargs="?", type=Path, default=HERE.parents[1])
    args = parser.parse_args()
    baseline = json.loads((HERE / "baseline.json").read_text())
    policy = json.loads((HERE / "alcance_fase_0.json").read_text())
    original = {p: e["sha256"] for p, e in baseline["files"].items()}
    if not args.target.exists():
        parser.error("No existe el proyecto o ZIP")
    current = snapshot(args.target)
    removed, changed, added, unexpected, missing_docs = compare(original, current, policy["added_files"])
    print(f"Originales: {len(original)} | intactos: {len(original)-len(removed)-len(changed)} | añadidos: {len(added)}")
    for label, paths in [("ELIMINADO",removed),("MODIFICADO",changed),("NUEVO NO AUTORIZADO",unexpected),("DOCUMENTO FALTANTE",missing_docs)]:
        for p in paths:
            print(f"{label}: {p}")
    ok = not (removed or changed or unexpected or missing_docs)
    print("OK: integridad fase 0" if ok else "ERROR: diferencias fuera del contrato fase 0")
    return 0 if ok else 1

if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as e:
        print(f"ERROR: {e}", file=sys.stderr)
        sys.exit(2)
