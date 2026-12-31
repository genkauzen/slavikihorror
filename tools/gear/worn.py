"""Снегоступы, свисток, пояс: картинки 16x16, снегоступ на ноге и слой пояса на теле. python3 tools/gear/worn.py, потом tools/items/art.py.
Повторный запуск даёт те же файлы."""
import json, pathlib, random, struct, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slaviki_gear'
NONE = (0, 0, 0, 0)
WOOD, GUT, STRAP, STEEL, WEB, CORD = (128, 88, 52), (188, 172, 136), (66, 44, 34), (150, 156, 160), (204, 98, 34), (58, 62, 66)
mix = lambda a, b, t: tuple(max(0, min(255, int(a[i] + (b[i] - a[i]) * t))) for i in range(3))
dark = lambda c, t=.45: mix(c, (14, 10, 12), t)
pale = lambda c, t=.35: mix(c, (255, 246, 220), t)
blank = lambda w=16, h=16: [[NONE] * w for _ in range(h)]


def save(path, px):
    h, w = len(px), len(px[0])
    rows = b''.join(b'\0' + b''.join(bytes(c if len(c) == 4 else (*c, 255)) for c in row) for row in px)
    def part(kind, body): return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(rows, 9)) + part(b'IEND', b''))


# один снегоступ, носок сверху: # обод, + плетёнка, = ремень, . дыра
SHOE = ['..###..', '.#+.+#.', '#+.+.+#', '#.+.+.#', '#+.+.+#', '#######', '#=====#', '#+===+#', '#=====#', '#.+.+.#', '.#.+.#.', '.#+.+#.', '..#.#..', '..###..', '...#...']


def shoes():
    rnd, px = random.Random(7), blank()
    for x0, y0 in ((0, 0), (9, 1)):
        for y, row in enumerate(SHOE):
            for x, k in enumerate(row):
                if k == '.': continue
                c = {'#': WOOD, '+': GUT, '=': STRAP}[k]
                px[y0 + y][x0 + x] = mix(c, dark(c), rnd.uniform(0, .3) + .25 * (k == '#' and x > 3) + .3 * (k == '=' and x in (1, 5)))
    return px


def worn():
    """Лежит под подошвой: клетка картинки - .7 точки, носок на север"""
    k, out = .7, []
    for y, row in enumerate(SHOE):
        x = 0
        while x < 7:
            w = 1
            while row[x] != '.' and row[x] != '#' and x + w < 7 and row[x + w] == row[x]: w += 1
            if row[x] != '.':
                lo, hi = {'#': (0, 1), '+': (.25, .6), '=': (.3, .8)}[row[x]]
                uv = [x + .1, y + .1, x + w - .1, y + .9]
                out.append({'from': [round(8 + (x - 3.5) * k, 3), lo, round(8.6 + (y - 7.5) * k, 3)], 'to': [round(8 + (x + w - 3.5) * k, 3), hi, round(8.6 + (y - 6.5) * k, 3)],
                            'faces': {f: {'uv': uv, 'texture': '#t'} for f in ('north', 'south', 'east', 'west', 'up', 'down')}})
            x += w
    # ремни обхватывают ботинок
    for z in (6.4, 9):
        for lo, hi in (([5.5, .2, z], [5.9, 2.6, z + .9]), ([10.1, .2, z], [10.5, 2.6, z + .9]), ([5.5, 2.6, z], [10.5, 3, z + .9])):
            out.append({'from': lo, 'to': hi, 'faces': {f: {'uv': [2.1, 7.1, 4.9, 7.9], 'texture': '#t'} for f in ('north', 'south', 'east', 'west', 'up', 'down')}})
    return out


def whistle():
    """Краски для точёной модели: корпус, тень, блик, щель, шнурок, кольцо"""
    px = blank()
    rows = ['................', '..........ss....', '.........s..s...', '..........ss....', '..oooo...o......', '.oppoooooooooo..', '.opooookkoooood.', 'oooddoookkooood.', 'oodkkdooooooood.', 'oodkkdodddddddd.', 'ooodddod........', '.oooood.........', '..oddd..........']
    rows += ['................'] * (16 - len(rows))
    paint = {'o': WEB, 'p': pale(WEB), 'd': dark(WEB, .35), 'k': (26, 22, 24), 's': STEEL}
    for y, row in enumerate(rows):
        for x, k in enumerate(row):
            if k != '.': px[y][x] = paint[k]
    for y, x in ((3, 13), (4, 13), (4, 14), (3, 14), (2, 14), (1, 14), (0, 13)): px[y][x] = CORD
    return px


def harness():
    rows = ['................', '................', '.wwwwwwwwwwwwww.', 'wpppwwsssswwpppw', 'wwwwwws..swwwwww', '.dddddssssddddd.', '.c.w........w.s.', '.ccw........ws.s', '..w.w......w.ws.', '.w...w....w...w.', '.w...w....w...w.', '.w...w....w...w.', '.d...d....d...d.', '..ddd......ddd..', '................', '................']
    paint, rnd, px = {'w': WEB, 'p': pale(WEB, .5), 'd': dark(WEB, .4), 's': STEEL, 'c': CORD}, random.Random(5), blank()
    for y, row in enumerate(rows):
        for x, k in enumerate(row):
            if k != '.': px[y][x] = mix(paint[k], (20, 14, 14), rnd.uniform(0, .12))
    return px


def layer():
    """Слой ног на теле игрока, 64x32: пояс внизу туловища, петли на бёдрах, пряжка и карабин"""
    rnd, px = random.Random(9), blank(64, 32)
    dab = lambda x, y, c: px[y].__setitem__(x, mix(c, (20, 14, 14), rnd.uniform(0, .16)))
    for x in range(16, 40):                     # туловище: бок, грудь 20..28, бок, спина 32..40
        dab(x, 27, dark(WEB, .3)); dab(x, 28, WEB); dab(x, 29, pale(WEB) if x % 4 else WEB); dab(x, 30, dark(WEB, .4))
    for y in range(27, 31):
        for x in (23, 24): dab(x, y, STEEL)
    for x, y in ((22, 28), (22, 29), (25, 28), (25, 29)): dab(x, y, dark(STEEL, .3))
    for x, y in ((29, 30), (29, 31), (30, 30), (30, 31), (31, 31)): dab(x, y, pale(STEEL, .2))      # карабин на боку
    for x in range(35, 37): dab(x, 28, STEEL)                                       # кольцо на спине: отсюда верёвка
    for x in range(16):                         # бедро
        dab(x, 23, WEB); dab(x, 24, dark(WEB, .4))
    for y in (20, 21, 22): dab(1, y, dark(WEB, .15)); dab(6, y, dark(WEB, .15)); dab(13, y, dark(WEB, .15))
    return px


save(ASSETS / 'textures/item/snowshoes.png', shoes())
save(ASSETS / 'textures/item/whistle.png', whistle())
save(ASSETS / 'textures/item/harness.png', harness())
save(ASSETS / 'textures/models/harness.png', layer())
(ASSETS / 'models/item/snowshoe_worn.json').write_text(json.dumps({'textures': {'t': 'slaviki_gear:item/snowshoes', 'particle': 'slaviki_gear:item/snowshoes'}, 'elements': worn()}, separators=(',', ':')) + '\n')
