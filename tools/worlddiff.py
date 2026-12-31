import struct, gzip, zlib, io
def _r(f, fmt):
    s = struct.calcsize(fmt); return struct.unpack(fmt, f.read(s))[0]
def _s(f): return f.read(_r(f, '>H')).decode('utf-8', 'replace')
def _p(f, t):
    if t == 1: return _r(f, '>b')
    if t == 2: return _r(f, '>h')
    if t == 3: return _r(f, '>i')
    if t == 4: return _r(f, '>q')
    if t == 5: return _r(f, '>f')
    if t == 6: return _r(f, '>d')
    if t == 7: n = _r(f, '>i'); return f.read(n)
    if t == 8: return _s(f)
    if t == 9:
        k = _r(f, '>b'); n = _r(f, '>i'); return [_p(f, k) for _ in range(n)]
    if t == 10:
        d = {}
        while True:
            k = _r(f, '>b')
            if k == 0: return d
            n = _s(f); d[n] = _p(f, k)
    if t == 11: n = _r(f, '>i'); return list(struct.unpack('>%di' % n, f.read(4*n)))
    if t == 12: n = _r(f, '>i'); return list(struct.unpack('>%dq' % n, f.read(8*n)))
    raise ValueError(t)
def load(b):
    if b[:2] == b'\x1f\x8b': b = gzip.decompress(b)
    f = io.BytesIO(b); t = _r(f, '>b'); _s(f); return _p(f, t)
def file(p): return load(open(p, 'rb').read())
def region(p):
    b = open(p, 'rb').read()
    if len(b) < 8192: return
    for i in range(1024):
        o = int.from_bytes(b[i*4:i*4+3], 'big')
        if not o: continue
        n = int.from_bytes(b[o*4096:o*4096+4], 'big'); c = b[o*4096+4]; d = b[o*4096+5:o*4096+4+n]
        yield load(zlib.decompress(d) if c == 2 else gzip.decompress(d) if c == 1 else d)
"""Чем отличаются два состояния одного мира: python3 -I tools/worlddiff.py до после
Блоки и содержимое блоков по всем кускам, инвентари, данные мода. Обычная жизнь мира (рост, время, мобы) печатается отдельно."""
import sys, glob, os, collections
A, B = sys.argv[1:3]


def states(c):
    out = {}
    for s in c.get('sections', []):
        b = s.get('block_states')
        if not b: continue
        pal = [p['Name'] + (str(sorted(p['Properties'].items())) if 'Properties' in p else '') for p in b['palette']]
        if len(pal) == 1:
            out[s['Y']] = pal * 4096; continue
        bits = max(4, (len(pal) - 1).bit_length()); per = 64 // bits; mask = (1 << bits) - 1; r = []
        for v in b['data']:
            v &= (1 << 64) - 1
            for _ in range(per): r.append(v & mask); v >>= bits
        out[s['Y']] = [pal[i] for i in r[:4096]]
    return out


def chunks(p): return {(c['xPos'], c['zPos']): c for f in glob.glob(p + '/region/*.mca') for c in region(f)}


a, b = chunks(A), chunks(B)
gone = a.keys() - b.keys(); print(f'кусков было {len(a)}, стало {len(b)}, пропало {len(gone)}')
swap, where = collections.Counter(), {}
lost = 0; items = 0; same = 0
for k, ca in a.items():
    cb = b.get(k)
    if cb is None: continue
    if ca.get('sections') != cb.get('sections'):
        sa, sb = states(ca), states(cb)
        for y, x in sa.items():
            z = sb.get(y)
            if x == z: continue
            for i, u in enumerate(x):
                v = z[i] if z else 'НЕТ'
                if u != v:
                    n = (u.split('[')[0], v.split('[')[0]); swap[n] += 1
                    where.setdefault(n, (k[0]*16 + (i & 15), y*16 + (i >> 8), k[1]*16 + (i >> 4 & 15)))
    ea = {(e['x'], e['y'], e['z']): e for e in ca.get('block_entities', [])}; eb = {(e['x'], e['y'], e['z']): e for e in cb.get('block_entities', [])}
    for at, e in ea.items():
        f = eb.get(at)
        if f is None: lost += 1; print('нет блока с содержимым', at, e.get('id')); continue
        if e.get('Items') != f.get('Items') or e.get('LootTable') != f.get('LootTable'): items += 1; print('другое содержимое', at, e.get('id'), str(e.get('Items'))[:200], '->', str(f.get('Items'))[:200])
        else: same += 1
print(f'блоков с содержимым: совпало {same}, пропало {lost}, изменилось {items}')
print('сменились блоки:'); [print(f'  {n:6} {u} -> {v}, например {where[(u, v)]}') for (u, v), n in swap.most_common(40)]
for f in sorted(glob.glob(A + '/playerdata/*.dat')):
    g = B + '/playerdata/' + os.path.basename(f)
    if not os.path.exists(g): print('ПРОПАЛ игрок', f); continue
    p, q = file(f), file(g); keys = ('Inventory', 'EnderItems', 'SpawnX', 'SpawnY', 'SpawnZ', 'XpLevel', 'Dimension', 'Pos')
    print('игрок', os.path.basename(f)[:8], 'всё то же' if all(p.get(x) == q.get(x) for x in keys) else [x for x in keys if p.get(x) != q.get(x)])


def walk(x, y, path=''):
    if type(x) is dict and type(y) is dict:
        for k in sorted(x.keys() | y.keys()):
            yield from walk(x.get(k), y.get(k), path + '/' + k)
    elif type(x) is list and type(y) is list and len(x) == len(y):
        for i, (u, v) in enumerate(zip(x, y)): yield from walk(u, v, f'{path}[{i}]')
    elif x != y: yield path, x, y


for f in sorted({os.path.basename(p) for q in (A, B) for p in glob.glob(q + '/data/slavik*.dat')}):
    p, q = A + '/data/' + f, B + '/data/' + f
    if not os.path.exists(p): print('новый файл', f); continue
    if not os.path.exists(q): print('ПРОПАЛ файл', f); continue
    d = list(walk(file(p).get('data'), file(q).get('data')))
    print(f, 'без изменений' if not d else f'отличий {len(d)}'); [print('   ', w, str(x)[:70], '->', str(y)[:70]) for w, x, y in d[:14]]
