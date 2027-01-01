#!/usr/bin/env python3
"""Обновление целиком на настоящей игре: python3 tools/update.py. Нужны build/release (tools/pack.py --jars) и remapDevJar.
Поддельный релиз раздаётся с этого же Mac. Игра сама нажимает кнопки, закрывается, помощник меняет файлы, игра запускается уже новой и возвращается обратно.
Папка run/update, миры и сборка человека не участвуют. Кадры: build/update/"""
import functools, hashlib, http.server, json, os, pathlib, re, shutil, subprocess, sys, threading, time, zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
VER = re.search(r'^version=(.+)$', (ROOT / 'gradle.properties').read_text(), re.M)[1]
NEXT = VER.rsplit('.', 1)[0] + '.99'
GAME, WEB, SHOTS = ROOT / 'run/update', ROOT / 'build/update/web', ROOT / 'build/update'
sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()


def reversion(jar, to):
    """Тот же jar, но с номером новой версии"""
    with zipfile.ZipFile(jar) as a, zipfile.ZipFile(to, 'w', zipfile.ZIP_DEFLATED) as b:
        for i in a.infolist():
            data = a.read(i)
            b.writestr(i, data.replace(f'"version": "{VER}"'.encode(), f'"version": "{NEXT}"'.encode()) if i.filename == 'fabric.mod.json' else data)


shutil.rmtree(SHOTS, ignore_errors=True)
WEB.mkdir(parents=True)
pack = json.loads((ROOT / 'build/release/pack.json').read_text())
server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), functools.partial(type('Quiet', (http.server.SimpleHTTPRequestHandler,), {'log_message': lambda *a: None}), directory=str(WEB)))
threading.Thread(target=server.serve_forever, daemon=True).start()
home = f'http://127.0.0.1:{server.server_port}/'
pack['version'] = NEXT
for one in pack['files']:
    if one['path'].startswith(('mods/slavikihorror-', 'mods/drist-cam-')):
        old = ROOT / 'build/release' / pathlib.Path(one['path']).name
        new = WEB / old.name.replace(VER, NEXT)
        reversion(old, new)
        one.update(path='mods/' + new.name, sha256=sha(new), size=new.stat().st_size, url=home + new.name)
# один чужой мод из сборки ушёл, одна настройка поменялась
gone = next(f for f in pack['files'] if f['path'].startswith('mods/Clumps-'))
pack['files'].remove(gone)
tuned = next(f for f in pack['files'] if f['path'] == 'config/terralith.json')
(WEB / 'terralith.json').write_bytes((ROOT / 'build/pack/config/terralith.json').read_bytes() + b'\n')
tuned.update(sha256=sha(WEB / 'terralith.json'), size=(WEB / 'terralith.json').stat().st_size, url=home + 'terralith.json')
(WEB / 'pack.json').write_text(json.dumps(pack, ensure_ascii=False))


def play(act, keep):
    cmd = [sys.executable, 'tools/prod.py', '--dir', 'run/update', '--memory', '2500M', f'-Dslaviki.update={home}pack.json', f'-Dslaviki.update.act={act}'] + (['--keep'] if keep else [])
    began = time.time()
    with open(SHOTS / f'{act}{int(keep)}.log', 'w') as log:
        code = subprocess.run(cmd, cwd=ROOT, stdout=log, stderr=log, stdin=subprocess.DEVNULL, env={**os.environ, 'SLAVIKI_MUTE': '1'}, timeout=280).returncode
    for _ in range(40):      # помощник работает уже после игры
        if act == 'look' or (GAME / '.slaviki-update/result.txt').exists():
            break
        time.sleep(0.5)
    print(f'{act}: код {code}, {time.time() - began:.0f} с')
    for f in (GAME / 'screenshots').glob('update_*.png'):
        shutil.move(f, SHOTS / f'{int(keep)}_{f.name}')


def names():
    return sorted(f.name for f in (GAME / 'mods').iterdir())


bad = []
def need(ok, what):
    print(('ок    ' if ok else 'БРАК  ') + what)
    ok or bad.append(what)


shutil.rmtree(GAME, ignore_errors=True)
(GAME / 'saves/мой мир').mkdir(parents=True)
(GAME / 'saves/мой мир/level.dat').write_text('мир')
play('load', False)
before = {n for n in names()}
need(f'slavikihorror-{NEXT}.jar' in before and f'slavikihorror-{VER}.jar' not in before, 'новый мод встал, старого нет')
need(not any(n.startswith('Clumps-') for n in before), 'убранный из сборки мод ушёл')
need(f'slavikidev-{VER}.jar' in before, 'чужой мод на месте')
need(sha(GAME / 'config/terralith.json') == tuned['sha256'], 'настройка обновилась')
need((GAME / 'saves/мой мир/level.dat').read_text() == 'мир', 'мир не тронут')
play('undo', True)
log = (SHOTS / 'undo1.log').read_text(errors='replace')
need(f'slavikihorror {NEXT}' in log, 'игра запустилась новой версией')
after = set(names())
need(f'slavikihorror-{VER}.jar' in after and any(n.startswith('Clumps-') for n in after) and f'slavikihorror-{NEXT}.jar' not in after, 'прошлая версия вернулась')
play('look', True)
need(f'slavikihorror {VER}' in (SHOTS / 'look1.log').read_text(errors='replace'), 'прошлая версия запускается')
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-pattern_type', 'glob', '-i', str(SHOTS / '*_update_*.png'), '-vf', 'scale=900:-1,tile=2x4', '-frames:v', '1', str(SHOTS / 'sheet.jpg')])
server.shutdown()
sys.exit(bool(bad))
