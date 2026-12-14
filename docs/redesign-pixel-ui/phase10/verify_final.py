#!/usr/bin/env python3
"""Verifica el ZIP incremental contra el original; no extrae ni modifica archivos."""
import argparse, json, sys
from pathlib import Path
sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from verificar_integridad import snapshot

def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('original', type=Path)
    ap.add_argument('patch', type=Path)
    args = ap.parse_args()
    baseline = {p: e['sha256'] for p,e in json.loads((HERE.parent/'baseline.json').read_text())['files'].items()}
    policy = json.loads((HERE/'manifest.json').read_text())
    original, patch = snapshot(args.original), snapshot(args.patch)
    if original != baseline:
        print('ERROR: el original no coincide con la línea base'); return 1
    approved = policy['phase09_delta_sha256']
    extra = set(patch)-set(approved)
    expected = set(policy['phase10_files'])
    changed = [p for p,h in approved.items() if patch.get(p) != h]
    if changed or extra != expected or any(original.get(p) == h for p,h in patch.items()):
        print('ERROR: contenido fuera de alcance', changed, sorted(extra^expected)); return 1
    merged = original | patch
    modified = sorted(p for p in original if merged[p] != original[p])
    if modified != policy['original_modified']:
        print('ERROR: conjunto de originales modificados diferente'); return 1
    print(f'OK: {len(original)-len(modified)} originales intactos; {len(modified)} modificados; {len(patch)-len(modified)} nuevos; 0 eliminados; {len(patch)} en el ZIP.')
    print('OK: los cambios de fase 09 se preservan byte por byte; fase 10 solo documentación.')
    return 0
if __name__ == '__main__':
    sys.exit(main())
