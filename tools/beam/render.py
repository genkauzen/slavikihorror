"""Настоящие шейдеры тумана и луча без игры, на сцене из кубов. tools/beam.sh, итог build/beam/луч.jpg"""
import moderngl, numpy as np, os, re, sys, time
from PIL import Image, ImageDraw, ImageFont
R=sys.argv[1]; OUT=sys.argv[2]; W,H=960,540
c=moderngl.create_context(standalone=True,backend='egl',require=330)
def src(n):
    s=open(f'{R}/{n}').read()
    if '#pragma beams' in s: s=re.sub('(?m)//.*$','',s).replace('#pragma beams',open(f'{R}/beams.glsl').read())
    return re.sub('(?m)//.*$','',s)
def prog(f,v='screen.vsh'): return c.program(vertex_shader=src(v),fragment_shader=src(f))
def put(p,**k):
    for n,v in k.items():
        if n in p: p[n].value=v
rng=np.random.default_rng(4); X,Y,Z=96,48,96
mat=np.zeros((Z,Y,X),np.uint8); G=16; mat[:,:G,:]=1            # 1 снег, 2 ствол, 3 хвоя, 4 доски
trees=[(48+3,48+9),(48-4,48+14),(48+7,48+17),(48-2,48+24),(48+1,48+13)]
while len(trees)<190:
    x,z=rng.integers(3,93,2)
    if abs(x-48)<3 and abs(z-48)<5 or any((x-a)**2+(z-b)**2<9 for a,b in trees): continue
    trees.append((x,z))
for x,z in trees:
    h=int(rng.integers(9,17)); mat[z,G:G+h,x]=2
    for y in range(4+int(rng.integers(0,3)),h+2):
        r=max(0,int((h+2-y)*.32*(1 if y%2 else .6)))
        for a in range(-r,r+1):
            for b in range(-r,r+1):
                if abs(a)+abs(b)<=r+ (r>1) and 0<=x+a<X and 0<=z+b<Z and mat[z+b,G+y,x+a]==0 and rng.random()<.85: mat[z+b,G+y,x+a]=3
sky=np.full((Z,Y,X),255.); cover=np.zeros((Z,X))
for y in range(Y-1,-1,-1):
    sky[:,y,:]=np.clip(255-cover*28,90,255); cover+=(mat[:,y,:]==3)*1.; sky[:,y,:][mat[:,y,:]==1]=0
vol=np.zeros((Z,Y,X,4),np.uint8); vol[...,1]=sky; vol[...,2]=np.where(mat==3,110,np.where(mat>0,255,0))
def t3(d,comp,filt):
    t=c.texture3d(d.shape[2::-1],comp,d.tobytes(),alignment=1); t.filter=(filt,filt); t.repeat_x=t.repeat_y=t.repeat_z=comp==1 and filt==moderngl.LINEAR; return t
L=t3(vol,4,moderngl.LINEAR); M=t3(mat,1,moderngl.NEAREST); N=t3(rng.integers(0,256,(32,32,32),np.uint8),1,moderngl.LINEAR)
SCENE='''#version 150
uniform sampler3D uMat; uniform sampler3D uVol; uniform mat4 uInverse; uniform mat4 uView; uniform vec3 uCamera; uniform float uNight; in vec2 uv; out vec4 color;
float h(vec3 p){return fract(sin(dot(p,vec3(12.9,78.2,37.7)))*43758.5);}
void main(){ vec4 q=uInverse*vec4(vec3(uv,1.)*2.-1.,1.); vec3 d=normalize(q.xyz/q.w), o=uCamera; ivec3 c=ivec3(floor(o)); vec3 inv=1./(abs(d)+1e-6); vec3 n=mix((1.-fract(o)),fract(o),lessThan(d,vec3(0)))*inv; ivec3 g=ivec3(sign(d)); vec3 nn=vec3(0); float t=0.; int m=0;
 for(int i=0;i<200;i++){ if(n.x<n.y&&n.x<n.z){t=n.x;c.x+=g.x;n.x+=inv.x;nn=vec3(-g.x,0,0);}else if(n.y<n.z){t=n.y;c.y+=g.y;n.y+=inv.y;nn=vec3(0,-g.y,0);}else{t=n.z;c.z+=g.z;n.z+=inv.z;nn=vec3(0,0,-g.z);}
  if(any(lessThan(c,ivec3(0)))||any(greaterThanEqual(c,ivec3(96,48,96))))break; m=int(texelFetch(uMat,c,0).r*255.+.5); if(m==3){vec3 p=floor((o+d*(t+.001))*16.); if(h(p)<.35)m=0;} if(m>0)break;}
 if(m==0){color=vec4(vec3(.012,.017,.026),1);gl_FragDepth=1.;return;}
 vec3 p=o+d*t; vec3 a=m==1?vec3(.86,.9,.95):m==2?vec3(.33,.25,.18):m==3?vec3(.2,.27,.2):vec3(.5,.36,.2); a*=.78+.3*h(floor(p*16.-nn*.01));
 float l=texelFetch(uVol,clamp(c+ivec3(nn),ivec3(0),ivec3(95,47,95)),0).g; float face=nn.y>0.?1.:nn.y<0.?.5:nn.z!=0.?.8:.6;
 color=vec4(floor(a*face*uNight*smoothstep(0.,1.,l*1.6)*vec3(.8,.92,1.1)*255.)/255.,1); vec4 s=uView*vec4(d*t,1.); gl_FragDepth=s.z/s.w*.5+.5; }'''
P=dict(scene=c.program(vertex_shader=src('screen.vsh'),fragment_shader=SCENE),fog=prog('fog.fsh'),beam=prog('beam.fsh'),up=prog('upsample.fsh'),grade=prog('grade.fsh'),flakes=c.program(vertex_shader=src('flakes.vsh'),fragment_shader=src('flakes.fsh')))
va={k:c.vertex_array(p,[]) for k,p in P.items()}
def mats(yaw,pitch,fov=70):
    f=1/np.tan(np.radians(fov)/2); n,r=.05,512.; pr=np.zeros((4,4)); pr[0,0]=f*H/W; pr[1,1]=f; pr[2,2]=(r+n)/(n-r); pr[2,3]=2*r*n/(n-r); pr[3,2]=-1
    a,b=np.radians(yaw),np.radians(pitch); d=np.array([np.sin(a)*np.cos(b),np.sin(b),np.cos(a)*np.cos(b)]); s=np.cross(d,[0,1,0]); s/=np.linalg.norm(s); u=np.cross(s,d)
    v=np.eye(4); v[0,:3],v[1,:3],v[2,:3]=s,u,-d; m=pr@v; return m,np.linalg.inv(m),d,s
color=c.texture((W,H),4); depth=c.depth_texture((W,H)); depth.compare_func=''; main=c.framebuffer([color],depth); copy=c.texture((W,H),4); half=c.texture((W//2,H//2),4,dtype='f2'); hf=c.framebuffer([half]); out=c.framebuffer([color]); final=c.texture((W,H),4); ff=c.framebuffer([final])
def shot(eye,yaw,pitch,beams,murk=1.1,flakes=0,night=.2,wind=0.6,cost=None):
    m,inv,d,s=mats(yaw,pitch); M4=lambda a:a.T.astype('f4').tobytes(); eye=np.array(eye,float)
    main.use(); c.enable_only(moderngl.DEPTH_TEST); c.depth_func='1'; p=P['scene']; M.use(0); L.use(1); put(p,uMat=0,uVol=1,uCamera=tuple(eye),uNight=night); p['uInverse'].write(M4(inv)); p['uView'].write(M4(m)); va['scene'].render(vertices=3)
    at=[];to=[]
    for b,q in beams: at+=[*(np.array(b)-eye),1.]; q=np.array(q,float); to+=[*(q/np.linalg.norm(q)),0.]
    nb=len(beams); at+=[0.]*(16-len(at)); to+=[0.]*(16-len(to))
    def send(p):
        put(p,uBeams=nb)
        if 'uBeamAt' in p: p['uBeamAt'].write(np.array(at,'f4').tobytes()); p['uBeamTo'].write(np.array(to,'f4').tobytes())
    c.enable_only(moderngl.NOTHING); hf.use(); p=P['fog']; depth.use(0); L.use(1); N.use(2)
    dens=.044*max(.62,.55*min(murk,1.2)); put(p,uDepth=0,uLight=1,uNoise=2,uCamera=tuple(eye),uSize=(X,Y,Z),uWorld=tuple(eye),uSky=(.078,.112,.16),uWarm=(1,.64,.34),uOpen=1.,uDensity=dens,uGround=float(G),uTime=100.,uCold=1.,uWind=1+wind*.6,uLift=16.,uUpper=.35+.45*flakes,uFar=128.,uLamps=0); p['uInverse'].write(M4(inv)); send(p); va['fog'].render(vertices=3)
    if nb:
        c.copy_framebuffer(copy,out); out.use(); c.enable(moderngl.BLEND); c.blend_func=(moderngl.ONE,moderngl.ONE); p=P['beam']; copy.use(0); L.use(1); depth.use(2); put(p,uColor=0,uLight=1,uDepth=2,uCamera=tuple(eye),uSize=(X,Y,Z),uTexel=(1/W,1/H),uStrength=.62); p['uInverse'].write(M4(inv)); send(p); va['beam'].render(vertices=3)
    out.use(); c.enable(moderngl.BLEND); c.blend_func=(moderngl.ONE,moderngl.SRC_ALPHA); p=P['up']; half.use(0); half.filter=(moderngl.LINEAR,)*2; depth.use(1); put(p,uFog=0,uDepth=1,uTexel=(2/W,2/H),uPlanes=(.05,512.)); va['up'].render(vertices=3)
    if flakes:
        main.use(); c.enable_only(moderngl.BLEND|moderngl.DEPTH_TEST); c.depth_func='<='; main.depth_mask=False; c.blend_func=(moderngl.SRC_ALPHA,moderngl.ONE_MINUS_SRC_ALPHA); p=P['flakes']; L.use(1); put(p,uLight=1,uCamera=tuple(eye),uSize=(X,Y,Z),uAt=tuple(eye%128),uDrift=(3.,-7.,2.),uWind=(.6,-1.2,.3),uSky=(.078,.112,.16),uGlitter=0.,uTime=100.,uPixel=2/H,uLamps=0); p['uView'].write(M4(m)); send(p); va['flakes'].render(vertices=int(36000*flakes)*6); main.depth_mask=True
    c.enable_only(moderngl.NOTHING); c.copy_framebuffer(copy,out); copy.build_mipmaps(); copy.filter=(moderngl.LINEAR_MIPMAP_LINEAR,moderngl.LINEAR); ff.use(); p=P['grade']; copy.use(0); copy.use(1); put(p,uColor=0,uGlow=1,uStrength=1.,uNight=1.,uCold=1.,uTime=3.,uFear=0.,uShock=0.,uEyes=1.,uBlack=0.,uLids=1.,uBlood=0.); va['grade'].render(vertices=3); c.finish()
    im=np.frombuffer(final.read(),np.uint8).reshape(H,W,4)[::-1,:,:3]; copy.filter=(moderngl.LINEAR,)*2
    return Image.fromarray(im.copy())
eye=[48.5,G+1.62,48.5]
def mine(yaw,pitch,off=.3):
    _,_,d,s=mats(yaw,pitch); return (np.array(eye)+s*off+[0,-.24,0]+d*.15,d)
def friend(x,z,yaw,pitch=-4):
    _,_,d,s=mats(yaw,pitch); return (np.array([x,G+1.24,z])+s*.3+d*.45,d)
shots=[('Без фонарика',lambda:shot(eye,8,-4,[])),('Свой луч',lambda:shot(eye,8,-4,[mine(8,-4)])),('Свой луч в снегопад',lambda:shot(eye,8,-4,[mine(8,-4)],murk=1.75,flakes=1.)),
 ('Луч друга сбоку, видно раньше друга',lambda:shot(eye,8,-3,[friend(40,66,100)])),('Друг светит из-за стволов: тени',lambda:shot(eye,8,-3,[friend(56,60,238,-7)])),('Луч под ноги',lambda:shot(eye,8,-38,[mine(8,-38)]))]
os.makedirs(OUT,exist_ok=True); sheet=Image.new('RGB',(W*2+6,(H+3)*3)); f=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',22)
for i,(name,fn) in enumerate(shots):
    im=fn(); q=np.asarray(im).astype(float).mean(2); print(f'{name}: средняя яркость {q.mean():.1f}, самая яркая точка {q.max():.0f}, середина {q[H//2-30:H//2+30,W//2-30:W//2+30].mean():.0f}, край {q[:,:80].mean():.0f}')
    ImageDraw.Draw(im).text((14,10),name,(235,235,235),f); sheet.paste(im,((i%2)*(W+6),(i//2)*(H+3)))
sheet.save(f'{OUT}/луч.jpg',quality=90)
