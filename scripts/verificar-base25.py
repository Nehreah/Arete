#!/usr/bin/env python3
"""Comprueba la instantánea recibida (fase 25); no modifica ni regenera inventarios."""
import argparse
import csv
import hashlib
import re
import sys
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = Path('docs/auditoria/fase25/BASE_RECIBIDA.tsv')

def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()

def read_manifest(path):
    with path.open(encoding='utf-8', newline='') as stream:
        reader = csv.DictReader(stream, delimiter='\t')
        if reader.fieldnames != ['ruta', 'bytes', 'sha256']:
            raise ValueError('Cabecera del inventario inválida')
        entries = {}
        for row in reader:
            name = row['ruta']
            if not name or '\\' in name or ':' in name or any(ord(c) < 32 for c in name):
                raise ValueError(f'Ruta inválida: {name!r}')
            p = PurePosixPath(name)
            if p.is_absolute() or '..' in p.parts or p.as_posix() != name or name == '.' or name in entries:
                raise ValueError(f'Ruta inválida o duplicada: {name!r}')
            if row.get(None) or not re.fullmatch(r'[0-9]+', row['bytes'] or '') or not re.fullmatch(r'[a-f0-9]{64}', row['sha256'] or ''):
                raise ValueError(f'Metadatos inválidos: {name!r}')
            entries[name] = (int(row['bytes']), row['sha256'])
        if not entries:
            raise ValueError('Inventario vacío')
        return entries

def verify(root, entries):
    root = root.resolve()
    failures = []
    for name, (size, digest) in entries.items():
        p = root / name
        if any(q.is_symlink() for q in (p, *p.parents) if q != root and q.is_relative_to(root)):
            failures.append((name, 'ENLACE_SIMBOLICO'))
            continue
        try:
            if not p.resolve().is_relative_to(root) or not p.is_file():
                failures.append((name, 'AUSENTE_O_INVALIDO'))
            elif p.stat().st_size != size or sha256(p) != digest:
                failures.append((name, 'MODIFICADO'))
        except OSError:
            failures.append((name, 'ERROR_LECTURA'))
    return failures

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT, help='Raíz del proyecto a verificar')
    args = parser.parse_args()
    try:
        entries = read_manifest(ROOT / MANIFEST)
        failures = verify(args.root, entries)
    except (OSError, ValueError, TypeError) as error:
        print(f'ERROR: {error}', file=sys.stderr)
        return 2
    for name, reason in failures:
        print(f'{reason}\t{name}')
    print(f'{len(entries)-len(failures)}/{len(entries)} rutas de la base recibida verificadas.')
    print('No se evalúan rutas añadidas después de esta instantánea; no certifica compilación.')
    return int(bool(failures))

if __name__ == '__main__':
    sys.exit(main())
