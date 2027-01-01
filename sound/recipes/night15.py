"""1.5.0: рывок, когда он разрывает, и настольный вентилятор. Только живые записи.
blender -b --python-exit-code 1 --python sound/recipes/night15.py"""
import sys; sys.path.insert(0, 'sound')
from kit import *
import glob

RAW = 'sound/raw/sonniss-gdc-2026/'
def raw(mask, **kw):
    return load(sorted(glob.glob(str(ROOT / RAW / mask)))[0], **kw)

velcro = trim(raw('InMotionAudio - Velcro/OBJTape_VelcroRip29*'))
pull = raw('InMotionAudio - Velcro/OBJTape_VelcroSqueeze01*', dur=2)
coat = trim(raw('InMotionAudio - Foley T-Shirt/FOLYClth_ClothMovement29*'))
wet = trim(raw('*Halloween*/GORESplt_Gore Designed*Smash 01*'))
ice = trim(raw('Alexander Kopeikin*/ice, crack, ice block snapping-001.wav'))
fell = trim(raw('Epic Stock Media - Tower Defense Game/WOODImpt_Hit Blood Spill*03*'))

def norm(x): return x / np.max(np.abs(x))
strain = fade(speed(norm(trim(pull)), .8)[:secs(.12)], .03, .03)
for i, (k, late) in enumerate(((.62, .0), (.54, .02)), 1):
    tear = drive(band(speed(norm(velcro), k), 90, 6500), 2.2)          # липучка вдвое медленнее - это рвётся толстая ткань
    low = drive(band(speed(norm(velcro), k * .55), 60, 2600), 2)
    hurry = fade(speed(norm(coat), .8)[:secs(.5)], .01, .2)
    x = mix((hurry, -12), (strain, -4), (tear, 0, .09), (low, -4, .12 + late), (speed(norm(ice), .7), -5, .17 + late),
            (band(speed(norm(wet), .8)[:secs(.6)], 60, 1800), -15, .19 + late), (speed(norm(ice), .5), -9, .33 + late))
    save(level(fade(trim(x, -44)[:secs(1.1)], .002, .5), -15), f'intruder/rip_{i}')

fan = raw('344 Audio - Car Foley Vol. 1/VEHInt_CLIMATE CONTROL SYSTEM, FAN SPEED DIAL, FAST*')
fridge = sorted(glob.glob(str(ROOT / RAW / 'Jake Fielding - Fridge Hums*/*.wav')))
for f in fridge: print(pathlib.Path(f).name)
motor = load(fridge[0], dur=14)
n = len(fan)

def even(x, ms=250):
    """Ровная громкость: без вдохов и выдохов"""
    return x / np.maximum(follow(x, ms), np.max(follow(x, ms)) * .05)

body = band(fan[int(n * .6):int(n * .76)], 700, 6500, 2)
wind = even(air(norm(body), 60, win=.05, seed=5), 120)[:secs(12)]
hum = even(band(speed(motor, 1.25), 70, 900, 2), 200)[:secs(11)]
size = min(len(wind), len(hum))
t = np.arange(size) / SR
blades = 1 + .07 * np.sin(2 * np.pi * 23 * t)                          # лопасти мелькают слитно
x = mix((hum[:size], -9), (wind[:size] * blades, -4))
save(level(loop(x[secs(.3):-secs(.3)], 1.5), -36), 'fan_loop')
