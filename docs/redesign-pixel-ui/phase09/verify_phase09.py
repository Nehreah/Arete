#!/usr/bin/env python3
import sys,json
from pathlib import Path
sys.dont_write_bytecode=True
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
from verificar_integridad import snapshot
policy=json.loads((HERE/'scope.json').read_text())
current=snapshot(Path(sys.argv[1]) if len(sys.argv)>1 else HERE.parents[2])
previous=policy['phase08_incluye_07_hashes']
original={p:e['sha256'] for p,e in json.loads((HERE.parent/'baseline.json').read_text())['files'].items()}
changed={p for p in original.keys()&current.keys() if original[p]!=current[p]}
modified={p for p in previous.keys()&current.keys() if previous[p]!=current[p]}
added=current.keys()-previous.keys(); removed=previous.keys()-current.keys()
ok=(modified==set(policy['modified_files']) and added==set(policy['added_files']) and not removed and not original.keys()-current.keys() and changed==set(policy['cumulative_original_changes']))
print(f'Modificados: {len(modified)}, nuevos: {len(added)}, eliminados: {len(removed)}. Originales intactos: {len(original)-len(changed)} de {len(original)}')
print('OK: alcance acumulado exacto' if ok else 'ERROR: cambios fuera del alcance')
sys.exit(0 if ok else 1)
