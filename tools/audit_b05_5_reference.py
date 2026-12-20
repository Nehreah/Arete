import zipfile,io
from PIL import Image
import numpy as np
src='/mnt/data/Arete_PixelArt_B05_4_Completo.zip'; dst=src.replace('05_4','05_5')
with zipfile.ZipFile(src) as z:
 imgs={n.split('/')[-1][11:-4]:np.array(Image.open(io.BytesIO(z.read(n))).convert('RGBA'))[:,:,3]>0 for n in z.namelist() if '/miau_pixel_' in n and any('/miau_pixel_'+k in n for k in ('body_','head_','tail_')) and n.endswith('.png')}
 print(imgs.keys())
 for k,a in imgs.items(): print(k,[int(x.sum()) for x in (a[0],a[-1],a[:,-1],a[:,0])])
# Model the exact B05.4 tail clipping in canonical eastward incoming direction,
# then rotate the test through all eight directed turns.
D={'e':(1,0),'w':(-1,0),'n':(0,-1),'s':(0,1)}
opp={'e':'w','w':'e','n':'s','s':'n'}
def shape(a,b): return next(k for k in imgs if k.startswith('body_') and set(k[5:])=={a,b})
rows=[]
for inc,(dx,dy) in D.items():
 for out,(ox,oy) in D.items():
  if dx*ox+dy*oy: continue
  counts=[]
  for shift in range(32,0,-1):
   a=imgs['tail_'+inc]; b=imgs[shape(opp[inc],out)]
   # old tile ends at the shared seam; source coordinate at that seam
   if inc=='e': x=a[:,shift-1]; y=b[:,0]
   elif inc=='w': x=a[:,32-shift]; y=b[:,-1]
   elif inc=='s': x=a[shift-1,:]; y=b[0,:]
   else: x=a[32-shift,:]; y=b[-1,:]
   counts.append(int((x&y).sum()))
  rows.append((inc,out,min(counts),sum(c==0 for c in counts),sum(c<24 for c in counts)))
print(rows)
report='''# B.05.5 — Auditoría de fotogramas de cola\n\nModelo de recorte de B.05.4 a 32 px, usando alfa real de PNG. Se mide la intersección de píxeles visibles en la frontera entre la cola anterior y la curva actual. No es una prueba de Compose ni de orientación visual.\n\n| Entrada | Salida | Mínimo de contacto | Fotogramas sin contacto | Fotogramas con contacto inferior a 24 |\n|---|---|---:|---:|---:|\n'''+''.join('| %s | %s | %s | %s | %s |\n'%r for r in rows)+'''\n32 posiciones por giro, 256 en total. El estrechamiento de la cola puede ser intencional; el contacto nulo identifica una discontinuidad de la máscara en esa frontera, no necesariamente un defecto visible si la cola ya desapareció. El cambio final de orientación sigue pendiente. No se modifica el renderizador ni se declara cerrada B.05. No se compiló Android.\n'''
with zipfile.ZipFile(src) as a,zipfile.ZipFile(dst,'w',zipfile.ZIP_DEFLATED) as b:
 for n in a.infolist(): b.writestr(n,a.read(n.filename))
 b.writestr('Arete-main/PIXEL_ART_B05_5.md',report)
 b.write('/tmp/b055.py','Arete-main/tools/audit_b05_5_reference.py')
with zipfile.ZipFile(dst) as z: print(len(z.namelist()),z.testzip())
