"""Auditoría estática de mapas y PNG sin dependencias externas (no sustituye Android)."""
from pathlib import Path
from collections import deque
import json, struct, zlib

root = Path(__file__).resolve().parents[2] / 'app/src/main/assets/michi/habitats'
data = json.loads((root / 'maps.json').read_text())
lib, maps = data['propLibrary'], data['maps']
required = {'bowl','sun_food','snake_tunnel','fountain','terminal','scratch','bed','medical_station'}
checked = set()
def png(path):
    if path not in checked:
        b=path.read_bytes(); assert b[:8]==b'\x89PNG\r\n\x1a\n', path
        pos=8; end=False
        while pos<len(b):
            n=struct.unpack_from('>I',b,pos)[0]; chunk=b[pos+4:pos+8+n]
            assert len(chunk)==n+4 and zlib.crc32(chunk)==struct.unpack_from('>I',b,pos+8+n)[0], path
            pos+=n+12
            if chunk[:4]==b'IEND': end=True; break
        assert end and pos==len(b), path
        checked.add(path)
    return struct.unpack_from('>II',path.read_bytes(),16)
aw,ah=png(root/'atlas.png'); tile=data['tileSize']; cols=data['columns']; count=data['tileCount']
assert aw>=cols*tile and ah>=((count+cols-1)//cols)*tile
cells=contacts=portals=objects=0
for name,m in maps.items():
    w,h=m['width'],m['height']
    assert len(m['tiles'])==len(m['collision'])==h
    assert all(len(row)==w and all(0<=v<count for v in row) for row in m['tiles'])
    assert all(len(row)==w and all(v in (0,1) for v in row) for row in m['collision'])
    blocked={(x,y) for y,row in enumerate(m['collision']) for x,v in enumerate(row) if v}
    footprints=set(); props={}
    for p in m['props']:
        id,x,y=p['id'],p['x'],p['y']; spec=lib[id]; width=spec.get('footprintWidth',2)
        fp={(i,y) for i in range(x,x+width)}
        assert not fp&footprints and all(0<=a<w and 0<=b<h for a,b in fp),(name,p)
        footprints|=fp; props[id]=p
        sizes={png(root/'props'/f'{id}{"_"+str(i) if i else ""}.png') for i in range(spec['frames'])}
        assert len(sizes)==1,(name,id,sizes)
    for a in m['architecture']:
        assert a['id'] in data['architectureLibrary']; x,y=a['x'],a['y']; assert 0<=x<w-1 and 0<=y<h
        blocked.update(((x,y),(x+1,y))); png(root/'architecture'/f"{a['id']}.png")
    free={(x,y) for y in range(h) for x in range(w)}-blocked-footprints
    spawn=next(iter(free)); seen={spawn}; q=deque([spawn])
    while q:
        x,y=q.popleft()
        for n in ((x+1,y),(x-1,y),(x,y+1),(x,y-1)):
            if n in free and n not in seen: seen.add(n); q.append(n)
    assert seen==free and required<=props.keys(),name
    for p in m['portals']:
        assert (p['x'],p['y']) in seen and p['target'] in maps and any(a['target']==name for a in maps[p['target']]['portals']), (name,p)
    for id in required:
        p=props[id]; x,y=p['x'],p['y']; width=lib[id]['footprintWidth']
        points={(i,y+1) for i in range(x,x+width)}
        if id not in ('terminal','bed','medical_station'):
            points|={(i,y-1) for i in range(x,x+width)}|{(x-1,y),(x+width,y)}
        reachable=points&seen; assert reachable,(name,id)
        if id=='scratch': assert len(reachable)==4,(name,id)
        contacts+=len(reachable)
    cells+=len(seen); portals+=len(m['portals']); objects+=len(required)
    print(f'{name}: {len(seen)} casillas, {len(required)} cuidados')
print(f'{len(maps)} mapas, {objects} cuidados, {cells} casillas, {contacts} contactos, {portals} portales, {len(checked)} PNG comprobados')
