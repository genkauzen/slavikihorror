"""Из корня после sound/recipes/attack_pair.py запустить в Blender с --python."""
import numpy as np, subprocess as sp
from pathlib import Path
dest=Path.home()/'Desktop/Slavik120/Scares'
dest.mkdir(parents=True,exist_ok=True)
ff=['ffmpeg','-v','error','-y']
def out(scene,name):
    return ['-i','build/scares/'+scene+'.wav','-map','0:v','-map','1:a','-c:v','libx264','-crf','16','-threads','5','-preset','fast','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-movflags','+faststart',str(dest/(name+'.mp4'))]
# Две фазы захвата: разгону оставляем его скорость, раскрытие пасти тянется до укуса.
vf="""trim=end_frame=87,setpts='if(lt(N,60),N,60+(N-60)*1.35)/(30*TB)',fps=30,
eq=gamma=1.38:contrast=1.038:saturation=.8,
rotate='if(lt(t,2),0,.044*sin((t-2)*48)*cos((t-2)*9))',
crop=1740:978:'90+if(gte(t,2),42*sin(t*76),0)':'51+if(gte(t,2),29*cos(t*55),0)',
scale=1920:1080,setsar=1,tpad=stop_mode=add:stop_duration=1.5,trim=end_frame=126""".replace('\n','')
sp.run(ff+['-i','build/cut/v120_scare.mp4']+out('outside','01-Jaw')[:-1]+['-vf',vf,out('outside','01-Jaw')[-1]],check=True)
# Растр ленты с чересстрочной развёрткой, независимым сдвигом цветности и плавающей синхронизацией.
W,H=960,540
dec=sp.Popen(ff+['-ss','1.5','-i','showcase/video/fp_burst.mp4','-frames:v','95','-vf','scale=960:540','-pix_fmt','rgb24','-f','rawvideo','-'],stdout=sp.PIPE)
enc=sp.Popen(ff+['-f','rawvideo','-pixel_format','rgb24','-video_size','960x540','-framerate','30','-i','-']+out('inside','02-Tracking')[:-1]+['-vf','scale=1920:1080:flags=bicubic',out('inside','02-Tracking')[-1]],stdin=sp.PIPE)
rng=np.random.default_rng(149)
digits=['75557','26227','71747','71717','55711','74717','74757','71111','75757','75717','02020','65644','44447','25755','55222','00000','76417','65655','74447','74647']
def stamp(im,s,x,y):
    for ch in s:
        for j,row in enumerate(digits['0123456789:PLAY SRCE'.index(ch)]):
            for k in range(3):
                if int(row)&(4>>k):
                    im[y+j*4:y+4+j*4,x+k*4:x+k*4+4]=205
        x+=17
v,u=np.ogrid[:H,:W]
for f in range(180):
    if f<=94:
        frame=np.frombuffer(dec.stdout.read(W*H*3),np.uint8).reshape(H,W,3).astype(np.float32)
        y=frame[:,:,0]*.3+frame[:,:,1]*.59+frame[:,:,2]*.11
        chroma=(frame-y[:,:,None])*.47
        y=np.maximum(0,y-5)**.84*2.5
        stamp(y,'23:57:%02d:%02d'%(46+f//30,f%30),44,473)
        stamp(y,'SP',864,473)
        if f%30<19:
            stamp(y,'REC',47,42)
        y=(y*.55+np.roll(y,1,1)*.3+np.roll(y,2,1)*.15)
    age=f-94
    if f>=160:
        val=rng.normal(9,4,(H,W)) if f<172 else np.zeros((H,W))
        img=np.repeat(val[:,:,None],3,axis=2)
    else:
        dirty=age in (0,1,2,3,14,15,43,61,62,63,64,65)
        amp=1 if age<0 else (14 if dirty else 2)
        band=(f*11+80)%600-30
        shift=(amp*(.75*np.sin(v*.048+f)+.2*rng.normal(size=(H,1)))+np.exp(-((v-band)/9)**2)*(4 if age<0 else 21)+np.maximum(v-526,0)*1.4).astype(int)
        if dirty:shift[180:222]+=42
        xx=(u+shift)%W
        grey=y[v,xx]
        if age>=0:
            grey=grey*1.12+.16*(grey-np.roll(grey,4,1))
            grey[1::2]=np.roll(grey[1::2],2+(f%3),1)
        grey*=np.where(v%2,.85,1.0)
        grey+=rng.normal(0,3 if age<0 else 5,(H,W))
        grey+=rng.normal(0,1.4,(H,1))
        grey+=np.exp(-((v-band)/3.5)**2)*rng.normal(11,29,(H,W))
        grey[-10:]+=rng.normal(8,26,(10,W))
        img=grey[:,:,None]*np.array([.89,1.02,1.04],np.float32)+chroma[v,(xx-5)%W]
        if age>=0:
            img[:,:,0]=np.roll(img[:,:,0],-4 if dirty else -2,1)
            img[:,:,2]=np.roll(img[:,:,2],6 if dirty else 3,1)
        if f in (94,95,157,158,159):
            img=np.roll(img,{94:22,95:-9,157:47,158:155,159:320}[f],0)
            img[285:301]=rng.normal(85,44,(16,W,1))
    enc.stdin.write(np.clip(img,0,255).astype('uint8').tobytes())
enc.stdin.close()
assert dec.wait()==enc.wait()==0
