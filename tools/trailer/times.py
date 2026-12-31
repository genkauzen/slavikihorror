"""Время от куска монтажа -> секунды ролика. Читает cut.txt, titles.txt, score.txt, пишет build/trailer/titles.txt и music.txt"""
import pathlib, re, sys
T, W = map(pathlib.Path, sys.argv[1:3] if len(sys.argv) > 2 else ('tools/trailer', 'build/trailer'))
at, seen, now = {}, {}, 0
for line in (T / 'cut.txt').read_text().splitlines():
    if not line or line[0] == '#': continue
    f = line.split('|'); name = pathlib.Path(f[0]).stem
    seen[name] = seen.get(name, 0) + 1
    at[name + (str(seen[name]) if seen[name] > 1 else '')] = now
    now += float(f[2])
def fix(m):
    if m[1] not in at: sys.exit(f'нет куска {m[1]}')
    return f'{at[m[1]] + float(m[2]):.2f}'
for a, b in (('titles', 'titles'), ('score', 'music'), ('voice', 'voice')):
    if not (T / f'{a}.txt').exists(): continue
    new = '\n'.join(l if l.startswith('#') else re.sub(r'\b([a-z][a-z_]*\d*)([+-][0-9.]+)', fix, l) for l in (T / f'{a}.txt').read_text().splitlines()) + '\n'
    out = W / f'{b}.txt'
    if not out.exists() or out.read_text() != new: out.write_text(new)
