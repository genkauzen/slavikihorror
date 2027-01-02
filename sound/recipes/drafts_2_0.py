"""Переделка черновых звуков 2.0. Запуск из корня:
blender -b --factory-startup --python-exit-code 1 --python sound/recipes/drafts_2_0.py. Пишет в build/work/sounds2, в мод копировать руками."""
import pathlib, sys
sys.dont_write_bytecode = True
ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'sound'))
from kit import *
import aud

W = ROOT / 'build/work/sounds2'
OUT, CAND = W / 'assets', W / 'an/cand'
FS = ROOT / 'sound/raw/freesound-v2'
SON = ROOT / 'sound/raw/sonniss-gdc-2026'


def one(base, part):
    hit = sorted(base.rglob(f'*{part}*'))
    if not hit: raise FileNotFoundError(part)
    return hit[0]


def F(num, a=0.0, b=None): return load(one(FS, f'{num}_'), a, None if b is None else b - a)
def S(part, a=0.0, b=None): return load(one(SON, part), a, None if b is None else b - a)
def lv(x, rms): return level(x, rms=rms, peak=-2.0)
def rms(x, r): return x * db(r) / (np.sqrt(np.mean(x ** 2)) + 1e-9)


def shot(x, r_, a=0.004, r=0.06, lo=50, hi=None):
    x = band(x, lo, hi, 2)
    return lv(fade(trim(x, -45), a, r), r_)


def cyc(x, r_, cross=0.4, lo=50, hi=None):
    return lv(loop(band(x - x.mean(), lo, hi, 2), cross), r_)


def flat(x, win=0.25, amount=0.7):
    """Выровнять медленные провалы громкости, чтобы петля не 'дышала'."""
    e = follow(x, win * 1000)
    return x * (np.median(e) / (e + 1e-6)) ** amount


def write(x, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    if not np.all(np.isfinite(x)): raise ValueError(path)
    aud.Sound.buffer(np.ascontiguousarray(x, np.float32).reshape(-1, 1), SR).write(
        str(path), SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 96000)


def save(x, ns, name): write(x, OUT / ns / 'sounds' / f'{name}.ogg')
def cand(x, name): write(x, CAND / f'{name}.ogg')


def throb(x, hz, depth, phase=0.0):
    t = np.arange(len(x)) / SR
    return x * (1 + depth * np.sin(2 * np.pi * hz * t + phase))


# ---------- езда под нагрузкой ----------
def labour(src, lo_k, hi_k, seconds, cross):
    """Обороты проседают и натужно набираются: период ровно в длину петли."""
    t = np.linspace(0, 1, 400)
    period = seconds
    n = (seconds + cross) / period
    ph = 2 * np.pi * t * n
    k = (lo_k + hi_k) / 2 + (hi_k - lo_k) / 2 * (0.7 * np.sin(ph) + 0.3 * np.sin(3 * ph + 1.3))
    y = speed(src, k)
    return y[:secs(seconds + cross)]


def drive_a():
    y = labour(flat(F(450948, 3.0, 20.0)), 1.28, 1.62, 5.0, 0.5)
    y = drive(band(y, 55, 7000, 2), 2.4)
    low = band(y, 60, 260, 2)
    snow = rms(band(F(450718, 28.0, 33.5), 900, 6000, 2), -36)[:len(y)]
    return cyc(mix((y, 0), (low, -4), (snow / db(-18), -30)), -24, 0.5, lo=50)


def drive_b():
    y = labour(flat(F(450984, 44.0, 57.0)), 0.70, 0.88, 5.0, 0.5)
    y = drive(band(y, 50, 5500, 2), 2.8)
    y = throb(throb(y, 11.0, 0.22), 1.4, 0.15, 0.7)
    return cyc(y, -24, 0.5)


cand(drive_a(), 'drive_a')
cand(drive_b(), 'drive_b')


# ---------- бензин в бак ----------
def flow(x, extra):
    y = flat(x, 0.3, 0.6)
    return cyc(mix((y, 0), (extra, -6)), -31, 0.5, lo=110, hi=9000)


def notch(x, f0, width):
    n = len(x) + secs(0.2)
    f = np.fft.rfftfreq(n, 1 / SR)
    g = 1 - 0.95 * np.exp(-((f - f0) / width) ** 2)
    return np.fft.irfft(np.fft.rfft(x, n) * g, n)[:len(x)]


fill = notch(notch(F(787479, 60.0, 65.0), 3500, 350), 11700, 900)
cand(cyc(flat(fill, 0.3, 0.5), -31, 0.5, lo=140, hi=9000), 'pump_a')
g = F(451551, 14.0, 19.0)
cand(cyc(notch(flat(g, 0.3, 0.5), 8900, 600), -31, 0.5, lo=140, hi=8000), 'pump_b')


# ---------- отвал по асфальту ----------
def scrape():
    n = secs(5.6)
    drag = rms(S('Large Metal Box, Drag', 34.0, 39.6), -22)[:n]
    drag = drive(drag, 2.5)
    rough = rms(band(F(450718, 28.0, 33.6), 350, 7000, 2), -24)[:n]
    # шершавость: зерно асфальта, неровная амплитуда
    grain = band(noise(5.6, 11), 1, 22, 2)
    grain = np.clip(1 + 0.55 * grain / np.std(grain), 0.25, 2.2)
    grit = rms(band(F(268056, 0.0, 34.0), 500, 8000, 2), -30)
    squeal = rms(band(S('Metal Scrape Low Tonal', 1.0, 3.4), 180, 5000, 2), -28)
    y = mix((drag * grain[:len(drag)], 0), (rough * grain[:len(rough)], -1), (squeal, -8, 0.4), (squeal, -11, 3.0))[:n]
    hit = fade(trim(band(S('Metal Hit Thud Thump Low Ring', 0, 0.6), 80, 4000, 2), -40), 0.002, 0.2)
    hit = hit / np.max(np.abs(hit)) * np.percentile(np.abs(y), 99.5)
    i = int(np.argmax(np.abs(grit))); ice = fade(grit[max(0, i - secs(0.01)):i + secs(0.3)], 0.002, 0.1)
    ice = ice / np.max(np.abs(ice)) * np.percentile(np.abs(y), 99.5)
    for t, h, g_ in [(0.7, hit, -1), (1.55, ice, 0), (2.25, hit, -6), (3.45, ice, -3), (4.15, hit, 1), (4.75, ice, -5)]:
        s = secs(t); y[s:s + len(h)] += h[:n - s] * db(g_)
    return cyc(y, -25, 0.5, lo=70, hi=9000)


cand(scrape(), 'scrape_a')


# ---------- треск ствола ----------
def crack(x, k=1.0, r_=-23):
    x = speed(x, k) if k != 1.0 else x
    x = band(x, 70, 9000, 2)
    return lv(fade(room(trim(x, -38), 0.7, 0.16, 3500), 0.003, 0.4), r_)


cand(crack(F(354104, 2.22, 3.6), 0.9), 'crack_1')
cand(crack(F(183453, 0.98, 1.63), 0.72), 'crack_2')
cand(crack(F(183450, 0.08, 1.0), 0.7), 'crack_3')


# ---------- звон мороза ----------
def ring():
    glass = F(549899)
    i = int(np.argmax(np.abs(glass)))
    sus = glass[i + secs(0.08):i + secs(0.55)]
    sus = sus * (follow(sus[:], 40).max() / (follow(sus, 40) + 1e-5))   # убрать затухание
    t = air(sus, 24, win=0.25)[secs(0.5):secs(9.6)]
    t = flat(t, 0.5, 0.9)
    y = mix((rms(t, -30), 0), (rms(speed(t, 1.5), -30)[:secs(9.0)], -9))[:secs(9.0)]
    return cyc(y, -38, 1.0, lo=900, hi=9000)


cand(ring(), 'ring')


# ---------- сердце ----------
def heart():
    x = F(369017, 0.0, 0.9)
    lub, dub = fade(x[:secs(0.24)], 0.003, 0.06), fade(x[secs(0.29):secs(0.52)], 0.003, 0.08)
    lub, dub = lub / np.max(np.abs(lub)), dub / np.max(np.abs(dub))
    y = mix((lub, 0), (dub, -2, 0.32))
    y = drive(y, 3.0)
    click = band(y, 140, 900, 2)
    return shot(mix((y, 0), (click, 3)), -19, 0.003, 0.08, lo=35, hi=1400)


cand(heart(), 'heart')


# ---------- вентиль ----------
def valve():
    a = shot(speed(F(248021, 1.75, 2.45), 0.85), -26, 0.02, 0.12, lo=150)
    b = shot(speed(F(248021, 3.75, 4.6), 0.8), -24, 0.02, 0.15, lo=150)
    turn = shot(F(340643), -29, 0.02, 0.2, lo=100)
    return lv(fade(mix((a, 0), (turn, -3, 0.25), (b, 0, 0.9), (turn, -8, 1.6)), 0.005, 0.25), -26)


cand(valve(), 'valve')


# ---------- сиденье ----------
def seat():
    sit = shot(F(593145, 1.5, 3.4), -27, 0.03, 0.4, lo=45)
    creak = shot(F(151892, 1.72, 2.45), -34, 0.02, 0.15, lo=200)
    thud = shot(speed(F(593145, 1.62, 2.1), 0.75), -27, 0.005, 0.2, lo=50, hi=500)
    return lv(fade(mix((sit, 0), (thud, -2, 0.12), (creak, -2, 0.22)), 0.01, 0.3), -27)


cand(seat(), 'seat')


# ---------- второй проход (после прослушивания) ----------
def drive_c():
    two = labour(flat(F(450948, 3.0, 22.0), 0.25, 0.9), 1.85, 2.25, 5.0, 0.5)   # вой двухтактника
    body = labour(flat(F(450984, 44.0, 57.0)), 0.95, 1.10, 5.0, 0.5)
    snow = rms(band(F(450718, 28.0, 33.6), 1500, 8000, 2), -24)[:len(two)]
    y = mix((rms(two, -20), 0), (rms(body, -20), -6), (throb(snow, 17.0, 0.35), -7))[:len(two)]
    return cyc(drive(band(y, 70, 9000, 2), 1.8), -24, 0.5, lo=60)


def drive_d():
    x = flat(F(452098, 43.5, 52.0), 0.4, 1.0)
    y = labour(x, 1.0, 1.18, 5.0, 0.5)
    snow = rms(band(F(450718, 28.0, 33.6), 1500, 8000, 2), -24)[:len(y)]
    return cyc(mix((rms(y, -20), 0), (throb(snow, 17.0, 0.3), -9))[:len(y)], -24, 0.5, lo=60)


cand(drive_c(), 'drive_c')
cand(drive_d(), 'drive_d')


def scrape_b():
    n = secs(5.6)
    steel = rms(band(S('Large Metal Box, Drag', 40.0, 45.7), 250, 7000, 2), -22)[:n]
    ice = rms(band(speed(F(450718, 28.0, 33.0), 0.62), 200, 8000, 2), -22)[:n]
    ring_ = rms(band(stretch(S('Metal Scrape Low Tonal', 1.0, 3.0), 3.0), 300, 4500, 2), -26)[:n]
    grain = band(noise(5.6, 7), 3, 45, 2)
    grain = np.clip(1 + 0.6 * grain / np.std(grain), 0.3, 2.3)
    y = mix((flat(steel), 0), (flat(ice), -1), (ring_, -4))[:n]
    y = drive(y * grain[:len(y)], 2.2)
    hit = fade(trim(band(S('Metal Hit Thud Thump Low Ring', 0, 0.35), 180, 5000, 2), -35), 0.002, 0.15)
    hit = hit / np.max(np.abs(hit)) * np.percentile(np.abs(y), 99.8)
    for t, g_, k in [(0.6, 0, 1.0), (1.35, -4, 1.4), (2.6, 2, 0.85), (3.05, -5, 1.2), (4.4, 0, 1.1)]:
        h = speed(hit, k); s = secs(t); y[s:s + len(h)] += h[:len(y) - s] * db(g_)
    return cyc(y, -25, 0.5, lo=140, hi=9000)


cand(scrape_b(), 'scrape_b')


def tension(main, fibres):
    """Сначала волокна натягиваются (тихий медленный скрип-потрескивание), потом один раскол."""
    f = fade(trim(band(fibres, 150, 7000, 2), -40), 0.15, 0.04)
    f = f / np.max(np.abs(f)) * 0.16
    m = fade(trim(band(main, 70, 9000, 2), -38), 0.002, 0.12)
    y = mix((f, 0), (m / np.max(np.abs(m)), 0, len(f) / SR - 0.02))
    return lv(fade(room(y, 0.6, 0.13, 3500), 0.003, 0.35), -23)


fib = F(354104, 0.05, 2.1)
cand(tension(speed(F(183453, 0.98, 1.38), 0.65), speed(fib[:secs(0.7)], 0.8)), 'crack_4')
cand(tension(speed(F(183453, 0.05, 0.5), 0.7), speed(fib[secs(1.0):secs(1.6)], 0.75)), 'crack_5')
cand(tension(speed(F(354104, 2.22, 2.62), 0.8), speed(F(354104, 1.25, 1.9), 0.65)), 'crack_6')


def ring_b():
    parts = []
    glass = F(549899); i = int(np.argmax(np.abs(glass)))
    sus = glass[i + secs(0.08):i + secs(0.55)]
    sus = sus / (follow(sus, 40) + 1e-4)
    for k, g_ in [(1.0, 0), (1.335, -5), (1.78, -10), (0.75, -4)]:
        t = air(speed(sus, k), 40, win=0.11)[secs(0.6):secs(9.8)]
        parts.append((rms(flat(t, 0.6, 1.0), -30), g_))
    breath = rms(band(noise(9.2, 5, -3), 2500, 7000, 2), -30)[:min(len(p_[0]) for p_ in parts)]
    y = mix(*parts, (breath, -10))[:secs(8.5)]
    return cyc(y, -40, 1.2, lo=700, hi=7000)


cand(ring_b(), 'ring_b')


def heart_b():
    x = F(369017, 0.0, 0.9)
    lub, dub = fade(x[:secs(0.24)], 0.003, 0.05), fade(x[secs(0.29):secs(0.52)], 0.003, 0.06)
    def body(h, k):
        h = h / np.max(np.abs(h))
        mid = speed(drive(h, 5.0), 1.7)          # слышимая середина для маленьких колонок
        return mix((drive(h, 2.5), 0), (band(mid, 150, 800, 2), 1), (band(speed(h, 2.6), 200, 1200, 2), -5)) * k
    a, b = body(lub, 1.0), body(dub, 1.0)
    b = b * np.max(np.abs(a)) / np.max(np.abs(b))
    y = mix((a, 0), (b, -1, 0.38))
    return lv(fade(band(y, 40, 1600, 2), 0.003, 0.05), -17)


cand(heart_b(), 'heart_b')


def valve_b():
    n = secs(2.9)
    grind = rms(band(speed(S('Large Metal Box, Drag', 12.0, 16.0), 1.3), 180, 3500, 2), -24)[:n]
    turns = env([(0, 0), (0.15, 1), (0.9, 0.8), (1.05, 0), (1.35, 0), (1.5, 1), (2.5, 0.9), (2.75, 0), (2.9, 0)], 2.9)
    grain = band(noise(2.9, 3), 6, 30, 2); grain = np.clip(1 + 0.6 * grain / np.std(grain), 0.2, 2.2)
    grind = drive(grind * grain[:len(grind)] * turns[:len(grind)], 2.5)
    sq = F(441096, 4.15, 6.6)
    sq = rms(band(speed(sq, 0.38), 250, 5000, 2), -24)
    creak = rms(band(speed(F(248021, 3.78, 4.55), 0.6), 150, 4000, 2), -24)
    stop = shot(S('MECHLtch_Click Deep'), -30, hi=5000)
    y = mix((grind, 0), (creak, -4, 0.15), (sq[:secs(1.1)] * turns[secs(1.45):secs(1.45) + secs(1.1)], -10, 1.45), (creak, -6, 1.6), (stop, 0, 2.65))
    return lv(fade(y, 0.01, 0.15), -25)


cand(valve_b(), 'valve_b')


def seat_b():
    sag = shot(F(593145, 1.5, 3.4), -25, 0.02, 0.5, lo=45)
    thud = shot(speed(F(593145, 1.62, 2.2), 0.6), -23, 0.005, 0.25, lo=55, hi=700)
    spring = rms(band(speed(F(151892, 1.6, 2.6), 0.62), 150, 3500, 2), -27)
    spring = fade(spring, 0.05, 0.35)
    y = mix((thud, 0), (sag, -3, 0.03), (spring, -1, 0.12), (spring[:secs(0.6)], -10, 1.15))
    return lv(fade(y, 0.01, 0.35), -26)


cand(seat_b(), 'seat_b')

# ---------- подрезки ----------
R, Fr = 'slaviki_ride', 'slaviki_frost'
H = 'slavikihorror'
def starter(num, a, b, ra, rb, ad=0.01):
    """Прокрутка до лязга; середина повторена, чтобы стартер крутил дольше, конец затихает."""
    head, rep = F(num, a, b), F(num, ra, rb)
    n = secs(0.05); k = np.linspace(0, np.pi / 2, n)
    y = np.concatenate([head[:-n], head[-n:] * np.cos(k) + rep[:n] * np.sin(k), rep[n:]])
    y = band(y, 60, 5000, 3)
    return lv(fade(y, ad, 0.25), -22)


save(starter(579213, 0.30, 1.12, 0.60, 1.08), R, 'crank_1')
save(starter(579213, 4.62, 5.14, 4.64, 5.14), R, 'crank_2')
save(shot(F(450984, 1.22, 2.10), -22, 0.02, 0.25, lo=60, hi=5000), R, 'crank_3')
save(shot(F(450984, 4.40, 5.90), -22, 0.03, 0.45, lo=55), R, 'catch')
clang = shot(S('Metal Hit Thud Thump Low Ring', 0, 1.2), -22, r=0.5, lo=140, hi=6000)
i_ = F(268056, 0.0, 6.0); j = int(np.argmax(np.abs(i_)))
ice = fade(trim(i_[max(0, j - secs(0.01)):j + secs(0.9)], -40), 0.002, 0.25)
save(lv(band(mix((clang, 0), (lv(ice, -20), 0, 0.02)), 110, None, 2), -21), R, 'plow_down')
save(shot(F(483336, 3.2, 5.6), -29, 0.02, 0.9, lo=100), Fr, 'teletype')
mel = band(F(260557, 10.55, 19.78), 200, None, 2)
mel = room(fade(mel, 0.005, 0.3), 1.8, 0.28, 6000)
save(lv(fade(trim(mel, -55), 0.005, 0.9), -27), 'slaviki_fest', 'globe_melody')
save(shot(S('Kalimba 3 Up'), -36, r=0.3, hi=5000), 'slaviki_two', 'step_done')
for i, (a, b) in enumerate([(0.0, 4.3), (4.4, 8.9), (9.7, 12.9)], 1):
    x = band(F(863800, a, b), 80, 520, 3)
    x = band(room(fade(x, 0.06, 0.5), 0.6, 0.32, 900, 0.008, seed=5), 70, 900, 2)
    save(lv(fade(trim(x, -40), 0.02, 0.3), -22), H, f'intruder/carol_{i}')

# ---------- выбранное после прослушивания ----------
def heart_c():
    x = F(369017, 0.28, 0.52)                     # самый полный удар, дважды: оба точно слышны
    h = fade(x, 0.003, 0.08); h = h / np.max(np.abs(h))
    mid = band(drive(h, 6.0), 130, 900, 2)
    h = mix((drive(h, 2.5), 0), (mid, 2))
    y = mix((h, -2.5), (h, 0, 0.23))
    return lv(fade(band(y, 40, 1600, 2), 0.002, 0.06), -17)


save(drive_d(), R, 'drive')
save(cyc(notch(flat(F(451551, 14.0, 19.0), 0.3, 0.5), 8900, 600), -31, 0.5, lo=140, hi=8000), R, 'pump_flow')
w1 = crack(F(183453, 0.98, 1.63), 0.72)
save(w1, Fr, 'wood_crack_1')
save(tension(speed(F(354104, 2.22, 2.62), 0.8), speed(F(354104, 1.25, 1.9), 0.65)), Fr, 'wood_crack_2')
save(crack(F(183453, 0.98, 1.63), 0.64), Fr, 'wood_crack_3')
save(lv(loop(band(load(CAND / 'ring_b.ogg'), 600, 4500, 2), 0.8), -38), Fr, 'ice_ring')
save(heart_c(), Fr, 'heartbeat')
save(seat(), H, 'intruder/seat')
print('ГОТОВО')
