"""Contrato de integridad de los assets Bug Eater incorporados a Areté.
No certifica licencias, calidad visual ni ejecución en Android.
"""
from pathlib import Path, PurePosixPath
import hashlib
import re
import struct

EXT = {'png', 'webp', 'jpg', 'jpeg', 'gif', 'svg', 'ogg', 'mp3', 'wav', 'm4a', 'flac', 'mid', 'aac', 'ttf', 'otf', 'woff', 'woff2'}
SPRITES = 'app/src/main/res/drawable-nodpi/'
TUNNEL = 'app/src/main/assets/michi/habitats/props/snake_tunnel.png'
MANIFEST = 'scripts/miausnake/pixel_assets.sha256'


def check_assets(root):
    root = Path(root)
    errors = []
    expected = {}
    try:
        for line in (root / MANIFEST).read_text(encoding='utf-8').splitlines():
            if not line.strip():
                continue
            digest, path = line.split('  ', 1)
            if not re.fullmatch(r'[0-9a-f]{64}', digest) or path in expected:
                raise ValueError('hash inválido o ruta duplicada')
            if not (path == TUNNEL or re.fullmatch(re.escape(SPRITES) + r'miau_pixel_[a-z0-9_]+\.png', path)):
                raise ValueError('ruta no admitida: ' + path)
            expected[path] = digest
    except (OSError, ValueError) as exc:
        return ['Manifiesto ilegible: ' + str(exc)]
    if len(expected) != 70 or TUNNEL not in expected:
        errors.append('Se esperan 69 sprites y un túnel; revisar el contrato si cambia el conjunto.')
    found = set()
    for f in (root / 'app/src').rglob('*'):
        if not f.is_file() or f.suffix.lower().lstrip('.') not in EXT:
            continue
        path = f.relative_to(root).as_posix()
        if not ({'res', 'assets'} & set(PurePosixPath(path).parts[:-1])):
            continue
        if re.search(r'miau|snake', f.name, re.I):
            found.add(path)
    errors.extend('Recurso no inventariado: ' + p for p in sorted(found - expected.keys()))
    errors.extend('Recurso ausente: ' + p for p in sorted(expected.keys() - found))
    for path in sorted(found & expected.keys()):
        f = root / path
        try:
            if f.is_symlink() or not f.resolve().is_relative_to(root.resolve()):
                raise ValueError('ruta enlazada o externa')
            data = f.read_bytes()
            if hashlib.sha256(data).hexdigest() != expected[path]:
                errors.append('SHA-256 distinto: ' + path)
            if len(data) < 33 or data[:8] != b'\x89PNG\r\n\x1a\n' or data[8:16] != b'\x00\x00\x00\rIHDR':
                raise ValueError('cabecera PNG inválida')
            width, height, depth, color = struct.unpack('>IIBB', data[16:26])
            if path != TUNNEL and (width, height, depth, color) != (64, 64, 8, 6):
                raise ValueError('sprite debe ser RGBA 64x64 de 8 bits')
        except (OSError, ValueError) as exc:
            errors.append(path + ': ' + str(exc))
    return errors
