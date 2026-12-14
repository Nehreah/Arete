#!/usr/bin/env python3
"""Verify exact phase 02 changes against phase 01 and original hashes."""
import sys,json
from pathlib import Path
sys.dont_write_bytecode=True
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
from verificar_integridad import snapshot

def main():
    policy=json.loads((HERE/'scope.json').read_text()); target=Path(sys.argv[1]) if len(sys.argv)>1 else HERE.parents[2]
    previous=policy['phase01_hashes']; current=snapshot(target)
    modified={p for p in previous.keys()&current.keys() if previous[p]!=current[p]}
    added=current.keys()-previous.keys(); removed=previous.keys()-current.keys()
    original={p:e['sha256'] for p,e in json.loads((HERE.parent/'baseline.json').read_text())['files'].items()}
    original_changed={p for p in original.keys()&current.keys() if original[p]!=current[p]}
    ok=(modified==set(policy['modified_files']) and added==set(policy['added_files']) and not removed and original_changed==set(policy['cumulative_original_changes']) and not (original.keys()-current.keys()))
    print(f'Fase 01: {len(previous)} archivos; intactos {len(previous)-len(modified)-len(removed)}; modificados {len(modified)}; nuevos {len(added)}; eliminados {len(removed)}')
    print(f'Originales intactos: {len(original)-len(original_changed)-len(original.keys()-current.keys())}/{len(original)}; cambios acumulados: {len(original_changed)}')
    for label,paths in [('MODIFICADO',modified),('NUEVO',added),('ELIMINADO',removed)]:
        for p in sorted(paths):print(label,p)
    print('OK: alcance acumulado exacto' if ok else 'ERROR: cambios fuera del alcance')
    return 0 if ok else 1
if __name__=='__main__':sys.exit(main())
