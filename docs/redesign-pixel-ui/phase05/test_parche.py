#!/usr/bin/env python3
import unittest,json,hashlib
from pathlib import Path
from PIL import Image
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
G=ROOT/'app/src/main/java/com/renea/arete_social/gui/comunidad'
S=(G/'ComunidadesScreen.kt').read_text();H=(G/'ComunidadComponents.kt').read_text();M=(G/'MuralesScreen.kt').read_text()
class Parche(unittest.TestCase):
 def test_assets(self):
  a=json.loads((HERE/'assets_manifest.json').read_text());self.assertEqual(len(a),7);self.assertEqual(len({e['sha256'] for e in a}),7)
  for e in a:
   p=ROOT/e['path'];self.assertEqual(hashlib.sha256(p.read_bytes()).hexdigest(),e['sha256'])
   with Image.open(p) as im:self.assertEqual(im.size,(96,72));self.assertEqual(im.mode,'RGBA');self.assertEqual(im.getchannel('A').getextrema(),(0,255))
 def test_header(self):
  for x in ['AmbienteAssets.plazoletaComunidad(cicloActual)','PixelUiArt.michiBack','selectableGroup()','Role.Tab','onPestanaSeleccionada(index)','onClick = onAtras','listOf("Comunidades", "Eventos", "Salas", "Murales")']:self.assertIn(x,H)
 def test_community(self):
  for x in ['if (comunidades.isEmpty())','onAction = onCrearComunidad','CommunityChipRow(','onComunidadSeleccionada = onComunidadSeleccionada']:self.assertIn(x,S)
 def test_events(self):
  for x in ['contenedor.repositorioEventos.listarMisEventos(usuarioId)','else if (misEventos.isEmpty())','items(misEventos, key = { it.id })','onVerEvento?.invoke(evento.id)','onSeleccionarChat(evento.chatId,']:self.assertIn(x,S)
 def test_rooms(self):
  for x in ['chatGeneral?.chatId ?: ID_CHAT_GENERAL','salaRegionalActual?.let','if (salasComunidades.isEmpty())','if (salasLugaresZona.isNotEmpty())','onSeleccionarChat(sala.chatId, sala.nombre)']:self.assertIn(x,S)
 def test_murals(self):
  for x in ['comunidades = misComunidades','com.id in idsConSala','resolver?.mismoUsuario(com.liderId, usuarioId) == true']:self.assertIn(x,S)
  for x in ['repositorio.publicarFoto(','repositorio.publicarTexto(','repositorioModeracion.enviarReporte(','selectorFoto.launch("image/*")','lanzarCamara()','if (!cargando && publicaciones.isEmpty())']:self.assertIn(x,M)
if __name__=='__main__':unittest.main(verbosity=2)
