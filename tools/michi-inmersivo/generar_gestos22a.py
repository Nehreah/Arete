from pathlib import Path
from PIL import Image,ImageDraw,ImageChops
ROOT=Path(__file__).resolve().parents[2]
p=ROOT/'app/src/main/res/drawable-nodpi'
stages=['bebe','nino','adult','anciano']; dirs=['south','east','west','north']
# Regions chosen from the original sprites, keeping the root row stationary.
def shear(im, y0,y1,x0,x1, sign, amount):
 out=im.copy()
 for y in range(y0,y1):
  dx=sign*round(amount*(y1-y)/(y1-y0))
  if not dx:continue
  for x in range(x0,x1):out.putpixel((x,y),(0,0,0,0))
  for x in range(x0,x1):
   pix=im.getpixel((x,y))
   if pix[3]:
    nx=x+dx
    assert 0<=nx<64
    assert not (nx<x0 or nx>=x1) or im.getpixel((nx,y))[3]==0
    out.putpixel((nx,y),pix)
 return out
# Right and left are independently extracted from original direction; do not mirror art.
for s in stages:
 i=stages.index(s); k=min(i,2)
 for d in dirs:
  im=Image.open(p/f'michi_{s}_idle_{d}.png').convert('RGBA')
  if d=='north':
   y0=[19,13,3][k]; out=shear(im,y0,y0+[6,6,7][k],10,30,-1,2)
  elif d=='south':
   y0=[26,21,12][k]; out=shear(im,y0,y0+[4,5,5][k],10,[27,26,25][k],-1,2)
  elif d=='east':
   y0=[25,19,10][k];out=shear(im,y0,y0+5,30,57,-1,2)
  else:
   y0=[25,19,10][k];out=shear(im,y0,y0+5,7,34,1,2)
  out.save(p/f'michi_{s}_gesture_ear_{d}.png')
  if d in ['south','east','west']:
   if d=='south':
    y0=[19,13,3][k];out=shear(im,y0,y0+[7,8,9][k],10,54,1,2)
   elif d=='east':
    y0=[29,23,15][k];out=shear(im,y0,y0+[14,18,19][k],2,29,-1,2)
   else:
    y0=[29,23,15][k];out=shear(im,y0,y0+[14,18,19][k],35,62,1,2)
   out.save(p/f'michi_{s}_gesture_tail_{d}.png')
   blink=Image.open(p/f'michi_{s}_blink_{d}.png').convert('RGBA')
   box=ImageChops.difference(im.convert('RGB'),blink.convert('RGB')).getbbox()
   out=im.copy()
   # Upper part of the blink, lower part of the open eye: preserve pupils, contour, and original color.
   for y in range(box[1],box[1]+max(1,(box[3]-box[1])//2)):
    for x in range(box[0],box[2]):
     if im.getpixel((x,y))!=blink.getpixel((x,y)):out.putpixel((x,y),blink.getpixel((x,y)))
   out.save(p/f'michi_{s}_gesture_drowsy_{d}.png')
# Preserve original mood palette: use its own raster rather than a tint at runtime.
for s in stages:
 k=min(stages.index(s),2)
 for d in dirs:
  im=Image.open(p/f'michi_{s}_mood_feliz_{d}.png').convert('RGBA')
  if d=='north':
   y0=[19,13,3][k];out=shear(im,y0,y0+[6,6,7][k],10,30,-1,2)
  elif d=='south':
   y0=[26,21,12][k];out=shear(im,y0,y0+[4,5,5][k],10,[27,26,25][k],-1,1 if s=="anciano" else 2)
  elif d=='east':
   y0=[25,19,10][k];out=shear(im,y0,y0+5,30,57,-1,2)
  else:
   y0=[25,19,10][k];out=shear(im,y0,y0+5,7,34,1,2)
  out.save(p/f'michi_{s}_gesture_happy_ear_{d}.png')
  if d=='north':continue
  if d=='south':
   y0=[19,13,3][k];out=shear(im,y0,y0+[7,8,9][k],10,54,1,2)
  elif d=='east':
   y0=[29,23,15][k];out=shear(im,y0,y0+[14,18,19][k],2,29,-1,2)
  else:
   y0=[29,23,15][k];out=shear(im,y0,y0+[14,18,19][k],35,62,1,2)
  out.save(p/f'michi_{s}_gesture_happy_tail_{d}.png')
  tired=Image.open(p/f'michi_{s}_mood_cansado_{d}.png').convert('RGBA')
  idle=Image.open(p/f'michi_{s}_idle_{d}.png').convert('RGBA')
  blink=Image.open(p/f'michi_{s}_blink_{d}.png').convert('RGBA')
  box=ImageChops.difference(idle.convert('RGB'),blink.convert('RGB')).getbbox()
  out=tired.copy()
  for y in range(box[1],box[1]+max(1,(box[3]-box[1])//2)):
   for x in range(box[0],box[2]):
    if idle.getpixel((x,y))!=blink.getpixel((x,y)) and tired.getpixel((x,y))[3]==blink.getpixel((x,y))[3]:out.putpixel((x,y),blink.getpixel((x,y)))
  out.save(p/f'michi_{s}_gesture_tired_drowsy_{d}.png')
# visual comparison
sheet=Image.new('RGB',(4*4*128,4*150),'#444444'); draw=ImageDraw.Draw(sheet)
for i,s in enumerate(stages):
 for j,d in enumerate(dirs):
  for k,g in enumerate(['idle','gesture_ear','gesture_tail','gesture_drowsy']):
   f=p/f'michi_{s}_{g}_{d}.png'; x=(j*4+k)*128;y=i*150
   if f.exists():
    im=Image.open(f).resize((128,128),Image.Resampling.NEAREST);sheet.paste(im,(x,y),im)
   draw.text((x,y+128),f'{s} {d} {g[8:] if g.startswith("gesture_") else g}',fill='white')
dest=ROOT/'docs/michi-inmersivo/fase22a/GESTOS.png'
dest.parent.mkdir(parents=True,exist_ok=True)
sheet.save(dest)
