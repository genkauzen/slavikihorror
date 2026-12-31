#!/usr/bin/env python3
"""Поиск исходников для звука. python3 sound/bank.py дыхание [ещё слова] ; -v вместе со звуками самой игры
Ищет по sound/raw (скачанные библиотеки) и печатает готовые ссылки на поиск в сети."""
import json, pathlib, subprocess, sys, urllib.parse
from concurrent.futures import ThreadPoolExecutor

ROOT = pathlib.Path(__file__).resolve().parent.parent
RAW = ROOT / 'sound/raw'
ASSETS = pathlib.Path.home() / '.gradle/caches/fabric-loom/assets/indexes'
# русское слово -> как это называют звукорежиссёры (и коды UCS в именах файлов Sonniss)
WORDS = {
    'дыхание': 'breath exhale inhale hmnbrth', 'рык': 'growl snarl creabeast creamnstr', 'крик': 'scream screech yell shriek whistle',
    'шёпот': 'whisper voxwhsp', 'шаги': 'footstep step feet', 'кости': 'bone crack celery', 'плоть': 'gore flesh squelch squish splat',
    'скрип': 'creak squeak groan', 'дверь': 'door hinge', 'металл': 'metal metl scrape', 'лес': 'forest wood leaves branch',
    'ветер': 'wind', 'пещера': 'cave drip cavern', 'гул': 'drone rumble hum dark', 'удар': 'impact hit slam thud', 'сердце': 'heart',
    'существо': 'crea creature monster beast vox bestiae', 'вода': 'water drip watr', 'ткань': 'cloth fabric', 'цепь': 'chain',
}
args = [a.lower().replace('ё', 'е') for a in sys.argv[1:] if a != '-v']
if not args: sys.exit(__doc__)
words = {w for a in args for w in next((v for k, v in WORDS.items() if k.replace('ё', 'е') == a), a).split()}


def score(name): return sum(w in name.lower() for w in words)


def length(f):
    r = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'stream=channels,sample_rate:format=duration', '-of', 'json', str(f)],
                       capture_output=True, text=True)
    try:
        d = json.loads(r.stdout)
        return f"{float(d['format']['duration']):7.1f} с {d['streams'][0]['sample_rate']} Гц {d['streams'][0]['channels']} кан"
    except (KeyError, IndexError, ValueError): return '   не читается'


files = [f for f in RAW.rglob('*') if f.suffix.lower() in ('.wav', '.flac', '.aif', '.aiff', '.ogg', '.mp3')]
hits = sorted(((score(str(f.relative_to(RAW))), f) for f in files), key=lambda x: (-x[0], str(x[1])))
hits = [f for s, f in hits if s][:40]
with ThreadPoolExecutor(6) as pool:
    for f, l in zip(hits, pool.map(length, hits)): print(l, f.relative_to(ROOT))
print(f'В библиотеке {len(files)} файлов, подошло {len(hits)}')
if '-v' in sys.argv:
    names = json.loads(sorted(ASSETS.glob('*.json'))[0].read_text())['objects']
    print('Звуки игры:', *sorted(k[17:-4] for k in names if k.startswith('minecraft/sounds/') and score(k))[:40], sep='\n  ')
print('Freesound, только CC0:')
for w in list(words)[:4]:
    print('  https://freesound.org/search/?' + urllib.parse.urlencode({'q': w, 'f': 'license:"Creative Commons 0"', 's': 'Rating (highest first)'}))
