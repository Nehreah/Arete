#!/usr/bin/env python3
import unittest, hashlib, colorsys
from PIL import Image, ImageChops
from generate_atlas import RES, ROOT, PALETTES, FRAMES, build
G=ROOT/'app/src/main/java/com/renea/arete_social/gui/mapa'
class ArtChecks(unittest.TestCase):
 def setUp(self): self.atlas=Image.open(RES/'ui_michi_mapa_atlas.png').convert('RGBA')
 def frame(self,row,col): return self.atlas.crop((col*64,row*64,(col+1)*64,(row+1)*64))
 def test_atlas_shape(self): self.assertEqual(self.atlas.size,(704,1024)); self.assertEqual(len(PALETTES),16); self.assertEqual(len(FRAMES),11)
 def test_original_frames_exact(self):
  for col,name in enumerate(FRAMES): self.assertEqual(self.frame(0,col).tobytes(), Image.open(RES/f'michi_adult_{name}.png').convert('RGBA').tobytes())
 def test_transparency_and_geometry(self):
  for col in range(11):
   original=self.frame(0,col).getchannel('A').tobytes()
   for row in range(16): self.assertEqual(self.frame(row,col).getchannel('A').tobytes(),original)
 def test_palette_unique(self):
  for col in range(11): self.assertEqual(len({self.frame(row,col).tobytes() for row in range(16)}),16)
 def test_protected_colors(self):
  for col in range(11):
   original=list(self.frame(0,col).getdata())
   keep=[]
   for i,(r,g,b,a) in enumerate(original):
    h,s,v=colorsys.rgb_to_hsv(r/255,g/255,b/255)
    if not a or not (0.665<=h<=0.84 and s>=0.23 and v>=0.12): keep.append(i)
   for row in range(1,16):
    new=list(self.frame(row,col).getdata()); self.assertTrue(all(new[i]==original[i] for i in keep))
 def test_reproducible(self): self.assertEqual(self.atlas.tobytes(),build().tobytes())
 def test_render_contract(self):
  s=(G/'CapaMimisMapa.kt').read_text();p=(G/'MichiMapaPixel.kt').read_text()
  self.assertEqual(s.count('MichiMapaPixel('),5);self.assertEqual(s.count('rememberMichiMapaAtlas()'),1)
  self.assertIn('FilterQuality.None',p);self.assertIn('private val AREA_TOQUE_MIMI = 44.dp',s)
  self.assertIn('simulacion.avanzar(dt, entorno)',s);self.assertIn('simulacion.sincronizar(nuevos.map { it.id })',s)
  self.assertIn('amigoEncuentro?.takeIf { it.amigoUbicacion != null }?.amigoId',s);self.assertIn('if (amigoEncuentro != null && amigoUbicacion != null)',s)
if __name__=='__main__': unittest.main(verbosity=2)
