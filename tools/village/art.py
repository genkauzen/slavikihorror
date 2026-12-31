"""Снеговик и данные Выселок. python3 tools/village/art.py. Повторный запуск даёт те же файлы."""
import copy, json, pathlib, random, struct, zlib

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


WOOL = (138, 36, 38)
SNOW, SHADE, COAL, TWIG, TIN, CARROT = (232, 238, 244), (150, 168, 192), (20, 19, 22), (62, 46, 34), (112, 118, 120), (176, 92, 40)


def snowman():
    """64x64: ком 0..12 x 0..11, середина 0..9 x 12..20, лицо 16..22 x 0..6, затылок рядом, ведро, ветка, морковь"""
    rnd, px = random.Random(24), [[NONE] * 64 for _ in range(64)]
    def lump(x0, y0, w, h, dirt):
        spots = [(rnd.uniform(0, w), rnd.uniform(0, h), rnd.uniform(1, 2.6)) for _ in range(5)]
        for y in range(h):
            for x in range(w):
                dent = max(0, max(1 - ((x - a) ** 2 + (y - b) ** 2) ** .5 / r for a, b, r in spots))
                c = mix(SNOW, SHADE, .08 + .32 * y / h + .22 * dent + rnd.uniform(0, .12) + .1 * (x in (0, w - 1)))
                px[y0 + y][x0 + x] = mix(c, (96, 84, 66), .55) if rnd.random() < dirt * (y / h) else c
    lump(0, 0, 24, 22, .16)                   # нижний ком катали по земле
    lump(0, 24, 18, 18, .05)
    lump(26, 0, 14, 14, .02)                  # лицо
    lump(42, 0, 14, 14, .02)                  # затылок и бока
    # угли: глаза разной величины, рот прямой ниткой. Не улыбается
    for x, y in ((29, 4), (30, 4), (29, 5), (30, 5), (35, 4), (36, 4), (35, 5), (36, 5), (36, 6)): px[y][x] = mix(COAL, (60, 60, 70), rnd.uniform(0, .3))
    for x in range(28, 38):
        if x not in (31, 34): px[10 + (x in (28, 37))][x] = COAL
    for y in (28, 33, 38): px[y][8] = px[y][9] = px[y + 1][8] = COAL       # пуговицы
    for y in range(16):                       # ветки
        for x in range(16): px[44 + y][x] = mix(TWIG, (24, 18, 16), rnd.uniform(0, .55))
    for y in range(10):                       # мятое ведро с ржавчиной
        for x in range(16):
            c = mix(TIN, (58, 62, 66), .12 + rnd.uniform(0, .3) + .35 * (y in (0, 9)))
            px[44 + y][20 + x] = mix(c, (112, 62, 34), .6) if rnd.random() < .13 + .04 * y else c
    for y in range(12):
        for x in range(12): px[44 + y][40 + x] = mix(TIN, (40, 42, 46), .4 + rnd.uniform(0, .3))
    for y in range(4):
        for x in range(8): px[16 + y][28 + x] = mix(CARROT, (90, 40, 20), rnd.uniform(0, .4) + .25 * (x % 3 == 0))
    for y in range(14):                       # вязаный шарф: полосы, внизу бахрома
        for x in range(24):
            c = mix(WOOL, (40, 14, 16), .1 + rnd.uniform(0, .2) + .16 * ((x + y) % 2))
            px[24 + y][22 + x] = mix(c, (196, 184, 160), .7) if x % 8 in (5, 6) else c
    return px


def box(a, b, faces, spin=None):
    names = dict(n='north', s='south', e='east', w='west', u='up', d='down')
    e = {'from': a, 'to': b, 'faces': {names[k]: {'uv': [v / 4 for v in uv], 'texture': '#all'} for f, uv in faces.items() for k in f}}
    return {**e, 'rotation': spin} if spin else e


def model(dress=3):
    """dress: 3 - всё на нём, 2 - ведро у ног, 1 - и морковь, 0 - и шарф"""
    bucket = {'nsew': [20, 44, 36, 54], 'ud': [40, 44, 52, 56]}
    carrot = {'nsewud': [28, 16, 36, 20]}
    out = [box([2, 0, 2], [14, 11, 14], {'nsew': [0, 0, 24, 22], 'ud': [0, 0, 24, 22]}),
           box([3.5, 11, 3.5], [12.5, 20, 12.5], {'n': [0, 24, 18, 42], 'sewu': [42, 0, 56, 14], 'd': [42, 0, 56, 14]}),
           box([4.5, 20, 4.5], [11.5, 27, 11.5], {'n': [26, 0, 40, 14], 'sewud': [42, 0, 56, 14]}),
           box([12.2, 16.4, 7.5], [19.5, 17.3, 8.4], {'nsewud': [0, 44, 15, 46]}, {'origin': [12.2, 17, 8], 'axis': 'z', 'angle': 22.5}),
           box([-3.5, 15.6, 7.5], [3.8, 16.5, 8.4], {'nsewud': [0, 48, 15, 50]}, {'origin': [3.8, 16, 8], 'axis': 'z', 'angle': 22.5}),
           box([17, 17.4, 7.6], [17.7, 20.4, 8.3], {'nsewud': [0, 52, 2, 59]}, {'origin': [12.2, 17, 8], 'axis': 'z', 'angle': 22.5})]
    out.append(box([5, 26.4, 5], [11, 31, 11], bucket) if dress > 2 else box([12.6, 0, -3.4], [18.6, 4.6, 2.6], bucket))
    out.append(box([7.4, 22.6, 1.6], [8.6, 23.8, 4.5], carrot) if dress > 1 else box([8.4, 0, -1.2], [11.3, 1.2, 0], carrot))
    if dress > 0:
        out += [box([4, 18.9, 4], [12, 21, 12], {'nsew': [22, 24, 46, 30], 'ud': [22, 24, 46, 30]}),
                box([9.2, 12.6, 2.9], [11.4, 19.6, 3.7], {'nsew': [26, 24, 32, 38], 'ud': [22, 24, 28, 26]})]
    else:
        out += [box([-.6, 0, -2.6], [5.4, .9, .8], {'nsew': [22, 24, 40, 27], 'ud': [22, 24, 40, 34]}), box([1, .9, -2], [4.6, 1.7, .2], {'nsew': [24, 26, 35, 29], 'ud': [24, 26, 35, 33]})]
    return out


def turned(elements):
    """Та же фигура в пол-оборота между сторонами света. Наклон веток при этом теряется: у куба только один поворот"""
    out = copy.deepcopy(elements)
    for e in out: e['rotation'] = {'origin': [8, 8, 8], 'axis': 'y', 'angle': -45}
    return out


head = {'parent': 'minecraft:block/block', 'textures': {'all': 'slaviki_story:block/snowman', 'particle': 'minecraft:block/snow'}}
save(ASSETS / 'textures/block/snowman.png', snowman())
look = lambda dress: 'snowman' + ('' if dress == 3 else f'_{dress}')
for dress in range(4):
    write(ASSETS / f'models/block/{look(dress)}.json', {**head, 'elements': model(dress)})
    write(ASSETS / f'models/block/{look(dress)}_turned.json', {**head, 'elements': turned(model(dress))})
write(ASSETS / 'blockstates/snowman.json', {'variants': {f'dress={d},turn={t}': {'model': f'slaviki_story:block/{look(d)}' + ('_turned' if t % 2 else ''), **({'y': t // 2 * 90} if t // 2 else {})} for d in range(4) for t in range(8)}})
write(ASSETS / 'models/item/snowman.json', {'parent': 'slaviki_story:block/snowman', 'display': {'gui': {'rotation': [20, 200, 0], 'translation': [0, -3.4, 0], 'scale': [.46, .46, .46]}}})
write(DATA / 'loot_table/blocks/snowman.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'slaviki_story:snowman'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
write(DATA / 'recipe/snowman.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': [' C ', 'TBT', ' B '],
      'key': {'C': [{'item': 'minecraft:coal'}, {'item': 'minecraft:charcoal'}], 'T': {'item': 'minecraft:stick'}, 'B': {'item': 'minecraft:snow_block'}}, 'result': {'id': 'slaviki_story:snowman', 'count': 1}})

# место в мире: дальше сторожки, раньше замка
write(DATA / 'worldgen/structure/village.json', {'type': 'slaviki_story:place', 'kind': 'village', 'biomes': '#minecraft:is_overworld', 'step': 'top_layer_modification', 'spawn_overrides': {}, 'terrain_adaptation': 'none'})
write(DATA / 'worldgen/structure_set/village.json', {'structures': [{'structure': 'slaviki_story:village', 'weight': 1}],
      'placement': {'type': 'slaviki_story:spots', 'salt': 1922007, 'spacing': 62, 'separation': 30, 'grid': True, 'min': 480, 'max': 850, 'preferred': '#slaviki_story:glades'}})
# добыча как в сторожке, но без книги вдовы
loot = json.loads((DATA / 'loot_table/chests/hut.json').read_text())
loot['pools'] = [p for p in loot['pools'] if 'slaviki_story:ledger' not in json.dumps(p)]
write(DATA / 'loot_table/chests/village.json', json.loads(json.dumps(loot).replace('"slaviki_story:place": "hut"', '"slaviki_story:place": "village"')))
