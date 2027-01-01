#!/usr/bin/env python3
"""Чистая копия сборки в build/pack/ и её состав для обновления из игры. Сборку CurseForge только читает.
  python3 tools/pack.py          -> build/pack/ и src/main/resources/slaviki_pack.json (перед ./gradlew build)
  python3 tools/pack.py --check  -> ещё и спросить у сайтов, на месте ли каждый файл
  python3 tools/pack.py --jars   -> после сборки: положить в build/pack/ наши jar и собрать build/release/ для GitHub
Чужие моды не перезаливаются: в списке их настоящие адреса у Modrinth или CurseForge и отпечаток."""
import concurrent.futures, hashlib, json, pathlib, re, shutil, sys, urllib.parse, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
props = dict(l.strip().split('=', 1) for l in (ROOT / 'gradle.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
SOURCE = pathlib.Path.home() / props['pack_dir']
VER = props['version']
OUT = ROOT / 'build/pack'
SHIPPED = ROOT / 'src/main/resources/slaviki_pack.json'
LINKS = ROOT / 'pack/links.json'          # отпечаток -> адрес: чтобы не спрашивать каждый раз
RELEASE = f'https://github.com/genkauzen/slavikihorror/releases/download/v{VER}/'
OURS = [('slavikihorror', 'build/libs'), ('drist-cam-api', 'drist-cam-api/build/libs'), ('drist-cam', 'drist-cam/build/libs')]
SKIP = ('slavikihorror-', 'drist-cam-', 'essential')
# чего нет в записях CurseForge, а страница там есть
KNOWN = {'e4steam-fabric-quilt-mc1.19-1.21.11-v0.3.8.jar': 9836784, 'SereneSeasons-fabric-1.21.1-10.1.0.3.jar': 6182595, 'GlitchCore-fabric-1.21.1-2.1.0.2.jar': 8109791}
SPEECH = ('ru.tzf', 'silero_vad.onnx', 'tinyasr.dll', 'libtinyasr.dylib', 'LICENSE')


def ask(url, body=None, method=None):
    head = {'User-Agent': 'packcheck/1.0'}
    if body is not None:
        body, head['Content-Type'] = json.dumps(body).encode(), 'application/json'
    return urllib.request.urlopen(urllib.request.Request(url, body, head, method=method), timeout=40)


def sha(path, kind='sha256'):
    return hashlib.file_digest(open(path, 'rb'), kind).hexdigest()


def mod_id(jar):
    try:
        text = zipfile.ZipFile(jar).read('fabric.mod.json').decode('utf-8', 'replace')
        return json.loads(text, strict=False)['id']
    except (KeyError, ValueError, zipfile.BadZipFile):
        return ''


def copy():
    """Моды и текстуры из сборки CurseForge без Essential и без наших jar, меню и настройки из pack/, распознавание из asr/"""
    shutil.rmtree(OUT, ignore_errors=True)
    for folder in ('mods', 'resourcepacks', 'shaderpacks'):
        (OUT / folder).mkdir(parents=True)
        for f in sorted((SOURCE / folder).glob('*')):
            if f.suffix in ('.jar', '.zip') and not f.name.startswith('.') and not f.name.lower().startswith(SKIP):
                shutil.copy2(f, OUT / folder)
    for f in (ROOT / 'pack/mods').glob('*.jar'):
        for old in (OUT / 'mods').glob(f.name.split('-')[0] + '-*.jar'):
            old.unlink()
        shutil.copy2(f, OUT / 'mods')
    shutil.copytree(ROOT / 'pack/config', OUT / 'config', ignore=shutil.ignore_patterns('.*'))
    (OUT / 'config/slaviki_asr').mkdir()
    for name in SPEECH:
        shutil.copy2(ROOT / 'asr' / name, OUT / 'config/slaviki_asr')
    shutil.copy2(ROOT / 'pack/options.txt', OUT)


def links(files):
    """Адрес каждого чужого файла: Modrinth по отпечатку, иначе запись CurseForge"""
    known = json.loads(LINKS.read_text()) if LINKS.exists() else {}
    need = {sha(f): f for f in files}
    need = {h: f for h, f in need.items() if h not in known}
    if need:
        by512 = {sha(f, 'sha512'): h for h, f in need.items()}
        with ask('https://api.modrinth.com/v2/version_files', {'hashes': list(by512), 'algorithm': 'sha512'}) as r:
            for h512, version in json.load(r).items():
                one = next(x for x in version['files'] if x['hashes']['sha512'] == h512)
                known[by512[h512]] = one['url']
        addons = {a['fileNameOnDisk']: a['installedFile'] for a in json.loads((SOURCE / 'minecraftinstance.json').read_text())['installedAddons']}
        for h, f in need.items():
            if h in known:
                continue
            number = addons[f.name]['id'] if f.name in addons else KNOWN.get(f.name)
            if not number:
                sys.exit(f'Неоткуда скачать {f.name}: нет ни на Modrinth, ни в записях CurseForge')
            known[h] = f'https://edge.forgecdn.net/files/{number // 1000}/{number % 1000}/{urllib.parse.quote(f.name)}'
    used = {sha(f) for f in files}
    LINKS.write_text(json.dumps({h: known[h] for h in sorted(used)}, indent=1) + '\n')
    return known


def flat(path):
    return re.sub(r'[^A-Za-z0-9._-]', '-', path.replace('/', '.'))


def rows():
    theirs = [f for folder in ('mods', 'resourcepacks', 'shaderpacks') for f in sorted((OUT / folder).iterdir()) if not f.name.startswith(('slavikihorror-', 'drist-cam-'))]
    url = links(theirs)
    out = []
    for f in theirs:
        name = mod_id(f) if f.suffix == '.jar' else ''
        out.append({'path': f.relative_to(OUT).as_posix(), 'sha256': sha(f), 'size': f.stat().st_size, 'url': url[sha(f)], 'mod': name, 'ours': name == 'fabric-api'})
    for f in sorted((OUT / 'config').rglob('*')):
        if f.is_file():
            path = f.relative_to(OUT).as_posix()
            # меню рисуем мы, его не настраивают; остальное человек мог поменять под себя
            rule = 'host' if '/slaviki_asr/' in path else 'always' if re.search('fancymenu/(assets|customiz)', path) else 'keep'
            out.append({'path': path, 'sha256': sha(f), 'size': f.stat().st_size, 'url': RELEASE + flat(path), 'rule': rule})
    return out


def notes():
    """Главное из ОБНОВЛЕНИЯ.md: жирные начала разделов и пунктов этой версии"""
    text = (ROOT / 'ОБНОВЛЕНИЯ.md').read_text()
    part = re.search(rf'^## {re.escape(VER)}\b(.*?)(?=^## |\Z)', text, re.S | re.M)
    if not part:
        sys.exit(f'В ОБНОВЛЕНИЯ.md нет раздела {VER}')
    lines = re.findall(r'^> (.+)$', part[1], re.M)
    if not lines:
        sys.exit(f'В разделе {VER} нет коротких строк «> ...» для экрана обновления')
    return lines


def write(path, files, more):
    body = {'format': 1, 'version': VER, 'minecraft': props['minecraft_version'], 'loader': props['loader_version'], **more}
    head = json.dumps(body, ensure_ascii=False, indent=1)[:-2]
    path.write_text(head + ',\n "files": [\n' + ',\n'.join('  ' + json.dumps(f, ensure_ascii=False) for f in files) + '\n ]\n}\n')


def check(files):
    def one(f):
        if f['url'].startswith(RELEASE):
            return None
        try:
            with ask(f['url'], method='HEAD') as r:
                size = int(r.headers.get('Content-Length', -1))
                return None if size == f['size'] else f'{f["path"]}: {size} байт вместо {f["size"]}'
        except Exception as e:
            return f'{f["path"]}: {e}'
    with concurrent.futures.ThreadPoolExecutor(6) as pool:
        bad = [b for b in pool.map(one, files) if b]
    print('ссылки: ' + ('все на месте' if not bad else 'не сошлось\n  ' + '\n  '.join(bad)))
    return not bad


def jars():
    """Релиз: наши jar, настройки и полный список. Ровно те файлы, на которые он ссылается"""
    for old in (OUT / 'mods').iterdir():
        if old.name.startswith(('slavikihorror-', 'drist-cam-')):
            old.unlink()
    files = rows()
    to = ROOT / 'build/release'
    shutil.rmtree(to, ignore_errors=True)
    to.mkdir(parents=True)
    for f in files:
        if f['url'].startswith(RELEASE):
            shutil.copy2(OUT / f['path'], to / flat(f['path']))
    for name, folder in OURS:
        jar = ROOT / folder / f'{name}-{VER}.jar'
        if name == 'slavikihorror' and zipfile.ZipFile(jar).read(SHIPPED.name) != SHIPPED.read_bytes():
            sys.exit('jar собран до последнего tools/pack.py: нужен ./gradlew --offline build')
        shutil.copy2(jar, OUT / 'mods')
        shutil.copy2(jar, to)
        files.append({'path': f'mods/{jar.name}', 'sha256': sha(jar), 'size': jar.stat().st_size, 'url': RELEASE + jar.name, 'mod': mod_id(jar), 'ours': True})
    write(to / 'pack.json', files, {'notes': notes()})
    print(f'build/release: {len(list(to.iterdir()))} файлов, {sum(f.stat().st_size for f in to.iterdir()) >> 20} МБ; в сборке {len(files)}')
    return files


if __name__ == '__main__':
    if '--jars' in sys.argv:
        files = jars()
    else:
        copy()
        files = rows()
        write(SHIPPED, files, {})
        print(f'build/pack: {len(files)} файлов, {sum(f["size"] for f in files) >> 20} МБ, без наших jar')
    if '--check' in sys.argv and not check(files):
        sys.exit(1)
