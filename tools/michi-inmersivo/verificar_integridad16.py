#!/usr/bin/env python3
"""Comprueba la versión exacta de entrega; no modifica archivos."""
import csv, hashlib, sys
from pathlib import Path
root=Path(__file__).resolve().parents[2]
d=root/'docs/michi-inmersivo/fase16'
errors=[]
def verify(path,expected):
    f=root/path
    if not f.is_file() or hashlib.sha256(f.read_bytes()).hexdigest()!=expected:
        errors.append(path)
for file, field in [('INVENTARIO_ACUMULADO.tsv','sha256_final'),('BASE_INTACTA.tsv','sha256')]:
    with (d/file).open(encoding='utf-8',newline='') as fp:
        rows=list(csv.DictReader(fp,delimiter='\t'))
    for row in rows:verify(row['ruta'],row[field])
    print(f'{file}: {len(rows)} rutas comprobadas')
for line in (d/'SHA256SUMS.txt').read_text(encoding='utf-8').splitlines():
    expected,path=line.split('  ',1);verify(path,expected)
if errors:
    print('Rutas ausentes o distintas (pueden ser cambios propios):',*errors,sep='\n');sys.exit(1)
print('Todos los hashes previstos coinciden. No comprueba funcionalidad ni archivos ajenos al inventario.')
