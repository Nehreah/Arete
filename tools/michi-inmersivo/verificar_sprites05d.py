#!/usr/bin/env python3
from pathlib import Path
from PIL import Image
import re
root=Path(__file__).resolve().parents[2]
r=root/'app/src/main/res/drawable-nodpi'
def load(name):
    with Image.open(r/(name+'.png')) as im:
        im.load(); assert im.mode=='RGBA' and im.size==(64,64) and im.getchannel('A').getbbox(), name
        return im.copy()
frames=[load(f'michi_huevo_hatch_{i:02}') for i in range(7)]
assert frames[0].tobytes()==load('michi_huevo_idle_03').tobytes()
assert frames[-1].tobytes()==load('michi_bebe_idle_south').tobytes()
assert len({im.tobytes() for im in frames})==7
for s in ('bebe','nino','adult','anciano'):
    for direction in ('east','west'):
        prefix=f'michi_{s}_scratch_{direction}_'
        idle=load(prefix+'00'); near=load(prefix+'02'); far=[load(prefix+f'{i:02}') for i in (3,4)]
        assert len({a.tobytes() for a in [idle,near,*far]})==4
        for im in far:
            # No changes to opaque original silhouette; local additions behind the forelimb only.
            for y in range(64):
                for x in range(64):
                    a,b=idle.getpixel((x,y)),im.getpixel((x,y))
                    if a[3]==255: assert a==b,(s,direction,x,y)
                    if a!=b: assert y>=38,(s,direction,x,y)
            body={(x,y) for x in range(64) for y in range(64) if idle.getpixel((x,y))[3]}
            added={(x,y) for x in range(64) for y in range(64) if im.getpixel((x,y))[3] and (x,y) not in body}
            seen=set(body); queue=list(body)
            while queue:
                x,y=queue.pop()
                for dx in (-1,0,1):
                    for dy in (-1,0,1):
                        pos=(x+dx,y+dy)
                        if pos in added and pos not in seen:
                            seen.add(pos); queue.append(pos)
            assert added and added <= seen,(s,direction,'pata desconectada')
files=list(r.glob('michi_*.png'))
for f in files:load(f.stem)
code=root/'app/src/main/java/com/renea/arete_social/gui/tamagotchi/PetScreen.kt'
assert len(set(re.findall(r'R\.drawable\.(michi_huevo_hatch_\d\d)',code.read_text())))==7
print(f'{len(files)} PNG Michi válidos; 7 fotogramas únicos de eclosión; 16 poses de rascado lateral; 7 referencias de eclosión resueltas')
