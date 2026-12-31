"""Новые ошибки javac относительно метки base. Запускать через tools/static.sh"""
import collections, re, sys

base, now = sys.argv[1:3]
LINE = re.compile(r'^(\w+\.java):(\d+):(\d+): (compiler\.err\.[\w.]+): ?(.*)$')
def read(path):
    found = collections.defaultdict(list)
    for line in open(path, encoding='utf-8'):
        m = LINE.match(line.rstrip())
        if m: found[(m.group(1), m.group(4), re.sub(r':\d+:\d+', '', m.group(5)))].append(m.group(2))
    return found


old, new, bad = read(base), read(now), 0
known = [l.strip().split('|') for l in open(__file__.replace('static.py', 'known.txt'), encoding='utf-8') if l.strip() and l[0] != '#']
for key, lines in sorted(new.items()):
    extra = len(lines) - len(old.get(key, []))
    if extra <= 0: continue
    name, code, text = key
    if any(all(part in text for part in k) for k in known): continue
    bad += extra
    print(f'{name}:{",".join(lines[-extra:])}: {code[13:]}: {text}')
print('новых ошибок:', bad)
sys.exit(bool(bad))
