#!/usr/bin/env python3
"""Настоящая игра, а не тестовый клиент: обфусцированный Minecraft, все моды сборки и Iris с нашими шейдерами.
Без аккаунта, без сети, в своей папке run/prod. Голосовой чат не берётся: он включает микрофон.
python3 tools/prod.py [--check] [--no-shaders] [--new]   --check - сам снимает кадры и закрывается, --new - вместе с модами из build/pack-new,
--keep - папку игры не трогать, запустить как есть: tools/update.py"""
import json, os, pathlib, shutil, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
HOME = pathlib.Path.home()
props = dict(l.strip().split('=', 1) for l in (ROOT / 'gradle.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
PACK = HOME / props['pack_dir']
INSTALL = PACK.parent.parent / 'Install'
if (ROOT / 'build/pack/mods').is_dir():      # что уйдёт друзьям, то и проверяем: tools/pack.py
    PACK = ROOT / 'build/pack'
CACHE = HOME / '.gradle/caches'
MC, LOADER = props['minecraft_version'], props['loader_version']
def arg(name, other=None):
    return sys.argv[sys.argv.index(name) + 1] if name in sys.argv else other


GAME = ROOT / arg('--dir', 'run/prod')


def allowed(lib):
    ok = not lib.get('rules')
    for r in lib.get('rules', []):
        o = r.get('os', {})
        if o.get('name', 'osx') == 'osx' and 'arch' not in o:
            ok = r['action'] == 'allow'
    return ok


def find(lib):
    parts = lib['name'].split(':')
    g, n, v = parts[:3]
    c = '-' + parts[3] if len(parts) > 3 else ''
    jar = f'{n}-{v}{c}.jar'
    own = INSTALL / 'libraries' / g.replace('.', '/') / n / v / jar
    if own.exists():
        return own
    return next(iter((CACHE / 'modules-2/files-2.1' / g / n / v).glob(f'*/{jar}')), None)


vanilla = json.loads((INSTALL / f'versions/{MC}/{MC}.json').read_text())
fabric = json.loads((INSTALL / f'versions/fabric-loader-{LOADER}-{MC}/fabric-loader-{LOADER}-{MC}.json').read_text())
cp, lost, seen = [], [], set()
for lib in fabric['libraries'] + vanilla['libraries']:
    p = lib['name'].split(':')
    key = (p[0], p[1], p[3] if len(p) > 3 else '')
    if not allowed(lib) or key in seen or lib['name'].endswith((':natives-macos', ':natives-macos-patch')):
        continue
    seen.add(key)
    jar = find(lib)
    if jar: cp.append(str(jar))
    elif not (len(p) > 3 and not p[3].endswith('macos-arm64')): lost.append(lib['name'])
if lost:
    sys.exit('Нет библиотек, сам их не качаю:\n' + '\n'.join(lost))
cp.append(str(INSTALL / f'versions/{MC}/{MC}.jar'))

mods = GAME / 'mods'


def prepare():
    if arg('--dir') and not (GAME / 'resourcepacks').exists():
        shutil.copytree(PACK / 'resourcepacks', GAME / 'resourcepacks')
        (GAME / 'options.txt').write_text((ROOT / 'pack/options.txt').read_text().rstrip() + '\nonboardAccessibility:false\nskipMultiplayerWarning:true\ntutorialStep:none\npauseOnLostFocus:false\n')
    shutil.rmtree(mods, ignore_errors=True)
    mods.mkdir(parents=True)
    for jar in (PACK / 'mods').glob('*.jar'):
        if not jar.name.startswith(('voicechat-', 'slavikihorror-', 'drist-cam-')):
            shutil.copy2(jar, mods)
    for jar in (ROOT / 'pack/mods').glob('*.jar'):
        if not any((mods.glob(jar.name.split('-')[0] + '-*'))):
            shutil.copy2(jar, mods)
    if '--new' in sys.argv:
        for jar in (ROOT / 'build/pack-new').glob('*.jar'):
            shutil.copy2(jar, mods)
    for name in filter(None, arg('--without', '').split(',')):      # поиск виноватого мода
        for jar in mods.glob(name + '*'):
            jar.unlink()
    v = props['version']
    for jar in (f'build/libs/slavikihorror-{v}.jar', f'drist-cam-api/build/libs/drist-cam-api-{v}.jar', f'drist-cam/build/libs/drist-cam-{v}.jar', f'build/devmod/slavikidev-{v}.jar'):
        shutil.copy2(ROOT / jar, mods)
    shutil.copytree(ROOT / 'pack/config', GAME / 'config', dirs_exist_ok=True)
    src = ROOT / 'shaders/slavik-dark'
    if src.exists():
        dst = GAME / 'shaderpacks/slavik-dark'
        shutil.rmtree(dst, ignore_errors=True)
        shutil.copytree(src, dst)
        on = 'false' if '--no-shaders' in sys.argv else 'true'
        (GAME / 'config/iris.properties').write_text(f'enableShaders={on}\nshaderPack=slavik-dark\nenableDebugOptions=true\ndisableUpdateMessage=true\n')
    opts = GAME / 'options.txt'
    if not opts.exists():
        opts.write_text('lang:ru_ru\nonboardAccessibility:false\nrenderDistance:10\ntutorialStep:none\npauseOnLostFocus:false\n')


if '--keep' not in sys.argv:
    prepare()
opts = GAME / 'options.txt'
if os.environ.get('SLAVIKI_MUTE'):
    rest = [l for l in opts.read_text().splitlines() if not l.startswith('soundCategory_master:')]
    opts.write_text('\n'.join(rest + ['soundCategory_master:0.0']) + '\n')

cmd = [str(ROOT / '.jdk/Contents/Home/bin/java'), '-XstartOnFirstThread', '-Xmx' + arg('--memory', '2500M')]
if '--lan' in sys.argv: cmd.append('-Dslaviki.lan=' + arg('--lan'))      # tools/lan.sh
if '--stay' in sys.argv: cmd.append('-Dslaviki.stay=' + arg('--stay'))      # tools/oldworld.sh
if os.environ.get('SLAVIKI_SILENT'): cmd.append('-Dslaviki.lan.silent=true')      # гость не отвечает на вопросы в чате
if '--check' in sys.argv: cmd.append('-Dslaviki.atmo=true')
for word in sys.argv[1:]:
    if word.startswith('-D'): cmd.append(word)
cmd += ['-cp', os.pathsep.join(cp), fabric['mainClass'], '--username', arg('--name', 'Dev'), '--version', MC, '--gameDir', str(GAME),
        '--assetsDir', str(CACHE / 'fabric-loom/assets'), '--assetIndex', f'{MC}-{vanilla["assetIndex"]["id"]}',
        '--uuid', arg('--uuid', '00000000-0000-0000-0000-000000000000'), '--accessToken', '0', '--userType', 'legacy', '--versionType', 'release']
if '--join' in sys.argv:      # сразу на сервер: tools/net.sh
    cmd += ['--quickPlayMultiplayer', arg('--join')]
os.chdir(GAME)
os.execv(cmd[0], cmd)
