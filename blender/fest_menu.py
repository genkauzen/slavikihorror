"""Слои меню, панорамы неба, облака и логотип из набросков art/: python3 blender/fest_menu.py (нужен PIL)"""
import math, pathlib, random
from PIL import Image, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
ART = ROOT / 'art'
OUT = ROOT / 'src/main/resources/assets/slaviki_fest/textures'
(OUT / 'menu').mkdir(parents=True, exist_ok=True)
(OUT / 'sky').mkdir(parents=True, exist_ok=True)


def load(name):
    return Image.open(ART / (name + '.png')).convert('RGBA')


def crisp(im, erode=True):
    """Жёсткий край без цветной каймы генератора"""
    a = im.getchannel('A').point(lambda v: 255 if v > 200 else 0)
    if erode:
        a = a.filter(ImageFilter.MinFilter(3))
    im.putalpha(a)
    return im


def small(im, size, colors=128):
    a = im.getchannel('A').resize(size, Image.NEAREST)
    rgb = im.convert('RGB').resize(size, Image.NEAREST).quantize(colors, method=Image.MEDIANCUT, dither=Image.Dither.NONE).convert('RGBA')
    rgb.putalpha(a)
    return rgb


def save(im, path):
    im.save(OUT / path, optimize=True)
    assert (OUT / path).stat().st_size < 2_000_000, path


HALF = (832, 468)
sky = load('menu_sky')
save(small(sky, HALF, 200), 'menu/sky.png')
far = crisp(load('menu_far'))
save(small(far, HALF), 'menu/far.png')
village = crisp(load('menu_village'))
front = crisp(load('menu_front'))
save(small(village, HALF, 160), 'menu/village.png')
save(small(front, HALF), 'menu/front.png')
car = crisp(load('menu_car'), False)
save(small(car, (128, 64), 64), 'menu/car.png')

# тёмные окна: само окно гаснет в холодную синеву, в нём стоит силуэт, переплёт остаётся
figure = load('menu_figure').getchannel('A').point(lambda v: 255 if v > 128 else 0)
figure = figure.crop(figure.getbbox())
WINDOWS = [(752, 563, 44, 56), (968, 690, 80, 52), (1213, 580, 44, 40)]
for i, (x, y, w, h) in enumerate(WINDOWS):
    glass = village.crop((x, y, x + w, y + h)).convert('RGB')
    frame = glass.convert('L').point(lambda v: 255 if v < 112 else 0)
    dark = Image.new('RGB', (w, h))
    for py in range(h):
        for px in range(w):
            v = sum(glass.getpixel((px, py))) / 765
            dark.putpixel((px, py), (int(12 + 30 * v), int(16 + 38 * v), int(34 + 70 * v)))
    tall = int(h * .92)
    body = figure.resize((max(1, int(figure.width * tall / figure.height * .9)), tall), Image.NEAREST)
    dark.paste((3, 3, 8), (int(w * .56 - body.width / 2), h - tall), body)
    dark.paste(glass.point(lambda v: int(v * .45)), (0, 0), frame)
    save(dark.convert('RGBA'), f'menu/dark{i}.png')


# ---------- логотип пиксельным шрифтом, с шапками снега ----------
GLYPHS = {
    'С': ['.####', '#....', '#....', '#....', '#....', '#....', '.####'], 'Л': ['..###', '.#..#', '.#..#', '.#..#', '.#..#', '.#..#', '#...#'],
    'А': ['.###.', '#...#', '#...#', '#####', '#...#', '#...#', '#...#'], 'В': ['####.', '#...#', '#...#', '####.', '#...#', '#...#', '####.'],
    'И': ['#...#', '#...#', '#..##', '#.#.#', '##..#', '#...#', '#...#'], 'К': ['#...#', '#..#.', '#.#..', '##...', '#.#..', '#..#.', '#...#'],
    'Х': ['#...#', '#...#', '.#.#.', '..#..', '.#.#.', '#...#', '#...#'], 'О': ['.###.', '#...#', '#...#', '#...#', '#...#', '#...#', '.###.'],
    'Р': ['####.', '#...#', '#...#', '####.', '#....', '#....', '#....'], 'З': ['.###.', '#...#', '....#', '..##.', '....#', '#...#', '.###.'],
    'Т': ['#####', '..#..', '..#..', '..#..', '..#..', '..#..', '..#..'], 'Ы': ['#....#', '#....#', '#....#', '###..#', '#..#.#', '#..#.#', '###..#'],
    'Й': ['#.##.', '#...#', '#..##', '#.#.#', '##..#', '#...#', '#...#'], 'Г': ['#####', '#....', '#....', '#....', '#....', '#....', '#....'],
    'Д': ['..##.', '.#.#.', '.#.#.', '.#.#.', '.#.#.', '#####', '#...#'], ' ': ['...'] * 7}


def word(text, cell, fill, shadow, cap):
    rows = [''.join(GLYPHS[c][r] + '.' for c in text)[:-1] for r in range(7)]
    w, h = len(rows[0]), 7
    im = Image.new('RGBA', ((w + 2) * cell, (h + 2) * cell))
    d = ImageDraw.Draw(im)
    on = lambda x, y: 0 <= x < w and 0 <= y < h and rows[y][x] == '#'
    for dx, dy, color in ((cell // 2, cell // 2, shadow), (0, 0, fill)):
        for y in range(h):
            for x in range(w):
                if on(x, y):
                    X, Y = (x + 1) * cell + dx, (y + 1) * cell + dy
                    d.rectangle([X, Y, X + cell - 1, Y + cell - 1], fill=color if color == shadow or y < 4 else tuple(int(v * .9) for v in color[:3]) + (255,))
    if cap:
        rnd = random.Random(31)
        for y in range(h):
            for x in range(w):
                if on(x, y) and not on(x, y - 1):
                    X, Y = (x + 1) * cell, (y + 1) * cell
                    d.rectangle([X - 2, Y - cell // 3, X + cell + 1, Y + cell // 6], fill=(240, 247, 255, 255))
                    if rnd.random() < .35:
                        d.rectangle([X + cell // 4, Y + cell // 6, X + cell // 2, Y + cell // 2], fill=(214, 230, 250, 255))
    return im


big = word('СЛАВИК ХОРРОР', 16, (255, 226, 166, 255), (52, 34, 70, 255), True)
sub = word('ЗАКРЫТЫЙ ГОРОД', 9, (190, 210, 246, 255), (30, 28, 64, 255), False)
logo = Image.new('RGBA', (1480, 600))
for im, y in ((big, 160), (sub, 160 + big.height + 24)):
    if im.width > 1480:
        im = im.resize((1480, im.height * 1480 // im.width), Image.NEAREST)
    logo.alpha_composite(im, ((1480 - im.width) // 2, y))
assets = ROOT / 'pack/config/fancymenu/assets'
logo.save(assets / 'logo.png', optimize=True)

# ---------- панорамы гор: бесшовные по горизонтали ----------
def ridge(name, top, bottom, out_w, out_h):
    im = load(name).crop((0, top, 2172, bottom))
    over = 200
    H = im.height
    body = im.crop((0, 0, im.width - over, H))
    tail = im.crop((im.width - over, 0, im.width, H))
    # на стыке смешиваем не прозрачность, а высоту кромки: иначе в силуэте остаётся провал
    peak = lambda part, x: part.getchannel('A').crop((x, 0, x + 1, H)).point(lambda v: 255 if v > 200 else 0).getbbox()[1]
    joined = body.copy()
    for x in range(over):
        t = x / (over - 1)
        t = t * t * (3 - 2 * t)
        a, b = peak(tail, x), peak(body, x)
        goal = round(a + (b - a) * t)
        moved = []
        for src, top in ((tail, a), (body, b)):
            column = Image.new('RGBA', (1, H))
            column.paste(src.crop((x, top, x + 1, H)).resize((1, H - goal), Image.NEAREST), (0, goal))
            moved.append(column)
        column = Image.blend(moved[0], moved[1], t)
        joined.paste(column, (x, 0))
    body = joined
    body = crisp(body, False)
    save(small(body, (out_w, out_h), 24), f'sky/{name[4:]}.png')


ridge('sky_ridge_far', 255, 511, 1024, 128)
ridge('sky_ridge_near', 380, 636, 1024, 128)


# ---------- облака: периодический шум, пиксельные ступени прозрачности ----------
def noise(w, h, cx, cy, rnd):
    grid = [[rnd.random() for _ in range(cx)] for _ in range(cy)]
    out = []
    for y in range(h):
        fy = y / h * cy
        y0, ty = int(fy), fy % 1
        ty = ty * ty * (3 - 2 * ty)
        a, b = grid[y0 % cy], grid[(y0 + 1) % cy]
        row = []
        for x in range(w):
            fx = x / w * cx
            x0, tx = int(fx), fx % 1
            tx = tx * tx * (3 - 2 * tx)
            p, q = x0 % cx, (x0 + 1) % cx
            row.append((a[p] + (a[q] - a[p]) * tx) * (1 - ty) + (b[p] + (b[q] - b[p]) * tx) * ty)
        out.append(row)
    return out


def clouds(name, octaves, cut, soft, seed):
    rnd = random.Random(seed)
    n = 512
    layers = [(noise(n, n, cx, cy, rnd), amp) for cx, cy, amp in octaves]
    total = sum(a for _, a in layers)
    im = Image.new('RGBA', (n, n))
    px = im.load()
    for y in range(n):
        for x in range(n):
            v = sum(l[y][x] * a for l, a in layers) / total
            a = max(0.0, min(1.0, (v - cut) / soft))
            step = round(a * 5) / 5
            light = 255 - int(34 * max(0, 1 - a * 1.6))
            px[x, y] = (light, light, 255, int(step * 255))
    save(im, f'sky/{name}.png')


clouds('cloud_long', [(3, 14, 1.0), (7, 30, .5), (16, 64, .28), (64, 128, .12)], .53, .2, 1961)
clouds('cloud_puff', [(5, 5, 1.0), (11, 11, .55), (24, 24, .3), (64, 64, .14)], .55, .16, 1912)
print('ok')
