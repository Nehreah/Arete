#!/usr/bin/env python3
"""Verifica las rutas de la versión consolidada; no toca datos ni inventarios históricos."""
from pathlib import Path, PurePosixPath
import csv, hashlib
ROOT=Path(__file__).resolve().parents[2]
MANIFEST=ROOT/'docs/michi-inmersivo/fase24/INVENTARIO_FINAL.tsv'
errors=[]; seen=set(); count=0
with MANIFEST.open(encoding='utf-8',newline='') as fp:
    for row in csv.DictReader(fp,delimiter='\t'):
        path=row['ruta']; pure=PurePosixPath(path)
        if pure.is_absolute() or '..' in pure.parts or path in seen or '\\' in path:
            raise SystemExit('Ruta inválida o duplicada: '+path)
        seen.add(path); count+=1
        f=ROOT/path
        if not f.is_file() or f.is_symlink() or not f.resolve().is_relative_to(ROOT) or hashlib.sha256(f.read_bytes()).hexdigest()!=row['sha256_final']:
            errors.append(path)
print(f'{count-len(errors)}/{count} rutas de la versión consolidada verificadas (el inventario no se incluye a sí mismo).')
if errors: print('Rutas ausentes o modificadas:',*errors,sep='\n')
raise SystemExit(bool(errors))
