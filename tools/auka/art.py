"""Рисунки Ауки и смолы: python3 tools/auka/art.py. Повторный запуск даёт те же файлы."""
import json, math, pathlib, random, struct, sys, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slavikihorror'
BARK = [(28, 21, 17), (40, 30, 24), (54, 41, 32), (69, 53, 41), (86, 67, 52), (104, 83, 65)]
LIP = [(44, 24, 22), (66, 36, 31), (90, 52, 43), (112, 70, 57)]
TEETH = [(120, 108, 82), (156, 143, 112), (182, 170, 138)]
AMBER = [(70, 32, 10), (118, 58, 16), (168, 92, 26), (208, 136, 48), (240, 190, 104)]


def save(path, px):
    h, w = len(px), len(px[0])
    rows = b''.join(b'\0' + b''.join(bytes(c if len(c) == 4 else (*c, 255)) for c in row) for row in px)
    def part(kind, body): return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(rows, 9)) + part(b'IEND', b''))


def pick(ramp, tone): return ramp[max(0, min(len(ramp) - 1, int(tone)))]


def bark(seed):
    """Слои коры обтекают середину, как годовые кольца вокруг сучка"""
    rnd = random.Random(seed)
    px = []
    for y in range(16):
        row = []
        for x in range(16):
            r = math.hypot((x - 7.5) * .8, y - 7.5)
            tone = 2.6 + math.sin(r * 1.9 + math.sin(x * .9 + seed) * .8) * 1.3 - (y - 7) * .07 + rnd.uniform(-.7, .7)
            row.append(pick(BARK, tone))
        px.append(row)
    return px


def front(opened):
    rnd = random.Random(4)
    px = bark(3)
    for x in range(3, 13):
        curve = round(abs(x - 7.5) ** 2 * .05)      # углы рта опущены
        mid = 8 + curve
        top, low = mid - (3 if opened else 1), mid + (3 if opened else 1)
        for y in range(top, low + 1):
            edge = y in (top, low) or x in (3, 12)
            px[y][x] = pick(LIP, (2.7 if y == top else 1.6) + rnd.uniform(-.6, .6)) if edge else (9, 5, 6)
        if opened and 4 <= x <= 11:
            if x % 2 == 0: px[top + 1][x] = pick(TEETH, rnd.uniform(0, 3))
            if x % 3 == 1: px[low - 1][x] = pick(TEETH, rnd.uniform(0, 2))
        elif not opened and 4 <= x <= 11:
            px[mid][x] = (14, 8, 8)
    return px


def resin():
    px = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            wide = 1.1 + max(0, y - 3) * .62 if y < 10 else 5.4 - max(0, y - 10) ** 2 * .3
            far = abs(x - 7.6 - math.sin(y * .7) * .5)
            if 2 <= y <= 13 and far < wide:
                light = 2.3 - (x - 7) * .28 - (y - 8) * .1
                px[y][x] = pick(AMBER, 0 if far > wide - 1 else light)
    for x, y in ((6, 7), (5, 8), (6, 8), (7, 5)): px[y][x] = (252, 226, 168)
    return px


def model(opened):
    side, face = '#side', '#front'
    def box(a, b, front_uv=None):
        faces = {d: {'texture': side} for d in ('up', 'down', 'east', 'west')}
        faces['north'] = {'texture': face, 'uv': front_uv or [16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]]}
        return {'from': a, 'to': b, 'faces': faces}
    parts = [box([2, 3, 13.5], [14, 13, 16]), box([4, 2, 14], [12, 14, 16])]
    if opened:
        parts += [box([3, 10, 10.5], [13, 12.5, 13.5]), box([3, 3.5, 11], [13, 5.5, 13.5]), box([2.6, 4.5, 11.5], [4, 11, 13.5]), box([12, 4.5, 11.5], [13.4, 11, 13.5])]
    else:
        parts += [box([3, 4, 11.5], [13, 12, 13.5]), box([4, 5, 10.5], [12, 11, 11.5])]
    return {'parent': 'minecraft:block/block', 'ambientocclusion': True,
            'textures': {'side': 'slavikihorror:block/auka_side', 'front': f"slavikihorror:block/auka_{'open' if opened else 'closed'}", 'particle': 'slavikihorror:block/auka_side'}, 'elements': parts}


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent='\t') + '\n')


save(ASSETS / 'textures/block/auka_side.png', bark(3))
save(ASSETS / 'textures/block/auka_closed.png', front(False))
save(ASSETS / 'textures/block/auka_open.png', front(True))
save(ASSETS / 'textures/item/resin.png', resin())
turn = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
write(ASSETS / 'blockstates/auka.json', {'variants': {f'facing={f},open={str(o).lower()}': {'model': 'slavikihorror:block/auka_' + ('open' if o else 'closed'), **({'y': a} if a else {})} for f, a in turn.items() for o in (False, True)}})
write(ASSETS / 'models/block/auka_open.json', model(True))
write(ASSETS / 'models/block/auka_closed.json', model(False))
# объёмную модель собирает tools/items/art.py
DATA = ASSETS.parents[1] / 'data'
write(DATA / 'slavikihorror/loot_table/blocks/auka.json', {'type': 'minecraft:block', 'pools': [{'rolls': {'type': 'minecraft:uniform', 'min': 1, 'max': 2},
      'entries': [{'type': 'minecraft:item', 'name': 'slavikihorror:resin'}], 'conditions': [{'condition': 'minecraft:match_tool', 'predicate': {'items': '#minecraft:axes'}}]}]})
write(DATA / 'slavikihorror/recipe/resin_torch.json', {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'ingredients': [{'item': 'slavikihorror:resin'}, {'item': 'minecraft:stick'}], 'result': {'id': 'minecraft:torch', 'count': 4}})
