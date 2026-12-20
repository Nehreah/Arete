#!/usr/bin/env python3
"""Auditoría estática; no sustituye captura Android ni revisión anatómica."""
from pathlib import Path
from PIL import Image
import hashlib, json, re, csv

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'app/src/main/res/drawable-nodpi'
HANG = ROOT / 'app/src/main/assets/ahorcado/pixel'

def sha(f): return hashlib.sha256(f.read_bytes()).hexdigest()
def rgba(f, expected):
    with Image.open(f) as im:
        im.load()
        assert im.mode == 'RGBA' and im.size == expected, (f, im.mode, im.size)
        assert im.getchannel('A').getbbox(), f
        return im.copy()

def edges(im):
    return [[im.getpixel(xy(i)) for i in range(32)] for xy in
            (lambda i:(i,0),lambda i:(31,i),lambda i:(i,31),lambda i:(0,i))]

michi = sorted(RES.glob('michi_*.png')); snake = sorted(RES.glob('miau_pixel_*.png'))
records=[]
for f in michi:
    im=rgba(f,(64,64)); stage, *parts=f.stem.split('_')[1:]; direction=next((x for x in parts if x in ('north','south','east','west')), '')
    records.append([f.name,stage,'_'.join(x for x in parts if x != direction and not x.isdigit()),direction,next((x for x in parts if x.isdigit()),''),','.join(map(str,im.getchannel('A').getbbox())),sha(f)])
    if '_blink_' in f.stem:
        old=rgba(f.with_name(f.name.replace('_blink_','_idle_')),(64,64))
        assert old.getchannel('A').tobytes()==im.getchannel('A').tobytes(), f
        assert old.tobytes()!=im.tobytes(), f
for f in snake: rgba(f,(32,32))
ref=edges(rgba(RES/'miau_pixel_body_ew.png',(32,32)))[3]
links=0
for f in snake:
    if not re.search(r'_(body|head|tail)_',f.stem):continue
    for edge in edges(rgba(f,(32,32))):
        if sum(px[3]>127 for px in edge)>20:
            assert edge==ref, f
            links+=1
faces=sorted(HANG.glob('face_*.png'))
assert len(faces)==6
for f in faces:rgba(f,(32,32))
manifest=json.loads((HANG/'manifest.json').read_text())['assets']
for name,entry in manifest.items():
    assert sha(HANG/(name+'.png'))==entry['sha256'], name
all_names={f.stem for f in michi+snake}
refs=set()
for f in (ROOT/'app/src/main/java').rglob('*.kt'):
    refs.update(re.findall(r'R\.drawable\.((?:michi_|miau_pixel_)\w+)',f.read_text(encoding='utf-8')))
assert refs<=all_names, sorted(refs-all_names)
report=ROOT/'docs/michi-inmersivo/fase05a/SPRITES.tsv'
report.parent.mkdir(parents=True,exist_ok=True)
with report.open('w',encoding='utf-8',newline='') as fp:
    writer=csv.writer(fp,delimiter='\t',lineterminator='\n');writer.writerow(['archivo','etapa','accion','direccion','frame','bbox_alpha','sha256']);writer.writerows(records)
print(f'{len(michi)} sprites Michi RGBA 64x64; {len(snake)} sprites Bug Eater RGBA 32x32; {links} conectores RGBA idénticos; {len(faces)} retratos Hangman; {len(refs)} referencias Kotlin resueltas por nombre.')
print(f'{sum("_blink_" in f.name for f in michi)} parpadeos con silueta alpha preservada; manifiesto Hangman verificado.')
