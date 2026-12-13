#!/usr/bin/env python3
"""Requiere ffprobe y ffmpeg; comprueba formato, límites y referencias."""
from pathlib import Path
import json, re, subprocess, array, math
root=Path(__file__).resolve().parents[2]
raw=root/'app/src/main/res/raw'
source=(root/'app/src/main/java/com/renea/arete_social/gui/tamagotchi/MichiHabitatAudio.kt').read_text()
refs=set(re.findall(r'R\.raw\.(michi_[a-z_]+)',source))
files={p.stem:p for p in raw.glob('michi_*.ogg')}
assert len(refs)==18 and refs==set(files)
for name,p in sorted(files.items()):
    data=json.loads(subprocess.check_output(['ffprobe','-v','error','-show_streams','-show_format','-of','json',str(p)]))
    s=data['streams'][0]; duration=float(data['format']['duration'])
    assert len(data['streams'])==1 and s['codec_name']=='vorbis' and int(s['sample_rate'])==22050 and s['channels']==1
    assert (5.9<=duration<=6.1 if '_amb_' in name else .05<=duration<=.30)
    pcm=array.array('h'); pcm.frombytes(subprocess.check_output(['ffmpeg','-v','error','-i',str(p),'-f','s16le','-']))
    assert len(pcm)>0 and len(pcm)*2<1_000_000
    peak=max(abs(x) for x in pcm)/32768
    assert .01<peak<.8
    assert abs(pcm[0]-pcm[-1])/32768 < .15
    print(f'{name}: {duration:.3f}s, {p.stat().st_size} B, pico {peak:.3f}')
assert sum(p.stat().st_size for p in files.values()) < 500_000
print(f'18/18 recursos Ogg Vorbis válidos, {sum(p.stat().st_size for p in files.values())} bytes')
