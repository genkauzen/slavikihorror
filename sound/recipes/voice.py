"""Intruder. Звук после смерти выбрал человек из сырых записей, крики в yours.py. Лист, правки и отбор шагов: шесть прослушиваний GPT-6.3 Astra (tools/listen.py), времена ударов сверены по громкости.
Он пугает сходством с человеком: ходит, дышит и прислушивается как человек, а кричит только при убийстве.
Слой: запись, начало, длительность, скорость, полоса, перегруз дБ, уровень дБ, сдвиг[, растяжение]."""
import sys
sys.path.insert(0, 'sound')
from kit import *
RAW = ROOT / 'sound/raw/sonniss-gdc-2026'
DRONE, CLOTH = 'Death Whistle Drone', 'Cloth Canvas Bag'
GROUND, FLOOR, SNAP = 'FFG002', 'FFW003', 'ice block snapping'
used = {}


def src(name, part):
    f = sorted(p for p in RAW.rglob('*.wav') if part in p.name)
    assert f, part
    if f[0] not in used.setdefault(name, []): used[name].append(f[0])
    return f[0]


def layer(name, part, start, dur, k=1, hz=(30, 16000), gain=0, db_=0, at=0, long=1):
    x = speed(load(src(name, part), start=start, dur=dur), k)
    if long != 1: x = stretch(x, long)
    x = level(band(x, *hz), -16, -1)
    if gain: x = level(drive(x, db(gain)), -16, -1)
    return fade(x, .003, min(.06, len(x) / SR / 4)), db_, at


def cue(name, length, curve, loud, *layers, start=.002, end=.03):
    x = mix(*(layer(name, *l) for l in layers))[:secs(length)]
    x = np.pad(x, (0, secs(length) - len(x)))
    x = x * db(np.interp(np.arange(len(x)) / SR, [c[0] for c in curve], [c[1] for c in curve]))
    save(level(fade(x, start, end), loud, -1.8), name)


# --- после смерти: протяжный свисток фоном, запись целиком ---
save(level(fade(trim(load(src('after', DRONE)), -55), .15, .5), -20, -3), 'after')

# --- вплотную: шорох костюма и три стука в дверцу ---
tap = lambda at, d: (FLOOR, 10.09, .13, 1.15, (140, 1500), 0, d, at)   # костяшками по дереву: глухо и коротко
cue('draft_near_a', 2.3, [(0, 0), (2.3, 0)], -18,
    (CLOTH, .06, .4, .62, (200, 2600), 0, -13, 0), tap(.6, -5), tap(.98, -4), tap(1.95, 0), end=.1)
# --- за спиной: последний шаг; или подбежал и замер ---
cue('draft_back_a', 1.1, [(0, 0), (.3, -1), (1.1, -16)], -14,
    (FLOOR, 2.43, .49, .88, (85, 3800), 1, 0, 0), (FLOOR, 2.43, .34, .65, (38, 150), 2, -10, .008),
    (CLOTH, .06, .4, .66, (220, 4300), 0, -11, .24), end=.2)
run = lambda hit, at, d: ((GROUND, hit - .02, .3, .95, (85, 4300), 1, d, at), (GROUND, hit - .02, .25, .67, (40, 145), 3, d - 7, at + .006))
cue('draft_back_b', 1.9, [(0, 0), (1.9, 0)], -14,
    *run(1.60, 0, -9), *run(2.73, .3, -6), *run(5.74, .58, -4), *run(6.62, .85, -1), *run(13.69, 1.13, 0),
    (CLOTH, .06, .4, .7, (220, 4300), 0, -13, 1.24), end=.2)

# --- далеко: между деревьями идёт что-то тяжёлое ---
far = lambda hit, k, at, d: ((GROUND, hit - .03, .42, k, (90, 1100), 0, d, at), (GROUND, hit - .03, .3, .58, (48, 125), 3, d - 6, at + .01))
# Человеческий крик издалека пробовали трижды: из этих записей выходит зверь или полицейский. Нужна запись живого мужского крика.
cue('draft_deep', 3.9, [(0, 0), (.8, -4), (1.2, -30), (2.8, -30), (2.87, -2), (3.9, -10)], -18,
    (SNAP, .5, .25, .87, (180, 2100), 2, -2, .02), *far(1.6, .85, 0, -7), *far(5.74, .9, 2.87, -2), end=.4)

# --- шаги: 6 настоящих ударов подошвы на землю и 6 на пол, под каждым его же замедленный низ ---
for kind, part, hits, k, hz, lk, lhz, foot, late in (
        ('g', GROUND, (5.74, 6.62, 12.0, 13.69, 7.27, 3.52), .98, (85, 4300), .67, (40, 145), -10, .006),
        ('w', FLOOR, (2.46, 7.85, 4.89, 9.85, 12.32, 13.37), .96, (75, 3800), .65, (38, 150), -10, .008)):
    for n, hit in enumerate(hits, 1):
        cue(f'step_{kind}{n}', .5, [(0, 0), (.09, -1), (.25, -8), (.45, -30)], -15,
            (part, hit - .02, .42, k, hz, 1, 0, 0), (part, hit - .02, .3, lk, lhz, 2, foot, late), end=.1)
