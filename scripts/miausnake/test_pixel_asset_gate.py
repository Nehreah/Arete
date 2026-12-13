"""Pruebas de regresión del control de recursos, sin modificar el proyecto."""
import shutil
import tempfile
import unittest
from pathlib import Path
from pixel_asset_gate import check_assets, MANIFEST, SPRITES, TUNNEL

ROOT = Path(__file__).resolve().parents[2]

class PixelGateTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        for path in [MANIFEST, TUNNEL] + [p.relative_to(ROOT).as_posix() for p in (ROOT / SPRITES).glob('miau_pixel_*.png')]:
            dest = self.root / path
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / path, dest)
        self.sprite = next((self.root / SPRITES).glob('miau_pixel_*.png'))

    def test_original(self):
        self.assertEqual(check_assets(self.root), [])

    def test_missing(self):
        self.sprite.unlink()
        self.assertTrue(any('ausente' in e for e in check_assets(self.root)))

    def test_mutated(self):
        with self.sprite.open('ab') as f:
            f.write(b'changed')
        self.assertTrue(any('SHA-256' in e for e in check_assets(self.root)))

    def test_unexpected_audio(self):
        (self.root / SPRITES / 'snake_music.ogg').write_bytes(b'fake')
        self.assertTrue(any('no inventariado' in e for e in check_assets(self.root)))

    def test_unexpected_sprite(self):
        shutil.copyfile(self.sprite, self.root / SPRITES / 'miau_pixel_extra.png')
        self.assertTrue(any('no inventariado' in e for e in check_assets(self.root)))

    def test_missing_manifest(self):
        (self.root / MANIFEST).unlink()
        self.assertTrue(check_assets(self.root))

    def test_invalid_path(self):
        with (self.root / MANIFEST).open('a') as f:
            f.write('0' * 64 + '  ../outside.png\n')
        self.assertTrue(check_assets(self.root))

    def test_duplicate(self):
        manifest = self.root / MANIFEST
        manifest.write_text(manifest.read_text() + manifest.read_text().splitlines()[0] + '\n')
        self.assertTrue(check_assets(self.root))

    def test_tunnel_missing(self):
        (self.root / TUNNEL).unlink()
        self.assertTrue(any('ausente' in e for e in check_assets(self.root)))

if __name__ == '__main__':
    unittest.main(verbosity=2)
