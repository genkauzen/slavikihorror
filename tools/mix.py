#!/usr/bin/env python3
"""Дорожка ролика по журналу студии: python3 tools/mix.py v01 [усиление дБ]. Берёт showcase/video/<имя>.tsv и .mp4, пишет build/cut/<имя>.mp4 со звуком."""
import subprocess, sys, pathlib
name = sys.argv[1]
boost = float(sys.argv[2]) if len(sys.argv) > 2 else 6
video = pathlib.Path('showcase/video') / f'{name}.mp4'
length = float(subprocess.check_output(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', video]))
rows = []
for line in video.with_suffix('.tsv').read_text().splitlines():
    at, file, gain, pitch, pan, kind, event = line.split('\t')
    if kind == 'one' and float(gain) >= .004:
        source = pathlib.Path('build/studio-sounds') / file
        if 'ravager/step' in file:      # снято до замены шагов: вместо цепи новый низ
            source, gain, pitch = pathlib.Path('src/main/resources/assets/slavikihorror/sounds/step') / f'heavy{len(rows) % 6 + 1}.ogg', min(1, float(gain) * 1.8), 1
        rows.append((float(at), source, float(gain), float(pitch), float(pan)))
cmd = ['ffmpeg', '-v', 'error', '-y', '-i', video]
graph, tags = [], []
for i, (at, file, gain, pitch, pan) in enumerate(rows, 1):
    cmd += ['-i', file]
    left, right = gain * min(1, 1 - .7 * pan), gain * min(1, 1 + .7 * pan)
    graph.append(f'[{i}:a]aformat=sample_rates=48000:channel_layouts=mono,asetrate={int(48000 * max(.5, min(2, pitch)))},aresample=48000,'
                 f'pan=stereo|c0={left:.4f}*c0|c1={right:.4f}*c0,adelay={int(at * 1000)}:all=1[s{i}]')
    tags.append(f'[s{i}]')
graph.append('anullsrc=r=48000:cl=stereo[s0]')
graph.append('[s0]' + ''.join(tags) + f'amix=inputs={len(rows) + 1}:normalize=0:duration=longest,volume={boost}dB,alimiter=limit=.8:level=0,atrim=0:{length:.3f}[a]')
script = pathlib.Path('build/cut') / f'{name}.graph'
script.parent.mkdir(parents=True, exist_ok=True)
script.write_text(';\n'.join(graph))
out = script.with_suffix('.mp4')
subprocess.run(cmd + ['-/filter_complex', script, '-map', '0:v', '-map', '[a]', '-t', f'{length:.3f}', '-c:v', 'copy', '-c:a', 'aac', '-b:a', '192k', out], check=True)
print(out, f'{length:.1f} с, звуков {len(rows)}')
