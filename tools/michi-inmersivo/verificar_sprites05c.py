#!/usr/bin/env python3
"""Validación estática de los recursos de la fase 05C (requiere Pillow)."""
from pathlib import Path
from PIL import Image
import hashlib, csv
ROOT=Path(__file__).resolve().parents[2]
RES=ROOT/'app/src/main/res/drawable-nodpi'
report=ROOT/'docs/michi-inmersivo/fase05c/SPRITES.tsv'
with report.open(encoding='utf-8') as f:
    records=list(csv.DictReader(f,delimiter='\t'))
assert len(records)==len(list(RES.glob('michi_*.png')))==536
for row in records:
    path=RES/row['archivo']
    assert hashlib.sha256(path.read_bytes()).hexdigest()==row['sha256'], path
    with Image.open(path) as im:
        im.load();assert im.mode=='RGBA' and im.size==(64,64) and im.getchannel('A').getbbox(),path

def image(name):
    with Image.open(RES/(name+'.png')) as im: return im.copy()

shared=0
for stage in ('bebe','nino','adult','anciano'):
    for direction in ('north','south','east','west'):
        prefix='' if direction=='south' else direction+'_'
        eat=[image(f'michi_{stage}_eat_{prefix}{n:02}') for n in (1,2,3)]
        drink=[image(f'michi_{stage}_drink_{direction}_{n:02}') for n in (1,2,3)]
        assert len({im.tobytes() for im in eat})==3
        assert len({im.tobytes() for im in drink})==3
        pairs=sum(a.tobytes()==b.tobytes() for a,b in zip(eat,drink))
        if direction!='north': assert pairs==0
        shared+=pairs
    rest=[image(f'michi_{stage}_rest_transition_{i}') for i in (1,2,3)]
    assert len({im.tobytes() for im in rest})==3
print(f'{len(records)} sprites auditados y {16} secuencias de comida y agua comprobadas; {shared} pares de poses norte compartidas (pendiente artístico).')
