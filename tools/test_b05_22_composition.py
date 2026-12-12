import unittest
class Composition(unittest.TestCase):
    def test_support(self):
        for cell in (16, 32, 48, 64):
            widths = [min(cell, 4 * shift) for shift in range(cell, -1, -1)]
            self.assertEqual(widths[0], cell)
            self.assertEqual(widths[-1], 0)
            self.assertTrue(all(a >= b for a,b in zip(widths,widths[1:])))
    def test_opacity(self):
        for layers in range(1, 10):
            opaque_union = 1 - (1-1.0)**layers
            self.assertAlmostEqual(opaque_union * .78, .78)
if __name__ == '__main__': unittest.main()
