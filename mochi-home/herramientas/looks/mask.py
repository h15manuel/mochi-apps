import sys, numpy as np
from PIL import Image
from scipy import ndimage as nd
from classify import hsv
SRC=sys.argv[1]; OUT=sys.argv[2]
a=np.array(Image.open(SRC).convert('RGBA'))
H,W=a.shape[:2]; cw,ch=W//8,H//11
h,s,v=hsv(a); al=a[...,3]
NONE,HAIR,STREAK,HOOD=0,1,2,3
lab=np.zeros((H,W),np.uint8)
st8=np.ones((3,3))
for r in range(11):
  for c in range(8):
    ys,xs=slice(r*ch,(r+1)*ch),slice(c*cw,(c+1)*cw)
    A=al[ys,xs]; hh=h[ys,xs]; ss=s[ys,xs]; vv=v[ys,xs]
    vis=A>10
    if vis.sum()<200: continue
    L=np.zeros(A.shape,np.uint8)
    teal=vis&(hh>150)&(hh<215)&(ss>0.22)
    lil=vis&(hh>232)&(hh<305)&(ss>0.10)&(vv>0.40)
    cl,n=nd.label(lil,st8)
    if n:
      sz=nd.sum(lil,cl,range(1,n+1)); big=np.isin(cl,1+np.where(sz>max(150,0.08*sz.max()))[0])
      by,bx=np.where(big); y0,y1,x0,x1=by.min()-8,by.max()+8,bx.min()-8,bx.max()+8
      keep=big.copy()
      cms=nd.center_of_mass(lil,cl,range(1,n+1))
      for i,(cy,cx) in enumerate(cms):
        if sz[i]>=12 and y0<=cy<=y1 and x0<=cx<=x1: keep|=cl==i+1
    else: keep=lil
    hood=keep
    # close small holes (zipper, strings stay as is since they are white/gray: not recolored anyway)
    hy=np.where(hood)[0]
    hc=hy.mean() if len(hy) else A.shape[0]*0.5
    htop=np.percentile(hy,5) if len(hy) else A.shape[0]*0.4
    brown=vis&((hh<42)|(hh>335))&(ss>0.14)&(vv<0.80)&~((hh>=24)&(hh<42)&(vv>0.50)&(ss>0.35))
    bl,n=nd.label(brown,st8)
    hair=np.zeros_like(brown)
    for i in range(1,n+1):
      m=bl==i; k=m.sum()
      if k<6: continue
      yy=np.where(m)[0]
      if yy.mean()<hc: hair|=m
    L[hair]=HAIR; L[teal]=STREAK; L[hood]=HOOD
    lab[ys,xs]=L
Image.fromarray(lab).save(OUT,optimize=True)
for k,nm in [(1,'hair'),(2,'streak'),(3,'hood')]: print(nm,(lab==k).sum())
