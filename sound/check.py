#!/usr/bin/env python3
"""Технический контроль звука. python3 sound/check.py [файлы] ; -s рисует спектрограммы в sound/work.
Хороший звук отсюда не следует: это решают уши. Но брак сюда не пройдёт."""
import json, pathlib, re, subprocess, sys
from concurrent.futures import ThreadPoolExecutor

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / 'src/main/resources/assets'


def look(f):
    meta = json.loads(subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_name,channels,sample_rate:format=duration',
                                      '-of', 'json', str(f)], capture_output=True, text=True).stdout or '{}')
    if not meta.get('streams'): return f, None, ['файл не читается']
    s, dur = meta['streams'][0], float(meta['format']['duration'])
    log = subprocess.run(['ffmpeg', '-hide_banner', '-nostats', '-i', str(f), '-af',
                          'silencedetect=n=-60dB:d=0.03,astats=measure_perchannel=none', '-f', 'null', '-'], capture_output=True, text=True).stderr
    num = lambda key: float(m[1]) if (m := re.search(key + r': (-?[\d.]+)', log)) else float('-inf')
    peak, rms, flat, dc = num('Peak level dB'), num('RMS level dB'), num('Flat factor'), num('DC offset')
    first = re.search(r'silence_start: (-?[\d.]+)[\s\S]*?silence_end: ([\d.]+)', log)
    gap = float(first[2]) if first and float(first[1]) <= 0.001 else 0.0
    bad = []
    if s['codec_name'] != 'vorbis': bad.append(f"кодек {s['codec_name']}, нужен vorbis")
    if s['channels'] != 1: bad.append('стерео: в мире звук не будет слышно с направления')
    if peak > -0.3: bad.append(f'пик {peak:.1f} дБ, возможен хрип')
    if flat > 1: bad.append('срезанные верхушки волны (клиппинг)')
    if rms < -45: bad.append(f'почти тишина, {rms:.0f} дБ')
    if gap > 0.05: bad.append(f'{gap * 1000:.0f} мс тишины в начале, звук опоздает')
    if abs(dc) > 0.01: bad.append('постоянное смещение, будет щелчок')
    return f, f"{dur:6.2f} с  пик {peak:6.1f}  средняя {rms:6.1f}", bad


def refs():
    """sounds.json: файлы на месте, лишних нет, субтитры переведены."""
    bad = []
    for f in RES.glob('*/sounds.json'):
        ns, base, used = f.parent.name, f.parent / 'sounds', set()
        langs = {l: json.loads(p.read_text()) for l in ('en_us', 'ru_ru') if (p := f.parent / f'lang/{l}.json').exists()}
        for event, d in json.loads(f.read_text()).items():
            if 'subtitle' not in d: bad.append(f'{ns}:{event}: нет субтитра')
            for l in ('en_us', 'ru_ru'):
                if 'subtitle' in d and d['subtitle'] not in langs.get(l, {}): bad.append(f"{l}: нет перевода {d['subtitle']}")
            for s in d.get('sounds', []):
                s = {'name': s} if isinstance(s, str) else s
                space, _, name = s['name'].rpartition(':')
                if s.get('type') == 'event' or (space or 'minecraft') != ns: continue
                used.add(name)
                if not (base / f'{name}.ogg').exists(): bad.append(f'{ns}:{event}: нет файла {name}.ogg')
        bad += [f'файл не используется: {p.relative_to(base)}' for p in base.rglob('*.ogg') if str(p.relative_to(base))[:-4] not in used]
    return bad


def main():
    args = [a for a in sys.argv[1:] if a != '-s']
    files = [pathlib.Path(a) for a in args] or [p for d in (RES, ROOT / 'sound/out') for p in sorted(d.rglob('*.ogg'))]
    with ThreadPoolExecutor(6) as pool: rows = list(pool.map(look, files))
    fails = 0
    for f, info, bad in rows:
        fails += bool(bad)
        print('БРАК' if bad else 'ок  ', info or '', f.name, '|', '; '.join(bad))
    for r in [] if args else refs():
        fails += 1
        print('БРАК', r)
    if '-s' in sys.argv:
        for f in files:
            png = ROOT / 'sound/work' / f'{f.stem}.png'
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(f), '-lavfi', 'showspectrumpic=s=900x320:scale=log:fscale=log', str(png)])
            print('Спектрограмма:', png.relative_to(ROOT))
    print(f'Звуков: {len(files)}, проблем: {fails}')
    sys.exit(bool(fails))


main()
