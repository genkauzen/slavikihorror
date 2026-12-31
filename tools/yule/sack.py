"""Мешок Деда Мороза: полный, початый и пустой. python3 tools/yule/sack.py. Повторный запуск даёт те же файлы."""
import json, pathlib, random, struct, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slaviki_story'
WINE, FUR, ROPE = (124, 28, 32), (206, 198, 182), (150, 118, 72)
mix = lambda a, b, t: tuple(max(0, min(255, int(a[i] + (b[i] - a[i]) * t))) for i in range(3))


def save(path, px):
    h, w = len(px), len(px[0])
    rows = b''.join(b'\0' + b''.join(bytes((*c, 255)) for c in row) for row in px)
    def part(kind, body): return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(rows, 9)) + part(b'IEND', b''))


def write(path, data): path.write_text(json.dumps(data, ensure_ascii=False, indent='\t') + '\n')


def cloth():
    """32x32: сукно 0..32 x 0..18 со складками и латкой, мех 0..32 x 18..24, верёвка 24..26, темнота внутри 26..32"""
    rnd, px = random.Random(12), [[WINE] * 32 for _ in range(32)]
    folds = [rnd.uniform(-.1, .22) for _ in range(32)]
    for y in range(18):
        for x in range(32):
            c = mix(WINE, (26, 8, 14), .06 + max(0, folds[x]) + .22 * y / 18 + rnd.uniform(0, .1))
            if folds[x] < -.03: c = mix(c, (190, 70, 66), .16)
            if 19 <= x < 25 and 6 <= y < 12:
                c = mix((92, 74, 58), (30, 22, 20), rnd.uniform(0, .3))
                if x in (19, 24) or y in (6, 11): c = mix(c, (190, 176, 140), .5 * ((x + y) % 2))
            px[y][x] = c
    for y in range(6):
        for x in range(32): px[18 + y][x] = mix(FUR, (112, 108, 112), rnd.uniform(0, .45) + .08 * y)
    for y in range(2):
        for x in range(32): px[24 + y][x] = mix(ROPE, (60, 40, 24), .55 * ((x + y) % 3 == 0) + rnd.uniform(0, .2))
    for y in range(6):
        for x in range(32): px[26 + y][x] = mix((34, 12, 16), (8, 4, 8), rnd.uniform(0, .8))
    return px


def box(a, b, tex, uv, faces='nsewud', top=None, spin=None):
    names = dict(n='north', s='south', e='east', w='west', u='up', d='down')
    e = {'from': a, 'to': b, 'faces': {names[f]: {'uv': [v / (2 if tex == 'cloth' else 1) for v in (top if top and f in 'ud' else uv)], 'texture': '#' + tex} for f in faces}}
    return {**e, 'rotation': {'origin': spin[0], 'axis': spin[1], 'angle': spin[2]}} if spin else e


def gift(n, x, y, z, w, h, turn):
    mid = [x + w / 2, y, z + w / 2]
    return [box([x, y, z], [x + w, y + h, z + w], f'paper{n}', [3, 8, 3 + w, 8 + h], 'nsewu', [3, 3, 3 + w, 3 + w], (mid, 'y', turn)),
            box([x + w / 2 - .5, y, z - .05], [x + w / 2 + .5, y + h + .06, z + w + .05], f'ribbon{n}', [7, 7, 8, 8], 'nsu', None, (mid, 'y', turn))]


def sack(kind):
    fur, dark, rope, red = [0, 36 / 2, 32, 24], [0, 26, 12, 32], [0, 24, 32, 26], lambda x, y, w, h: [x, y, x + w, y + h]
    if kind == 'full':
        out = [box([2, 0, 2], [14, 8, 14], 'cloth', red(0, 4, 24, 14), top=red(2, 0, 24, 18)), box([3, 8, 3], [13, 11.5, 13], 'cloth', red(4, 0, 20, 7), top=red(2, 0, 20, 18)),
               box([1.4, 1, 4], [14.6, 6, 12], 'cloth', red(8, 6, 16, 10), top=red(2, 0, 20, 14)), box([4, 1, 1.4], [12, 6, 14.6], 'cloth', red(12, 3, 16, 10), top=red(2, 0, 16, 18))]
        rim, y = 3.2, 11.5
        gifts = gift(0, 4.4, 11, 4.6, 4.2, 4.4, 22.5) + gift(1, 8, 11, 7.6, 3.8, 3.2, -22.5) + gift(2, 5, 10.6, 8.6, 3.2, 3, 0)
    elif kind == 'half':
        out = [box([2, 0, 2], [14, 5, 14], 'cloth', red(0, 8, 24, 10), top=red(2, 0, 24, 18)), box([3, 5, 3], [13, 7.5, 13], 'cloth', red(4, 2, 20, 5), top=red(2, 0, 20, 18)),
               box([1.4, 0, 4.4], [14.6, 3.6, 12], 'cloth', red(8, 8, 16, 7), top=red(2, 0, 20, 14))]
        rim, y = 3.2, 7.5
        gifts = gift(1, 6, 6.6, 6, 4, 3.4, 22.5)
    else:
        out = [box([2, 0, 2.4], [14, 1.6, 13.6], 'cloth', red(0, 14, 24, 3), top=red(2, 0, 24, 18)), box([3.4, 1.6, 3.4], [12, 2.6, 12.6], 'cloth', red(4, 12, 18, 2), top=red(6, 0, 18, 18))]
        rim, y = 3.8, 2.6
        gifts = []
    a, b, t = rim - .6, 16 - rim + .6, 1.5
    for lo, hi in (([a, y, a], [b, y + t, a + 1.4]), ([a, y, b - 1.4], [b, y + t, b]), ([a, y, a + 1.4], [a + 1.4, y + t, b - 1.4]), ([b - 1.4, y, a + 1.4], [b, y + t, b - 1.4])):
        out.append(box([round(v, 2) for v in lo], [round(v, 2) for v in hi], 'cloth', [0, 18, 20, 21], top=[0, 18, 20, 21]))
    out.append(box([a + 1.4, y + .1, a + 1.4], [b - 1.4, y + .1, b - 1.4], 'cloth', dark, 'u'))
    # завязка съехала и лежит на боку
    out.append(box([12, 0, .6], [15.6, .5, 1.1], 'cloth', [0, 24, 8, 25]))
    out.append(box([15.1, 0, 1.1], [15.6, .5, 4.2], 'cloth', [0, 24, 8, 25]))
    return out + gifts


save(ASSETS / 'textures/block/sack.png', cloth())
pics = {'cloth': 'slaviki_story:block/sack', 'particle': 'slaviki_story:block/sack', **{f'paper{n}': f'slaviki_story:block/gift_{n}' for n in range(3)}, **{f'ribbon{n}': f'slaviki_story:block/gift_ribbon_{n}' for n in range(3)}}
for kind in ('full', 'half', 'empty'):
    write(ASSETS / f'models/block/sack_{kind}.json', {'parent': 'minecraft:block/block', 'textures': pics, 'elements': sack(kind)})
write(ASSETS / 'blockstates/sack.json', {'variants': {f'gifts={n}': {'model': 'slaviki_story:block/sack_' + ('full' if n > 2 else 'half' if n else 'empty')} for n in range(10)}})
