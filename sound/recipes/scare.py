"""Скример и смерть (на выбор, 24.12.2026): хватка, вдох перед криком, крик в три слоя, укус, жевание, проглотил.
Основа крика - записи, что прислал человек; остальное живые записи Sonniss 2026."""
import sys
sys.path.insert(0, 'sound')
from kit import *
RAW = ROOT / 'sound/raw/sonniss-gdc-2026'


def rec(part, start=0, dur=None, k=1, hz=(30, 16000), gain=0):
    f = sorted(p for p in RAW.rglob('*.wav') if part in p.name)
    assert f, part
    x = band(speed(load(f[0], start=start, dur=dur), k), *hz)
    if gain: x = drive(x, db(gain))
    return level(fade(x, .002, min(.08, len(x) / SR / 4)), -16, -1)


def hot(x, dur, pre=.01):
    """Кусок от самого громкого удара записи"""
    i = int(np.argmax(follow(x, 8)))
    return fade(x[max(0, i - secs(pre)):i + secs(dur)], .002, dur * .4)


smack = trim(rec('Light Hit Delay Crunchy Vintage', hz=(60, 7000)), -30)
cloth = rec('Cloth Canvas Bag', k=.75, hz=(200, 6000))
gore = trim(rec('Gore Designed Transient', hz=(40, 9000)), -35)
splat = trim(rec('Blood Spill Splat', k=.8), -35)
bass = hot(rec('Bass Drop & Downer Slow 07', hz=(28, 160), gain=3), 1.4)
box = trim(rec('NoiseBoxHit_10', k=.8, hz=(50, 6000)), -35)
box2 = trim(rec('NoiseBoxHit_36', k=.7, hz=(50, 5000)), -35)
moan = rec('Metal Scrape Low Tonal LFE 4', dur=6, k=.9, hz=(60, 3000), gain=4)
snap = hot(rec('ice block snapping', k=.62, hz=(90, 7000), gain=4), .35)
snap2 = hot(rec('fissure, fast, hard', k=.7, hz=(120, 8000), gain=3), .4)
whistle = rec('Aztec Death Whistle Drone_05', start=3, dur=4, k=1.35, hz=(500, 9000), gain=5)
meat = rec('Dinosaur Eating Meat 01', k=.95, hz=(60, 9000))
water = trim(rec('Impact Water Deep Submerge', hz=(30, 900)), -35)
crys = [load(f'sound/raw/от-тебя/{c}.mp3')[secs(a):secs(b)] for c, a, b in (('skrimer-frogo', 0, 2.6), ('skrimer-smile', .17, 2.04))]

dull = lambda x, top: band(x, 45, top)
neck = dull(speed(snap, .8), 1700)       # не щепки, а сустав: верх срезан
# хватка: ладонь глухо на висок, через 0.2 с вторая на затылок, ткань, хруст шеи
save(level(fade(mix((dull(speed(smack, .7), 1500)[:secs(.5)], 0), (cloth, -4, .02), (dull(speed(smack, .55), 1300)[:secs(.6)], 1, .2),
                    (cloth, -5, .23), (neck[:secs(.35)], -7, .24), (bass[:secs(.4)], -12, .2)), .003, .3), -17, -3), 'catch')
# вдох: горло. Оба крика ниже на терцию и задом наперёд, под ними мокрый хрип; растёт и обрывается ровно в удар
t = .55
rev = lambda x: x[:secs(t)][::-1]
up = env([(0, 0), (t * .5, .2), (t - .01, 1), (t, 0)], t)
throat = level(band(speed(crys[1], .62), 120, 2400), -16)
save(level(mix((rev(throat) * up, 0), (rev(level(band(speed(crys[0], .7), 150, 1800), -16)) * up, -5), (rev(level(dull(meat[secs(4):secs(5)], 2500), -18)) * up, -7)), -22, -6), 'inhale')


def choke(x, at, dur):
    """Крик захлёбывается: провалы всё чаще, пока не оборвётся"""
    k = np.ones(len(x))
    n = np.arange(max(0, len(x) - secs(at))) / SR
    k[secs(at):] = 1 - .75 * (np.sin(2 * np.pi * (9 * n + 14 * n * n)) > .1)
    return x * np.convolve(k, np.ones(secs(.008)) / secs(.008), 'same')


lows = level(drive(band(speed(level(crys[0], -14), .78), 80, 1400), db(6)), -16, -1)
for n, (cry, mate, share) in enumerate(((crys[0], crys[1], -7), (crys[1], crys[0], -11)), 1):
    cry, mate = level(cry, -14, -1), level(mate, -14, -1)
    # голос впереди: шумная полоса 3-6 кГц приглушена, снизу глотка, железо и удар только в начале
    voice = mix((cry, 0), (band(cry, 3000, 6000), -5.5)) - band(cry, 3000, 6000) * .9
    x = mix((voice, 0), (mate, share, .02), (lows, -6), (dull(box, 900), -7), (bass[:secs(.7)], -8), (moan[:secs(.5)], -14))[:secs(1.2)]
    save(level(fade(band(choke(x, .92, .28), 35, 14000), .002, .03), -13, -2), f'scream_{n}')
# темнота: уши заложило, глухие неровные удары
hits = mix((dull(box2, 260), 0), (dull(box2, 220), -5, .62), (dull(box2, 200), -9, 1.05))
save(level(fade(mix((hits, 0), (band(bass, 35, 120), -4))[:secs(2.6)], .002, 1), -20, -4), 'dark')
# укус: один перелом, потом мокрый разрыв и рывок
wet = lambda s, d: level(band(meat[secs(s):secs(s + d)], 80, 6000), -15)
for n, (bone, s) in enumerate(((speed(snap2, .75), 1.2), (speed(snap, .7), 6.1)), 1):
    x = mix((dull(bone, 2200), -3), (gore, -2), (splat, -2, .03), (wet(s, .8), -3, .10), (dull(bone, 1500)[:secs(.2)], -10, .30), (cloth, -12, .14), (bass[:secs(.3)], -10))
    save(level(fade(x, .001, .3), -15, -2), f'bite_{n}')
save(level(fade(dull(meat[secs(9.7):secs(11.4)], 5000), .05, .3), -20, -4), 'chew')
# проглотил: глухо, изнутри, и всё глохнет
x = mix((dull(snap2, 1200), -3), (gore, -2, .02), (wet(3, 1.2), -4, .2), (band(water, 40, 500), -6, .7))
save(level(fade(band(speed(band(x, 38, 1500), .85), 38, 1500)[:secs(2.0)], .001, .8), -17, -3), 'devour')
