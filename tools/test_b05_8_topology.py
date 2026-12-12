import unittest

def adjacent(a,b,d,w,h):
    dx=b[0]-a[0]-d[0]; dy=b[1]-a[1]-d[1]
    return (dx==0 and dy==0) or (d[0]!=0 and dy==0 and abs(dx)==w) or (d[1]!=0 and dx==0 and abs(dy)==h)

class Topology(unittest.TestCase):
    def test_all_pairs(self):
        for w,h in [(5,7),(8,6),(12,12)]:
            cells=[(x,y) for x in range(w) for y in range(h)]
            for a in cells:
                for b in cells:
                    for d in [(1,0),(-1,0),(0,1),(0,-1)]:
                        self.assertEqual(adjacent(a,b,d,w,h), b==((a[0]+d[0])%w,(a[1]+d[1])%h))
if __name__=='__main__': unittest.main()
