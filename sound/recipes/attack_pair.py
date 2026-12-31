"""Две пробы захвата. blender -b --python-exit-code 1 --python sound/recipes/attack_pair.py"""
import sys, wave
sys.path.insert(0,'sound')
from kit import *
def raw(s,t=0,d=4):
    return load(next((ROOT/'sound/raw/sonniss-gdc-2026').rglob('*'+s+'*.wav')),t,d)
def fx(name):
    return load('sound/out/'+name+'.ogg')
def norm(x):
    x=x-np.mean(x)
    return x/(np.sqrt(np.mean(x*x))+.00001)
def clip(x,t,k=1,low=45,high=12500,r=.08):
    return norm(fade(band(speed(x,k)[:secs(t)],low,high),.002,r))
def write(name,x,t):
    x=fade(x[:secs(t)],.002,.022)
    x=np.pad(x,(0,secs(t)-len(x)))
    with wave.open('build/scares/'+name+'.wav','wb') as w:
        w.setparams((1,2,SR,0,'NONE',''))
        w.writeframes((np.clip(x,-1,1)*32767).astype('<i2').tobytes())
def shape(x,points):
    return x*np.interp(np.arange(len(x))/SR,*zip(*points))
def limit(x,drive):
    x=band(x,40,14500)
    return .79*np.tanh(drive*x)
a=load('sound/raw/от-тебя/skrimer-frogo.mp3')
b=load('sound/raw/от-тебя/skrimer-smile.mp3',.17)
box=trim(raw('NoiseBoxHit_10'),-32)
throat=trim(raw('Werewolf Growl Menacing'),-32)
radio=raw('Radio Ham Loop',1,8)
metal=raw('Psycho Glitched Screechy',7,4)
# Низкая гортань в противоход верхнему крику, две смычки челюсти.
jaw=mix((clip(b,1.08,[1.08,1.21,.79,.57],110,11200,.024),-2),
        (clip(a,.95,[.74,.83,.54],64,2100),-4,.014),
        (clip(throat,1.1,1.25,65,1850),-5,.026),
        (clip(box,.52,.68,48,510),-4),
        (clip(metal,.81,1.33,540,4600),-13,.055))
jaw=shape(jaw,[(0,1),(.23,1),(.262,.36),(.285,1),(.68,.91),(.71,.24),(.745,1),(.984,1),(1.02,0)])
jaw=limit(mix((jaw,0),(clip(fx('bite_2'),.22,.91,65,4650,.05),-2,.97)),.9)
# Заедает один и тот же фрагмент. Длина петли растёт, пока мотор ленты теряет обороты.
cry=clip(a[secs(.71):],.51,.72,90,6800,.018)
i=np.arange(secs(2.12))/SR
rate=np.interp(i,[0,.48,1.3,1.7,2.12],[1,1,.91,.57,.22])
phase=np.cumsum(rate*(1+.013*np.sin(2*np.pi*5.8*i)))/SR
cycle=phase%.071
stuck=np.interp(cycle*SR,np.arange(secs(.071)),cry[secs(.142):secs(.142)+secs(.071)])
stuck*=np.minimum(1,np.minimum(cycle,.071-cycle)/.0016)
stuck=shape(stuck,[(0,1),(.43,.85),(.46,.07),(.53,.9),(1.32,.75),(2.11,.04)])
lock=mix((cry[:secs(.18)],-3),(stuck,-3,.165),(clip(radio,2.34,.84,300,6800),-13),
 (clip(box,1.45,.41,45,240),-6),(clip(metal,1.96,.52,280,2300),-11,.06),
 (clip(fx('tablet_static'),.135,1.37),-3,.135),(clip(fx('tablet_static'),.12,.91),-2,2.18))
lock=limit(lock,.68)
# Игровые версии. Сохраняем разницу между ударами и провалами, оставляем запас после Vorbis.
if '--game' in sys.argv:
    import shutil
    def game(name, duration, *parts):
        x=band(mix(*parts)[:secs(duration)],48,13700)
        x-=.23*band(x,2850,5100)
        x=fade(.74*np.tanh(.98*x),.0015,.04)
        path=save(x,name,160000)
        shutil.copyfile(path,ROOT/'src/main/resources/assets/slavikihorror/sounds/intruder'/path.name)

    # Челюсть щёлкает на первом кадре, обрывает крик и смыкается вторично.
    bite=fx('bite_2')
    game('screamer1',1.32,(norm(jaw),0),(clip(bite,.19,1.24,100,6500),-5),
         (clip(a[secs(.56):],.63,[1.39,1.05,.62],220,8800),-6,.284),
         (clip(throat,.53,.66,75,1090,.25),-6,.79),(clip(box,.31,.79,60,640),-6,.971))
    # Глухой рык, пауза и второй высокий голос с нисходящим хрипом.
    game('screamer2',1.65,(clip(a,.34,[.95,.63],85,5300,.032),0),
         (clip(box,.31,.6,55,430),-3),(clip(throat,1.21,[1.52,.78],60,2050,.24),-3,.403),
         (clip(b[secs(.14):],.88,[1.28,1.09,.69],190,10300,.13),0,.391),
         (clip(bite,.27,.86),-3,1.18),(clip(metal,.41,.59,460,2650,.24),-10,1.224))
    # Короткое заедание с обратным выбросом и обрывом контакта.
    game('tape_break',1.46,(clip(lock,1.34,[1.14,1.11,.88],90,7600,.04),0),
         (clip(jaw,.26,.98,100,5800,.05),-3),(clip(bite,.22,.74),-3,.49),
         (clip(b[secs(.3):secs(.92)][::-1],.44,1.34,270,6200),-6,.86),
         (clip(fx('tablet_static'),.14,1.55,380,7900),-4,1.31))
    # Длинный срыв скорости, второй голос уходит вниз, короткий стук в конце.
    game('tape_drag',2.28,(norm(lock),-1),(clip(a,.47,[1.16,.72],160,5100),-3),
         (clip(throat,1.25,[1.27,.52],70,1240,.35),-4,.48),
         (clip(jaw[secs(.22):],.8,[1.31,.56,.28],240,3500,.29),-7,.94),
         (clip(box,.26,.59,49,690),-3,2.01))
    # Близкие дубли с тем же тембром. Чуть расходятся высота голоса и момент второй атаки.
    for base, alt, rates, delay in [
        ('screamer1','jaw_close',[1.035,.993,.958,1.01],.965),
        ('screamer2','jaw_low',[.966,.97,1.025,.946],1.26),
        ('tape_break','tape_skip',[1.018,1.044,.984,.943],1.275),
        ('tape_drag','tape_slow',[.972,.989,.936,1.021],2.08)]:
        x=speed(load('sound/out/'+base+'.ogg'),rates)
        detail=bite if alt.startswith('jaw') else fx('tablet_static')
        game(alt,len(x)/SR,(norm(x),-1.6),(clip(detail,.14,.91,120,4900),-12,delay))
else:
    wind=clip(load('build/studio-sounds/ambientsounds/sounds/wind/light-wind.ogg'),2,.91,90,4000,.35)
    outside=mix((wind,-32),(clip(fx('step_a2'),.32),-25,.26),(clip(fx('step_a5'),.29),-22,.78),
     (clip(fx('catch'),.36),-18,1.39),(clip(fx('inhale'),.39,1.12,120,4100,.045),-22,1.52),
     (jaw,0,2),(clip(fx('dark'),.81,1,50,300,.43),-23,3.21))
    write('jaw',jaw,1.21)
    write('outside',outside,4.2)
    write('lock',lock,2.35)
    inside=mix((clip(radio,3.01,1,470,4400),-40),(clip(fx('dread_b_breath'),2.2,.97,130,1600,.55),-32,.1),
     (clip(fx('step_w3'),.43),-29,.4),(clip(fx('step_w2'),.41),-28,.83),
     (clip(fx('knock_glass1'),.29,.68),-24,1.68),(clip(fx('catch'),.29,.9),-15,2.68),
     (lock,0,3),(clip(radio,.48,.51,150,2300,.25),-34,5.39))
    write('inside',inside,6)
