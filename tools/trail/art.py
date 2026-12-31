"""Столбик тропы с отражателями и фотоловушка. python3 tools/trail/art.py. Повторный запуск даёт те же файлы."""
import json, pathlib, random, struct, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slaviki_story'
DATA = ASSETS.parents[1] / 'data/slaviki_story'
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


def mix(a, b, t): return tuple(max(0, min(255, int(a[i] + (b[i] - a[i]) * t))) for i in range(3))


WOOD, PAINT, RED = (92, 70, 48), (188, 184, 170), (142, 44, 34)


def pole():
    rnd, px = random.Random(8), [[NONE] * 16 for _ in range(16)]
    for y in range(16):                       # x 0..3: низ столбика, снизу голое дерево, выше облупленная побелка и красный пояс
        for x in range(4):
            c = WOOD if y > 10 else RED if 3 <= y <= 5 else PAINT
            if y <= 10 and rnd.random() < .13 + .05 * max(0, y - 6): c = WOOD
            px[y][x] = mix(c, (20, 16, 16), .1 + .12 * (x in (0, 3)) + rnd.uniform(0, .14) + .02 * max(0, y - 10))
    for y in range(4):
        for x in range(4):
            px[y][4 + x] = mix(PAINT, (20, 16, 16), .06 + .12 * (x in (0, 3)) + rnd.uniform(0, .1))
            px[y][8 + x] = mix(WOOD, (20, 16, 16), rnd.uniform(0, .2) + .1 * ((x + y) % 2))
    for y in range(3):                        # щитки: белый и янтарный, в тёмной рамке
        for x in range(2):
            px[y][12 + x] = mix((206, 214, 210), (120, 130, 130), .25 * ((x + y) % 2))
            px[y][14 + x] = mix((214, 122, 42), (120, 60, 20), .3 * ((x + y) % 2))
    for y in range(8, 16):                    # снег с ладони, рваный край
        for x in range(8, 16):
            edge = min(x - 8, 15 - x, y - 8, 15 - y)
            px[y][x] = NONE if edge == 0 and rnd.random() < .55 else mix((236, 242, 248), (176, 192, 212), rnd.uniform(0, .5) + (.15 if y > 12 else 0))
    return px


def box(a, b, faces):
    names = dict(n='north', s='south', e='east', w='west', u='up', d='down')
    return {'from': a, 'to': b, 'faces': {names[f]: {'uv': uv, 'texture': '#all'} for f, uv in faces.items()}}


def model(dark):
    low, high = [0, 0, 4, 16], [4, 0, 8, 4]
    e = [box([6, 0, 6], [10, 16, 10], {**{f: low for f in 'nsew'}, 'd': [8, 0, 12, 4]}),
         box([6, 16, 6], [10, 20, 10], {**{f: high for f in 'nsew'}, 'u': [8, 0, 12, 4]}),
         box([7, 15, 5.6], [9, 18, 6], {'n': [14, 0, 16, 3], 'e': [14, 0, 14.5, 3], 'w': [14, 0, 14.5, 3], 'u': [14, 0, 16, .5], 'd': [14, 0, 16, .5]}),
         box([7, 15, 10], [9, 18, 10.4], {'s': [12, 0, 14, 3], 'e': [12, 0, 12.5, 3], 'w': [12, 0, 12.5, 3], 'u': [12, 0, 14, .5], 'd': [12, 0, 14, .5]})]
    if dark:
        snow = [8, 8, 16, 16]
        e += [box([5.6, 13.8, 5.1], [10.4, 19, 6.2], {f: snow for f in 'nsewud'}), box([5.4, 14.2, 9.8], [10.2, 18.6, 10.9], {f: snow for f in 'nsewud'})]
    return {'parent': 'minecraft:block/block', 'textures': {'all': 'slaviki_story:block/waymark', 'particle': 'minecraft:block/spruce_planks'}, 'elements': e}


save(ASSETS / 'textures/block/waymark.png', pole())
write(ASSETS / 'models/block/waymark.json', model(False))
write(ASSETS / 'models/block/waymark_dark.json', model(True))
write(ASSETS / 'blockstates/waymark.json', {'variants': {f'dark={d},facing={f}': {'model': 'slaviki_story:block/waymark' + ('_dark' if d == 'true' else ''), **({'y': a} if a else {})}
      for d in ('false', 'true') for f, a in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
write(ASSETS / 'models/item/waymark.json', {'parent': 'slaviki_story:block/waymark', 'display': {'gui': {'rotation': [20, 35, 0], 'translation': [0, -1.5, 0], 'scale': [.72, .72, .72]}}})
write(DATA / 'loot_table/blocks/waymark.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'slaviki_story:waymark'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
write(DATA / 'recipe/waymark.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['G', 'F', 'F'],
      'key': {'G': {'item': 'minecraft:glass_pane'}, 'F': {'tag': 'minecraft:wooden_fences'}}, 'result': {'id': 'slaviki_story:waymark', 'count': 4}})


def camera():
    """Ящик защитного цвета на еловом столбе: объектив, датчик, ряд тёмных диодов, ремень"""
    rnd, px = random.Random(21), [[NONE] * 16 for _ in range(16)]
    green, dark = (74, 80, 58), (20, 22, 20)
    for y in range(16):
        for x in range(4):                    # столб с корой
            px[y][x] = mix(WOOD, (20, 16, 16), .1 + .14 * (x in (0, 3)) + rnd.uniform(0, .2))
    for y in range(8):                        # лицо ящика, пятнистая краска
        for x in range(6):
            c = mix(green, (46, 44, 34) if rnd.random() < .35 else (96, 98, 74), rnd.uniform(0, .5))
            px[y][4 + x] = mix(c, dark, .35 if x in (0, 5) or y in (0, 7) else 0)
    for x, y in ((6, 3), (7, 3), (6, 4), (7, 4)): px[y][x] = (14, 16, 22)
    px[3][6] = (92, 108, 132)                 # блик на стекле
    for x in range(5, 9): px[1][x] = (36, 14, 16) if x % 2 else (24, 12, 14)
    px[6][6] = px[6][7] = (156, 154, 138)     # датчик тепла
    for y in range(8):                        # бок и верх
        for x in range(4):
            c = mix(green, (46, 44, 34), rnd.uniform(0, .5))
            px[y][10 + x] = mix(c, dark, .4 if y in (0, 7) else .12)
    for y in range(2):                        # ремень
        for x in range(5):
            px[9 + y][4 + x] = mix((40, 38, 32), dark, .3 * ((x + y) % 2))
    return px


def trap():
    low = [0, 0, 4, 16]
    e = [box([6, 0, 7], [10, 16, 11], {**{f: low for f in 'nsew'}, 'd': [0, 0, 4, 4]}),
         box([6, 16, 7], [10, 22, 11], {**{f: [0, 0, 4, 6] for f in 'nsew'}, 'u': [0, 4, 4, 8]}),
         box([5, 11, 4], [11, 19, 7], {'n': [4, 0, 10, 8], 's': [10, 0, 14, 8], 'e': [10, 0, 13, 8], 'w': [10, 0, 13, 8], 'u': [10, 1, 14, 4], 'd': [10, 1, 14, 4]}),
         box([7, 14, 3.4], [9, 16, 4], {'n': [6, 3, 8, 5], 'e': [10, 0, 10.6, 2], 'w': [10, 0, 10.6, 2], 'u': [10, 0, 12, .6], 'd': [10, 0, 12, .6]}),
         box([5.8, 14, 6.8], [10.2, 15.5, 11.2], {f: [4, 9, 8.4, 10.5] for f in 'nsew'})]
    return {'parent': 'minecraft:block/block', 'textures': {'all': 'slaviki_story:block/photo_trap', 'particle': 'minecraft:block/spruce_planks'}, 'elements': e}


save(ASSETS / 'textures/block/photo_trap.png', camera())
write(ASSETS / 'models/block/photo_trap.json', trap())
write(ASSETS / 'blockstates/photo_trap.json', {'variants': {f'facing={f}': {'model': 'slaviki_story:block/photo_trap', **({'y': a} if a else {})} for f, a in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
write(ASSETS / 'models/item/photo_trap.json', {'parent': 'slaviki_story:block/photo_trap', 'display': {'gui': {'rotation': [20, 145, 0], 'translation': [0, -2, 0], 'scale': [.72, .72, .72]}}})
write(DATA / 'loot_table/blocks/photo_trap.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'slaviki_story:photo_trap'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
write(DATA / 'recipe/photo_trap.json', {'type': 'minecraft:crafting_shaped', 'category': 'redstone', 'pattern': ['IGI', 'IRI', ' F '],
      'key': {'I': {'item': 'minecraft:iron_ingot'}, 'G': {'item': 'minecraft:glass_pane'}, 'R': {'item': 'minecraft:redstone'}, 'F': {'tag': 'minecraft:wooden_fences'}}, 'result': {'id': 'slaviki_story:photo_trap', 'count': 1}})
