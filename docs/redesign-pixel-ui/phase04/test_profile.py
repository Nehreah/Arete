#!/usr/bin/env python3
import unittest,json,hashlib,re
from pathlib import Path
from PIL import Image
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
G=ROOT/'app/src/main/java/com/renea/arete_social/gui'
P=G/'auth/perfil'
class Profile(unittest.TestCase):
 def test_asset_integrity(self):
  assets=json.loads((HERE/'assets_manifest.json').read_text());self.assertEqual(len(assets),6)
  for e in assets:
   p=ROOT/e['path']; self.assertEqual(hashlib.sha256(p.read_bytes()).hexdigest(),e['sha256'])
   with Image.open(p) as im: self.assertEqual(im.size,(64,64));self.assertEqual(im.mode,'RGBA');self.assertEqual(im.getchannel('A').getextrema(),(0,255))
 def test_default_cover(self):
  for name in ['CabeceraSocialPerfil.kt','PerfilPublicoScreen.kt']:
   s=(P/name).read_text();self.assertIn('PortadaAmbientalPerfil(Modifier.fillMaxSize())',s);self.assertIn('AsyncImage(',s)
  s=(P/'PortadaAmbientalPerfil.kt').read_text();self.assertIn('AmbienteAssets.bannerPerfil(LocalCicloDia.current)',s);self.assertIn('PixelUiArt.michiOriginal',s)
 def test_privacy(self):
  s=(P/'PerfilPublicoScreen.kt').read_text();self.assertIn('if (actual.estaBloqueado)',s);self.assertIn('if (!actual.contenidoVisible)',s);self.assertIn('BloqueBluetooth(',s)
  s=(P/'CartasPerfilPublico.kt').read_text();self.assertIn('val puedeEscribir = !perfilPrivado || esAmigo',s)
 def test_empty_state_calls(self):
  for f in [P/'PerfilScreen.kt',P/'PerfilPublicoScreen.kt',G/'cartas/CartasContenido.kt',P/'CartasPerfilPublico.kt',G/'libreria/LibreriaContenido.kt']:
   s=f.read_text();self.assertIn('AreteIllustratedEmptyState(',s);self.assertNotIn('subtitle =',s)
 def test_tabs(self):
  s=(P/'TacticalPerfilComponents.kt').read_text();self.assertIn('.selectable(selected = selected, role = Role.Tab)',s);self.assertIn('onPestanaCambia(index)',s)
 def test_friend_actions(self):
  s=(P/'TarjetasSocialPerfil.kt').read_text()
  for callback in ['onAbrirChat()', 'onIniciarVideollamada()', 'onEliminar()', 'onAceptar()', 'onRechazar()', 'onVerPerfil()']: self.assertIn(callback,s)
if __name__=='__main__':unittest.main(verbosity=2)
