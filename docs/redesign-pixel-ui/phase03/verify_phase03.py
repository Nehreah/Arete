#!/usr/bin/env python3
"""Verify exact phase 03 scope on the reconstructed full project (not overlay alone)."""
import sys,json
from pathlib import Path
sys.dont_write_bytecode=True
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
from verificar_integridad import snapshot

def main():
    policy=json.loads((HERE/'scope.json').read_text())
    current=snapshot(Path(sys.argv[1]) if len(sys.argv)>1 else HERE.parents[2])
    previous=policy['phase02_hashes']
    original={p:e['sha256'] for p,e in json.loads((HERE.parent/'baseline.json').read_text())['files'].items()}
    modified={p for p in previous.keys()&current.keys() if previous[p]!=current[p]}
    added=current.keys()-previous.keys();removed=previous.keys()-current.keys()
    changed={p for p in original.keys()&current.keys() if original[p]!=current[p]}
    missing=original.keys()-current.keys()
    ok=(modified==set(policy['modified_files']) and added==set(policy['added_files']) and not removed and not missing and changed==set(policy['cumulative_original_changes']))
    print(f'Fase 03: modificados={len(modified)} nuevos={len(added)} eliminados={len(removed)}')
    print(f'Originales: intactos={len(original)-len(changed)-len(missing)}/{len(original)} modificados={len(changed)} nuevos={len(current.keys()-original.keys())}')
    for tag,paths in [('MODIFICADO',modified),('NUEVO',added),('ELIMINADO',removed)]:
        for p in sorted(paths):print(tag,p)
    print('OK: alcance acumulado exacto' if ok else 'ERROR: cambios fuera de alcance')
    return 0 if ok else 1
if __name__=='__main__':sys.exit(main())
