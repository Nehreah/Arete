#!/usr/bin/env python3
"""Validación estructural de poses; no certifica anatomía ni render Android."""
from pathlib import Path
from PIL import Image
import re
root=Path(__file__).resolve().parents[2]
p=root/'app/src/main/res/drawable-nodpi'

def components(im):
    points={(x,y) for y in range(64) for x in range(64) if im.getpixel((x,y))[3]>=128}
    sizes=[]
    while points:
        stack=[points.pop()]; n=0
        while stack:
            x,y=stack.pop(); n+=1
            for dx,dy in ((1,0),(-1,0),(0,1),(0,-1),(1,1),(1,-1),(-1,1),(-1,-1)):
                pt=x+dx,y+dy
                if pt in points: points.remove(pt); stack.append(pt)
        sizes.append(n)
    return sorted(sizes)

files=sorted(p.glob('michi_*_gesture_*.png'))
assert len(files)==80
for f in files:
    stage, direction=f.stem.split('_')[1],f.stem.split('_')[-1]
    base='mood_feliz' if '_happy_' in f.name else 'mood_cansado' if '_tired_' in f.name else 'idle'
    a=Image.open(p/f'michi_{stage}_{base}_{direction}.png'); b=Image.open(f)
    assert a.mode==b.mode=='RGBA' and a.size==b.size==(64,64),f
    assert a.tobytes()!=b.tobytes(),f
    assert a.crop((0,48,64,64)).tobytes()==b.crop((0,48,64,64)).tobytes(),f
    x,y=components(a),components(b)
    assert len(x)==len(y) and max(y)>=max(x)*.98,(f,x,y)
    if '_drowsy_' in f.name:
        assert a.getchannel('A').tobytes()==b.getchannel('A').tobytes(),f
    if '_tail_' in f.name or '_drowsy_' in f.name: assert direction!='north'
refs=set(re.findall(r'R\.drawable\.(michi_\w+_gesture_\w+)',(root/'app/src/main/java/com/renea/arete_social/gui/tamagotchi/MichiGestureSprites.kt').read_text()))
assert refs=={f.stem for f in files}
print(f'{len(files)}/80 poses RGBA: diferencias, pies, conectividad y referencias verificadas.')
