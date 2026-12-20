#!/usr/bin/env python3
"""Ejecuta verificaciones de base y registra resultados; no modifica datos de usuarios."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / 'docs/michi-inmersivo/fase00/BASE_SHA256.tsv'


def compare_base():
    changes = []
    count = 0
    with BASE.open(encoding='utf-8', newline='') as file:
        for row in csv.DictReader(file, delimiter='\t'):
            count += 1
            p = ROOT / row['ruta']
            if not p.is_file():
                changes.append({'ruta': row['ruta'], 'estado': 'ausente'})
            elif (p.stat().st_size != int(row['bytes']) or
                  hashlib.sha256(p.read_bytes()).hexdigest() != row['sha256']):
                changes.append({'ruta': row['ruta'], 'estado': 'modificado'})
    return {'archivos_base': count, 'diferencias': changes}


def run(name, command, reports):
    log = reports / (name + '.log')
    print(f'Ejecutando {name}...', flush=True)
    try:
        with log.open('wb') as out:
            proc = subprocess.run(command, cwd=ROOT, stdout=out,
                                  stderr=subprocess.STDOUT, check=False)
        code = proc.returncode
    except OSError as exc:
        log.write_text(str(exc) + '\n', encoding='utf-8')
        code = 127
    print(f'{name}: {"OK" if code == 0 else "NO SUPERADO"} ({code})', flush=True)
    return {'nombre': name, 'codigo': code, 'log': log.name}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--verificar-base', action='store_true',
                        help='Compara los archivos originales; usar antes de fases posteriores.')
    parser.add_argument('--sin-gradle', action='store_true',
                        help='Solo pruebas independientes; no valida compilacion Android.')
    args = parser.parse_args()
    reports = ROOT / 'build/michi-fase00'
    reports.mkdir(parents=True, exist_ok=True)
    result = {'python': sys.version.split()[0], 'java_disponible': bool(shutil.which('java')),
              'kotlinc_disponible': bool(shutil.which('kotlinc')),
              'gradle_omitido': args.sin_gradle, 'pruebas': []}
    if args.verificar_base:
        result['base'] = compare_base()
        print(f"Base: {result['base']['archivos_base']} archivos; "
              f"{len(result['base']['diferencias'])} diferencias", flush=True)
    commands = [
        ('integridad', [sys.executable, 'scripts/validar-integridad-entrega.py']),
        ('mapas', [sys.executable, 'tools/michi-inmersivo/verificar_mapas.py']),
        ('jvm', ['bash', 'tools/michi-inmersivo/verificar_jvm.sh']),
    ]
    if not args.sin_gradle:
        tasks = [':app:compileDebugKotlin', ':app:testDebugUnitTest', ':app:assembleDebug']
        gradle = (['cmd.exe', '/d', '/c', 'gradlew.bat'] if os.name == 'nt'
                  else ['bash', 'gradlew'])
        commands.append(('gradle', gradle + tasks))
    for name, command in commands:
        result['pruebas'].append(run(name, command, reports))
    errors = any(p['codigo'] != 0 for p in result['pruebas'])
    errors = errors or bool(result.get('base', {}).get('diferencias'))
    result['estado'] = ('NO_SUPERADO' if errors else
                         'PARCIAL_SIN_GRADLE' if args.sin_gradle else 'COMANDOS_SUPERADOS')
    (reports / 'resultado.json').write_text(json.dumps(result, indent=2, ensure_ascii=False)+'\n', encoding='utf-8')
    print(f"{result['estado']}: {reports / 'resultado.json'}")
    return int(errors)


if __name__ == '__main__':
    sys.exit(main())
