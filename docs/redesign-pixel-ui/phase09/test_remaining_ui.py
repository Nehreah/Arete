#!/usr/bin/env python3
import unittest
from pathlib import Path
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
J=ROOT/'app/src/main/java/com/renea/arete_social'
def source(path): return (J/path).read_text()
class RemainingUi(unittest.TestCase):
 def test_dock(self):
  s=source('gui/tamagotchi/MichiImmersiveScene.kt'); dock=s[s.index('        Surface(\n            modifier = Modifier.align(Alignment.BottomCenter)'):s.index('        if (visibleProposal != null)')]
  for text in ['Cuidados de Michi','Text(status','enabled = free && awake','enabled = free && feed','enabled = free && analyze','onClick = vm::reboot','onSnake()','onHangman()','WindowInsetsSides.Bottom']:
   self.assertIn(text,dock)
  self.assertNotIn('vm::heal',dock);self.assertNotIn('vm::toggleSleep',dock)
 def test_care_authority(self):
  s=source('gui/tamagotchi/MichiImmersiveScene.kt');self.assertIn('val confirmed = vm.confirmHabitatCare(ticket)',s);self.assertIn('createCareTicket = { kind, room -> HabitatCareTicket.create(pet, kind, room) }',s)
  s=source('gui/tamagotchi/PetScreen.kt');self.assertIn('DockCuidados(',s)
  for cb in ['onClick = onComer','onClick = vm::play','onClick = onAnalizar','onClick = vm::toggleSleep','onClick = vm::heal']:self.assertIn(cb,s)
 def test_games(self):
  s=source('feature/miausnake/ui/play/SnakeWidgets.kt');self.assertIn('palette === GamePalette.HighContrast',s);self.assertIn('.then(clickModifier)',s)
  self.assertIn('.pixelCorners(',source('feature/ahorcado/ui/Widgets.kt'))
 def test_auth_art(self):
  for f in ['LoginScreen','RegistroScreen','BienvenidaScreen']:self.assertIn('AreteAuthArt()',source('gui/auth/'+f+'.kt'))
  s=source('gui/auth/AreteAuthArt.kt');self.assertIn('PixelUiArt.michiOriginal',s);self.assertNotIn('clickable',s)
 def test_auth_gates(self):
  self.assertIn('onClick = { mostrarDialogoInvitadoEula = true }',source('gui/auth/LoginScreen.kt'))
  self.assertIn('aceptoTerminos',source('gui/auth/RegistroScreen.kt'))
  self.assertIn('alias.trim().isNotBlank() && esMayor18Aceptado && !procesando',source('gui/auth/BienvenidaScreen.kt'))
 def test_places_calls(self):
  s=source('gui/lugar/LugarDetalleScreen.kt');self.assertIn('onAbrirChat(actual.lugar.chatId)',s);self.assertIn('onCrearEventoAqui(actual.lugar.id)',s)
  self.assertIn('RadarCard(',source('gui/lugar/nuevo/CrearLugarScreen.kt'))
  s=source('gui/llamadas/LlamadaVideoScreen.kt');self.assertIn('AUDIO 1-A-1 CIFRADO',s);self.assertIn('ENLACE ACTIVO',s)
if __name__=='__main__':unittest.main(verbosity=2)
