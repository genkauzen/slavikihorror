"""Комната вышки: азимутный стол, картотека, часы, папки, крашеные доски. python3 tools/tower/art.py. Повторный запуск даёт те же файлы."""
import json, math, pathlib, random, struct, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slaviki_story'
DATA = ASSETS.parents[1] / 'data/slaviki_story'
PAPER = [(120, 104, 74), (156, 138, 100), (182, 164, 124), (202, 186, 146), (214, 200, 164)]
BRASS = [(58, 42, 20), (96, 72, 34), (136, 104, 52), (176, 142, 78), (206, 176, 112)]
OLIVE = [(46, 50, 32), (62, 67, 42), (76, 82, 51), (88, 95, 60), (100, 107, 70)]
STEEL = [(38, 42, 40), (54, 60, 57), (69, 76, 72), (84, 92, 87), (104, 112, 106)]
INK = (52, 44, 34)
RED = (134, 44, 34)
NONE = (0, 0, 0, 0)


def save(path, px):
    h, w = len(px), len(px[0])
    rows = b''.join(b'\0' + b''.join(bytes(c if len(c) == 4 else (*c, 255)) for c in row) for row in px)
    def part(kind, body): return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(rows, 9)) + part(b'IEND', b''))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent='\t') + '\n')


def pick(ramp, tone): return ramp[max(0, min(len(ramp) - 1, int(tone)))]


def mix(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def dial():
    """Циферблат: стоит на четверти третьего"""
    n, rnd = 32, random.Random(5)
    px = [[NONE] * n for _ in range(n)]
    for y in range(n):
        for x in range(n):
            dx, dy = x - 15.5, y - 15.5
            r = math.hypot(dx, dy)
            if r > 16: continue
            if r > 13.6: px[y][x] = pick(STEEL, 1.6 + math.cos(math.atan2(dy, dx) + 2.2) * 1.6)
            else: px[y][x] = mix(pick(PAPER, 4), (150, 126, 84), max(0, rnd.uniform(-.2, .22) + (r / 14) ** 4 * .6))
    for h in range(12):
        a = math.radians(h * 30)
        for r in ((11, 12) if h % 3 else (10, 11, 12)):
            px[round(15.5 - math.cos(a) * r)][round(15.5 + math.sin(a) * r)] = INK
    for angle, long in ((2.25 * 30, 6.5), (15 * 6, 10.5)):
        a = math.radians(angle)
        for i in range(int(long * 3)):
            px[round(15.5 - math.cos(a) * i / 3)][round(15.5 + math.sin(a) * i / 3)] = (24, 20, 18)
    px[15][15] = px[15][16] = px[16][15] = px[16][16] = RED
    return px


def boards():
    """Вертикальные доски, крашенные давно: краска облезла по кромкам"""
    rnd = random.Random(23)
    px = [[None] * 16 for _ in range(16)]
    for x in range(16):
        base = (2.4, 2.0, 2.7, 2.2)[x // 4]
        for y in range(16):
            c = pick(OLIVE, base + rnd.uniform(-.55, .55) + (.7 if x % 4 == 1 else 0))
            if x % 4 == 0: c = OLIVE[0]
            elif x % 4 == 3 and rnd.random() < .16 or rnd.random() < .02: c = (104, 84, 56)
            px[y][x] = c
    return px


def steel():
    rnd = random.Random(31)
    return [[pick(STEEL, 2.3 + rnd.uniform(-.5, .5) - (.9 if rnd.random() < .04 else 0)) if rnd.random() > .012 else (96, 62, 40) for _ in range(16)] for _ in range(16)]


def spines():
    """Корешки папок: восемь по два пикселя, на некоторых наклейка"""
    rnd = random.Random(41)
    px = [[None] * 16 for _ in range(16)]
    tones = [(36, 52, 40), (30, 32, 34), (58, 44, 34), (40, 58, 46), (72, 34, 30), (34, 38, 44), (48, 60, 44), (28, 30, 30)]
    for x in range(16):
        c = tones[x // 2]
        for y in range(16):
            px[y][x] = mix(c, (0, 0, 0), .35 if x % 2 else rnd.uniform(0, .12))
            if x // 2 in (1, 3, 6) and 5 <= y <= 8 and x % 2 == 0: px[y][x] = pick(PAPER, 3)
    return px


def sheet():
    rnd = random.Random(17)
    px = [[pick(PAPER, 3.4 + rnd.uniform(-.4, .8)) for _ in range(16)] for _ in range(16)]
    for y in range(2, 15, 2):
        for x in range(2, 2 + rnd.randint(7, 12)):
            if rnd.random() < .8: px[y][x] = mix(px[y][x], INK, .65)
    return px


def box(a, b, tex, rot=None, faces='nsewud', uv=None):
    x1, y1, z1 = a; x2, y2, z2 = b
    def lim(v): return max(0, min(16, round(v, 3)))
    auto = {'n': (16 - x2, 16 - y2, 16 - x1, 16 - y1), 's': (x1, 16 - y2, x2, 16 - y1), 'e': (16 - z2, 16 - y2, 16 - z1, 16 - y1),
            'w': (z1, 16 - y2, z2, 16 - y1), 'u': (x1, z1, x2, z2), 'd': (x1, 16 - z2, x2, 16 - z1)}
    names = dict(n='north', s='south', e='east', w='west', u='up', d='down')
    out = {'from': list(a), 'to': list(b), 'faces': {}}
    for f in faces:
        t = tex.get(f, tex.get('*')) if isinstance(tex, dict) else tex
        q = (uv or {}).get(f) or [lim(v) for v in auto[f]]
        out['faces'][names[f]] = {'uv': list(q), 'texture': '#' + t}
    if rot: out['rotation'] = {'origin': rot[0], 'axis': rot[1], 'angle': rot[2]}
    return out


def table():
    """Простой стол: на нём бумаги и кружка"""
    e = [box((0, 13, 0), (16, 15, 16), 'wood'), box((1.6, 11, 1.6), (14.4, 13, 14.4), 'dark')]
    e += [box((x, 0, z), (x + 2, 13, z + 2), 'dark') for x in (1, 13) for z in (1, 13)]
    e += [box((3, 15, 5), (9, 15.3, 12), 'paper', ([6, 15, 8], 'y', 22.5)), box((7, 15.1, 3), (13, 15.5, 9.6), 'paper', ([10, 15, 6], 'y', -22.5)),
          box((11, 15, 11), (13.4, 17.8, 13.4), 'mug'), box((13.4, 15.7, 11.9), (14.2, 17.2, 12.5), 'mug')]
    return {'parent': 'minecraft:block/block', 'textures': {'wood': 'minecraft:block/spruce_planks', 'dark': 'minecraft:block/stripped_dark_oak_log', 'paper': 'slaviki_story:block/sheet',
            'mug': 'slaviki_story:block/enamel', 'particle': 'minecraft:block/spruce_planks'}, 'elements': e}


def cabinet():
    e = [box((1, 0, 1), (15, 15.4, 16), 'steel')]
    for y in (.8, 8.2):
        e += [box((1.7, y, .4), (14.3, y + 6.6, 1), 'steel'), box((5.6, y + 1.6, -.2), (10.4, y + 2.3, .4), 'brass'), box((6, y + 3.6, .2), (10, y + 5.4, .4), 'paper')]
    e += [box((3, 15.4, 4), (11, 15.7, 14), 'paper', ([8, 8, 8], 'y', 22.5)), box((5, 15.7, 3), (13, 16, 13), 'paper')]
    return {'parent': 'minecraft:block/block', 'textures': {'steel': 'slaviki_story:block/steel', 'brass': 'slaviki_story:block/brass', 'paper': 'slaviki_story:block/sheet', 'particle': 'slaviki_story:block/steel'}, 'elements': e}


def clock():
    return {'parent': 'minecraft:block/block', 'textures': {'dial': 'slaviki_story:block/clock', 'black': 'slaviki_story:block/black', 'particle': 'slaviki_story:block/black'}, 'elements': [
        box((4, 4, 15), (12, 12, 16), 'black'), box((2, 2, 14.9), (14, 14, 14.9), 'dial', faces='n', uv={'n': [0, 0, 16, 16]})]}


def files():
    e = [box((1, 0, 9), (9, 8.5, 15), {'n': 'spine', '*': 'black'}, uv={'n': [0, 0, 8, 16]}), box((9, 0, 9.4), (13, 7.4, 15), {'n': 'spine', '*': 'black'}, uv={'n': [8, 0, 12, 16]}),
         box((12.4, 0, 9), (14.4, 8.4, 15), {'n': 'spine', '*': 'black'}, ([13.4, 0, 12], 'z', 22.5), uv={'n': [12, 0, 14, 16]}),
         box((2, 0, 1.4), (8, .3, 7.8), 'paper', ([5, 0, 5], 'y', 22.5)), box((7, .1, 1), (13, .45, 8), 'paper', ([10, 0, 5], 'y', -22.5)), box((5.4, .45, 2), (6, .9, 6.4), 'red', ([6, 0, 4], 'y', 45))]
    return {'parent': 'minecraft:block/block', 'textures': {'spine': 'slaviki_story:block/spines', 'black': 'slaviki_story:block/black', 'paper': 'slaviki_story:block/sheet', 'red': 'slaviki_story:block/red', 'particle': 'slaviki_story:block/sheet'}, 'elements': e}


for name, px in (('clock', dial()), ('boards', boards()), ('steel', steel()), ('spines', spines()), ('sheet', sheet())):
    save(ASSETS / f'textures/block/{name}.png', px)
models = {'table': table(), 'cabinet': cabinet(), 'clock': clock(), 'files': files(),
          'panelling': {'parent': 'minecraft:block/cube', 'textures': {'north': 'slaviki_story:block/boards', **{f: 'minecraft:block/spruce_planks' for f in ('south', 'east', 'west', 'up', 'down', 'particle')}}}}
for name, model in models.items():
    write(ASSETS / f'models/block/{name}.json', model)
    write(ASSETS / f'models/item/{name}.json', {'parent': f'slaviki_story:block/{name}'})
    write(ASSETS / f'blockstates/{name}.json', {'variants': {f'facing={d}': {'model': f'slaviki_story:block/{name}', **({'y': a} if a else {})} for d, a in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
    write(DATA / f'loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'slaviki_story:{name}'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
