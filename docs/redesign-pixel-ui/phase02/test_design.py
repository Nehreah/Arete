#!/usr/bin/env python3
"""Static checks based on actual Kotlin tokens. Not a Compose/device test."""
import re, unittest, json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[3]
THEME=ROOT/'app/src/main/java/com/renea/arete_social/gui/theme'
TOK=(THEME/'PixelUiArt.kt').read_text()
colors=dict(re.findall(r'val (\w+) = Color\(0xFF([0-9A-Fa-f]{6})\)',TOK)); colors['LightOnPrimary']='FFFFFF'
def lum(h):
    rgb=[int(h[i:i+2],16)/255 for i in (0,2,4)]
    return sum(k*(x/12.92 if x<=.04045 else ((x+.055)/1.055)**2.4) for x,k in zip(rgb,(.2126,.7152,.0722)))
def ratio(a,b):
    a,b=sorted([lum(a),lum(b)]);return (b+.05)/(a+.05)
class Design(unittest.TestCase):
    def test_contrast(self):
        for t in ['Light','Dark']:
            for a,b in [('Text','Background'),('Text','Surface'),('Muted','Surface'),('Muted','SurfaceVariant'),('OnPrimary','Primary'),('Text','Selection'),('Primary','Selection'),('Muted','Selection'),('Primary','Surface'),('Primary','Background'),('OnPrimary','Strong')]:
                r=ratio(colors[t+a],colors[t+b]); print(f'{t}: {a}/{b} {r:.2f}:1'); self.assertGreaterEqual(r,4.5,(t,a,b,r))
            self.assertGreaterEqual(ratio(colors[t+'Outline'],colors[t+'Surface']),3)
    def test_theme_connections(self):
        s=(THEME/'Theme.kt').read_text()
        for t in ['Light','Dark']:
            for role,token in [('primaryContainer','Selection'),('secondary','Selection'),('onSecondary','OnSelection'),('surfaceVariant','SurfaceVariant'),('outlineVariant','OutlineVariant')]:
                self.assertRegex(s,rf'{role}\s*= PixelUiTokens\.{t}{token}\b')
        self.assertIn('shapes = AreteShapes',s);self.assertIn('LocalCicloDia provides cicloDiaState.value',s)
    def test_semantic_colors(self):
        s=(THEME/'Color.kt').read_text()
        for n,h in [('AntiredVerde','2E7D32'),('AntiredAmbar','F9A825'),('AntiredRojo','C62828'),('AntiredDarkError','FFB4AB'),('AntiredLightError','B3261E'),('AntiredOnlineDot','FF646E'),('PinAvistamientoColor','F2A649'),('PinEventoColor','7C6FD9'),('AntiredGreenAccent','FF646E')]:
            self.assertRegex(s,rf'val {n}\s*= Color\(0xFF{h}\)')
    def test_input_semantics(self):
        a=(THEME/'RadarComponents.kt').read_text();b=(THEME/'ComponentesSociales.kt').read_text()
        self.assertIn('touchMinimum: Dp = 48.dp',(THEME/'Dimens.kt').read_text())
        self.assertIn('selectable(selected = seleccionado',a);self.assertIn('selectable(selected = activa',b);self.assertIn('selectableGroup()',b)
        self.assertIn('enabled = habilitado',a);self.assertIn('enabled = habilitado',b)
        self.assertIn('onValueChange = onValorCambia',a)
    def test_decorative_rendering(self):
        a=(THEME/'AreteDecorations.kt').read_text()
        self.assertIn('drawWithContent',a);self.assertIn('drawContent()',a);self.assertNotIn('pointerInput',a);self.assertIn('FilterQuality.None',TOK)
    def test_previews(self):
        a=(THEME/'AreteDesignPreviews.kt').read_text(); self.assertEqual(a.count('@Preview('),4);self.assertEqual(a.count('fontScale = 2f'),2)
        self.assertNotIn('GestorSesionLocal',a)
if __name__=='__main__':unittest.main(verbosity=2)
