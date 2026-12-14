#!/usr/bin/env python3
"""Static source contracts; not an Android UI or runtime test."""
import re, unittest
from pathlib import Path
from PIL import Image
ROOT=Path(__file__).resolve().parents[3]
G=ROOT/'app/src/main/java/com/renea/arete_social/gui'
N=(G/'navigation/AreteBottomBar.kt').read_text()
M=(G/'mapa/MapaScreen.kt').read_text()
C=(G/'mapa/ContenidoRadar.kt').read_text()
A=(G/'navigation/AccesoMichiMapa.kt').read_text()
class Nav(unittest.TestCase):
    def test_internal_order(self):
        e=N.split('enum class TabNavegacion',1)[1].split('}',1)[0]
        self.assertEqual(re.findall(r'^\s*(\w+)\("',e,re.M),['PERFIL','MASCOTA','MAPA','COMUNIDAD','CHAT'])
        self.assertIn('rememberPagerState(initialPage = TabNavegacion.MAPA.ordinal) { 5 }',M)
        self.assertIn('when (TabNavegacion.values()[pagina])',M)
        self.assertIn('userScrollEnabled = false',M)
    def test_visible_order(self):
        v=N.split('internal val TabsPrincipales = listOf(',1)[1].split(')',1)[0]
        self.assertEqual(re.findall(r'TabNavegacion\.(\w+)',v),['PERFIL','MAPA','COMUNIDAD','CHAT'])
        self.assertIn('TabsPrincipales.forEach',N)
    def test_click_contract(self):
        self.assertIn('onIrMichi = { navegar(TabNavegacion.MASCOTA) }',M)
        self.assertIn('onClick = onIrMichi',C)
        self.assertIn('onClick = onClick',A)
        self.assertNotIn('onIrMiPerfil',C+M)
        self.assertIn('onAtras = { navegar(TabNavegacion.MAPA) }',M)
    def test_existing_controls_and_privacy(self):
        for s in ['BarraControlesCamara(', 'BotonCrearEvento(', 'AccesosMapaApilados(', 'permitirTeselasEnLinea', 'Visibilidad.INVISIBLE', 'onCancelarSeleccionEvento', 'AtribucionMapa(']:
            self.assertIn(s,C)
        for s in ['MichiOrientationPolicy.resolve(', 'if (!michiInmersivo || secondaryOpen) AreteBottomBar(', 'onEstadoCambiado = { texto, vence ->','gestorLlamadas.transmitirEstadoMascota', 'chatVisibleActual', 'historial.volver()']:
            self.assertIn(s,M)
    def test_a11y_and_tokens(self):
        for s in ['.selectableGroup()', 'Role.Tab', 'selected = seleccionado', 'scheme.primaryContainer', 'scheme.onPrimaryContainer', 'scheme.onSurface', 'heightIn(min = 56.dp)']:
            self.assertIn(s,N)
        self.assertIn('onClickLabel = "Abrir Michi"',A)
        self.assertIn('Role.Button',A)
        self.assertIn('widthIn(min = 64.dp)',A)
        self.assertLess(A.index('PixelArtImage('),A.index('Text("Aréte"'))
        self.assertLess(A.index('Text("Aréte"'),A.index('Text("ALPHA"'))
    def test_exact_sprite_crop(self):
        r=ROOT/'app/src/main/res/drawable-nodpi'
        src=Image.open(r/'michi_adult_idle_south.png').convert('RGBA')
        target=Image.open(r/'ui_michi_nav_face.png').convert('RGBA')
        expected=Image.new('RGBA',(36,36));expected.paste(src.crop((15,12,48,39)),(1,4))
        self.assertEqual(target.size,expected.size)
        self.assertEqual(target.tobytes(),expected.tobytes())
        self.assertEqual(target.getchannel('A').getextrema(),(0,255))
        self.assertIn('R.drawable.ui_michi_nav_face',A)
if __name__=='__main__':unittest.main(verbosity=2)
