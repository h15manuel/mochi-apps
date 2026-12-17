import sys, json, numpy as np
from PIL import Image
a=np.array(Image.open('/root/build/MochiHome/codigo/res/raw/airi.webp').convert('RGBA'))
lab=np.array(Image.open('mask.png'))
Y=(a[...,0]*0.299+a[...,1]*0.587+a[...,2]*0.114).astype(np.float32)
# per-region luminance range (hardcoded in Java too)
RNG={}
for k in (1,2,3):
    m=(lab==k)&(a[...,3]>200)
    RNG[k]=(float(np.percentile(Y[m],1)),float(np.percentile(Y[m],99)))
print(RNG)
def hx(c): c=c.lstrip('#'); return [int(c[i:i+2],16) for i in (0,2,4)]
def lut(stops):  # stops: list of hex at t = 0..1 evenly
    cols=np.array([hx(c) for c in stops],np.float32); n=len(cols)
    t=np.linspace(0,1,256)*(n-1); i=np.minimum(t.astype(int),n-2); f=(t-i)[:,None]
    return (cols[i]*(1-f)+cols[i+1]*f).astype(np.uint8)
def apply(style):
    out=a.copy()
    for k,key in ((1,'hair'),(2,'streak'),(3,'hood')):
        st=style.get(key)
        if not st: continue
        lo,hi=RNG[k]; m=lab==k
        t=np.clip((Y[m]-lo)/(hi-lo),0,1)
        out[...,:3][m]=lut(st)[(t*255).astype(int)]
    return out
STY=json.load(open('styles.json'))
if __name__=='__main__':
    cw,ch=a.shape[1]//8,a.shape[0]//11
    frames=[(0,0),(3,3),(4,2),(8,1)]
    tiles=[]
    for name,st in STY.items():
        o=apply(st)
        row=[o[r*ch:(r+1)*ch,c*cw:(c+1)*cw] for r,c in frames]
        tiles.append(np.concatenate(row,1))
    sheet=np.concatenate(tiles,0)
    bg=np.zeros_like(sheet); bg[...]=(43,41,48,255)
    im=Image.alpha_composite(Image.fromarray(bg),Image.fromarray(sheet))
    im.save('preview_all.png')
    print(im.size)
