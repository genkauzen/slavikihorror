#!/usr/bin/env python3
"""Мелкие текстуры второй главы 16x16: приманка, зубная щётка, пальто. Запуск: build/venv/bin/python tools/two/small.py"""
import pathlib, random
from PIL import Image

T = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slaviki_two/textures'
random.seed(7)


def n(c, k=8):
    d = random.randint(-k, k)
    return tuple(max(0, min(255, x + d)) for x in c) + (255,)


def tex(name, fn):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            c = fn(x, y)
            if c: im.putpixel((x, y), c)
    (T / name).parent.mkdir(parents=True, exist_ok=True)
    im.save(T / f'{name}.png')


def front(x, y):
    r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** .5
    if x in (0, 15) or y in (0, 15): return n((74, 80, 80), 4)
    if r < 1.6: return n((196, 176, 120), 6)
    if r < 7: return n((34, 36, 38), 3) if int(r * 1.4) % 2 else n((62, 66, 68), 4)
    return (58, 60, 60, 255) if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)) else n((116, 124, 120), 6)


tex('block/lure_body', lambda x, y: (n((104, 112, 110), 6) if (x * 7 + y * 3) % 23 else n((128, 84, 58), 6)) if x % 8 and y % 8 else n((78, 84, 84), 4))
tex('block/lure_front', front)
tex('block/lure_lamp', lambda x, y: n((74, 24, 20), 5))
tex('block/lure_lamp_on', lambda x, y: n((236, 84, 52), 8))


def brush(x, y):
    if 7 <= x <= 8 and 2 <= y <= 15: return n((150, 176, 170) if x == 7 else (112, 140, 136), 5)
    if 9 <= x <= 10 and 2 <= y <= 5: return n((214, 206, 184), 8)


tex('item/brush', brush)
# пальто на гвозде: плечи, рукава, полы, пуговицы
ROWS = ['.......kk.......', '......kkkk......', '....ccdkkdcc....', '...ccccddcccc...', '..cccccddccccc..', '..cccccdbccccc..', '..dccccddccccd..', '..dccccdbccccd..',
        '..dccccddccccd..', '..ddcccdbcccdd..', '..ffcccddcccff..', '....cccddccc....', '....cccddccc....', '....cccddccc....', '....cdcddcdc....', '................']
for name, c in (('coat', (92, 86, 78)), ('coat_child', (132, 62, 52)), ('coat_new', (58, 62, 74))):
    pal = {'c': c, 'd': tuple(int(v * .68) for v in c), 'b': (182, 160, 104), 'k': (48, 44, 42), 'f': tuple(min(255, int(v * 1.35)) for v in c)}
    tex(f'item/{name}', lambda x, y: n(pal[ROWS[y][x]], 5) if ROWS[y][x] != '.' else None)
