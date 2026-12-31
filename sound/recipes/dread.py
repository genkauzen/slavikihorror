"""Жуткий фон: три варианта гула на выбор и мелодия из шкатулки. Всё живые записи Sonniss 2026. В мод после «да»: dread.drone в sounds.json."""
import sys
sys.path.insert(0, 'sound')
from kit import *
RAW = ROOT / 'sound/raw/sonniss-gdc-2026'


def rec(part, **kw):
    f = sorted(p for p in RAW.rglob('*.wav') if part in p.name)
    assert f, part
    return load(f[0], **kw)


def bed(x, name, loud=-24):
    save(level(trim(fade(x, 2, 6), -34), loud), name)


T = 42
# А: гроза снаружи. Низкий гром в доме, труба воет, под ними тёмный индустриальный гул
hum = speed(rec('Dark Industrial Ambience', dur=30), .7)[:secs(T)]
roll = speed(rec('THUN_Interior Thunder Rumble', dur=18), .6)
bed(mix((level(band(hum, 35, 900), -26), 0), (level(band(rec('ChimneyWind05', start=10, dur=T), 150, 2600), -30), 0), (level(band(roll, 30, 400), -24), 0, 7)), 'dread_a_storm')
# Б: что-то дышит за лесом. Свист смерти, замедленный вдвое, и нашёптывание
cry = speed(rec('Aztec Death Whistle Drone_05', dur=19), .5)
bed(mix((level(band(cry, 60, 1500), -26), 0), (level(band(speed(rec('Evil Spell Ambience', start=20, dur=34), .8), 90, 3500), -29), 0)), 'dread_b_breath')


# В: шкатулка играет сама, с длинными паузами, ветер в трубе. Ноты настоящие, каждая подтянута лентой к нужной высоте
def pitch(x):
    y = x[secs(.05):secs(1.2)]
    y = y * np.hanning(len(y))
    s = np.abs(np.fft.rfft(y, 1 << 18))
    f = np.fft.rfftfreq(1 << 18, 1 / SR)
    s[(f < 200) | (f > 4000)] = 0
    return f[np.argmax(s)]


notes = [trim(rec(n), -45) for n in ('Music Box A 013', 'Music Box B 028', 'Music Box C 059')]
base = [pitch(n) for n in notes]
print('высота нот', [round(b) for b in base])
A = 440
# ля минор, последняя нота каждый раз на полтона ниже ожидаемой
tune = [(3, 0), (4.4, 3), (5.8, 7), (8.6, 8), (10, 7), (13.4, 3), (14.8, 2), (19, 0), (20.4, 3), (21.8, 7), (25.6, 11), (28.4, 8), (31.2, 6), (35, -1)]
layers = [(level(band(rec('ChimneyWind05', start=60, dur=T), 120, 1800), -34), 0)]
for i, (at, semi) in enumerate(tune):
    want = A * 2 ** (semi / 12)
    k = min(range(3), key=lambda j: abs(np.log2(want / base[j])))
    r = want / base[k]
    while r > 1.5: r /= 2
    while r < .5: r *= 2
    layers.append((level(speed(notes[k], r * (1 - .004 * i)), -25), -3 * (i % 3 == 1), at))      # завод кончается: строй сползает
bed(mix(*layers), 'dread_c_musicbox')
