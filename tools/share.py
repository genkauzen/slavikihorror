#!/usr/bin/env python3
"""Файлы сборки для друзей: build/share/.
Собирает два профиля CurseForge (с Essential и без него) + архив распознавания речи для хоста (Mac + Windows).
  python3 tools/share.py                -> оба профиля + asr-host
  python3 tools/share.py --essential    -> только с Essential
  python3 tools/share.py --no-essential -> только без Essential
  --check                               -> спросить у CurseForge, на месте ли все файлы
Сначала ./deploy.sh: берётся ровно то, что стоит в сборке."""
import concurrent.futures, datetime, hashlib, html, json, pathlib, re, sys, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
props = dict(l.strip().split('=', 1) for l in (ROOT / 'gradle.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
PACK = pathlib.Path.home() / props['pack_dir']
VER = props['version']
# файлы без записи в CurseForge, у которых там есть страница: проект, файл
KNOWN = {
    'SereneSeasons-fabric-1.21.1-10.1.0.3.jar': (291874, 6182595),
    'GlitchCore-fabric-1.21.1-2.1.0.2.jar': (955399, 8109791),
    'e4steam-fabric-quilt-mc1.19-1.21.11-v0.3.8.jar': (1633302, 9836784),
}
FREE = re.compile(r'\b(MIT|L?GPL|Apache|MPL|CC0|BSD)', re.I)
OURS = ('slavikihorror-', 'drist-cam-')
ESSENTIAL_PREFIX = ('Essential_', 'essential')


def licence(jar):
    text = zipfile.ZipFile(jar).read('fabric.mod.json').decode('utf-8', 'replace')
    found = re.search(r'"license"\s*:\s*(\[[^\]]*\]|"[^"]*")', text)
    return found[1] if found else 'не указана'


def build_asr_host_zip():
    asr = ROOT / 'asr'
    if not asr.is_dir():
        return
    out = ROOT / 'build/share' / f'slaviki-asr-host-{VER}.zip'
    out.parent.mkdir(parents=True, exist_ok=True)
    readme = (
        f"Slavik Horror {VER} — распознавание русской речи tinyASR (ТОЛЬКО для хоста)\n\n"
        "Куда скопировать:\n"
        "  <папка сборки CurseForge>/config/slaviki_asr/\n\n"
        "Что внутри:\n"
        "  - ru.tzf, silero_vad.onnx — модель (общие для Mac и Windows)\n"
        "  - tinyasr.dll — библиотека для Windows x64\n"
        "  - libtinyasr.dylib — библиотека для Mac Apple Silicon\n"
        "  - LICENSE — Apache-2.0\n\n"
        "Друзьям ставить не нужно: звук и так идёт через компьютер хоста.\n"
        "Без этих файлов мод продолжает работать как раньше, определяя фразы по интонации.\n"
    )
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
        for name in ('ru.tzf', 'silero_vad.onnx', 'tinyasr.dll', 'libtinyasr.dylib', 'LICENSE'):
            p = asr / name
            if p.is_file():
                z.write(p, f'config/slaviki_asr/{name}')
        z.writestr('КАК-УСТАНОВИТЬ.txt', readme)
    print(f'{out.relative_to(ROOT)}: {out.stat().st_size >> 20} МБ (для хоста Mac + Windows)')


def build_profile(addons, with_essential, check_cf):
    files, inside, bad = [], [], []
    for folder in ('mods', 'resourcepacks', 'shaderpacks'):
        for f in sorted((PACK / folder).glob('*')):
            if f.name.startswith('.') or f.suffix not in ('.jar', '.zip'):
                continue
            if f.name.startswith(ESSENTIAL_PREFIX):
                continue  # управляемый отдельно
            if f.name in addons:
                files.append((f, *addons[f.name]))
            elif f.name.startswith(OURS) or (f.suffix == '.jar' and FREE.search(licence(f))):
                inside.append(f)
            else:
                bad.append(f'{f.name}: лицензия {licence(f) if f.suffix == ".jar" else "?"}')
    if bad:
        sys.exit('Нет номера в CurseForge и нельзя вкладывать:\n' + '\n'.join(bad))

    ess_jars = sorted((ROOT / 'pack/mods-essential').glob('*.jar')) if (ROOT / 'pack/mods-essential').is_dir() else []
    if with_essential:
        for ej in ess_jars:
            if ej.name in addons:
                files.append((ej, *addons[ej.name]))
            else:
                inside.append(ej)

    if check_cf:
        def ask(row):
            f, project, file = row
            url = f'https://www.curseforge.com/api/v1/mods/{project}/files/{file}'
            try:
                with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'packcheck/1.0'}), timeout=30) as r:
                    got = json.load(r)['data']
                return None if got['fileName'] == f.name and got['fileLength'] == f.stat().st_size else f'{f.name}: на сайте {got["fileName"]}, {got["fileLength"]} байт, у нас {f.stat().st_size}'
            except Exception as e:
                return f'{f.name}: {e}'
        with concurrent.futures.ThreadPoolExecutor(4) as pool:
            wrong = [w for w in pool.map(ask, files) if w]
        print(f'проверено на CurseForge: {len(files)}, не сошлось {len(wrong)}', *wrong, sep='\n  ')

    tag = 'essential' if with_essential else 'no-essential'
    out = ROOT / 'build/share' / f'slavik-horror-{VER}-{tag}.zip'
    out.parent.mkdir(parents=True, exist_ok=True)
    manifest = {
        'minecraft': {'version': props['minecraft_version'], 'modLoaders': [{'id': f'fabric-{props["loader_version"]}', 'primary': True}], 'recommendedRam': 4096},
        'manifestType': 'minecraftModpack', 'manifestVersion': 1,
        'name': f'slavik horror ({tag})', 'version': VER, 'author': '',
        'files': [{'projectID': p, 'fileID': i, 'required': True} for _, p, i in files],
        'overrides': 'overrides',
    }
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('manifest.json', json.dumps(manifest, ensure_ascii=False, indent=2))
        z.writestr('modlist.html', '<ul>\n' + '\n'.join(f'<li>{html.escape(f.name)}</li>' for f, *_ in files) + '\n</ul>')
        for f in inside:
            dest_folder = 'mods' if f.parent.name == 'mods-essential' else f.parent.name
            z.write(f, f'overrides/{dest_folder}/{f.name}')
        for f in sorted((ROOT / 'pack/config').rglob('*')):
            if f.is_file() and not f.name.startswith('.'):
                z.write(f, 'overrides/config/' + f.relative_to(ROOT / 'pack/config').as_posix())
        z.write(ROOT / 'pack/options.txt', 'overrides/options.txt')
    print(f'{out.relative_to(ROOT)}: {out.stat().st_size >> 20} МБ, скачает CurseForge {len(files)}, внутри {len(inside)}:')
    for f in inside:
        note = 'наш' if f.name.startswith(OURS) else ('Essential' if f.name.startswith(ESSENTIAL_PREFIX) else licence(f))
        print(f'  {f.name} ({note})')


def main():
    jar_path = ROOT / 'build/libs' / f'slavikihorror-{VER}.jar'
    pack_jar = PACK / 'mods' / jar_path.name
    if not jar_path.is_file() or not pack_jar.is_file() or hashlib.sha256(jar_path.read_bytes()).digest() != hashlib.sha256(pack_jar.read_bytes()).digest():
        sys.exit('В сборке CurseForge не последний мод: сначала ./deploy.sh')
    data = json.loads((PACK / 'minecraftinstance.json').read_text())
    addons = {a['fileNameOnDisk']: (a['addonID'], a['installedFile']['id']) for a in data['installedAddons']}
    addons.update(KNOWN)
    check_cf = '--check' in sys.argv
    only_ess = '--essential' in sys.argv
    only_no = '--no-essential' in sys.argv
    if only_ess:
        build_profile(addons, True, check_cf)
    elif only_no:
        build_profile(addons, False, check_cf)
    else:
        build_profile(addons, True, check_cf)
        build_profile(addons, False, False)
    build_asr_host_zip()


main()
