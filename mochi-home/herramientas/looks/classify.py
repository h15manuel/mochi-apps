import sys, numpy as np
from PIL import Image
def hsv(a):
    rgb=a[...,:3].astype(np.float32)/255
    mx=rgb.max(-1); mn=rgb.min(-1); d=mx-mn
    s=np.where(mx>0,d/np.maximum(mx,1e-6),0)
    r,g,b=rgb[...,0],rgb[...,1],rgb[...,2]
    h=np.zeros_like(mx)
    m=d>1e-6
    hr=((g-b)/np.maximum(d,1e-6))%6; hg=(b-r)/np.maximum(d,1e-6)+2; hb=(r-g)/np.maximum(d,1e-6)+4
    h=np.where(mx==r,hr,np.where(mx==g,hg,hb))*60
    h=np.where(m,h,0)
    return h,s,mx
if __name__=='__main__':
    a=np.array(Image.open(sys.argv[1]).convert('RGBA'))
    a=a[0:286,0:264]
    h,s,v=hsv(a); al=a[...,3]
    out=np.zeros(a.shape[:2]+(3,),np.uint8)+40
    def put(m,col): out[m&(al>20)]=col
    put(np.ones_like(al,bool),(90,90,90))
    brown=((h<45)|(h>340))&(s>0.18)
    put(brown&(v<0.40),(255,0,0))
    put(brown&(v>=0.40)&(v<0.70),(255,255,0))
    put(brown&(v>=0.70),(255,200,150))
    put((h>150)&(h<215)&(s>0.25),(0,255,255))
    put((h>235)&(h<300)&(s>0.12)&(v>0.45),(180,120,255))
    put((v<0.35)&(s<=0.18),(0,0,0))
    Image.fromarray(out).resize((528,572),Image.NEAREST).save(sys.argv[2])
