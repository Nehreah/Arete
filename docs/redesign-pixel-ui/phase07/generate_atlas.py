#!/usr/bin/env python3
"""Atlas de mapa derivado exclusivamente de los sprites adultos del repositorio. Requiere Pillow."""
from pathlib import Path
import colorsys
from PIL import Image
ROOT=Path(__file__).resolve().parents[3]
RES=ROOT/'app/src/main/res/drawable-nodpi'
# Nombre, color de referencia de pelaje. Fila 0 es el Michi original sin alteración.
PALETTES=[('Amatista',None),('Zafiro','376CC9'),('Esmeralda','319564'),('Coral','D55850'),('Ámbar','E2A73E'),('Obsidiana','454B58'),('Perla','C5C8CB'),('Turquesa','279DAA'),('Rosa','D76CA5'),('Índigo','40419C'),('Cobre','A65D36'),('Lavanda','B78DDF'),('Oliva','7F8D32'),('Ciruela','883F80'),('Menta','85CEB0'),('Arena','C8A57A')]
FRAMES=['idle_south','idle_east',*[f'walk_east_{i:02}' for i in range(4)],'idle_west',*[f'walk_west_{i:02}' for i in range(4)]]
def recolor(pixel,hexcolor):
    r,g,b,a=pixel
    if not a or hexcolor is None: return pixel
    h,s,v=colorsys.rgb_to_hsv(r/255,g/255,b/255)
    # Cambia únicamente el rango violeta del pelaje; excluye contorno oscuro,
    # brillos casi blancos, cian de circuitos/ojos y rosa de orejas.
    if not (0.665 <= h <= 0.84 and s>=0.23 and v>=0.12): return pixel
    rr,gg,bb=(int(hexcolor[i:i+2],16)/255 for i in (0,2,4))
    th,ts,tv=colorsys.rgb_to_hsv(rr,gg,bb)
    # Preserva la relación de luces y sombras y el antialiasing original.
    nv=min(1.0,v*(tv/0.66)**0.78)
    ns=min(1.0,s*(ts/0.58))
    if ts<0.18: ns=ts*(s/0.58)
    return (*[round(c*255) for c in colorsys.hsv_to_rgb(th,ns,nv)],a)
def build():
    out=Image.new('RGBA',(64*len(FRAMES),64*len(PALETTES)))
    for row,(_,color) in enumerate(PALETTES):
        for col,name in enumerate(FRAMES):
            frame=Image.open(RES/f'michi_adult_{name}.png').convert('RGBA')
            assert frame.size==(64,64)
            frame.putdata([recolor(p,color) for p in frame.getdata()])
            out.paste(frame,(col*64,row*64))
    return out
if __name__=='__main__':
    build().save(RES/'ui_michi_mapa_atlas.png',optimize=True)
