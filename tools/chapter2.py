#!/usr/bin/env python3
"""Перенос мира первой главы на карту второй: python3 -I tools/chapter2.py <папка мира> <новая папка>
База (вышка и шахта) остаётся блок в блок, вся земля дальше удаляется и создаётся игрой заново по карте парка.
Исходный мир не меняется. Каждому оставленному куску ставится отметка blending_data: по ней сама игра плавно сводит
старый рельеф с новым. Кто стоял далеко от базы, окажется на вышке."""
import gzip, os, re, shutil, struct, sys, zlib

X0, Z0, X1, Z1 = -256, -16, 191, 335            # как в park/Land.java
CHUNKS = (X0 >> 4, Z0 >> 4, X1 >> 4, Z1 >> 4)
HOME = (-62.5, 91.0, 184.5)                     # комната вышки
BED = (-69, 91, 189)


# ---------- NBT с типами: что прочитали, то и записали ----------
def parse(b):
    p = 0

    def num(f, n):
        nonlocal p
        v, = struct.unpack_from('>' + f, b, p); p += n
        return v

    def text():
        nonlocal p
        n = num('H', 2); v = b[p:p + n]; p += n
        return v

    def tag(k):
        nonlocal p
        if k in NUM: return num(*NUM[k])
        if k == 8: return text()
        if k in (7, 11, 12):
            f, n = {7: ('b', 1), 11: ('i', 4), 12: ('q', 8)}[k]; c = num('i', 4)
            v = list(struct.unpack_from(f'>{c}{f}', b, p)); p += c * n
            return v
        if k == 9:
            e = num('b', 1); return (e, [tag(e) for _ in range(num('i', 4))])
        d = {}
        while (e := num('b', 1)): n = text().decode(); d[n] = (e, tag(e))
        return d
    k = num('b', 1); text()
    return tag(k)


NUM = {1: ('b', 1), 2: ('h', 2), 3: ('i', 4), 4: ('q', 8), 5: ('f', 4), 6: ('d', 8)}


def dump(d):
    out = bytearray()

    def tag(k, v):
        if k in NUM: out.extend(struct.pack('>' + NUM[k][0], v))
        elif k == 8: out.extend(struct.pack('>H', len(v)) + v)
        elif k in (7, 11, 12): out.extend(struct.pack('>i', len(v)) + struct.pack(f'>{len(v)}{ {7: "b", 11: "i", 12: "q"}[k]}', *v))
        elif k == 9:
            out.extend(struct.pack('>bi', v[0], len(v[1])))
            for x in v[1]: tag(v[0], x)
        else:
            for n, (e, x) in v.items():
                n = n.encode(); out.extend(struct.pack('>bH', e, len(n)) + n); tag(e, x)
            out.append(0)
    out.extend(b'\x0a\x00\x00'); tag(10, d)
    return bytes(out)


def edit(path, change):
    if not os.path.exists(path): return
    d = parse(gzip.decompress(open(path, 'rb').read()))
    change(d)
    with open(path, 'wb') as f: f.write(gzip.compress(dump(d)))


def unpack(at):
    def s(v, n): return v - (1 << n) if v >> n - 1 else v
    at &= (1 << 64) - 1
    return s(at >> 38, 26), s(at & 0xFFF, 12), s(at >> 12 & 0x3FFFFFF, 26)


def home(x, z): return X0 <= x <= X1 and Z0 <= z <= Z1


# ---------- куски мира ----------
BLEND = b'\x0a' + struct.pack('>H', 13) + b'blending_data' + b'\x03' + struct.pack('>H', 11) + b'min_section' + struct.pack('>i', -4) \
        + b'\x03' + struct.pack('>H', 11) + b'max_section' + struct.pack('>i', 20) + b'\x00'


def region(src, dst, blend):
    rx, rz = map(int, re.fullmatch(r'r\.(-?\d+)\.(-?\d+)\.mca', os.path.basename(src)).groups())
    b = open(src, 'rb').read()
    keep = []
    if len(b) >= 8192:
        for i in range(1024):
            at = struct.unpack_from('>I', b, i * 4)[0] >> 8
            x, z = (rx << 5) + (i & 31), (rz << 5) + (i >> 5)
            if not at or not (CHUNKS[0] <= x <= CHUNKS[2] and CHUNKS[1] <= z <= CHUNKS[3]): continue
            n, kind = struct.unpack_from('>IB', b, at * 4096)
            raw = b[at * 4096 + 5:at * 4096 + 4 + n]
            if kind == 1: raw = gzip.decompress(raw)
            elif kind == 2: raw = zlib.decompress(raw)
            elif kind != 3: raise SystemExit(f'{src}: кусок {x} {z} сжат неизвестным способом {kind}')
            if blend:
                if b'minecraft:full' not in raw: continue      # недоделанный кусок игра создаст заново
                if b'blending_data' not in raw:
                    skip = 3 + struct.unpack_from('>H', raw, 1)[0]
                    raw = raw[:skip] + BLEND + raw[skip:]
            keep.append((i, zlib.compress(raw), struct.unpack_from('>I', b, 4096 + i * 4)[0]))
    if not keep:
        return 0
    head, times, body, at = bytearray(4096), bytearray(4096), bytearray(), 2
    for i, data, time in keep:
        part = struct.pack('>IB', len(data) + 1, 2) + data
        part += bytes(-len(part) % 4096)
        if len(part) >> 12 > 255: raise SystemExit(f'{src}: кусок {i} слишком велик')
        struct.pack_into('>I', head, i * 4, at << 8 | len(part) >> 12); struct.pack_into('>I', times, i * 4, time)
        body += part; at += len(part) >> 12
    with open(dst, 'wb') as f: f.write(head + times + body)
    return len(keep)


def main(src, dst):
    if not os.path.exists(f'{src}/level.dat'): raise SystemExit('Это не папка мира: нет level.dat')
    if os.path.exists(dst): raise SystemExit(f'{dst} уже есть, не перезаписываю')
    skip = shutil.ignore_patterns('region', 'entities', 'poi', 'session.lock', 'до-обновления-*')
    # внутри DIM-1 и DIM1 такие же папки, их берём целиком
    shutil.copytree(src, dst, ignore=lambda d, names: skip(d, names) if os.path.samefile(d, src) else [])
    for part in ('region', 'entities', 'poi'):
        os.makedirs(f'{dst}/{part}', exist_ok=True)
        files = [f for f in os.listdir(f'{src}/{part}') if f.endswith('.mca')] if os.path.isdir(f'{src}/{part}') else []
        print(part, 'оставлено кусков', sum(region(f'{src}/{part}/{f}', f'{dst}/{part}/{f}', part == 'region') for f in files))

    moved = []

    def player(d):
        x, _, z = d['Pos'][1][1]
        if d.get('Dimension', (8, b'minecraft:overworld'))[1] == b'minecraft:overworld' and not home(x, z):
            d['Pos'] = (9, (6, list(HOME))); d['Motion'] = (9, (6, [0.0] * 3)); d.pop('RootVehicle', None); moved.append((round(x), round(z)))
        if 'SpawnX' in d and not home(d['SpawnX'][1], d['SpawnZ'][1]):
            for k, v in zip(('SpawnX', 'SpawnY', 'SpawnZ'), BED): d[k] = (3, v)
    for f in os.listdir(f'{dst}/playerdata'):
        if f.endswith('.dat'): edit(f'{dst}/playerdata/{f}', player)
    print('перенесены на вышку', moved)

    def level(d):
        if 'Player' in d['Data'][1]: player(d['Data'][1]['Player'][1])
    edit(f'{dst}/level.dat', level)

    def near(one): return home(one['X'][1], one['Z'][1])

    def story(d):
        d = d['data'][1]
        for k in ('Been', 'Heard'):
            if k in d: d[k] = (9, (d[k][1][0], [one for one in d[k][1][1] if near(one)]))
        board = d.get('Board', (10, {}))[1]
        for k in ('Near', 'Far'):
            if k in board and not home(*unpack(board[k][1]['At'][1])[::2]): del board[k]
    edit(f'{dst}/data/slaviki_story.dat', story)

    def towers(d):
        d = d['data'][1]; d['Towers'] = (9, (10, [t for t in d['Towers'][1][1] if home(*unpack(t['Generator'][1])[::2])]))
    edit(f'{dst}/data/slaviki_story_towers.dat', towers)

    def gear(d):
        d = d['data'][1]
        if 'markers' in d: d['markers'] = (9, (10, [m for m in d['markers'][1][1] if m['dim'][1] != b'minecraft:overworld' or home(*unpack(m['pos'][1])[::2])]))
    edit(f'{dst}/data/slaviki_gear.dat', gear)

    # список старой земли игра снимет заново: теперь это только база
    for name in ('slaviki_old_land.dat',):
        if os.path.exists(f'{dst}/data/{name}'): os.remove(f'{dst}/data/{name}')
    with open(f'{dst}/data/slaviki_park.on', 'w') as f: f.write('2.0')
    print('готово:', dst)


if __name__ == '__main__':
    if len(sys.argv) != 3: raise SystemExit(__doc__)
    main(sys.argv[1].rstrip('/'), sys.argv[2].rstrip('/'))
