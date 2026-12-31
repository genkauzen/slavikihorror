"""Объёмные предметы в руке: модели собираются из точек уже нарисованных картинок, новых картинок нет.
python3 tools/items/art.py - записать модели и лист для просмотра build/items.png.
В сумке предмет виден строго спереди и выглядит как прежняя картинка."""
import json, math, struct, sys, zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'src/main/resources/assets'


def png(path):
    """RGBA 8 бит без чересстрочности: только такие картинки в проекте и есть"""
    b, i, data = path.read_bytes(), 8, b''
    while i < len(b):
        n, = struct.unpack('>I', b[i:i + 4])
        kind, body = b[i + 4:i + 8], b[i + 8:i + 8 + n]
        if kind == b'IHDR': w, h, bits, color = struct.unpack('>IIBB', body[:10])
        if kind == b'IDAT': data += body
        i += 12 + n
    assert bits == 8 and color == 6, path
    raw, rows, back, at = zlib.decompress(data), [], bytearray(w * 4), 0
    for _ in range(h):
        f, line = raw[at], bytearray(raw[at + 1:at + 1 + w * 4])
        at += 1 + w * 4
        for x in range(w * 4):
            a, u, c = line[x - 4] if x > 3 else 0, back[x], back[x - 4] if x > 3 else 0
            p = a + u - c
            near = min((abs(p - a), 0, a), (abs(p - u), 1, u), (abs(p - c), 2, c))[2]
            line[x] = (line[x] + (0, a, u, (a + u) // 2, near)[f]) & 255
        rows.append([tuple(line[x:x + 4]) for x in range(0, w * 4, 4)])
        back = line
    return rows


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(',', ':')) + '\n')


r3 = lambda v: round(v, 3) + 0
SIDES = {'north': (2, 0), 'south': (2, 1), 'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1)}


# ---------- картинка -> объём: кубики, у каждого лица своя точка картинки ----------

def solid(art, turned=(), depth=None, middle=None):
    """turned - строки, которые вращаются вокруг оси (шар, колокол), остальные плоские толщиной depth(x, y)"""
    ink = {(x, y) for y in range(16) for x in range(16) if art[y][x][3] > 100}
    rows = {y: [x for x in range(16) if (x, y) in ink] for y in range(16)}
    if middle is None:
        wide = max((rows[y] for y in turned if rows[y]), key=len, default=[7, 8])
        middle = (wide[0] + wide[-1] + 1) / 2
    shift, cells = 8 - middle, {}          # кубик (x, y, z) -> точка для лица спереди и сзади, для боков и для верха
    for y, row in rows.items():
        if not row: continue
        if y in turned:
            half = max(middle - row[0], row[-1] + 1 - middle)
            near = lambda x: min(row, key=lambda k: abs(k - x))
            for x in range(16):
                for z in range(16):
                    a, b = x + .5 - middle, z + .5 - middle
                    if (a * a + b * b) ** .5 <= half + .08: cells[x, y, z] = (near(x), near(middle - .5 + b * .6), near(middle - .5 + math.copysign((a * a + b * b) ** .5, a)))
        else:
            for x in row:
                d = depth(x, y) if depth else 1
                for z in range(16):
                    if abs(z + .5 - middle) < d: cells[x, y, z] = (x, x, x)
    out = []
    for face, (axis, plus) in SIDES.items():
        step, layers = [0, 0, 0], {}
        step[axis] = (1 if plus else -1) * (-1 if axis == 1 else 1)          # у картинки y вниз
        for (x, y, z), ref in cells.items():
            if (x + step[0], y + step[1], z + step[2]) in cells: continue
            if axis == 2: layers.setdefault(z, {})[x, y] = (ref[0], y)
            elif axis == 0: layers.setdefault(x, {})[z, y] = (ref[1], y)
            else: layers.setdefault(y, {})[x, z] = (ref[2], y)
        for at, flat in layers.items():
            for u, v, w, h, (tu, tv, du, dv) in quads(flat, art):
                lo, hi = [0, 0, 0], [0, 0, 0]
                if axis == 2: lo, hi = [u, 16 - v - h, at + plus], [u + w, 16 - v, at + plus]
                elif axis == 0: lo, hi = [at + plus, 16 - v - h, u], [at + plus, 16 - v, u + w]
                else: lo, hi = [u, 16 - at - (1 - plus), v], [u + w, 16 - at - (1 - plus), v + h]
                for k in (0, 2): lo[k], hi[k] = lo[k] + shift, hi[k] + shift
                # игра кладёт левый край картинки туда, где левый край лица для смотрящего: север и восток смотрят в обратную сторону
                e = .04
                uv = [tu + e, tv + e, tu + (w if du else 1) - e, tv + (h if dv else 1) - e]
                if face in ('north', 'east'): uv[0], uv[2] = uv[2], uv[0]
                out.append({'from': [r3(k) for k in lo], 'to': [r3(k) for k in hi], 'faces': {face: {'uv': [r3(k) for k in uv], 'texture': '#t'}}})
    return out


def quads(flat, art):
    """Крупные прямоугольники: либо кусок картинки подряд, либо одна точка"""
    left, out = dict(flat), []
    while left:
        u, v = min(left, key=lambda k: (k[1], k[0]))
        tu, tv = left[u, v]
        best = None
        for du, dv in ((1, 1), (0, 1), (1, 0), (0, 0)):
            fits = lambda a, b: left.get((a, b)) and art[left[a, b][1]][left[a, b][0]] == art[tv + (b - v) * dv][tu + (a - u) * du] if tu + (a - u) * du < 16 and tv + (b - v) * dv < 16 else False
            w = 1
            while fits(u + w, v): w += 1
            h = 1
            while all(fits(a, v + h) for a in range(u, u + w)): h += 1
            if not best or w * h > best[2] * best[3]: best = (u, v, w, h, (tu, tv, du, dv))
        for a in range(u, u + best[2]):
            for b in range(v, v + best[3]): del left[a, b]
        out.append(best)
    return out


def puffy(art, base, step, most):
    """Толщина растёт от края к середине"""
    ink = {(x, y) for y in range(16) for x in range(16) if art[y][x][3] > 100}
    def depth(x, y):
        k = 1
        while all((x + a, y + b) in ink for a in range(-k, k + 1) for b in range(-k, k + 1) if abs(a) + abs(b) <= k): k += 1
        return min(most, base + (k - 1) * step)
    return depth


# ---------- точёные вещи: кольца одно за другим ----------

def box(lo, hi, dot, faces='north south west east up down', **more):
    uv = [dot[0] + .3, dot[1] + .3, dot[0] + .7, dot[1] + .7]
    return {'from': [r3(k) for k in lo], 'to': [r3(k) for k in hi], **more, 'faces': {f: {'uv': [r3(k) for k in uv], 'texture': '#t'} for f in faces.split()}}


def lathe(rings, axis, start, middle=(8, 8)):
    """rings: (длина, радиус, точка картинки). Кольцо круглее всего из трёх коробок"""
    out, at = [], start
    for length, r, dot, *more in rings:
        for a, b in ((1, .42), (.42, 1), (.78, .78)):
            lo, hi = [middle[0] - r * a, middle[1] - r * b], [middle[0] + r * a, middle[1] + r * b]
            lo.insert(axis, min(at, at + length)), hi.insert(axis, max(at, at + length))
            out.append(box(lo, hi, dot, **(more[0] if more else {})))
        at += length
    return out


# ---------- как лежит в руке ----------

def show(first, third, ground=.5, gui=None, fixed=None):
    d = {'firstperson_righthand': first, 'thirdperson_righthand': third,
         'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [ground] * 3},
         'gui': gui or {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
         'fixed': fixed or {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]}, 'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [.7] * 3}}
    return d


def held(scale, rows):
    """От первого лица стоит на ладони, со стороны висит в кулаке за верх. rows - строки картинки, где есть рисунок."""
    foot, top = rows[-1] + 1 - 8, 8 - rows[0]
    return show({'rotation': [0, 10, 0], 'translation': [1.1, r3(.3 + foot * scale), .4], 'scale': [scale] * 3},
                {'rotation': [90, 0, 0], 'translation': [0, 1, r3(1.5 - top * scale * .82)], 'scale': [r3(scale * .82)] * 3}, r3(scale * 1.1))


def stick(scale, grip):
    """Лежит в кулаке вдоль руки, конец с севера смотрит вперёд: grip - где его держат, точек к югу от середины"""
    return show({'rotation': [4, 4, 0], 'translation': [1.1, 1.4, r3(-.6 - grip * scale)], 'scale': [scale] * 3},
                {'rotation': [90, 0, 0], 'translation': [0, r3(-1.6 + grip * scale * .95), 1.2], 'scale': [r3(scale * .95)] * 3}, scale,
                {'rotation': [20, -140, 0], 'translation': [0, 0, 0], 'scale': [1.15] * 3}, {'rotation': [0, 90, 0], 'translation': [0, 0, 0], 'scale': [1] * 3})


def item(space, name, elements, display, flat=True, texture=None, overrides=None):
    pic = texture or f'{space}:item/{name}'
    data = {'gui_light': 'front' if flat else 'side', 'textures': {'t': pic, 'particle': pic}, 'display': display, 'elements': elements}
    if overrides: data['overrides'] = overrides
    write(RES / space / f'models/item/{name}.json', data)
    DONE.append((name, data))


DONE = []
pic = lambda space, name: png(RES / space / f'textures/item/{name}.png')

MINE = {'rotation': [0, 0, 0], 'translation': [0, .3, 1.2], 'scale': [.589] * 3}
# фонарик: чёрная рифлёная ручка, красная кнопка, светлая голова со стеклом
for name, lit in (('flashlight', False), ('flashlight_on', True)):
    art = pic('slaviki_gear', name)
    dark, black, steel, pale, red, lens = (3, 11), (2, 12), (9, 5), (11, 4), (5, 9), (13, 1)
    dot = lambda *near: min(((x, y) for y in range(16) for x in range(16) if art[y][x][3] > 200), key=lambda p: sum((a - b) ** 2 for a, b in zip(art[p[1]][p[0]], near)))
    black, dark, steel, pale = dot(28, 28, 32), dot(52, 52, 58), dot(105, 108, 112), dot(150, 155, 160)
    red, lens = dot(230, 60, 45) if lit else dot(150, 40, 35), dot(255, 245, 205) if lit else dot(140, 150, 158)
    glow = {'shade': False} if lit else {}
    rings = [(-.7, 1.05, dark), (-.4, 1.25, steel)] + [(-.55, 1.2 if i % 2 else 1.32, black if i % 2 else dark) for i in range(11)] + [
        (-.35, 1.35, steel), (-1.5, 1.2, dark), (-.5, 1.45, black), (-.7, 1.7, steel), (-.7, 1.95, steel), (-.8, 2.2, dark), (-.35, 2.35, pale)]
    parts = lathe(rings, 2, 15) + lathe([(-.06, 1.85, lens, glow)], 2, 15 + sum(r[0] for r in rings))
    parts.append(box([7.55, 9.1, 5.9], [8.45, 9.55, 7.0], red, 'north south west east up', **glow))
    item('slaviki_gear', name, parts, stick(.62, 3.2), False,
         overrides=None if lit else [{'predicate': {'slavikihorror:on': 1}, 'model': 'slaviki_gear:item/flashlight_on'},
                                     {'predicate': {'slavikihorror:mine': 1}, 'model': 'slaviki_gear:item/flashlight_mine'},
                                     {'predicate': {'slavikihorror:mine': 1, 'slavikihorror:on': 1}, 'model': 'slaviki_gear:item/flashlight_on_mine'}])
    # Hold My Items рисует свою руку вытянутой, а вещь в ней - как у куклы со стороны: луч шёл бы вперёд, а стекло смотрело в небо
    (ROOT / f'src/main/resources/assets/slaviki_gear/models/item/{name}_mine.json').write_text(json.dumps({
        'parent': f'slaviki_gear:item/{name}', 'display': {'thirdperson_righthand': MINE}}, indent='\t') + '\n')

# ёлочные игрушки
turned = {0: range(16), 1: range(16), 2: range(16), 3: range(16), 5: range(16), 6: range(16)}
KINDS = [(i, f'slaviki_story:item/toy_{i}') for i in range(12)]
for i, _ in KINDS:
    art = pic('slaviki_story', f'toy_{i}')
    rows = [y for y in range(16) if any(p[3] > 100 for p in art[y])]
    if i in turned: body = solid(art, turned[i])
    elif i == 7: body = solid(art, (), lambda x, y: 4.5 if y > 5 else 5.5 - max(0, 5 - y))      # домик: крыша шире стен
    else: body = solid(art, (), puffy(art, *{4: (1, 1, 4), 8: (1.5, 1, 3.5), 9: (1, .5, 2), 10: (1, 1, 3), 11: (1.5, 1, 4)}[i]))
    display = held(.36, rows)
    item('slaviki_story', f'toy_{i}', body, display)
    if i == 0:
        item('slaviki_story', 'toy', body, display, texture='slaviki_story:item/toy_0', overrides=[{'predicate': {'slaviki_story:kind': k / 16}, 'model': m} for k, m in KINDS[1:]])

# остальное, что было плоским
for space, name, spin, thick, scale in (
        ('slaviki_story', 'bell', range(6, 16), None, .42), ('slaviki_story', 'lamp', range(14), None, .4), ('slavikihorror', 'resin', range(16), None, .34),
        ('slaviki_story', 'soil', range(16), None, .45), ('slaviki_story', 'cable', (), (1, 1, 2), .5), ('slavikihorror', 'badge', (), (.6, 0, .6), .4),
        ('slaviki_story', 'journal', (), (1.1, 0, 1.1), .5), ('slaviki_story', 'ledger', (), (1.6, 0, 1.6), .5), ('slaviki_gear', 'manual', (), (.6, 0, .6), .5),
        ('slavikihorror', 'bell_line', (), (1, .7, 2.5), .45)):
    art = pic(space, name)
    rows = [y for y in range(16) if any(p[3] > 100 for p in art[y])]
    item(space, name, solid(art, spin, puffy(art, *thick) if thick else None), held(scale, rows))


def nearest(art):
    return lambda *near: min(((x, y) for y in range(16) for x in range(16) if art[y][x][3] > 200), key=lambda p: sum((a - b) ** 2 for a, b in zip(art[p[1]][p[0]], near)))


SMALL = {'rotation': [22, 30, 0], 'translation': [0, 0, 0], 'scale': [1.15] * 3}
tall = lambda scale, lo, hi: {**held(scale, [16 - hi, 15 - lo]), 'gui': SMALL}

dot = nearest(pic('slaviki_gear', 'battery'))
black, dark, copper, light, bolt = dot(25, 25, 26), dot(60, 58, 56), dot(165, 95, 62), dot(110, 105, 100), dot(240, 180, 50)
cell = lathe([(.4, 2.3, light), (6.4, 2.5, black), (.3, 2.56, dark), (2.9, 2.5, copper), (.35, 2.2, light), (.7, .95, light)], 1, 2.5)
for z, faces in ((10.5, 'south'), (5.5, 'north')):
    k = .04 if faces == 'south' else -.04
    for x0, y0, x1, y1 in ((7.9, 6.2, 8.9, 8.2), (7.1, 5.6, 8.9, 6.3), (7.1, 3.8, 8.1, 5.7)):
        cell.append(box([x0, y0, z + k], [x1, y1, z + k], bolt, faces, shade=False))
item('slaviki_gear', 'battery', cell, tall(.42, 2, 14), False)

dot = nearest(pic('slaviki_story', 'fuse'))
gold, worn, white, grey, red = dot(200, 165, 90), dot(150, 120, 60), dot(235, 232, 220), dot(190, 188, 180), dot(200, 50, 40)
item('slaviki_story', 'fuse', lathe([(.4, 1.1, worn), (2.2, 1.7, gold), (.3, 1.8, worn), (2.6, 1.35, white), (.9, 1.42, red), (2.6, 1.35, white), (.3, 1.8, worn), (2.2, 1.7, gold), (.4, 1.1, worn)], 1, 2),
     tall(.38, 2, 14), False)

dot = nearest(pic('slavikihorror', 'flare'))
red, wine, cream, sand, gold, tip = dot(175, 30, 35), dot(110, 20, 28), dot(215, 200, 165), dot(180, 165, 130), dot(150, 115, 50), dot(235, 235, 235)
item('slavikihorror', 'flare', lathe([(-.5, 1.1, gold), (-1.6, 1.3, gold), (-3.6, 1.2, red), (-.3, 1.26, wine), (-2.2, 1.24, cream), (-.3, 1.26, wine), (-3, 1.2, red), (-.6, .9, sand), (-.7, .6, tip)], 2, 14.4),
     stick(.6, 2.6), False)

dot = nearest(pic('slaviki_story', 'coil'))
copper, bright, black, grey = dot(180, 95, 65), dot(215, 130, 95), dot(35, 33, 33), dot(95, 92, 90)
wound = lathe([(1.1, 3.1, black), (.4, 2.2, grey)] + [(.75, 2.65 if i % 2 else 2.45, bright if i % 2 else copper) for i in range(9)] + [(.4, 2.2, grey), (1.1, 3.1, black), (.9, 1.1, grey)], 1, 2.5)
wound += [box([10.4, 3.2, 7.7], [12.6, 3.8, 8.3], copper), box([12, 3.2, 7.7], [12.6, 6, 8.3], bright)]
item('slaviki_story', 'coil', wound, tall(.42, 2, 14), False)

for name in ('mug', 'tea'):
    art = pic('slavikihorror', name)
    dot = nearest(art)
    white, shade, blue, inside, mark = dot(222, 222, 214), dot(188, 188, 180), dot(45, 65, 115), dot(28, 28, 40), dot(28, 28, 40)
    parts = []
    for a0, b0, a1, b1 in ((4.6, 4, 11.4, 5), (4.6, 11, 11.4, 12), (4, 4.6, 5, 11.4), (11, 4.6, 12, 11.4)):
        parts += [box([a0, 3, b0], [a1, 10.4, b1], white), box([a0, 10.4, b0], [a1, 11.4, b1], blue)]
    parts += [box([4.6, 2.6, 4.6], [11.4, 3.6, 11.4], shade), box([5, 9.6, 5], [11, 9.6, 11], dot(150, 75, 30) if name == 'tea' else inside, 'up'),
              box([12, 8.6, 7.4], [14.2, 9.5, 8.6], white), box([13.3, 5.2, 7.4], [14.2, 8.6, 8.6], shade), box([12, 4.6, 7.4], [14.2, 5.5, 8.6], white),
              box([7, 5.4, 12.03], [9, 6.2, 12.03], mark, 'south'), box([8.2, 6.2, 12.03], [9, 7.4, 12.03], mark, 'south')]
    item('slavikihorror', name, parts, {**tall(.42, 3, 12), 'gui': {**SMALL, 'rotation': [25, -30, 0], 'translation': [-.6, .6, 0]}}, False)


# надеваемое и свисток, картинки рисует tools/gear/worn.py
art = pic('slaviki_gear', 'snowshoes')
frame = lambda x, y: 1.1 if art[y][x][0] < 140 and art[y][x][1] > 50 else .55       # обод толще плетёнки
item('slaviki_gear', 'snowshoes', solid(art, (), frame, 8), held(.62, range(16)))

dot = nearest(pic('slaviki_gear', 'whistle'))
body, edge, shine, hole, steel, cord = dot(204, 98, 34), dot(137, 67, 26), dot(222, 150, 99), dot(26, 22, 24), dot(150, 156, 160), dot(58, 62, 66)
# свисток лежит мундштуком вперёд: барабан поперёк, сверху щель
parts = lathe([(.4, 2.5, edge), (.3, 2.7, body), (2.2, 2.6, body), (.3, 2.7, body), (.4, 2.5, edge)], 0, 6.2, (7.2, 11))
parts += [box([6.4, 7.6, 3.6], [9.6, 9.9, 10.6], body), box([6.7, 9.9, 3.8], [9.3, 10.05, 7], shine), box([6.7, 9.86, 7.4], [9.3, 10.1, 8.9], hole), box([6.7, 8.1, 3.55], [9.3, 9.4, 3.7], hole),
          box([6.2, 7.5, 5.2], [9.8, 10, 5.7], edge), box([7.7, 9.2, 13.4], [8.3, 9.8, 14.9], steel), box([7.7, 7.6, 14.3], [8.3, 9.8, 14.9], steel), box([7.7, 7.6, 13.4], [8.3, 8.2, 14.9], steel),
          box([7.6, 7.1, 14.2], [8.4, 7.9, 17], cord), box([7.6, 5, 16.4], [8.4, 7.9, 17.2], cord), box([7.6, 4.4, 14.4], [8.4, 5.2, 17.2], cord), box([7.6, 4.4, 14], [8.4, 7.9, 14.6], cord)]
item('slaviki_gear', 'whistle', parts, {**stick(.55, 1.5), 'gui': {'rotation': [24, -130, 0], 'translation': [.4, -.4, 0], 'scale': [1.3] * 3}}, False)

dot = nearest(pic('slaviki_gear', 'harness'))
web, seam, bright, steel, cord = dot(196, 94, 33), dot(120, 58, 22), dot(222, 168, 124), dot(144, 150, 154), dot(56, 60, 64)
def ring(x0, z0, x1, z1, y, h, t, face, line=None):
    """Лента кольцом: четыре стенки, посередине светлая строчка"""
    sides = (([x0, z0], [x1, z0 + t]), ([x0, z1 - t], [x1, z1]), ([x0, z0 + t], [x0 + t, z1 - t]), ([x1 - t, z0 + t], [x1, z1 - t]))
    out = [box([a[0], y, a[1]], [b[0], y + h, b[1]], face) for a, b in sides]
    return out + ([box([x0 - .06, y + h * .4, z0 - .06], [x1 + .06, y + h * .6, z1 + .06], line, 'north south west east')] if line else [])
parts = ring(2, 4, 14, 12, 9.5, 2.6, .7, web, bright) + ring(2.6, 4.8, 7.2, 11.2, 3.4, 1.5, .6, web) + ring(8.8, 4.8, 13.4, 11.2, 3.4, 1.5, .6, web)
parts += [box([x, 4.9, z], [x + .9, 9.5, z + .5], seam) for x in (3.4, 5.6, 9.5, 11.7) for z in (4.9, 10.6)]
parts += [box([6.8, 9.3, 11.9], [9.2, 12.3, 12.6], steel), box([7.4, 10, 12.55], [8.6, 11.6, 12.7], cord, 'south')]
# карабин и моток шнура на боку
parts += [box([14, 6.2, 7], [14.6, 9.8, 7.6], steel), box([14, 6.2, 9], [14.6, 9.8, 9.6], steel), box([14, 9.4, 7], [14.6, 10, 9.6], steel), box([14, 5.8, 7], [14.6, 6.4, 9.6], steel),
          *ring(.6, 6, 2, 10, 5.6, 4.6, .5, cord)]
item('slaviki_gear', 'harness', parts, {**tall(.5, 3, 13), 'gui': {'rotation': [24, 28, 0], 'translation': [0, 0, 0], 'scale': [1.02] * 3}}, False)


# ---------- сделанные руками модели: форма своя, а посадка в руке общая ----------

def seat(path, scale, front='south', grip=0, lean=0, side=None):
    """Середина вещи над ладонью, низ на ладони. front - какая сторона лицевая, grip - на сколько точек вещь утоплена в кулак, side - посадка со стороны, если висеть вниз головой ей нельзя"""
    file = RES / f'{path}.json'
    data = json.loads(file.read_text())
    form = data
    while 'elements' not in form:
        space, name = form['parent'].split(':')
        form = json.loads((RES / space / f'models/{name}.json').read_text())
    lo = [min(e['from'][k] for e in form['elements']) for k in range(3)]
    hi = [max(e['to'][k] for e in form['elements']) for k in range(3)]
    turn_y = {'south': 10, 'north': 190}[front]
    a = math.radians(turn_y)
    x, z = ((lo[k] + hi[k]) / 2 - 8 for k in (0, 2))
    off = (x * math.cos(a) + z * math.sin(a), -x * math.sin(a) + z * math.cos(a))
    first = {'rotation': [lean, turn_y, 0], 'translation': [r3(1.1 - off[0] * scale), r3(.3 + (8 - lo[1] - grip) * scale), r3(.4 - off[1] * scale)], 'scale': [scale] * 3}
    small = scale * .82
    third = {'rotation': [90, 0, 0], 'translation': [r3(-x * small), r3(1 + z * small), r3(1.5 - (hi[1] - 8) * small)], 'scale': [r3(small)] * 3}
    third.update(side or {})
    for hand in ('right', 'left'):
        data['display'][f'firstperson_{hand}hand'] = first
        data['display'][f'thirdperson_{hand}hand'] = third
    file.write_text(json.dumps(data, ensure_ascii=False, indent='\t') + '\n')


seat('slaviki_radio/models/item/radio_base', .5, 'north', 2)
seat('slaviki_gear/models/item/tablet', .62, grip=1)
seat('slaviki_gear/models/item/camera', .46, 'north', 3)
seat('slaviki_gear/models/item/headcam', .42)
seat('slaviki_gear/models/item/marker', .6, 'north')
seat('slaviki_gear/models/item/sensor', .55)
seat('slaviki_gear/models/item/tape', .5)


# ---------- та же посадка для Hold My Items: он рисует свою руку вещью "от третьего лица" ----------

def mine():
    """вещь: повороты, сдвиг в точках, размер в своей руке. Блоки мод сам ставит стоймя, поэтому у них поворот 90, как в модели"""
    hold = {
        'slaviki_radio:radio': ('slaviki_radio/models/item/radio_base', [-14, 208, 0], [0, 2.3, .6], .5),
        'slaviki_gear:tablet': ('slaviki_gear/models/item/tablet', [-18, 34, 0], [0, 2.2, 1], .52),
        'slaviki_gear:tape': ('slaviki_gear/models/item/tape', [-18, 34, 0], [0, 2.4, 1], .5),
        'slaviki_gear:headcam': ('slaviki_gear/models/item/headcam', [-10, 215, 0], [-2, .6, .6], .34),
        'slaviki_gear:camera': ('slaviki_gear/models/item/camera', [90, 0, 0], [-1.9, .8, -2.3], .4),
        'slaviki_gear:marker': ('slaviki_gear/models/item/marker', [90, 0, 0], [-.3, 1.6, 0], .5),
        'slaviki_gear:sensor': ('slaviki_gear/models/item/sensor', [90, 0, 0], [-.6, 2, -3.7], .45),
    }
    rows = []
    for name, (path, spin, move, size) in hold.items():
        shown = json.loads((RES / f'{path}.json').read_text())['display']['thirdperson_righthand']
        row = lambda spin, move, size: ', '.join(str(round(v, 3)) for v in (*spin, *move, size))
        rows.append(f'    ["{name}"] = {{ shown = {{ {row(shown["rotation"], shown["translation"], shown["scale"][0])} }}, mine = {{ {row(spin, move, size)} }} }},')
    file = RES / 'slaviki_gear/holdmyitems/item/gear.lua'
    text = file.read_text()
    head, tail = text.index('local poses = {'), text.index('function update()')
    file.write_text(text[:head] + 'local poses = {\n' + '\n'.join(rows) + '\n}\n\n' + text[tail:])


mine()

# ---------- лист для просмотра ----------

def turn(v, deg):
    x, y, z = v
    a, b, c = (math.radians(k) for k in deg)
    x, y = x * math.cos(c) - y * math.sin(c), x * math.sin(c) + y * math.cos(c)
    x, z = x * math.cos(b) + z * math.sin(b), -x * math.sin(b) + z * math.cos(b)
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    return x, y, z


ART = {}


def draw(data, size, project):
    """Маленький отрисовщик: проверить форму и посадку, не запуская игру"""
    space, path = data['textures']['t'].split(':')
    art = ART.setdefault(path, png(RES / space / f'textures/{path}.png'))
    out, deep = [[(70, 74, 80)] * size for _ in range(size)], [[-1e9] * size for _ in range(size)]
    for e in data['elements']:
        (x0, y0, z0), (x1, y1, z1) = e['from'], e['to']
        # углы: левый верхний, правый верхний, левый нижний для смотрящего снаружи
        corners = {'north': ((x1, y1, z0), (x0, y1, z0), (x1, y0, z0)), 'south': ((x0, y1, z1), (x1, y1, z1), (x0, y0, z1)), 'west': ((x0, y1, z0), (x0, y1, z1), (x0, y0, z0)),
                   'east': ((x1, y1, z1), (x1, y1, z0), (x1, y0, z1)), 'up': ((x0, y1, z0), (x1, y1, z0), (x0, y1, z1)), 'down': ((x0, y0, z1), (x1, y0, z1), (x0, y0, z0))}
        light = {'north': .8, 'south': .8, 'west': .6, 'east': .6, 'up': 1, 'down': .5}
        for face, f in e['faces'].items():
            a, b, c = (project(p) for p in corners[face])
            if a is None or b is None or c is None: continue
            ux, uy, vx, vy = b[0] - a[0], b[1] - a[1], c[0] - a[0], c[1] - a[1]
            det = ux * vy - uy * vx
            if det <= 1e-6: continue
            d = (b[0] + c[0] - a[0], b[1] + c[1] - a[1])
            xs, ys = [p[0] for p in (a, b, c, d)], [p[1] for p in (a, b, c, d)]
            for py in range(max(0, int(min(ys))), min(size, int(max(ys)) + 2)):
                for px in range(max(0, int(min(xs))), min(size, int(max(xs)) + 2)):
                    s, t = ((px + .5 - a[0]) * vy - (py + .5 - a[1]) * vx) / det, ((py + .5 - a[1]) * ux - (px + .5 - a[0]) * uy) / det
                    if not (0 <= s <= 1 and 0 <= t <= 1): continue
                    z = a[2] + (b[2] - a[2]) * s + (c[2] - a[2]) * t
                    if z <= deep[py][px]: continue
                    u, v = f['uv'][0] + (f['uv'][2] - f['uv'][0]) * s, f['uv'][1] + (f['uv'][3] - f['uv'][1]) * t
                    color = art[min(15, int(v))][min(15, int(u))]
                    if color[3] < 26: continue
                    k = light[face] if e.get('shade', True) else 1
                    out[py][px], deep[py][px] = tuple(int(q * k) for q in color[:3]), z
    return out


def view(data, kind, size):
    d = data['display'].get(kind, {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]})
    def project(p):
        x, y, z = turn([(p[k] - 8) * d['scale'][k] for k in range(3)], d['rotation'])
        x, y, z = x + d['translation'][0], y + d['translation'][1], z + d['translation'][2]
        if kind == 'gui': return size / 2 + x * size / 17, size / 2 - y * size / 17, z
        if kind == 'side':
            x, y, z = turn((x, y, z), (25, 40, 0))
            return size / 2 + x * size / 22, size / 2 - y * size / 22, z
        # вид из глаз, поле зрения 70: правая половина кадра, без Hold My Items
        x, y, z = x / 16 + .56, y / 16 - .52, z / 16 - .72
        if z > -.05: return None
        k = 1 / math.tan(math.radians(35))
        return size * (x * k / -z / 2), size * (.5 - y * k / -z / 2), z
    return draw(data, size, project)


if '--quiet' not in sys.argv:
    size, columns = 130, 13
    sheet = []
    for at in range(0, len(DONE), columns):
        for kind in ('gui', 'side', 'firstperson_righthand'):
            tiles = [view(data, kind, size) for _, data in DONE[at:at + columns]]
            tiles += [[[(70, 74, 80)] * size for _ in range(size)]] * (columns - len(tiles))
            sheet += [sum((t[y] for t in tiles), []) for y in range(size)]
    raw = b''.join(b'\0' + bytes(c for p in row for c in p) for row in sheet)
    chunk = lambda k, b: struct.pack('>I', len(b)) + k + b + struct.pack('>I', zlib.crc32(k + b))
    (ROOT / 'build/items.png').write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', len(sheet[0]), len(sheet), 8, 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b''))
for name, data in DONE: print(name, len(data['elements']), 'частей')
