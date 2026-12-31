"""Новый год: ёлка, гирлянда, свёртки, двенадцать игрушек. python3 tools/yule/art.py. Повторный запуск даёт те же файлы."""
import json, math, pathlib, random, struct, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slaviki_story'
DATA = ASSETS.parents[1] / 'data/slaviki_story'
NONE = (0, 0, 0, 0)
RED, AMBER, GREEN, BLUE, BONE = (178, 44, 34), (222, 150, 48), (62, 128, 70), (66, 104, 168), (214, 200, 164)
PINE = {'textures': {}}


def save(path, px):
    h, w = len(px), len(px[0])
    rows = b''.join(b'\0' + b''.join(bytes(c if len(c) == 4 else (*c, 255)) for c in row) for row in px)
    def part(kind, body): return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(rows, 9)) + part(b'IEND', b''))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent='\t') + '\n')


def mix(a, b, t): return tuple(max(0, min(255, int(a[i] + (b[i] - a[i]) * t))) for i in range(3))
def dark(c, t=.45): return mix(c, (14, 10, 12), t)
def pale(c, t=.45): return mix(c, (255, 246, 220), t)
def blank(): return [[NONE] * 16 for _ in range(16)]


def box(a, b, tex, rot=None, faces='nsewud', uv=None, tint=None, shade=True):
    x1, y1, z1 = a; x2, y2, z2 = b
    def lim(v): return max(0, min(16, round(v % 16 if v > 16 or v < 0 else v, 3)))
    auto = {'n': (16 - x2, 16 - y2, 16 - x1, 16 - y1), 's': (x1, 16 - y2, x2, 16 - y1), 'e': (16 - z2, 16 - y2, 16 - z1, 16 - y1),
            'w': (z1, 16 - y2, z2, 16 - y1), 'u': (x1, z1, x2, z2), 'd': (x1, 16 - z2, x2, 16 - z1)}
    names = dict(n='north', s='south', e='east', w='west', u='up', d='down')
    out = {'from': [round(v, 3) for v in a], 'to': [round(v, 3) for v in b], 'faces': {}}
    for f in faces:
        q = (uv.get(f) if isinstance(uv, dict) else uv) or [lim(v) for v in auto[f]]
        out['faces'][names[f]] = {'uv': list(q), 'texture': '#' + tex, **({'tintindex': tint} if tint is not None else {})}
    if rot: out['rotation'] = {'origin': rot[0], 'axis': rot[1], 'angle': rot[2]}
    if not shade: out['shade'] = False
    return out


# ---------- краски: клетки 4x4 одной текстуры ----------
CELLS = [RED, AMBER, GREEN, BLUE, BONE, (150, 158, 164), (112, 60, 130), (196, 164, 92)]


def paints(lit):
    """Верхний ряд - стекло игрушек, третий - лампочки гирлянды: горят или мёртвые"""
    rnd, px = random.Random(3), [[NONE] * 16 for _ in range(16)]
    for i, c in enumerate(CELLS):
        for y in range(4):
            for x in range(4):
                t = mix(c, (14, 10, 12), .08 + .1 * y + rnd.uniform(0, .08))
                px[i // 4 * 4 + y][i % 4 * 4 + x] = pale(c, .75) if (x, y) == (1, 1) else t
    for i, c in enumerate(CELLS[:4]):
        for y in range(4):
            for x in range(4):
                glow = pale(c, .55 if x in (1, 2) and y in (1, 2) else .18)
                px[8 + y][i * 4 + x] = glow if lit else dark(c, .55 + .06 * y)
    for y in range(12, 16):
        for x in range(16): px[y][x] = (24, 30, 24) if rnd.random() < .7 else (34, 42, 33)      # провод
    return px


def cell(i): return [i % 4 * 4, i // 4 * 4, i % 4 * 4 + 4, i // 4 * 4 + 4]


def sag(x): return 13.6 - 3.4 * (1 - ((x - 8) / 8) ** 2)


def garland(lit):
    e = []
    for i in range(8):      # провод провисает ступеньками
        x = i * 2; y = sag(x + 1)
        e.append(box((x, y - .35, .5), (x + 2, y + .35, 1.2), 'paint', faces='nsud', uv=[x, 13, x + 2, 14]))
    for k, x in enumerate((1.5, 4.7, 8, 11.3, 14.5)):
        y = sag(x) - .3; c = (0, 1, 2, 3, 1)[k]
        e.append(box((x - .45, y - .8, .4), (x + .45, y, 1.3), 'paint', uv=[2, 13, 3, 14]))
        e.append(box((x - .8, y - 3, 0.05), (x + .8, y - .8, 1.65), 'paint', uv=cell(8 + c), tint=7 if lit else None))
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': {'paint': f'slaviki_story:block/yule_{"on" if lit else "off"}', 'particle': 'slaviki_story:block/yule_off'}, 'elements': e}


# ---------- ёлка: 48 пикселей высоты на два блока ----------

TIERS = [(5, 15, 15.5), (13, 13.5, 13), (21, 12, 10.5), (28.5, 10.5, 8), (35, 9, 5.4)]      # низ, высота, полуширина


def pine():
    """Хвоя лап: снизу бахрома. Красит её цвет листвы"""
    rnd, px = random.Random(12), blank()
    for x in range(16):
        end = 11 + rnd.randint(0, 4) - (2 if x % 4 == 3 else 0)
        for y in range(16):
            if y > end or (y > 3 and rnd.random() < .10): continue
            g = 118 + rnd.randint(-26, 22) - (24 if x % 4 == 0 else 0) + y * 3
            px[y][x] = (g, g, g)
    return px


def height(y):
    """Полуширина кроны на этой высоте: сюда вешаются игрушки"""
    best = 0
    for low, tall, half in TIERS:
        if low <= y <= low + tall: best = max(best, half * (1 - (y - low) / tall) * .93)
    return best


def tree(upper, stage, lit):
    e = []
    if not upper:
        e += [box((6.9, 0, 6.9), (9.1, 16, 9.1), 'log'), box((3, 0, 7), (13, 1.6, 9), 'plank'), box((7, 0, 3), (9, 1.6, 13), 'plank')]
    shift = 16 if upper else 0
    def fits(lo, hi): return (lo + hi) / 2 >= 22 if upper else (lo + hi) / 2 < 22
    for n, (low, tall, half) in enumerate(TIERS):
        if not fits(low, low + tall): continue
        top, y0 = low + tall - shift, low - shift
        angle = 45 if half / tall > .8 else 22.5
        long = tall / math.cos(math.radians(angle))
        for turn in range(4):
            # юбка из четырёх скатов, верхней кромкой у ствола
            w = half
            if turn % 2 == 0:
                s = 1 if turn == 0 else -1
                e.append(box((8 - w, top - long, 8 + s * .4), (8 + w, top, 8 + s * .4), 'pine', ([8, round(top, 3), 8], 'x', -angle * s), 'ns', [0, 0, 16, 16], 0))
            else:
                s = 1 if turn == 1 else -1
                e.append(box((8 + s * .4, top - long, 8 - w), (8 + s * .4, top, 8 + w), 'pine', ([8, round(top, 3), 8], 'z', angle * s), 'ew', [0, 0, 16, 16], 0))
        w = half * .72
        for axis in (45, -45):      # перья внутри, чтобы не просвечивало
            e.append(box((8 - w, y0 + 1.5, 8), (8 + w, top - 1, 8), 'pine', ([8, round(y0, 3), 8], 'y', axis), 'ns', [0, 0, 16, 16], 0))
    # огни по спирали, игрушки между ними. Место у каждой своё, поэтому новые не сдвигают старых
    for i in range(22):
        y = 7 + i * 1.62; a = i * 1.15
        if not (y >= 22 if upper else y < 22): continue
        r = height(y) + .3; x, z = 8 + math.cos(a) * r, 8 + math.sin(a) * r
        e.append(box((x - .55, y - shift - .55, z - .55), (x + .55, y - shift + .55, z + .55), 'paint', uv=cell(8 + i % 4), tint=7 if lit else None))
    for i in range(stage * 3):
        y = [10, 25, 17, 8.5, 31, 14, 21, 12, 28, 18.5, 9.5, 23][i]; a = .6 + i * 2.4
        if not (y >= 22 if upper else y < 22): continue
        r = height(y) + .7; x, z = 8 + math.cos(a) * r, 8 + math.sin(a) * r; s = 1.35 if i % 3 else 1.6
        e.append(box((x - s, y - shift - 2 * s, z - s), (x + s, y - shift, z + s), 'paint', uv=cell(i % 8)))
        e.append(box((x - .4, y - shift, z - .4), (x + .4, y - shift + .8, z + .4), 'paint', uv=cell(7)))
    if upper and stage == 4:
        y = 28.4
        for axis in (0, 45): e.append(box((4.6, y - 3.4, 7.9), (11.4, y + 3.4, 8.1), 'star', ([8, y, 8], 'y', axis), 'ns', [0, 0, 16, 16], 7 if lit else None))
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': {'pine': 'slaviki_story:block/yule_pine', 'paint': f'slaviki_story:block/yule_{"on" if lit else "off"}',
            'star': 'slaviki_story:block/yule_star', 'log': 'minecraft:block/spruce_log', 'plank': 'minecraft:block/dark_oak_planks', 'particle': 'slaviki_story:block/yule_pine'}, 'elements': e}


def star(color=(206, 62, 44)):
    px = blank()
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 8
            r, a = math.hypot(dx, dy), math.atan2(dx, -dy) % (2 * math.pi / 5)
            a = min(a, 2 * math.pi / 5 - a)
            edge = 3.1 / math.cos(math.radians(72) - a) * math.cos(math.radians(36)) if False else 8 * math.sin(math.radians(18)) / math.sin(math.radians(162) - a)
            if r <= edge: px[y][x] = mix(pale(color, .5), dark(color, .3), min(1, a * 2.4)) if r < edge - .9 else dark(color, .45)
    return px


# ---------- свёрток ----------

WRAPS = [((124, 96, 62), (150, 40, 32)), ((58, 82, 60), (206, 188, 142)), ((136, 42, 36), (206, 188, 142)), ((116, 92, 62), (40, 34, 34))]


def wrap(n):
    paper, _ = WRAPS[n]
    rnd = random.Random(50 + n); px = blank()
    for y in range(16):
        for x in range(16):
            c = mix(paper, (0, 0, 0), rnd.uniform(0, .14))
            if n in (1, 2) and (x + y * 2 + n) % 7 == 0 and y % 3 == 0: c = pale(paper, .55)      # снежинки точками
            if (x - y) % 11 == 0 and rnd.random() < .6: c = dark(paper, .22)      # заломы
            if n == 3 and rnd.random() < .07: c = (62, 44, 34)      # земля проступила
            px[y][x] = c
    return px


def ribbon(n):
    c = WRAPS[n][1]; rnd = random.Random(70 + n)
    return [[mix(c, (0, 0, 0), (.25 if x % 4 == 0 else 0) + rnd.uniform(0, .1)) for x in range(16)] for _ in range(16)]


def gift(n):
    e = [box((3, 0, 3), (13, 8, 13), 'paper'), box((2.9, -.02, 7), (13.1, 8.1, 9), 'ribbon'), box((7, -.01, 2.9), (9, 8.12, 13.1), 'ribbon')]
    for s in (1, -1):
        e.append(box((8, 8, 7.2), (8 + 3.4, 9.6, 8.8), 'ribbon', ([8, 8, 8], 'z', 22.5)) if s > 0 else box((8 - 3.4, 8, 7.2), (8, 9.6, 8.8), 'ribbon', ([8, 8, 8], 'z', -22.5)))
    if n != 3:      # бирка на нитке
        e.append(box((9.6, 8.02, 3.8), (12.4, 8.25, 6.4), 'tag', ([11, 8, 5], 'y', 22.5), uv=[0, 0, 16, 16]))
    return {'parent': 'minecraft:block/block', 'textures': {'paper': f'slaviki_story:block/gift_{n}', 'ribbon': f'slaviki_story:block/gift_ribbon_{n}', 'tag': 'slaviki_story:block/sheet', 'particle': f'slaviki_story:block/gift_{n}'}, 'elements': e}


# ---------- игрушки ----------

def ball(px, cx, cy, r, c, band=None):
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - cx, y - cy)
            if d <= r:
                lit = ((x - cx) + (y - cy)) / (2 * r)
                t = mix(pale(c, .35), dark(c, .5), max(0, min(1, .5 + lit * .8)))
                if band and abs(y - cy) < 1.2: t = mix(t, band, .8)
                px[y][x] = dark(c, .62) if d > r - .8 else t
    hx, hy = int(cx - r * .4), int(cy - r * .4)
    if 0 <= hy < 16: px[hy][hx] = (255, 248, 226)


def cap(px, x, y):
    for dx in (-1, 0, 1): px[y][x + dx] = (176, 142, 78)
    px[y - 1][x] = (206, 176, 112); px[max(0, y - 2)][x] = (96, 72, 34)


def rows(art, colors):
    px = blank()
    for y, line in enumerate(art):
        for x, ch in enumerate(line):
            if ch in colors: px[y][x] = colors[ch]
    return px


def toys():
    out = []
    for c, band in ((RED, None), (BLUE, BONE), (AMBER, RED)):
        px = blank(); ball(px, 7.5, 9, 5.6, c, band); cap(px, 7, 3); out.append(px)
    px = blank()      # сосулька
    for y in range(3, 16):
        w = 2.6 * (1 - (y - 3) / 13) + .3
        for x in range(16):
            if abs(x - 7.5) <= w: px[y][x] = mix((226, 238, 244), (96, 132, 164), (.7 if (x + y) % 3 == 0 else .25))
    cap(px, 7, 2); out.append(px)
    out.append(star())
    G = {'#': (196, 156, 72), 'o': (232, 202, 126), '.': (112, 78, 32), 'x': (60, 40, 20)}
    out.append(rows(['', '      .#.', '      #x#', '     .#o#.', '     #oo##', '     #oo##', '    .#oo##.', '    #ooo###', '    #oo####', '   .#oo####.', '   #ooo#####', '  .#########.', '  ...........', '      xxx', '       x'], G))      # колокольчик
    B = {'#': (112, 74, 42), 'o': (158, 112, 66), '.': (66, 42, 24), 'g': (62, 104, 62)}
    out.append(rows(['       g', '     ggggg', '    .o#o#.', '    o#o#o#', '   .#o#o#o.', '   #o#o#o#o', '   o#o#o#o#', '   .o#o#o#.', '    #o#o#o', '    .#o#o.', '     o#o#', '      .#.', '       .'], B))      # шишка
    H = {'#': (150, 52, 40), 'w': (232, 232, 226), '.': (80, 54, 36), 'o': (240, 190, 90), 'b': (126, 92, 58)}
    out.append(rows(['', '       w', '      www', '     w###w', '    w#####w', '   w#######w', '  wwwwwwwwwww', '   bbbbbbbbb', '   b.o.b.o.b', '   b.o.b.o.b', '   bbbbbbbbb', '   bbbb..bbb', '   bbbb..bbb', '  wwwwwwwwwww'], H))      # домик
    K = {'#': (206, 206, 198), '.': (118, 124, 126), 'r': (190, 50, 40), 'v': (54, 84, 118), 's': (150, 190, 214)}
    out.append(rows(['      ...', '     .###.', '    .#vvv#.', '    #vvsv#.', '    #vvvv#.', '    .#vv#.', '   ..####..', '   ##rr####', '   #.####.#', '   #.####.#', '   #.#..#.#', '     #..#', '     #..#', '    .#. #.', '    ... ...'], K))      # космонавт
    D = {'#': (150, 104, 62), '.': (86, 56, 32), 'o': (224, 200, 160), 'r': RED}
    out.append(rows(['   .   .', '  .. . ..', '   .. ..', '    .#.', '   .###', '   ####.', '     ##', '     ##', '     #rr#####', '     #########', '     ##oo#####', '      #o.  .##', '      #.    #.', '      #     #', '      .     .'], D))      # олень
    C = {'r': RED, 'y': (232, 190, 86), '.': (110, 28, 24), 'w': (238, 228, 200)}
    out.append(rows(['', '', ' y           y', '  y.       .y', '   rr.....rr', ' yyrrwrrrwrryy', '  yrrwrrrwrry', ' yyrrwrrrwrryy', '   rr.....rr', '  y.       .y', ' y           y'], C))      # хлопушка
    F = {'r': RED, '.': (120, 30, 26), 'w': (236, 232, 222), 'g': (190, 186, 178), 's': (222, 170, 134), 'k': (30, 24, 24), 'y': AMBER}
    out.append(rows(['      wrr', '     rrrr.', '    wwwwwww', '     sssss', '     sksks', '    wwwwwww', '    gwwwwwg', '   .rwwwwwr.', '   rrrwwwrrr', '   rrrrwrrrr', '   wrrrwrrrw', '   yrrrwrrr.', '    rrrwrrr', '   .rrrwrrr.', '   wwwwwwwww', '    kk   kk'], F))      # ватный Дед Мороз
    return out


for name, px in {'yule_on': paints(True), 'yule_off': paints(False), 'yule_pine': pine(), 'yule_star': star(), **{f'gift_{n}': wrap(n) for n in range(4)}, **{f'gift_ribbon_{n}': ribbon(n) for n in range(4)}}.items():
    save(ASSETS / f'textures/block/{name}.png', px)
turns = (('north', 0), ('east', 90), ('south', 180), ('west', 270))
both = ('true', 'false')
for lit in (True, False): write(ASSETS / f'models/block/garland_{"on" if lit else "off"}.json', garland(lit))
# модель висит на севере своей клетки, то есть смотрит на юг
write(ASSETS / 'blockstates/garland.json', {'variants': {f'facing={d},lit={l},powered={p}': {'model': f'slaviki_story:block/garland_{"on" if l == "true" else "off"}', **({'y': (a + 180) % 360} if (a + 180) % 360 else {})}
      for d, a in turns for l in both for p in both}})
write(ASSETS / 'models/item/garland.json', {'parent': 'slaviki_story:block/garland_on', 'display': {'gui': {'rotation': [0, 0, 0], 'translation': [0, -3, 0], 'scale': [.95, .95, .95]}}})
for u in (False, True):
    for st in range(5):
        for lit in (True, False): write(ASSETS / f'models/block/yule_tree_{"upper" if u else "lower"}_{st}_{"on" if lit else "off"}.json', tree(u, st, lit))
write(ASSETS / 'blockstates/yule_tree.json', {'variants': {f'half={h},lit={l},powered={p},stage={st}': {'model': f'slaviki_story:block/yule_tree_{h}_{st}_{"on" if l == "true" else "off"}'}
      for h in ('lower', 'upper') for st in range(5) for l in both for p in both}})
write(ASSETS / 'models/item/yule_tree.json', {'parent': 'slaviki_story:block/yule_tree_lower_1_on', 'display': {'gui': {'rotation': [20, 45, 0], 'translation': [0, -1.5, 0], 'scale': [.46, .46, .46]}}})
for n in range(4): write(ASSETS / f'models/block/gift_{n}.json', gift(n))
write(ASSETS / 'blockstates/gift.json', {'variants': {f'facing={d},wrap={n}': {'model': f'slaviki_story:block/gift_{n}', **({'y': a} if a else {})} for d, a in turns for n in range(4)}})
write(ASSETS / 'models/item/gift.json', {'parent': 'slaviki_story:block/gift_0'})
for i, px in enumerate(toys()):
    save(ASSETS / f'textures/item/toy_{i}.png', px)
# объёмные модели игрушек собирает из этих картинок tools/items/art.py


# ---------- данные ----------

def drop(name, extra=None, conditions=()):
    return {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'slaviki_story:{name}', **(extra or {})}], 'conditions': [{'condition': 'minecraft:survives_explosion'}, *conditions]}]}


write(DATA / 'loot_table/blocks/garland.json', drop('garland'))
write(DATA / 'loot_table/blocks/yule_tree.json', drop('yule_tree', None, [{'condition': 'minecraft:block_state_property', 'block': 'slaviki_story:yule_tree', 'properties': {'half': 'lower'}}]))
write(DATA / 'loot_table/blocks/gift.json', drop('gift', {'functions': [{'function': 'minecraft:copy_state', 'block': 'slaviki_story:gift', 'properties': ['wrap']}]}))


def some(name, weight=1, lo=1, hi=1): return {'type': 'minecraft:item', 'name': name, 'weight': weight, **({'functions': [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': lo, 'max': hi}}]} if hi > 1 else {})}


TOY = some('slaviki_story:toy')
write(DATA / 'loot_table/gifts/ours.json', {'type': 'minecraft:gift', 'pools': [
    {'rolls': 1, 'entries': [some('slaviki_story:toy', 3), {'type': 'minecraft:tag', 'name': 'slavikihorror:batteries', 'expand': True, 'weight': 2, 'functions': [{'function': 'minecraft:set_count', 'count': 2}]}, some('slaviki_story:fuse'), some('slaviki_story:lamp')]},
    {'rolls': 2, 'entries': [some('minecraft:cookie', 3, 3, 6), some('minecraft:golden_carrot', 2, 1, 3), some('minecraft:honey_bottle', 2, 1, 2), some('minecraft:pumpkin_pie', 2, 1, 2), some('minecraft:cooked_beef', 2, 2, 4), some('minecraft:candle', 1, 2, 4), some('minecraft:firework_rocket', 1, 2, 4)]}]})
write(DATA / 'loot_table/gifts/his.json', {'type': 'minecraft:gift', 'pools': [
    {'rolls': 1, 'entries': [some('minecraft:rooted_dirt', 1, 1, 3)]}, {'rolls': 1, 'entries': [some('minecraft:rotten_flesh', 2), some('minecraft:bone', 2), some('slavikihorror:scrap', 2), some('minecraft:wither_rose', 1)]}]})
write(DATA / 'recipe/garland.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['SSS', 'GCG'], 'key': {'S': {'item': 'minecraft:string'}, 'G': {'item': 'minecraft:glass_pane'}, 'C': {'item': 'minecraft:copper_ingot'}}, 'result': {'id': 'slaviki_story:garland', 'count': 6}})
write(DATA / 'recipe/yule_tree.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': [' S ', 'SSS', ' P '], 'key': {'S': {'item': 'minecraft:spruce_sapling'}, 'P': {'tag': 'minecraft:planks'}}, 'result': {'id': 'slaviki_story:yule_tree', 'count': 1}})
# игрушки лежат по всему парку: в каждом месте одна, на вышке и в тайниках через раз
for place, chance in (('camp', 1), ('hut', 1), ('well', 1), ('crypt', 1), ('castle', .5), ('tower', .6), ('shift_cache', .5), ('shift_rich', 1)):
    path = DATA / f'loot_table/chests/{place}.json'
    table = json.loads(path.read_text())
    table['pools'] = [p for p in table['pools'] if p['entries'][0].get('name') != 'slaviki_story:toy']
    table['pools'].append({'rolls': 1, 'entries': [TOY], **({'conditions': [{'condition': 'minecraft:random_chance', 'chance': chance}]} if chance < 1 else {})})
    write(path, table)
