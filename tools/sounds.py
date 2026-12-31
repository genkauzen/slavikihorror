#!/usr/bin/env python3
"""Звуковые события: у каждого есть файл, каждое из кода описано в sounds.json и наоборот. Пустое событие игра глотает молча, одной строкой в журнале.
   tools/sounds.py                         - исходники и ресурсы игры из кэша Gradle
   tools/sounds.py --jar мод.jar --assets ~/Library/.../assets    - установленная сборка: так ищут «в игре нет звука»"""
import argparse, json, os, pathlib, re, sys, zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
ask = argparse.ArgumentParser(add_help=True)
ask.add_argument('--jar', help='собранный мод вместо src/main/resources')
ask.add_argument('--assets', default=os.path.expanduser('~/.gradle/caches/fabric-loom/assets'), help='папка assets игры: indexes и objects')
ask.add_argument('--index', help='имя индекса без .json, если их несколько')
args = ask.parse_args()
bad = []

# ---------- файлы мода и игры ----------
if args.jar:
    jar = zipfile.ZipFile(args.jar)
    mod = {n: (lambda n=n: jar.read(n)) for n in jar.namelist() if n.startswith('assets/') and not n.endswith('/')}
else:
    res = ROOT / 'src/main/resources'
    mod = {str(f.relative_to(res)): f.read_bytes for f in (res / 'assets').rglob('*') if f.is_file()}

indexes = sorted(pathlib.Path(args.assets, 'indexes').glob(f'{args.index or "*"}.json'))
if not indexes: sys.exit(f'БРАК нет индекса ресурсов игры в {args.assets}/indexes')


def whole(index):
    """Файлы игры из индекса: есть ли на диске и той ли длины"""
    objects = json.loads(index.read_text())['objects']
    path = lambda v: pathlib.Path(args.assets, 'objects', v['hash'][:2], v['hash'])
    return {k: path(v).is_file() and path(v).stat().st_size == v['size'] for k, v in objects.items() if k.startswith('minecraft/sounds')}


# в папке лаунчера лежат индексы разных версий: берём тот, где есть звуки 1.21
index = next((i for i in reversed(indexes) if '"minecraft/sounds/block/vault/insert.ogg"' in i.read_text()), indexes[-1])
game = whole(index)
torn = [k for k, ok in game.items() if not ok]
if torn: bad.append(f'в папке игры не хватает или битых файлов звука: {len(torn)}, например {", ".join(torn[:3])}. Лечится «Repair» в лаунчере')

# ---------- события в sounds.json ----------
events = {}
for name in sorted(mod):
    if not re.fullmatch(r'assets/[^/]+/sounds\.json', name): continue
    space = name.split('/')[1]
    for event, d in json.loads(mod[name]()).items():
        who = f'{space}:{event}'
        events[who] = d
        if not d.get('sounds'): bad.append(f'{who}: ни одного звука')
        for sound in d.get('sounds', []):
            sound = {'name': sound} if isinstance(sound, str) else sound
            ns, _, path = sound['name'].rpartition(':')
            ns = ns or 'minecraft'
            if sound.get('type') == 'event': continue      # проверим ниже, когда прочтём все
            if ns == 'minecraft':
                if f'minecraft/sounds/{path}.ogg' not in game: bad.append(f'{who}: в игре нет файла {path}.ogg')
                elif not game[f'minecraft/sounds/{path}.ogg']: bad.append(f'{who}: файл игры {path}.ogg не скачан')
            else:
                ogg = mod.get(f'assets/{ns}/sounds/{path}.ogg')
                if not ogg: bad.append(f'{who}: нет файла {ns}:{path}.ogg')
                elif ogg()[:4] != b'OggS': bad.append(f'{who}: {path}.ogg не звук')
                # стерео игра не ставит в точку мира: оно звучит одинаково громко отовсюду
                elif not sound.get('stream') and b'\x01vorbis' in (head := ogg()[:200]) and head[head.index(b'\x01vorbis') + 11] != 1:
                    bad.append(f'{who}: {path}.ogg не моно, расстояние до него не слышно')
            if not 0 < sound.get('volume', 1) <= 1: bad.append(f'{who}: громкость {sound["volume"]}, игра берёт 0..1')
            if not 0 < sound.get('pitch', 1) <= 2: bad.append(f'{who}: высота {sound["pitch"]}, игра берёт до 2')
        for lang in ('ru_ru', 'en_us'):
            words = json.loads(mod.get(f'assets/{space}/lang/{lang}.json', lambda: '{}')())
            if 'subtitle' in d and d['subtitle'] not in words: bad.append(f'{who}: нет субтитра в {lang}')
for who, d in events.items():
    for sound in d.get('sounds', []):
        if isinstance(sound, dict) and sound.get('type') == 'event' and not sound['name'].startswith('minecraft:') and sound['name'] not in events:
            bad.append(f'{who}: ссылка на событие {sound["name"]}, а его нет')

# ---------- события в коде ----------
# класс, который заводит события, и его пространство имён. Новый класс надо дописать сюда, иначе он не проверяется
SPACES = {'IntruderSounds': 'slavikihorror', 'Dread': 'slavikihorror', 'Sleigh': 'slavikihorror', 'Things': 'slaviki_gear', 'Whistle': 'slaviki_gear',
          'Radios': 'slaviki_radio', 'StoryInit': 'slaviki_story', 'HomeInit': 'slaviki_home'}
code = set()
for f in (ROOT / 'src/main/java').rglob('*.java'):
    text = f.read_text(encoding='utf-8')
    if not re.search(r'create(Variable|Fixed)RangeEvent', text): continue
    if f.stem not in SPACES:
        bad.append(f'{f.stem}: заводит звуки, а в tools/sounds.py его нет')
        continue
    names = set(re.findall(r'\b(?:sound|event)\("([a-z0-9_.]+)"', text))
    names |= set(re.findall(r'create(?:Variable|Fixed)RangeEvent\((?:\w+\.)?id\("([a-z0-9_.]+)"', text))
    if not names: names = set(re.findall(r'fromNamespaceAndPath\([^,]+, "([a-z0-9_.]+)"', text))
    if not names: bad.append(f'{f.stem}: не понял, какие звуки он заводит')
    code |= {f'{SPACES[f.stem]}:{n}' for n in names}
bad += [f'{e}: есть в коде, нет в sounds.json - тишина' for e in sorted(code - events.keys())]
bad += [f'{e}: есть в sounds.json, в коде никто не заводит' for e in sorted(events.keys() - code)]

print(*('БРАК ' + b for b in bad), f'звуковых событий: {len(events)}, в коде {len(code)}, файлов игры в индексе {index.stem}: {len(game)}, проблем: {len(bad)}', sep='\n')
sys.exit(bool(bad))
