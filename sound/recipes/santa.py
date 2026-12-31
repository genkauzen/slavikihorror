"""Упряжка пролетает над лесом: живые бубенцы (Freesound CC0, beerbelly38), сани и ветер (Sonniss 2026).
santa_1..3 - хороший пролёт на выбор, santa_break_1..2 - тот же, но звук ломается. В мод после «да»."""
import sys
sys.path.insert(0, 'sound')
from kit import *
RAW, FS = ROOT / 'sound/raw/sonniss-gdc-2026', ROOT / 'sound/raw/freesound-sleigh'
T = 24


def rec(part, **kw):
    f = sorted(p for p in RAW.rglob('*.wav') if part in p.name)
    assert f, part
    return load(f[0], **kw)


def fill(x, t):
    x = loop(trim(x, -40), .6)
    return np.tile(x, int(np.ceil(secs(t) / len(x))) + 1)[:secs(t)]


def fly(x, top=.5, low=900, far=.05):
    """Издалека - над головой - вдаль: громкость и верх приходят и уходят, высота чуть падает после пролёта"""
    n = len(x)
    t = np.linspace(-1, 1, n) + (1 - 2 * top)
    near = 1 / (1 + (t / .22) ** 2)
    near = far + (1 - far) * near
    dull = band(x, 200, low * 2.2)
    out = (dull * (1 - near) + x * near) * near ** .75
    k = 1.035 - .07 / (1 + np.exp(-np.linspace(-1, 1, 400) * 9))
    return speed(out, k)


bells, bells2 = load(FS / '550320.mp3'), load(FS / '550317.mp3')
wind = band(fill(rec('ChimneyWind05', start=20, dur=30), T), 150, 2500)
sled = fill(rec('Sleigh Movement, Pulling'), T)
magic = rec('Magic Christmas Bells 2')
light = level(fill(bells, T), -20)
heavy = level(mix((level(fill(speed(bells2, .72), T), -20), 0), (level(fill(speed(bells, .9), T), -20), -9)), -20)


def done(x, name, loud=-19):
    x = level(fade(x, 1.5, 2.5), loud)
    first = int(np.argmax(np.abs(x) > 10 ** (-48 / 20)))      # начало громкости записи игра приняла бы за опоздание
    save(fade(x[max(0, first - secs(.02)):], .02, .01), name)


# 1: лёгкие бубенцы рысью, немного ветра
v1 = mix((light, 0), (level(wind, -20), -17))
done(fly(v1), 'santa_1')
# 2: старые тяжёлые бубенцы, скрип полозьев
v2 = mix((heavy, 0), (level(sled, -20), -11), (level(wind, -20), -15))
done(fly(v2), 'santa_2')
# 3: как первый, над головой рассыпается праздничный перезвон
m = np.zeros(secs(T)); g = level(trim(magic, -40), -20); s = secs(8); g = g[:len(m) - s]; m[s:s + len(g)] = g
done(fly(mix((light, -1), (m, -5), (level(wind, -20), -17))), 'santa_3')

# сломался 1: лента тянет, бубенцы всё ниже и ниже, рывок - и тишина посреди звона
a = fly(mix((light, 0), (level(sled, -20), -14), (level(wind, -20), -17)), top=.55)
cut = secs(11.5)
k = np.interp(np.linspace(0, 1, 300), [0, .3, .38, .55, .62, .8, 1], [1, .93, 1.02, .7, .78, .45, .22])
tail = speed(a[cut:cut + secs(5)], k)
tail = tail[:secs(8.2)]
tail[-secs(.012):] *= np.linspace(1, 0, secs(.012))
one = level(speed(trim(bells[secs(3):secs(4.2)], -35), .5), -34)
done(mix((np.concatenate([a[:cut], tail]), 0), (fade(one, .003, .6), 0, 11.5 + len(tail) / SR + 2.2)), 'santa_break_1')

# сломался 2: бубенцы спотыкаются, пропадают куски, последние звенят вразнобой и далеко внизу
b = a[:secs(18)].copy()
rng = np.random.default_rng(4)
at = 10.5
while at < 17.6:
    d = .08 + .5 * (at - 10.5) / 7 * rng.random() + .06
    i, j = secs(at), min(len(b), secs(at + d))
    e = np.ones(j - i); r = min(secs(.012), (j - i) // 2); e[:] = 0; e[:r] = np.linspace(1, 0, r); e[-r:] = np.linspace(0, 1, r)
    b[i:j] *= e
    at += d + .5 * (1 - (at - 10.5) / 8) * (.4 + rng.random())
low = [(level(fade(speed(trim(bells2[secs(2 + i * 1.3):secs(3 + i * 1.3)], -35), .62 - .06 * i), .003, .5), -30 - 2 * i), 0, 17.4 + 1.3 * i + .4 * rng.random()) for i in range(4)]
done(mix((fade(b, .01, .3), 0), *low), 'santa_break_2')
