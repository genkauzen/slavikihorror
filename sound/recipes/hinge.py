"""Тихая петля и удар по дереву. Запуск через Blender из корня."""
import sys, shutil
sys.path.insert(0, 'sound')
from kit import *

def layer(x, rate, lo, hi):
    x = fade(band(speed(x, rate), lo, hi), .007, .046)
    return x / (np.max(np.abs(x)) + 1e-6)

def put(x, space, name):
    path = save(.75 * x / np.max(np.abs(x)), name, 144000)
    shutil.copyfile(path, ROOT / 'src/main/resources/assets' / space / 'sounds' / (name + '.ogg'))

seat = load(next((ROOT/'sound/raw').rglob('*Creaky Seat*')))
wood = load('sound/raw/от-тебя/knock-on-the-wooden-door.mp3')
for i, offset in enumerate([.425, 2.27], 1):
    piece = seat[secs(offset):secs(offset+.65)]
    hinge = mix((layer(piece, [.84, .68, .92, .75], 145, 6200), 0),
                (layer(piece, [.73, .57, .77], 72, 1050), -5, .026))
    t = np.arange(len(hinge)) / SR
    pitch = np.interp(t, [0,.17,.4,.52,.8,1], [451,558,503,512,354,298])*[1,.81][i-1]
    phase = 2*np.pi*np.cumsum(pitch*(1+.015*np.sin(t*82)+.007*np.sin(t*143)))/SR
    env = np.interp(t, [0,.08,.28,.35,.41,.66,.81,1], [0,.12,.034,.001,.066,.088,0,0])
    rasp = env * (np.sin(phase)+.36*np.sin(2*phase)+.14*np.sin(3*phase))*(.73+.27*np.sin(phase/18))
    put(fade(hinge + rasp, .004, .085), 'slaviki_home', 'hinge'+str(i))
    piece = wood[secs(.2*(i-1)):secs(.2*i)]
    put(mix((layer(piece, .92, 60, 5200),0),(layer(piece,.64,58,680),-3,.008)), 'slavikihorror','intruder/knock_wood'+str(i))
