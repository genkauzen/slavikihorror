"""Инструменты звука: монтаж живых записей, слои, обработка, моно-ogg для Minecraft.
Запуск: blender -b --python-exit-code 1 --python sound/рецепт.py   (numpy и кодировщик ogg есть только в Blender)
В рецепте: import sys; sys.path.insert(0, 'sound'); from kit import *
Синтез здесь только для подложки (низ, гул, хвост). Основа звука - запись."""
import json, pathlib, subprocess
import numpy as np

SR = 44100
ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = pathlib.Path.home() / '.gradle/caches/fabric-loom/assets'


def load(path, start=0.0, dur=None):
    """Любой аудиофайл -> моно float64, 44.1 кГц. start и dur в секундах."""
    cmd = ['ffmpeg', '-v', 'error', '-ss', str(start)] + (['-t', str(dur)] if dur else [])
    p = pathlib.Path(path)
    p = p if p.is_absolute() else ROOT / p
    raw = subprocess.run(cmd + ['-i', str(p), '-ac', '1', '-ar', str(SR), '-f', 'f32le', '-'],
                         check=True, capture_output=True).stdout
    return np.frombuffer(raw, '<f4').astype(float)


def vanilla(name, **kw):
    """Звук самой игры, например 'mob/warden/roar_1'. Только для черновиков и сравнения:
    обработанную копию в мод не класть, в sounds.json ссылаться на оригинал."""
    index = json.loads(sorted((ASSETS / 'indexes').glob('*.json'))[0].read_text())
    h = index['objects'][f'minecraft/sounds/{name}.ogg']['hash']
    return load(ASSETS / 'objects' / h[:2] / h, **kw)


def secs(t):
    return int(round(t * SR))


def db(x):
    return 10 ** (x / 20)


def fade(x, a=0.005, r=0.05):
    x = x.copy()
    n, m = min(secs(a), len(x)), min(secs(r), len(x))
    if n: x[:n] *= np.sin(np.linspace(0, np.pi / 2, n)) ** 2
    if m: x[-m:] *= np.cos(np.linspace(0, np.pi / 2, m)) ** 2
    return x


def band(x, lo=None, hi=None, order=4):
    """Полоса частот без сдвига фазы, спад 6*order дБ на октаву."""
    n = len(x) + secs(0.2)   # запас, чтобы хвост фильтра не завернулся в начало
    f = np.maximum(np.fft.rfftfreq(n, 1 / SR), 1e-3)
    g = np.ones_like(f)
    if lo: g /= np.sqrt(1 + (lo / f) ** (2 * order))
    if hi: g /= np.sqrt(1 + (f / hi) ** (2 * order))
    return np.fft.irfft(np.fft.rfft(x, n) * g, n)[:len(x)]


def speed(x, k):
    """Как лента: k=0.5 вдвое медленнее и на октаву ниже. Для существ лучше любого pitch-shift.
    k может быть массивом любой длины - тогда скорость плывёт по ходу звука."""
    k = np.asarray(k, float)
    if k.ndim == 0:
        pos = np.arange(0, len(x) - 1, float(k))
    else:
        curve = np.interp(np.linspace(0, 1, int(len(x) / k.min()) + 1), np.linspace(0, 1, len(k)), k)
        pos = np.cumsum(curve) - curve[0]
        pos = pos[pos < len(x) - 1]
    src = band(x, hi=0.45 * SR / k.max(), order=12) if k.max() > 1 else x
    return np.interp(pos, np.arange(len(x)), src)


def stretch(x, k, win=0.08):
    """Длиннее в k раз без смены высоты (WSOLA: куски стыкуются по форме волны)."""
    n = secs(win) // 2 * 2
    hop, seek = n // 2, n // 4
    w = np.hanning(n + 1)[:n]
    x = np.concatenate([np.zeros(n), x, np.zeros(2 * n)])
    total = int(len(x) * k)
    out, norm = np.zeros(total + n), np.zeros(total + n)
    prev = None
    for o in range(0, total, hop):
        c = int(o / k)
        if c + n + seek >= len(x): break
        if prev is not None and prev + n <= len(x):
            lo = max(0, c - seek)
            area, want = x[lo:c + seek + n], x[prev:prev + n]
            size = len(area) + n
            corr = np.fft.irfft(np.fft.rfft(area, size) * np.conj(np.fft.rfft(want, size)), size)[:len(area) - n + 1]
            c = lo + int(np.argmax(corr))
        out[o:o + n] += x[c:c + n] * w
        norm[o:o + n] += w
        prev = c + hop
    out = out / np.maximum(norm, 1e-3)
    return out[int(n * k):int((len(x) - 2 * n) * k)]


def air(x, k, win=0.09, seed=3):
    """Растянуть дыхание, ветер, шорох в k раз. Для голоса не годится: фазы случайны, остаётся только дыхание тембра."""
    n = secs(win) // 2 * 2
    hop, rng = n // 4, np.random.default_rng(seed)
    w = np.hanning(n + 1)[:n]
    x = np.concatenate([np.zeros(n), x, np.zeros(n)])
    out = np.zeros(int((len(x) - n) * k) + n)
    for o in range(0, len(out) - n, hop):
        c = min(int(o / k), len(x) - n)
        s = np.abs(np.fft.rfft(x[c:c + n] * w)) * np.exp(2j * np.pi * rng.random(n // 2 + 1))
        out[o:o + n] += np.fft.irfft(s, n) * w / 1.5
    return trim(out, -45)


def drive(x, amount=2.0):
    """Мягкий перегруз: плотность и зубы."""
    peak = np.max(np.abs(x)) + 1e-12
    return np.tanh(x / peak * amount) / np.tanh(amount) * peak


def noise(t, seed=0, tilt=0.0):
    """Шум, tilt в дБ на октаву (-3 розовый, -6 коричневый)."""
    n = secs(t)
    f = np.fft.rfftfreq(n, 1 / SR)
    f[0] = f[1]
    s = np.fft.rfft(np.random.default_rng(seed).standard_normal(n)) * (f / 1000) ** (tilt / 6.02)
    s[f < 20] = 0
    x = np.fft.irfft(s, n)
    return x / np.max(np.abs(x))


def env(points, t):
    """Огибающая по точкам [(сек, уровень 0..1), ...]."""
    a = np.array(points, float)
    return np.interp(np.arange(secs(t)) / SR, a[:, 0], a[:, 1])


def follow(x, ms=15):
    """Громкость записи во времени: ей можно оживлять подложку, чтобы слой дышал вместе с записью."""
    n = max(1, secs(ms / 1000))
    return np.sqrt(np.maximum(np.convolve(x ** 2, np.ones(n) / n, 'same'), 0))


def room(x, t60=1.2, wet=0.25, dark=4000, pre=0.012, seed=1):
    """Помещение. По умолчанию не нужно: эхо в игре добавляет Sound Physics, два эха дают кашу."""
    ir = noise(t60 * 1.2, seed) * np.exp(-6.91 * np.arange(secs(t60 * 1.2)) / SR / t60)
    ir = np.concatenate([np.zeros(secs(pre)), band(ir, 120, dark, 1)])
    ir /= np.sqrt(np.sum(ir ** 2))
    n = len(x) + len(ir)
    tail = np.fft.irfft(np.fft.rfft(x, n) * np.fft.rfft(ir, n), n)
    return np.concatenate([x, np.zeros(len(ir))]) * (1 - wet) + tail * wet


def mix(*layers):
    """Слои: (звук, дБ) или (звук, дБ, сдвиг в секундах)."""
    size = max(len(l[0]) + secs(l[2] if len(l) > 2 else 0) for l in layers)
    out = np.zeros(size)
    for l in layers:
        s = secs(l[2] if len(l) > 2 else 0)
        out[s:s + len(l[0])] += l[0] * db(l[1])
    return out


def loop(x, cross=1.0):
    """Бесшовная петля: конец вплавлен в начало, на стыке один и тот же кусок записи."""
    n = secs(cross)
    if len(x) < 3 * n: raise ValueError('для петли нужна запись хотя бы втрое длиннее стыка')
    k = np.linspace(0, np.pi / 2, n)
    out = x[:-n].copy()
    out[:n] = x[:n] * np.sin(k) + x[-n:] * np.cos(k)
    return out


def trim(x, floor=-50, pad=0.005):
    """Убрать тишину по краям: в игре звук должен начаться сразу."""
    hot = np.flatnonzero(np.abs(x) > np.max(np.abs(x)) * db(floor))
    return x[max(0, hot[0] - secs(pad)):hot[-1] + secs(0.02)]


def level(x, rms=-18.0, peak=-1.5):
    """Громкость по самым громким 400 мс, пики мягко прижаты к потолку."""
    n = min(len(x), secs(0.4))
    loud = np.sqrt(np.max(np.convolve(x ** 2, np.ones(n) / n, 'valid')))
    y, top = x * db(rms) / max(loud, 1e-9), db(peak)
    knee, a = top * 0.7, np.abs(y)
    over = a > knee
    y[over] = np.sign(y[over]) * (knee + (top - knee) * np.tanh((a[over] - knee) / (top - knee)))
    return y


def save(x, name, bitrate=128000):
    """sound/out/<name>.ogg, моно, Vorbis."""
    import aud
    if not np.all(np.isfinite(x)): raise ValueError(f'{name}: в звуке NaN')
    path = ROOT / 'sound/out' / f'{name}.ogg'
    path.parent.mkdir(parents=True, exist_ok=True)
    aud.Sound.buffer(np.ascontiguousarray(x, np.float32).reshape(-1, 1), SR).write(
        str(path), SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, bitrate)
    print('Готово:', path.relative_to(ROOT))
    return path
