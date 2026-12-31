"""Ракета и колокольчик на леске: python3 tools/signal/art.py. Повторный запуск даёт те же файлы."""
import json, math, pathlib, random, struct, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slavikihorror'
DATA = ASSETS.parents[1] / 'data/slavikihorror'
RED = [(66, 14, 14), (104, 22, 20), (142, 34, 28), (176, 52, 40), (204, 84, 62)]
PAPER = [(120, 104, 80), (158, 140, 108), (188, 170, 134), (208, 192, 158)]
WOOD = [(52, 38, 26), (74, 55, 37), (98, 74, 50), (122, 95, 66)]
BRASS = [(70, 48, 18), (112, 80, 30), (158, 118, 46), (200, 160, 78), (232, 204, 130)]
LINE = [(150, 146, 136), (186, 182, 172), (210, 207, 198)]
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


def flare():
    """Картонная трубка по диагонали: колпачок, полоска бумаги с пометкой, хвост шнура"""
    rnd = random.Random(7)
    px = [[NONE] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            along = (x - y + 15) / 2           # от нижнего левого угла к верхнему правому
            across = x + y - 15
            if not 2.5 <= along <= 12.5 or not -2 <= across <= 2:
                continue
            tone = 2.4 - across * .8 + rnd.uniform(-.4, .4)
            ramp = BRASS if along > 11 else PAPER if 6 <= along < 8.5 else RED
            px[y][x] = pick(ramp, tone)
            if abs(across) == 2: px[y][x] = pick(ramp, 0)
    for x, y in ((3, 13), (2, 13), (2, 14), (1, 14)): px[y][x] = pick(LINE, rnd.uniform(0, 3))
    return px


def bell_icon():
    rnd = random.Random(3)
    px = [[NONE] * 16 for _ in range(16)]
    for x in range(16): px[4 + round(1.4 * math.sin(math.pi * x / 15))][x] = pick(LINE, rnd.uniform(0, 3))
    for x in (0, 1, 14, 15):
        for y in range(3, 14): px[y][x] = pick(WOOD, (3 if x % 14 == 0 else 1.4) + rnd.uniform(-.6, .6))
    for y in range(6, 13):
        half = (1.2, 1.8, 2.3, 2.6, 2.9, 3.4, 3.9)[y - 6]
        for x in range(16):
            if abs(x - 7.5) <= half: px[y][x] = pick(BRASS, 2.8 - (x - 7.5) * .55 + (1 if y == 11 else 0) + rnd.uniform(-.4, .4) - (1.4 if y == 12 else 0))
    px[13][7] = px[13][8] = BRASS[0]
    return px


def sheet():
    """Лист для модели: слева дерево, справа латунь, снизу леска"""
    rnd = random.Random(11)
    px = []
    for y in range(16):
        row = []
        for x in range(16):
            if y >= 14: row.append(pick(LINE, rnd.uniform(0, 3)))
            elif x < 8: row.append(pick(WOOD, 1.6 + math.sin(x * 2.1) * .9 + rnd.uniform(-.5, .5)))
            else: row.append(pick(BRASS, 3.4 - abs(x - 10.5) * .5 - y * .12 + rnd.uniform(-.4, .4)))
        px.append(row)
    return px


def cube(a, b, u, v, rot=None):
    w, h, d = (max(1, round(b[i] - a[i])) for i in range(3))
    side = lambda n: {'uv': [u, v, u + min(n, 7), v + min(h, 13)], 'texture': '#all'}
    faces = {'north': side(w), 'south': side(w), 'west': side(d), 'east': side(d), 'up': {'uv': [u, v, u + min(w, 7), v + min(d, 7)], 'texture': '#all'}, 'down': {'uv': [u, v, u + min(w, 7), v + min(d, 7)], 'texture': '#all'}}
    return {'from': a, 'to': b, 'faces': faces, **({'rotation': rot} if rot else {})}


def line(a, b, rot=None):
    return {'from': a, 'to': b, 'faces': {f: {'uv': [0, 14, 16, 15], 'texture': '#all'} for f in ('north', 'south', 'up', 'down')}, **({'rotation': rot} if rot else {})}


def model(tilt):
    swing = {'origin': [8, 6.4, 8], 'axis': 'x', 'angle': tilt} if tilt else None
    parts = [cube([0, 0, 7.2], [1.4, 8, 8.8], 0, 0), cube([14.6, 0, 7.2], [16, 8, 8.8], 1, 0),
             line([1.4, 6.3, 7.9], [14.6, 6.5, 8.1]),
             cube([7.4, 5.7, 7.4], [8.6, 6.5, 8.6], 9, 0, swing), cube([6.8, 4.0, 6.8], [9.2, 5.7, 9.2], 8, 2, swing),
             cube([6.3, 3.2, 6.3], [9.7, 4.0, 9.7], 8, 6, swing), cube([7.6, 2.6, 7.6], [8.4, 3.2, 8.4], 8, 11, swing)]
    return {'ambientocclusion': False, 'textures': {'all': 'slavikihorror:block/bell_line', 'particle': 'slavikihorror:block/bell_line'}, 'elements': parts}


save(ASSETS / 'textures/item/flare.png', flare())
save(ASSETS / 'textures/item/bell_line.png', bell_icon())
save(ASSETS / 'textures/block/bell_line.png', sheet())
write(ASSETS / 'models/block/bell_line.json', model(0))
write(ASSETS / 'models/block/bell_line_rings.json', model(22.5))
write(ASSETS / 'blockstates/bell_line.json', {'variants': {f'axis={a},rings={str(r).lower()}': {'model': 'slavikihorror:block/bell_line' + ('_rings' if r else ''), **({'y': 90} if a == 'z' else {})} for a in 'xz' for r in (False, True)}})
# объёмную модели flare и bell_line собирает tools/items/art.py
write(DATA / 'loot_table/blocks/bell_line.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'slavikihorror:bell_line'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
write(DATA / 'recipe/flare.json', {'type': 'minecraft:crafting_shapeless', 'category': 'equipment', 'ingredients': [{'item': 'minecraft:gunpowder'}, {'item': 'minecraft:paper'}, {'item': 'minecraft:red_dye'}], 'result': {'id': 'slavikihorror:flare', 'count': 1}})
write(DATA / 'recipe/bell_line.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['SLS', ' N '], 'key': {'S': {'item': 'minecraft:stick'}, 'L': {'item': 'minecraft:string'}, 'N': {'item': 'minecraft:iron_nugget'}}, 'result': {'id': 'slavikihorror:bell_line', 'count': 2}})
