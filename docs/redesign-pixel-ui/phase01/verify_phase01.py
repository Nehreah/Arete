#!/usr/bin/env python3
"""Validate accumulated phase 01 against original baseline and phase 00 policy."""
import json, sys, hashlib, zipfile
from pathlib import Path
sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
from verificar_integridad import snapshot

def main():
    target=Path(sys.argv[1]) if len(sys.argv)>1 else HERE.parents[2]
    policy=json.loads((HERE/'scope.json').read_text())
    baseline=json.loads((HERE.parent/'baseline.json').read_text())
    original={p:e['sha256'] for p,e in baseline['files'].items()}
    prev=original|policy['phase00_added_hashes']
    current=snapshot(target)
    changed={p for p in prev.keys()&current.keys() if prev[p]!=current[p]}
    added=set(current)-set(prev); removed=set(prev)-set(current)
    ok=(changed==set(policy['modified_files']) and added==set(policy['added_files']) and not removed)
    print(f'Originales intactos: {len(original)-len(changed&original.keys())-len(removed&original.keys())}/{len(original)}')
    print(f'Cambios: {len(changed)} | Nuevos: {len(added)} | Eliminados: {len(removed)}')
    for label,paths in [('MODIFICADO',changed),('NUEVO',added),('ELIMINADO',removed)]:
        for p in sorted(paths):print(label,p)
    print('OK: alcance exacto fase 01; documentación fase 00 intacta' if ok else 'ERROR: alcance no coincide')
    return 0 if ok else 1
if __name__=='__main__': sys.exit(main())
