#!/usr/bin/env python3
"""Sonidos originales, síntesis procedural; requiere Python, numpy y ffmpeg."""
from pathlib import Path
import tempfile, subprocess, wave
import numpy as np
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT/'app/src/main/res/raw'
OUT.mkdir(parents=True, exist_ok=True)
SR = 22050
rng = np.random.default_rng(2301)
rooms = {'sanctuary': (70, 180, 560), 'lounge': (45, 115, 350), 'arcade': (98, 250, 880),
         'laboratory': (60, 145, 760), 'studio': (55, 200, 480)}
def write(name, x):
    x = np.asarray(x, dtype=float)
    assert np.isfinite(x).all() and np.max(np.abs(x)) < .8
    with tempfile.TemporaryDirectory() as d:
        p=Path(d)/'source.wav'
        with wave.open(str(p),'wb') as w:
            w.setparams((1,2,SR,0,'NONE','not compressed'))
            w.writeframes((x*32767).astype('<i2').tobytes())
        subprocess.run(['ffmpeg','-hide_banner','-loglevel','error','-y','-i',str(p),'-map_metadata','-1','-c:a','libvorbis','-q:a','3',str(OUT/(name+'.ogg'))],check=True)
def ambience(room, vals, night):
    n=SR*6; t=np.arange(n)/SR; f=np.fft.rfftfreq(n,1/SR)
    low, mid, high=vals
    # Circular spectral shaping avoids a discontinuity at the loop seam.
    spectrum=np.fft.rfft(rng.standard_normal(n))
    band=np.exp(-.5*((f-mid)/(mid*.7))**2) + .12*np.exp(-.5*((f-high)/(high*.5))**2)
    band[0]=0
    noise=np.fft.irfft(spectrum*band,n=n); noise/=max(np.std(noise),1e-9)
    tone=np.sin(2*np.pi*low*t)+.27*np.sin(2*np.pi*low*2*t+.3)
    swell=.7+.3*np.cos(2*np.pi*t/6)
    y=(.025*noise+.022*tone*swell) * (.55 if night else 1.)
    return y
for room, vals in rooms.items():
    for night in (False,True):
        write('michi_amb_'+room+('_night' if night else '_day'),ambience(room,vals,night))
for name, duration, f0, f1, noise_amp, tone_amp in [
    ('step',.09,140,65,.15,.10),('chew',.12,280,140,.13,.06),('sip',.12,680,340,.045,.14),
    ('type',.065,1100,500,.14,.055),('scratch',.15,480,170,.19,.035),('scan',.20,530,750,.012,.13),
    ('wake',.27,310,520,.012,.15),('chirp',.21,640,890,.014,.17)]:
    t=np.arange(round(SR*duration))/SR; phase=2*np.pi*(f0*t+(f1-f0)*t*t/(2*duration))
    env=np.sin(np.pi*t/duration)**2 * np.exp(-1.6*t/duration)
    noise=rng.standard_normal(len(t)); noise=np.convolve(noise,np.ones(4)/4,mode='same')
    y=env*(tone_amp*np.sin(phase)+noise_amp*noise)
    write('michi_fx_'+name,y)
