"""Static asset validation; requires Pillow, not Android SDK."""
import unittest,json,hashlib,re
from pathlib import Path
from PIL import Image
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
RES=ROOT/'app/src/main/res/drawable-nodpi'
MAN=json.loads((HERE/'assets_manifest.json').read_text())

def luminance(h):
    rgb=[int(h[i:i+2],16)/255 for i in (0,2,4)]
    return sum(k*(x/12.92 if x<=.04045 else ((x+.055)/1.055)**2.4) for x,k in zip(rgb,(.2126,.7152,.0722)))
def ratio(a,b):
    a,b=sorted((luminance(a),luminance(b)));return (b+.05)/(a+.05)
class Art(unittest.TestCase):
    def test_manifest_hashes(self):
        for e in MAN:
            p=ROOT/e['path']; self.assertEqual(hashlib.sha256(p.read_bytes()).hexdigest(),e['sha256'])
    def test_scene_dimensions(self):
        for e in MAN[:4]:
            with Image.open(ROOT/e['path']) as im: self.assertEqual(im.size,(640,360));self.assertEqual(im.mode,'RGB')
    def test_sprite_transparency(self):
        for e in MAN[4:]:
            with Image.open(ROOT/e['path']) as im: self.assertEqual(im.size,(64,64));self.assertEqual(im.convert('RGBA').getchannel('A').getextrema(),(0,255))
    def test_no_smoothing_in_assets(self):
        for e in MAN[:4]:
            with Image.open(ROOT/e['path']) as im: self.assertEqual(im.tobytes(),im.resize((320,180),Image.Resampling.NEAREST).resize((640,360),Image.Resampling.NEAREST).tobytes())
    def test_unique_scenes(self): self.assertEqual(len(set(e['sha256'] for e in MAN[:4])),4)
    def test_text_contrast(self):
        for a,b in [('29154F','F6F0FC'),('29154F','FFFAFF'),('FFFFFF','6D28D9'),('29154F','DEC3FA'),('F0E7FA','171129'),('F0E7FA','281D40'),('171129','C3A1FF'),('F0E7FA','54347D')]:
            self.assertGreaterEqual(ratio(a,b),4.5,(a,b))
    def test_pilot_embeds_art(self): self.assertGreaterEqual((HERE/'piloto.html').read_text().count('data:image/png;base64,'),10)
    def test_small_assets(self): self.assertLess(sum((ROOT/e['path']).stat().st_size for e in MAN[:4]),100_000)
if __name__=='__main__':unittest.main(verbosity=2)
