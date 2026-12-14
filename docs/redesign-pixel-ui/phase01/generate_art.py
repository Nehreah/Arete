#!/usr/bin/env python3
"""Deterministic original pixel-art backgrounds, no screenshot crops or external assets.
Requires Pillow. Run with the project root as cwd. No changes to existing art.
"""
from PIL import Image, ImageDraw
import random
from pathlib import Path
OUT=Path('app/src/main/res/drawable-nodpi')
W,H=320,180

def make(scene,night):
    r=random.Random(126 if scene=='rooftop' else 481)
    im=Image.new('RGB',(W,H)); d=ImageDraw.Draw(im)
    def rect(x,y,w,h,c): d.rectangle((x,y,x+w-1,y+h-1),fill=c)
    def poly(pts,c): d.polygon(pts,fill=c)
    def mix(a,b,t): return tuple(round(x+(y-x)*t) for x,y in zip(a,b))
    top,bot=((28,19,68),(168,93,181)) if night else ((104,125,195),(247,189,209))
    for y in range(H): rect(0,y,W,1,mix(top,bot,min(y/132,1)))
    if night:
        for _ in range(75):
            x,y=r.randrange(W),r.randrange(3,97); rect(x,y,1,1,r.choice(['#8c71b6','#b69ad9','#f8d1da']))
        for x,y in [(29,29),(118,12),(193,35),(278,16)]:
            rect(x-2,y,5,1,'#f8d8eb');rect(x,y-2,1,5,'#f8d8eb')
        # Moon mask with stepped edge, not a smooth vector overlay.
        for y in range(15,49):
            for x in range(207,244):
                if (x-225)**2+(y-31)**2<=16**2 and (x-232)**2+(y-25)**2>14**2: rect(x,y,1,1,'#ffe6a0')
    else:
        d.ellipse((211,16,241,46),fill='#fff1bb');d.ellipse((215,20,237,42),fill='#fff6d8')
    # stepped clouds, individual layers with warm highlights
    for cx,cy,ww in [(8,37,68),(90,58,54),(251,47,64),(151,24,36)]:
        col='#7554a2' if night else '#cba5db'; light='#ad73bc' if night else '#f1d1ea'; edge='#d594c4' if night else '#fff0e5'
        for x,y,w,h in [(cx,cy+8,ww,5),(cx+6,cy+3,ww-14,10),(cx+14,cy-3,ww//3,14),(cx+ww//2,cy,ww//3,10),(cx+21,cy-6,ww//4,11)]: rect(x,y,w,h,col)
        rect(cx+8,cy+4,ww-18,3,light);rect(cx+22,cy-4,ww//5,3,light);rect(cx+5,cy+12,ww-8,1,edge)
    r.seed(126 if scene=='rooftop' else 481)  # same composition in both cycles
    # parallax skyline, with fixed silhouettes shared by day/night
    for layer,base,col,window in [(0,124,'#56417f' if night else '#aa8ebf','#8e6ba9'),(1,139,'#382b65' if night else '#8375ab','#e8a6bf' if night else '#d5c3df')]:
        x=-6
        while x<W:
            w=r.randint(9,23); h=r.randint(13,43) if layer else r.randint(8,28); y=base-h
            rect(x,y,w,h,col);rect(x+2,y-3,w-4,3,col)
            if r.random()<.35: rect(x+w//2,y-8,1,6,col)
            for yy in range(y+5,base-3,7):
                for xx in range(x+3,x+w-2,5):
                    if r.random()<.48: rect(xx,yy,2,3,window)
            x+=w+r.randint(1,5)
    if scene=='rooftop':
        # foreground balcony at right, an open shelf for the separate character sprite
        wall='#30234f' if night else '#78608b'; brick='#634580' if night else '#b38cad'; edge='#b58ad2' if night else '#f3c9d8'
        rect(0,159,320,21,wall);rect(0,155,320,4,brick);rect(0,154,320,1,edge)
        rect(221,123,99,57,wall);rect(216,119,104,5,brick);rect(216,118,104,1,edge)
        for yy in range(126,180,11):
            for xx in range(223-(yy//11%2)*12,320,24):
                rect(max(221,xx),yy,min(23,320-max(221,xx)),9,brick)
        for xx in [247,282]:
            rect(xx,146,15,21,'#271b42');rect(xx+2,148,5,17,'#ffc591' if night else '#e6c3da');rect(xx+8,148,5,17,'#ee8cad' if night else '#c9a7d9')
        for x,y in [(222,119),(310,119),(316,127),(227,134),(314,145)]:
            rect(x,y,2,13,'#38604d')
            for k in range(6):
                dx=r.randint(-5,5);dy=r.randint(0,17);rect(x+dx,y+dy,5,3,r.choice(['#52754f','#77925c','#a4ad66','#385c50']))
    else:
        # campus building, courtyard and trees. Clear text-safe zone at left.
        wall='#594077' if night else '#b89abc'; shade='#392a63' if night else '#846d9e'; edge='#9f74b1' if night else '#e9c3d3'
        rect(144,57,163,79,shade);rect(147,60,155,73,wall);rect(141,54,166,5,edge);rect(156,47,47,7,shade);rect(240,43,50,11,shade)
        for xx in [150,181,213,245,278]:
            rect(xx,60,5,74,edge)
        for yy in [70,91,112]:
            rect(148,yy+15,154,2,shade)
            for xx in [159,169,190,200,222,232,254,264,286,296]:
                rect(xx,yy,7,12,shade);rect(xx+1,yy+1,5,9,'#ffd18d' if night else '#d9e2ef');rect(xx+3,yy+1,1,9,wall)
        rect(220,109,27,27,shade);rect(224,113,19,23,'#ae75aa' if night else '#d9b0cf');rect(233,113,1,23,shade)
        rect(0,137,320,43,'#514066' if night else '#bca8bb');poly([(111,180),(167,137),(249,137),(312,180)],'#87618f' if night else '#e4c6c9')
        for yy in range(140,180,7): rect(0,yy,320,1,'#6a527d' if night else '#c6b0ca')
        for x,y in [(21,111),(71,119),(133,116),(305,115)]:
            rect(x-2,y-22,4,31,'#41344e');
            for j in range(18):
                dx,dy=r.randint(-15,15),r.randint(-25,-7);rect(x+dx,y+dy,r.randint(5,11),r.randint(4,8),r.choice(['#344e50','#4f6c62','#77865c','#a4a46e'] if night else ['#557b68','#78a779','#9dc88d','#c6ce83']))
        for x in [119,286]:
            rect(x,113,2,32,'#392d59');rect(x-4,108,10,10,'#392d59');rect(x-2,110,6,6,'#ffe1a5');rect(x-5,107,12,2,'#b28b9b')
    im=im.resize((640,360),Image.Resampling.NEAREST)
    return im

if __name__=='__main__':
    for scene in ('rooftop','campus'):
        for night in (False,True):
            path=OUT/f'ui_{scene}_{"night" if night else "day"}.png'
            make(scene,night).save(path,optimize=True)
