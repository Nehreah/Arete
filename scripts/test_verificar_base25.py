#!/usr/bin/env python3
import importlib.util
import tempfile
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('base25', Path(__file__).with_name('verificar-base25.py'))
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)

class BaseTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.file = self.root / 'a.txt'
        self.file.write_bytes(b'abc')
        self.digest = mod.sha256(self.file)
        self.entries = {'a.txt': (3, self.digest)}
        self.manifest = self.root / 'manifest.tsv'

    def write(self, *rows):
        self.manifest.write_text('ruta\tbytes\tsha256\n' + '\n'.join(rows) + '\n', encoding='utf-8')

    def test_ok(self):
        self.assertEqual(mod.verify(self.root, self.entries), [])

    def test_changed_same_size(self):
        self.file.write_bytes(b'abd')
        self.assertEqual(mod.verify(self.root, self.entries), [('a.txt', 'MODIFICADO')])

    def test_missing(self):
        self.file.unlink()
        self.assertEqual(mod.verify(self.root, self.entries), [('a.txt', 'AUSENTE_O_INVALIDO')])

    def test_extra_not_checked(self):
        (self.root / 'new.txt').touch()
        self.assertEqual(mod.verify(self.root, self.entries), [])

    def test_symlink(self):
        (self.root / 'link').symlink_to(self.file)
        self.assertEqual(mod.verify(self.root, {'link': (3, self.digest)}), [('link', 'ENLACE_SIMBOLICO')])

    def test_symlink_directory(self):
        (self.root / 'd').symlink_to(self.root, target_is_directory=True)
        self.assertEqual(mod.verify(self.root, {'d/a.txt': (3, self.digest)}), [('d/a.txt', 'ENLACE_SIMBOLICO')])

    def test_parse_valid(self):
        self.write(f'a.txt\t3\t{self.digest}')
        self.assertEqual(mod.read_manifest(self.manifest), self.entries)

    def test_duplicate(self):
        row = f'a.txt\t3\t{self.digest}'
        self.write(row, row)
        with self.assertRaises(ValueError): mod.read_manifest(self.manifest)

    def test_invalid_path(self):
        for path in ['../x', '/x', 'a/../x', 'a//b', './a', 'C:/x', 'a\\b']:
            with self.subTest(path=path):
                self.write(f'{path}\t3\t{self.digest}')
                with self.assertRaises(ValueError): mod.read_manifest(self.manifest)

    def test_invalid_digest(self):
        self.write('a.txt\t3\tbad')
        with self.assertRaises(ValueError): mod.read_manifest(self.manifest)

    def test_empty(self):
        self.manifest.write_text('ruta\tbytes\tsha256\n')
        with self.assertRaises(ValueError): mod.read_manifest(self.manifest)

if __name__ == '__main__': unittest.main(verbosity=2)
