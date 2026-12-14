import unittest
from verificar_integridad import compare

class IntegrityTest(unittest.TestCase):
    def test_unchanged(self):
        self.assertEqual(compare({'a':'1'}, {'a':'1','doc':'2'}, ['doc']), ([],[],['doc'],[],[]))
    def test_modification(self):
        self.assertEqual(compare({'a':'1'}, {'a':'2'}, [])[1], ['a'])
    def test_deletion(self):
        self.assertEqual(compare({'a':'1'}, {}, [])[0], ['a'])
    def test_unauthorized_addition(self):
        self.assertEqual(compare({'a':'1'}, {'a':'1','b':'2'}, [])[3], ['b'])
    def test_missing_document(self):
        self.assertEqual(compare({'a':'1'}, {'a':'1'}, ['doc'])[4], ['doc'])

if __name__ == '__main__':
    unittest.main()
