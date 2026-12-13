#!/usr/bin/env python3
"""Verifica fase 17 y la base fase 16 no sustituida, sin reescribir inventarios históricos."""
import csv
import hashlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
D16 = ROOT / 'docs/michi-inmersivo/fase16'
D17 = ROOT / 'docs/michi-inmersivo/fase17'


def load_hashes(path):
    return dict((p, h) for h, p in (line.split('  ', 1) for line in path.read_text(encoding='utf-8').splitlines() if line))


expected = {}
for name, field in [('INVENTARIO_ACUMULADO.tsv', 'sha256_final'), ('BASE_INTACTA.tsv', 'sha256')]:
    with (D16 / name).open(encoding='utf-8', newline='') as f:
        for row in csv.DictReader(f, delimiter='\t'):
            expected[row['ruta']] = row[field]
expected.update(load_hashes(D16 / 'SHA256SUMS.txt'))
new = load_hashes(D17 / 'SHA256SUMS.txt')
expected.update(new)
errors = []
for path, digest in sorted(expected.items()):
    target = ROOT / path
    if not target.is_file() or hashlib.sha256(target.read_bytes()).hexdigest() != digest:
        errors.append(path)
print(f'{len(expected) - len(errors)}/{len(expected)} rutas verificadas; {len(new)} hashes de fase 17.')
if errors:
    print('Rutas ausentes o modificadas:', *errors, sep='\n')
raise SystemExit(bool(errors))
