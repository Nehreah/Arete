"""Verifica integridad del paquete de traspaso, no la ejecución de Aréte.
Usa solo la biblioteca estándar. Lee, nunca modifica.
"""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
def load(name):
    return json.loads((ROOT / "auditoria" / name).read_text(encoding="utf-8"))
def check(relative, expected):
    path = ROOT / relative
    if not path.is_file():
        return f"FALTA: {relative}"
    actual = hashlib.sha256(path.read_bytes()).hexdigest()
    if actual != expected:
        return f"HASH DISTINTO: {relative}"
    return None
base = load("Inventario_Michi_Arete_base.json")
mini = load("Inventario_minijuegos.json")
refs = load("Indice_referencias.json")
items = base["archivos"] + mini["archivos"]
assert len(items) == 764 and len({e["ruta_original"] for e in items}) == 764
assert len(refs["referencias"]) == 60
assert len({e["ruta"] for e in refs["referencias"]}) == 60
errors = [
    check("originales/" + e["ruta_original"], e["sha256_archivo"])
    for e in items + mini["documentos_referencia"]
] + [
    check(e["ruta"], e["sha256"])
    for e in refs["referencias"]
]
errors = [e for e in errors if e]
for err in errors:
    print(err)
if errors:
    raise SystemExit(f"FALLO: {len(errors)} archivos no íntegros")
print("OK: 764 PNG originales, 60 referencias artísticas y 2 documentos de referencia íntegros.")
print("No es una prueba de Android, de alfa de candidatos ni de integración en producción.")
