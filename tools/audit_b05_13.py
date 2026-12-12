import zipfile,io,itertools,sys
from PIL import Image
import numpy as np
from scipy.ndimage import label
z=zipfile.ZipFile(sys.argv[1])
def sprite(name):
    p=next(p for p in z.namelist() if p.endswith('/miau_pixel_'+name+'.png'))
    return Image.open(io.BytesIO(z.read(p))).convert('RGBA')
dirs={'n':(0,-1),'e':(1,0),'s':(0,1),'w':(-1,0)}
opp=dict(zip(dirs,'swne'))
curves={frozenset(k):k for k in ['ne','nw','se','ws']}
rows=[]
for a,b in itertools.permutations(dirs,2):
    ax,ay=dirs[a]; bx,by=dirs[b]
    if ax*bx+ay*by: continue
    angle=(ax*by-ay*bx)*90
    for kind in ['head','tail']:
        gaps=overlaps=0
        for shift in range(1,33):
            step=int((1-shift/32)*4+0.5)/4
            facing=a if step<.5 else b
            rotation=angle*(step if step<.5 else step-1)
            curve=sprite('body_'+curves[frozenset([opp[a],b])])
            end=sprite(kind+'_'+(facing if kind=='head' else opp[facing]))
            end=end.rotate(-rotation,resample=Image.Resampling.NEAREST,expand=True)
            canvas=Image.new('L',(160,160)); canvas.paste(curve.getchannel('A'),(64,64))
            other=Image.new('L',(160,160))
            x,y=(bx*(32-shift),by*(32-shift)) if kind=='head' else (-ax*shift,-ay*shift)
            other.paste(end.getchannel('A'),(80+x-end.width//2,80+y-end.height//2))
            m=np.array(canvas)>0; n=np.array(other)>0
            gaps+=label(m|n)[1]>1
            overlaps+=int((m&n).sum()>0)
        rows.append((kind,a,b,gaps,overlaps))
for row in rows: print(*row)
print('TOTAL',len(rows)*32,sum(r[3] for r in rows),sum(r[4] for r in rows))
