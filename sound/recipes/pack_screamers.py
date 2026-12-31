"""Дополнение к intruder.screamer и тихая копия для сравнения."""
from pathlib import Path
from zipfile import ZipFile, ZIP_STORED
import json
import subprocess

root = Path(__file__).resolve().parents[2]
out = root / 'sound/out'
dest = root / 'showcase/1.2.0'
dest.mkdir(parents=True, exist_ok=True)
clips = [out / f'screamer{i}.ogg' for i in range(3, 7)]
event = {'intruder.screamer': {'replace': False, 'subtitle': 'subtitles.slavikihorror.intruder.grab',
         'sounds': [f'slavikihorror:intruder/{clip.stem}' for clip in clips]}}
pack = dest / 'Slavik-Screamers.zip'
with ZipFile(pack, 'w', ZIP_STORED) as z:
    z.writestr('pack.mcmeta', json.dumps({'pack': {'pack_format': 34, 'description': 'Slavik Horror • +4 крика при захвате'}},ensure_ascii=False))
    z.writestr('assets/slavikihorror/sounds.json', json.dumps(event))
    for clip in clips:
        z.write(clip, 'assets/slavikihorror/sounds/intruder/' + clip.name)
with ZipFile(pack) as z:
    assert z.testzip() is None
    for name in json.loads(z.read('assets/slavikihorror/sounds.json'))['intruder.screamer']['sounds']:
        assert z.read('assets/slavikihorror/sounds/' + name.split(':')[1] + '.ogg').startswith(b'OggS')
subprocess.run(['ffmpeg','-v','error','-y', *[s for p in clips for s in ('-i',str(p))],
    '-filter_complex',';'.join(f'[{i}:a]volume=-13dB,apad=pad_dur=0.75[c{i}]' for i in range(4))+
    ';[c0][c1][c2][c3]concat=n=4:v=0:a=1','-b:a','192k', str(dest/'Screamers-03-06.mp3')],check=True)
