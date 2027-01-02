"""Скрежет отвала и вентиль котельной. Запуск из корня:
blender -b --factory-startup --python-exit-code 1 --python sound/recipes/scrape_valve.py. Пишет варианты в build/work/sounds3."""
import pathlib, sys
sys.dont_write_bytecode = True
ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'sound'))
from kit import *
import aud

OUT = ROOT / 'build/work/sounds3'; OUT.mkdir(parents=True, exist_ok=True)
FS, SON = ROOT / 'sound/raw/freesound-v2', ROOT / 'sound/raw/sonniss-gdc-2026'


def src(base, part, a, b): return load(sorted(base.rglob(f'*{part}*'))[0], a, b - a)
def F(num, a, b): return src(FS, f'{num}_', a, b)
def S(part, a, b): return src(SON, part, a, b)
def rms(x, r): return x * db(r) / (np.sqrt(np.mean(x ** 2)) + 1e-9)


def flat(x, win=0.25, amount=0.7):
    e = follow(x, win * 1000)
    return x * (np.median(e) / (e + 1e-6)) ** amount


def save(x, name):
    if not np.all(np.isfinite(x)): raise ValueError(name)
    aud.Sound.buffer(np.ascontiguousarray(x, np.float32).reshape(-1, 1), SR).write(
        str(OUT / f'{name}.ogg'), SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 96000)


def scrape(k, steel_db, ice_db, low_db, cut=0.4):
    """k - замедление щита: ниже и тяжелее, как длинный нож, а не тарелка"""
    steel = flat(speed(S('Metal Shield Spin', 13.9, 18.1), k), 0.2, 0.8)
    n = len(steel)
    ice = flat(speed(F(450718, 14.0, 19.0), 0.8))[:n]
    low = band(speed(steel, 0.5), 60, 300, 2)[:n]
    n = min(n, len(ice), len(low))
    y = mix((rms(band(steel[:n], 160, 7000, 2), -22), steel_db), (rms(band(ice[:n], 250, 8000, 2), -22), ice_db), (rms(low[:n], -24), low_db))[:n]
    return level(loop(band(y - y.mean(), 70, 8500, 2), cut), rms=-25, peak=-2.0)


save(scrape(0.70, 0, -5, -4), 'scrape_a')
save(scrape(0.55, 0, -7, -3), 'scrape_b')
save(scrape(0.85, 0, -2, -4), 'scrape_c')


def valve(k, creak_k, second):
    """Рывок, пауза на перехват рук, второй рывок и упор"""
    w = F(454148, 0.15, 1.25)
    a = fade(band(speed(w, k), 90, 6500, 2), 0.02, 0.15)
    w2 = F(454148, 2.0, 3.3) if second else F(454148, 0.15, 0.95)
    b = fade(band(speed(w2, k * 1.08), 90, 6500, 2), 0.02, 0.2)
    cr = fade(band(speed(F(248021, 0.1, 1.7), creak_k), 120, 5000, 2), 0.04, 0.2)
    cr2 = fade(band(speed(F(248021, 3.1, 4.7), creak_k), 120, 5000, 2), 0.04, 0.2)
    gap = len(a) / SR + 0.12
    y = mix((rms(a, -24), 0), (rms(cr[:len(a)], -24), -5, 0.05), (rms(b, -24), -1, gap), (rms(cr2[:len(b)], -24), -6, gap + 0.05))
    return level(fade(room(trim(y, -45), 0.7, 0.12, 3500)[:secs(3.4)], 0.005, 0.4), rms=-24, peak=-2.0)


save(valve(0.5, 0.75, False), 'valve_a')
save(valve(0.62, 0.7, True), 'valve_b')
save(valve(0.75, 0.9, False), 'valve_c')

# ---------- второй проход ----------
def valve_d():
    w = F(454148, 0.15, 1.25)
    a = fade(band(speed(w, 0.75), 90, 5500, 2), 0.02, 0.15)
    b = fade(band(speed(F(454148, 0.15, 0.95), 0.78), 90, 5500, 2), 0.02, 0.25)
    c = fade(band(speed(F(248021, 0.1, 1.7), 0.9), 120, 3500, 2), 0.04, 0.3)
    gap = len(a) / SR + 0.10
    y = mix((rms(a, -24), 0), (rms(c[:len(a)], -24), -5, 0.05), (rms(b, -24), 0, gap), (rms(c[:secs(0.9)], -24), -8, gap + 0.05))
    return level(fade(room(trim(y, -45), 0.7, 0.12, 3500), 0.005, 0.4), rms=-24, peak=-2.0)


save(valve_d(), 'valve_d')


def scrape_d():
    steel = flat(speed(S('Metal Shield Spin', 13.9, 18.1), 0.85), 0.2, 0.9)
    ice = flat(speed(F(450718, 14.0, 20.0), 0.85), 0.2, 0.9)[:len(steel)]
    y = mix((rms(band(steel, 260, 7500, 2), -22), 0), (rms(band(ice, 500, 8500, 2), -22), -1))[:len(steel)]
    return level(loop(band(y - y.mean(), 160, 8500, 3), 0.9), rms=-25, peak=-2.0)


save(scrape_d(), 'scrape_d')


def seat(k, creak):
    body = fade(band(speed(F(593145, 1.5, 3.3), k), 45, 1400, 2), 0.02, 0.5)
    thud = fade(band(speed(F(593145, 1.62, 2.1), 0.55), 45, 400, 2), 0.004, 0.25)
    thud = drive(thud / np.max(np.abs(thud)), 2.0)
    spring = fade(band(speed(S('Sitting Down, Creaky Seat', 0.2, 1.6), 0.7), 150, 2200, 2), 0.05, 0.4)
    y = mix((rms(thud, -20), 0), (rms(body, -24), 0, 0.02), (rms(spring, -24), creak, 0.15))
    return level(fade(trim(y, -45), 0.005, 0.4), rms=-25, peak=-2.0)


save(seat(0.85, -7), 'seat_a')
save(seat(0.7, -14), 'seat_b')


def crank(a, b, k): return level(fade(band(speed(F(579213, a, b), k), 60, 5000, 3), 0.01, 0.25), rms=-22, peak=-2.0)


save(crank(0.30, 1.12, 0.92), 'crank_3a')
save(crank(0.42, 1.12, 1.05), 'crank_3b')
bell = fade(trim(band(S('Kalimba 3 Up', 0, 3.0), 120, 4500, 2), -50), 0.004, 0.6)
save(level(room(bell, 1.0, 0.18, 6000), rms=-29, peak=-3.0), 'step_a')
print('ГОТОВО')
