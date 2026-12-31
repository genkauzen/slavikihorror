#!/usr/bin/env python3
"""Сборка для Prism Launcher: build/share/slavik-horror-prism-<дата>.zip, в Prism «Добавить экземпляр» - «Импорт».
Все моды лежат внутри, докачивать с CurseForge нечего. Поэтому файл только для себя: друзьям и в сеть - tools/share.py.
Сначала ./deploy.sh: берётся ровно то, что стоит в сборке CurseForge, без миров и логов.
Флаг --no-essential исключает Essential jar из архива."""
import datetime, json, pathlib, sys, zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
props = dict(l.strip().split('=', 1) for l in (ROOT / 'gradle.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
PACK = pathlib.Path.home() / props['pack_dir']
MC = props['minecraft_version']
NO_ESS = '--no-essential' in sys.argv

jar = f'slavikihorror-{props["version"]}.jar'
if (ROOT / 'build/libs' / jar).read_bytes() != (PACK / 'mods' / jar).read_bytes():
    sys.exit('В сборке CurseForge не последний мод: сначала ./deploy.sh')

components = [
    {'uid': 'net.minecraft', 'version': MC, 'important': True},
    {'uid': 'net.fabricmc.intermediary', 'version': MC, 'dependencyOnly': True},
    {'uid': 'net.fabricmc.fabric-loader', 'version': props['loader_version']},
]
cfg = '[General]\nConfigVersion=1.2\nInstanceType=OneSix\nname=slavik horror\niconKey=default\nOverrideMemory=true\nMinMemAlloc=1024\nMaxMemAlloc=4096\n'

tag = '-no-essential' if NO_ESS else ''
out = ROOT / 'build/share' / f'slavik-horror-prism-{props["version"]}{tag}.zip'
out.parent.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
    z.writestr('instance.cfg', cfg)
    z.writestr('mmc-pack.json', json.dumps({'components': components, 'formatVersion': 1}, indent=2))
    z.write(PACK / 'options.txt', '.minecraft/options.txt')
    for folder in ('mods', 'config', 'resourcepacks', 'shaderpacks'):
        for f in sorted((PACK / folder).rglob('*')):
            if not f.is_file() or f.name.startswith('.'):
                continue
            if NO_ESS and folder == 'mods' and f.name.lower().startswith('essential'):
                continue
            z.write(f, '.minecraft/' + f.relative_to(PACK).as_posix())
    mods = sum(n.startswith('.minecraft/mods/') for n in z.namelist())
print(f'{out.relative_to(ROOT)}: {out.stat().st_size >> 20} МБ, модов {mods}')
