import zipfile,io,itertools,sys,math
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
def main_component(mask):
    labels,count=label(mask)
    sizes=np.bincount(labels.ravel()); sizes[0]=0
    return labels==sizes.argmax() if count else mask
rows=[]
residual=[]
for a,b in itertools.permutations(dirs,2):
    ax,ay=dirs[a]; bx,by=dirs[b]
    if ax*bx+ay*by: continue
    angle=(ax*by-ay*bx)*90
    for kind in ['head','tail']:
        gaps=overlaps=before=0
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
            before+=label(m|n)[1]>1
            bridge=Image.new('L',(160,160))
            length=math.hypot(x,y)
            if length>=1 or kind=='head':
                strip=sprite('body_ew').getchannel('A').resize((round(length+(32 if kind=='head' else 8)),32),Image.Resampling.NEAREST)
                strip=strip.rotate(-math.degrees(math.atan2(y,x) if length>=1 else math.atan2(by,bx)),Image.Resampling.NEAREST,expand=True)
                bridge.paste(strip,(round(80+x/2-strip.width/2),round(80+y/2-strip.height/2)))
            q=np.array(bridge)>0
            raw=label(m|n|q)[1]>1
            core=label(main_component(m)|main_component(n)|main_component(q))[1]>1
            gaps+=core
            if raw: residual.append((kind,a,b,shift,int(core)))
            overlaps+=int((m&n).sum()>0)
        rows.append((kind,a,b,gaps,overlaps,before))
print("tipo origen destino separados_con_puente solapamiento_original separados_sin_puente")
for row in rows: print(*row)
print('RAW',len(residual),'CORE',sum(r[-1] for r in residual))
print('TOTAL',len(rows)*32,sum(r[3] for r in rows),sum(r[4] for r in rows),sum(r[5] for r in rows))
