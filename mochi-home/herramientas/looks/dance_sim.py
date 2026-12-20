import math, numpy as np, sys, json
from PIL import Image, ImageDraw, ImageFont
import recolor
IDLE,RUN_R,RUN_L,WAVE,JUMP,FAILED,WAITING,WORK,REVIEW,LOOK=range(10)
FRAMES=[6,8,8,4,5,8,6,6,6,8]
def S(row,col,fps,beats,hop,tilt,ox,mirror,flips,snap): return dict(row=row,col=col,fps=fps,beats=beats,hop=hop,tilt=tilt,ox=ox,mirror=mirror,flips=flips,snap=snap)
def st(row,col,beats,hop,tilt): return S(row,col,8,beats,hop,tilt,0,False,0,False)
F,T=False,True
CH={
0:[st(IDLE,-1,4,10,6),S(WAVE,-1,6,2,6,4,0,F,0,F),S(WAVE,-1,6,2,6,-4,0,T,0,F),st(JUMP,-1,2,22,0),st(JUMP,-1,2,22,0),st(IDLE,-1,2,10,6),S(WAVE,3,6,2,4,0,0,F,0,F)],
1:[S(LOOK,4,0,2,9,5,18,F,0,F),S(LOOK,12,0,2,9,-5,-18,F,0,F),S(LOOK,4,0,2,9,5,18,F,0,F),S(LOOK,12,0,2,9,-5,-18,F,0,F),S(IDLE,-1,6,2,12,0,0,F,0,F),S(IDLE,-1,6,2,0,0,0,F,1,F),S(WAVE,-1,6,2,5,0,0,F,0,F)],
2:[st(IDLE,-1,2,8,5),S(IDLE,-1,6,2,6,0,0,F,1,F),S(IDLE,-1,6,2,6,0,0,T,1,F),st(JUMP,-1,2,26,0),S(WAVE,-1,6,2,0,0,0,F,0,F)],
3:[S(WORK,-2,0,4,0,8,0,F,0,T),S(LOOK,4,0,1,0,8,0,F,0,T),S(LOOK,12,0,1,0,-8,0,F,0,T),S(REVIEW,-2,0,4,0,6,0,F,0,T),S(LOOK,8,0,2,0,0,0,F,0,T),st(JUMP,-1,2,18,0)],
4:[S(WAVE,-1,6,2,5,4,22,F,0,F),S(WAVE,-1,6,2,5,-4,-22,T,0,F),S(WAVE,-1,6,2,5,0,0,F,.5,F),S(WAVE,-1,6,2,5,4,22,T,0,F),S(WAVE,-1,6,2,5,-4,-22,F,0,F),S(IDLE,-1,12,2,4,0,0,F,0,F),st(JUMP,-1,2,24,0),S(WAVE,3,6,2,0,0,0,F,0,F)],
5:[st(JUMP,-1,2,24,0),st(JUMP,-1,2,24,0),st(JUMP,-1,2,24,0),S(IDLE,-1,6,2,8,0,0,F,1,F),S(WAVE,-1,6,2,6,0,0,F,0,F)],
}
BEAT={3:520,4:430}
NAMES=["Saltitos","Pasito","Vueltita","Robot","Cueca","Fiesta"]
DP=1.33; SCALE=1.3; CWB,CHB,BASE=192,208,202
def render(atlas,k,fps=25,W=560,H=440,title=None):
    cw,ch=atlas.width//8,atlas.height//11
    cells={}
    def cell(r,c):
        if (r,c) not in cells: cells[(r,c)]=atlas.crop((c*cw,r*ch,(c+1)*cw,(r+1)*ch)).resize((int(CWB*SCALE),int(CHB*SCALE)),Image.LANCZOS)
        return cells[(r,c)]
    steps=CH[k]; beat=BEAT.get(k,460); total=sum(s['beats'] for s in steps)*beat+400
    x=W/2; feetY=H-18*DP; ox=0; frames=[]; notes=[]; lastNote=0; lastT=0
    font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',int(22*DP))
    tfont=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf',18)
    for fi in range(int(total/1000*fps)):
        now=fi*1000/fps; el=now; acc=0; cur=None
        for s in steps:
            L=s['beats']*beat
            if el<acc+L: cur=s; break
            acc+=L
        hop=tilt=0; flip=1; squash=1
        if cur is None: row,col=IDLE,int(el*6/1000)%6; ox+=(0-ox)*0.3
        else:
            se=el-acc; sp=se/(cur['beats']*beat); bp=(el%beat)/beat
            if cur['row']==LOOK: d=cur['col']&15; row=LOOK+d//8; col=d%8
            else:
                row=cur['row']; n=FRAMES[row]
                if cur['col']>=0: col=min(cur['col'],n-1)
                elif cur['col']==-2: col=int(el//beat)%n
                elif row==JUMP: col=min(n-1,int(sp*n))
                else: col=int(se*cur['fps']/1000)%n
            if row==JUMP: hop=math.sin(sp*math.pi)*cur['hop']*DP
            elif cur['hop']>0: hop=cur['hop']*4*bp*(1-bp)*DP; squash=1-0.05*max(0,1-bp*6)
            tilt=((1 if (el//beat)%2==0 else -1)*cur['tilt']) if cur['snap'] else cur['tilt']*math.sin(math.pi*el/beat)
            dt=min(0.05,(now-lastT)/1000); ox+=(cur['ox']*DP-ox)*min(1,dt*7)
            flip=math.cos(2*math.pi*cur['flips']*sp) if cur['flips']>0 else 1
            if cur['mirror']: flip=-flip
            if el-lastNote>=2*beat:
                lastNote=el; notes.append([x+ox+(1 if fi%2 else -1)*CWB*SCALE*0.28, feetY-150*SCALE, now, fi%3, 1 if fi%3 else -1])
        lastT=now
        im=Image.new('RGBA',(W,H),(30,29,34,255)); dr=ImageDraw.Draw(im)
        bx=x+ox; w=CWB*SCALE; hh=CHB*SCALE
        sw=w*0.42*max(0.3,1-hop/(60*DP))*max(0.35,abs(flip))
        dr.ellipse((bx-sw/2,feetY-5*DP,bx+sw/2,feetY+5*DP),fill=(0,0,0,70))
        spr=cell(row,col); left=bx-w/2; top=feetY-BASE*SCALE-hop
        # inverse affine: dest -> src. pivot P=(bx, feetY-hop). dest = P + R(tilt) * S(flip,squash) * (p - P)
        P=np.array([bx,feetY-hop]); th=math.radians(tilt)
        R=np.array([[math.cos(th),-math.sin(th)],[math.sin(th),math.cos(th)]]); Sm=np.diag([flip if abs(flip)>1e-3 else 1e-3,squash])
        M=R@Sm; Mi=np.linalg.inv(M)
        # src coords in sprite space = Mi*(d-P)+P - (left,top)
        a,b=Mi[0]; c,d=Mi[1]; off=P-Mi@P-np.array([left,top])
        layer=spr.transform((W,H),Image.AFFINE,(a,b,off[0],c,d,off[1]),Image.BILINEAR)
        im=Image.alpha_composite(im,layer); dr=ImageDraw.Draw(im)
        for n in list(notes):
            age=(now-n[2])/1500
            if age>=1: notes.remove(n); continue
            al=age/0.15 if age<0.15 else 1-(age-0.15)/0.85
            dr.text((n[0]+math.sin(age*7)*6*DP*n[4],n[1]-age*80*DP),"♪♫♬"[n[3]],font=font,fill=(232,222,248,int(230*al)),anchor='ms')
        if title: dr.text((14,12),title,font=tfont,fill=(230,225,229,255))
        frames.append(im.convert('RGB'))
    return frames
if __name__=='__main__':
    import subprocess, os
    style=sys.argv[1] if len(sys.argv)>1 else 'original'
    arr=recolor.apply(recolor.STY[style]) if style!='original' else np.array(Image.open('/root/build/MochiHome/codigo/res/raw/airi.webp').convert('RGBA'))
    atlas=Image.fromarray(arr)
    os.makedirs('frames',exist_ok=True)
    i=0
    order=[(0,'original'),(1,'sakura'),(2,'oceano'),(3,'noche'),(4,'patria'),(5,'pelirroja')]
    for k,stl in order:
        arr=np.array(Image.open('/root/build/MochiHome/codigo/res/raw/airi.webp').convert('RGBA')) if stl=='original' else recolor.apply(recolor.STY[stl])
        for f in render(Image.fromarray(arr),k,title=f'Baile: {NAMES[k]}  ·  look {stl}'):
            f.save(f'frames/{i:05d}.png'); i+=1
    print(i)
