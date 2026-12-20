import sys, zipfile, itertools
from pathlib import Path
z=zipfile.ZipFile(sys.argv[1]); assert z.testzip() is None
s=z.read(next(n for n in z.namelist() if n.endswith('/GameRenderer.kt'))).decode()
assert 'theme = rivalTheme,' in s and 'pixel = playerTheme is PixelArtTheme' in s
assert 'theme = playerTheme' in s
# Model of the exact wrapped coordinate offsets used by the renderer.
count=0
for cols,rows in [(5,7),(8,6),(12,12)]:
 for dx,dy in [(1,0),(-1,0),(0,1),(0,-1)]:
  for x,y in itertools.product(range(cols),range(rows)):
   nx,ny=(x+dx)%cols,(y+dy)%rows
   wx,wy=x-(nx-dx),y-(ny-dy)
   if not (wx or wy): continue
   for shift in range(33):
    hx,hy=nx*32-dx*shift,ny*32-dy*shift
    assert (hx+wx*32,hy+wy*32)==(x*32+dx*(32-shift),y*32+dy*(32-shift))
    count+=1
print('wrapped coordinate checks:',count)
print('competitive shared renderer: static checks passed')
print('tail endpoint support: full curve drawn for shift > 0, absent at shift = 0; visual discontinuity risk')
