#!/usr/bin/env python3
import unittest,hashlib,json,re,xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[2];G=ROOT/'app/src/main/java/com/renea/arete_social/gui/mensajeria'
S=(G/'ChatScreen.kt').read_text();I=(G/'ItemsListaChat.kt').read_text();B=(G/'BurbujaMensaje.kt').read_text();E=(G/'BarraEntradaMensaje.kt').read_text()
class Chat(unittest.TestCase):
 def test_assets(self):
  assets=json.loads((HERE/'assets_manifest.json').read_text());self.assertEqual(len(assets),12)
  for a in assets:
   p=ROOT/a['path'];self.assertEqual(hashlib.sha256(p.read_bytes()).hexdigest(),a['sha256'])
   if p.suffix=='.png':
    with Image.open(p) as im:self.assertEqual(im.size,(112,80));self.assertEqual(im.mode,'RGBA');self.assertEqual(im.getchannel('A').getextrema(),(0,255))
   else:
    self.assertEqual(ET.parse(p).getroot().tag,'vector')
   self.assertIn('R.drawable.'+p.stem,S+I+B+E)
 def test_empty_only(self):
  for listname,asset in [('mensajesRecibidos','active'),('listaAmigos','friends'),('personasCercanas','near')]:
   self.assertRegex(S,r'if \('+listname+r'\.isEmpty\(\)\) \{(?:(?!\} else \{)[\s\S])*R.drawable.ui_chat_'+asset)
  self.assertNotIn('Agregar amigo',S)
 def test_tabs(self):
  for n,tab in enumerate(['Activos','Amigos','Cercanos']):self.assertIn('etiqueta = "'+tab+'"',I);self.assertIn('onPestanaCambia('+str(n)+')',I)
  for x in ['selectableGroup()','Role.Tab','heightIn(min = 48.dp)','ui_michi_nav_face']:self.assertIn(x,I)
 def test_security_state(self):
  for x in ['if (actual.esE2ee)','esE2ee = actual.esE2ee','alertaTofuPeerId?.let','viewModel.confiarEnNuevaIdentidad(peerId)','viewModel.descartarAlertaTofu()','audioEstado.transmitiendoVoz','audioEstado.hablantes.isNotEmpty()','audioEstado.chatAudioActivo']:self.assertIn(x,S)
  for x in ['if (esE2ee) "🔒 E2EE" else "⚠️ Sin clave"','val listo = dispositivo.usuarioId != null']:self.assertIn(x,I)
 def test_messages(self):
  for x in ['if (mensaje.esE2ee)','mensaje.estadoEntrega','PENDIENTE','ACEPTADO_POR_ENLACE','PUBLICADO','REPLICADO','ENTREGADO','SIN_CONFIRMACION','REQUIERE_ATENCION','onEliminarMensaje(mensaje)','onVerComunidad?.invoke(comId)','onVerEvento?.invoke(evId)','[CARD_COMUNIDAD:','[CARD_EVENTO:','[VOZ_PTT:','bubbleText','scheme.onPrimary']:self.assertIn(x,B)
 def test_entry_and_actions(self):
  for x in ['value = texto','onValueChange = onTextoCambia','singleLine = true','onAdjuntarClick()','onEnviarClick()','.imePadding()']:self.assertIn(x,E)
  for x in ['viewModel.enviar(txt)','if (textoNuevo.isNotBlank())','gestorLlamadas?.sintonizarCanalAudio','viewModel.reanudar()','viewModel.pausar()','onSeleccionarChat?.invoke','onSeleccionarUsuario?.invoke','DialogoConfirmarBloqueo','DialogoReportar']:self.assertIn(x,S)
if __name__=='__main__':unittest.main(verbosity=2)
