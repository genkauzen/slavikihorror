"""Обстановка домов второй главы: модели, текстуры, blockstates, таблицы добычи и имена блоков park/build/Decor.
Из корня проекта: build/venv/bin/python tools/furnish_art.py [лист.png]. Чужие строки переводов не трогает: запускать после park_art.py."""
import json, pathlib, random, sys
from PIL import Image, ImageDraw
ROOT = pathlib.Path('src/main/resources'); R = ROOT / 'assets/slaviki_park'; T = R / 'textures/block/decor'; M = R / 'models/block/decor'
rnd = random.Random(86); B = 'slaviki_park:block/decor/'; used = {}


def w(p, d): p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(d, indent='\t', ensure_ascii=False) + '\n')


def shade(c, d): return tuple(max(0, min(255, v + d)) for v in c[:3]) + (255,)


def noise(c, a):
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16): im.putpixel((x, y), shade(c, rnd.randint(-a, a)))
    return im


def save(name, im): T.mkdir(parents=True, exist_ok=True); im.save(T / f'{name}.png')


def mat(name, c, a=6, f=None):
    im = noise(c, a)
    if f: f(ImageDraw.Draw(im), im)
    save(name, im)


# ---------- материалы ----------
mat('wood', (110, 78, 52), 5, lambda d, im: [d.line([0, y, 15, y], fill=shade((110, 78, 52), -18)) for y in (3, 9, 14)])
mat('dark', (60, 44, 36), 4, lambda d, im: [d.line([0, y, 15, y], fill=(48, 34, 28, 255)) for y in (5, 11)])
mat('crate', (150, 118, 78), 8, lambda d, im: [d.line([0, y, 15, y], fill=(104, 78, 50, 255)) for y in (12, 13)])
mat('metal', (112, 118, 122), 7)
mat('rust', (118, 96, 82), 12)
mat('white', (210, 214, 210), 4)
mat('black', (34, 34, 38), 5)
mat('rubber', (42, 42, 44), 6, lambda d, im: [d.line([x, 0, x, 15], fill=(28, 28, 30, 255)) for x in range(1, 16, 3)])
mat('red', (156, 48, 42), 8)
mat('green', (52, 98, 74), 7)
mat('brass', (182, 148, 78), 10)
mat('olive', (92, 98, 62), 6)
mat('paper', (222, 214, 194), 4, lambda d, im: [d.line([2, y, 13, y], fill=(140, 134, 122, 255)) for y in (3, 6, 9, 12)])
mat('glass', (172, 196, 204), 8)
mat('coat', (74, 66, 72), 5, lambda d, im: [d.line([x, 0, x, 15], fill=(62, 54, 60, 255)) for x in (7, 8)])
mat('orange', (226, 132, 36), 14)
mat('leaf', (64, 110, 52), 10)
mat('blue', (72, 100, 134), 7)
mat('books', (130, 60, 50), 4, lambda d, im: [d.rectangle([0, y, 15, y + 1], fill=(222, 214, 194, 255)) for y in (1, 7, 13)])

# ---------- лица вещей: рисуются так, как их видит стоящий перед вещью ----------
def face(name, base, f, a=4):
    im = noise(base, a); f(ImageDraw.Draw(im)); save(name, im)


def box(d, a, b, c, e, col): d.rectangle([a, b, c, e], fill=col)


def tv(d):  # экран от x=2 до 10, ручки справа; вещь занимает u 1..15, v 5..16
    box(d, 2, 6, 11, 14, (40, 34, 30)); box(d, 3, 7, 10, 13, (96, 116, 118)); box(d, 3, 7, 5, 8, (150, 170, 170)); d.point((10, 7), (40, 34, 30)); d.point((3, 13), (40, 34, 30))
    for y in (7, 10): box(d, 12, y, 13, y + 1, (206, 196, 170))
    for y in (13, 14): d.line([12, y, 14, y], (52, 38, 30))
face('tv_front', (116, 80, 52), tv)


def radiola(d):  # v 8..16
    box(d, 2, 9, 13, 12, (166, 140, 100))
    for x in range(3, 13, 2): d.line([x, 9, x, 12], (134, 110, 78))
    box(d, 2, 13, 13, 13, (236, 214, 150)); d.point((9, 13), (180, 40, 30))
    for x in (3, 12): box(d, x - 1, 14, x, 15, (222, 214, 194))
face('radiola_front', (100, 64, 42), radiola)


def fridge(d):
    d.line([2, 5, 13, 5], (150, 158, 160)); box(d, 11, 7, 12, 11, (130, 138, 142)); box(d, 4, 2, 8, 3, (140, 150, 158)); d.line([2, 15, 13, 15], (150, 158, 160))
face('fridge_front', (212, 216, 210), fridge, 3)


def keys(d):
    box(d, 0, 0, 15, 15, (226, 220, 204))
    for x in range(0, 16, 2): d.line([x, 0, x, 15], (150, 144, 132))
    for x in (1, 5, 7, 11, 13): box(d, x, 8, x, 15, (30, 28, 30))
face('keys', (226, 220, 204), keys, 2)


def dial(d):  # манометр: u 4..12, v 4..12
    d.ellipse([4, 4, 11, 11], fill=(226, 220, 204), outline=(150, 120, 60))
    for p in ((5, 8), (6, 6), (8, 5), (10, 8)): d.point(p, (60, 50, 40))
    d.line([8, 8, 10, 6], (180, 40, 30)); d.point((9, 10), (180, 40, 30))
face('dial', (182, 148, 78), dial)


def phone(d):  # диск: u 3..13, v 13..16
    d.ellipse([6, 12, 10, 16], fill=(222, 214, 194)); d.point((8, 14), (40, 40, 40))
face('phone_front', (44, 44, 48), phone)
face('type_keys', (52, 58, 56), lambda d: [d.point((x, y), (220, 214, 196)) for y in range(1, 16, 2) for x in range(1 + y // 2 % 2, 16, 2)])
face('register_front', (150, 124, 74), lambda d: [d.point((x, y), (236, 230, 214)) for y in (12, 14) for x in range(4, 13, 2)])
face('register_top', (150, 124, 74), lambda d: (box(d, 5, 7, 11, 9, (40, 50, 40)), d.point((9, 8), (150, 230, 150)), d.point((10, 8), (150, 230, 150))))
face('canister_front', (92, 98, 62), lambda d: (d.line([5, 7, 10, 14], (68, 74, 46)), d.line([10, 7, 5, 14], (68, 74, 46))))
face('case_front', (134, 96, 62), lambda d: (d.line([1, 9, 14, 9], (90, 62, 40)), [box(d, x, 7, x + 1, 15, (96, 68, 44)) for x in (3, 11)], box(d, 7, 9, 8, 10, (196, 164, 90))))
face('crate_front', (150, 118, 78), lambda d: (d.line([1, 13, 14, 13], (96, 72, 46)), [d.line([x, 11, x, 15], (104, 78, 50)) for x in (2, 13)], box(d, 5, 11, 10, 12, (210, 190, 150))))
face('jar_front', (168, 190, 196), lambda d: (box(d, 0, 9, 15, 15, (176, 70, 48)), [box(d, x, 10, x + 1, 11, (222, 214, 194)) for x in (2, 7, 12)], [d.line([x, 6, x, 12], (214, 228, 232)) for x in (1, 6, 11)]))
face('jar_green', (168, 190, 196), lambda d: (box(d, 0, 8, 15, 15, (96, 124, 60)), [d.point((x, y), (150, 172, 90)) for x in range(1, 16, 3) for y in (10, 13)], [d.line([x, 6, x, 12], (214, 228, 232)) for x in (6,)]))
face('plate', (214, 216, 212), lambda d: (d.rectangle([4, 4, 11, 11], outline=(70, 100, 150)), [d.line([0, y, 15, y], (150, 160, 170)) for y in (13, 15)]))
face('globe_ball', (74, 112, 150), lambda d: [box(d, a, b, c, e, (130, 146, 90)) for a, b, c, e in ((5, 5, 7, 7), (6, 8, 8, 9), (9, 6, 10, 10), (6, 5, 10, 5))])

FONT = {'1': '26227', '9': '75717', '8': '75757', '6': '74757', 'X': '55255', 'I': '72227'}


def text(d, s, x, y, col):
    for ch in s:
        for j, row in enumerate(FONT[ch]):
            for i in range(3):
                if int(row) & (4 >> i): d.point((x + i, y + j), col)
        x += 4


def calendar(d):  # декабрь 1986: вверху XII, под ним год, ниже числа, 31 обведено
    box(d, 0, 0, 15, 6, (160, 44, 40)); text(d, 'XII', 3, 1, (240, 232, 214)); text(d, '1986', 0, 8, (52, 44, 40))
    for y in (13, 15):
        for x in range(1, 15, 2): d.point((x, y), (110, 100, 92))
    d.point((13, 15), (190, 40, 30)); d.point((14, 15), (190, 40, 30))
face('calendar', (228, 220, 200), calendar, 2)


def poster_fir(d):  # с новым годом: ель и звезда
    for y, half in zip(range(3, 12), (0, 1, 2, 1, 3, 4, 3, 5, 6)): d.line([8 - half, y, 8 + half, y], (46, 104, 70))
    box(d, 7, 12, 9, 13, (104, 74, 48)); d.line([8, 1, 8, 3], (214, 48, 40)); d.line([7, 2, 9, 2], (214, 48, 40))
    for p, c in (((6, 8), (224, 180, 60)), ((10, 9), (200, 60, 50)), ((8, 6), (90, 140, 200)), ((5, 11), (200, 60, 50)), ((11, 11), (224, 180, 60))): d.point(p, c)
    for p in ((2, 3), (13, 5), (3, 10), (12, 2)): d.point(p, (235, 240, 246))
    d.line([2, 14, 13, 14], (190, 60, 50))


def poster_ski(d):
    d.polygon([(0, 12), (15, 7), (15, 15), (0, 15)], fill=(222, 228, 232)); d.ellipse([10, 1, 14, 5], fill=(214, 150, 56))
    box(d, 6, 4, 7, 5, (206, 160, 130)); box(d, 5, 6, 8, 9, (170, 50, 44)); d.line([5, 10, 4, 12], (44, 52, 70)); d.line([8, 10, 10, 11], (44, 52, 70))
    d.line([2, 13, 12, 11], (90, 60, 40)); d.line([9, 6, 11, 12], (60, 60, 66)); d.line([2, 14, 10, 14], (52, 60, 84))


def poster_rocket(d):
    for p in ((2, 2), (12, 3), (13, 10), (3, 8), (11, 13)): d.point(p, (235, 226, 180))
    d.polygon([(8, 1), (10, 5), (10, 10), (6, 10), (6, 5)], fill=(214, 216, 212)); box(d, 7, 5, 8, 6, (80, 130, 180))
    d.polygon([(6, 8), (4, 12), (6, 11)], fill=(180, 52, 44)); d.polygon([(10, 8), (12, 12), (10, 11)], fill=(180, 52, 44))
    box(d, 7, 11, 9, 12, (228, 140, 40)); d.point((8, 13), (236, 200, 80)); box(d, 2, 14, 13, 14, (180, 52, 44))


def portrait(d):  # парадный портрет, а лица нет
    d.rectangle([0, 0, 15, 15], outline=(168, 134, 68)); d.rectangle([1, 1, 14, 14], outline=(120, 94, 48))
    d.polygon([(2, 13), (4, 10), (11, 10), (13, 13)], fill=(40, 40, 48)); box(d, 7, 10, 8, 12, (214, 210, 200)); d.line([7, 11, 7, 13], (130, 36, 32))
    d.ellipse([5, 3, 10, 9], fill=(188, 162, 142)); box(d, 5, 2, 10, 3, (74, 66, 62)); d.point((5, 4), (74, 66, 62)); d.point((10, 4), (74, 66, 62))


for i, (bg, f) in enumerate((((214, 196, 158), poster_fir), ((110, 150, 186), poster_ski), ((34, 42, 74), poster_rocket), ((96, 92, 78), portrait))): face(f'poster{i}', bg, f)


def carpet0(d):  # красный с ромбами
    d.rectangle([0, 0, 15, 15], outline=(62, 22, 24)); d.rectangle([1, 1, 14, 14], outline=(196, 160, 104)); d.rectangle([3, 3, 12, 12], outline=(62, 22, 24))
    for r, c in ((5, (202, 170, 110)), (3, (60, 40, 62)), (1, (206, 120, 60))): d.polygon([(7.5, 7.5 - r), (7.5 + r, 7.5), (7.5, 7.5 + r), (7.5 - r, 7.5)], fill=c)
    for x in (2, 13):
        for y in (2, 13): d.point((x, y), (220, 206, 170))


def carpet1(d):  # олени у леса
    d.rectangle([0, 0, 15, 15], outline=(74, 40, 30)); d.rectangle([1, 1, 14, 14], outline=(170, 130, 80))
    box(d, 2, 11, 13, 13, (112, 128, 96))
    for x in (3, 12):
        for y, half in zip(range(4, 11), (0, 1, 0, 1, 1, 2, 1)): d.line([x - half, y, x + half, y], (44, 76, 56))
    box(d, 6, 8, 9, 9, (140, 92, 52)); [d.line([x, 10, x, 11], (110, 70, 40)) for x in (6, 9)]; d.line([9, 7, 10, 6], (140, 92, 52)); d.line([10, 4, 10, 5], (90, 60, 36)); d.point((11, 4), (90, 60, 36)); d.point((9, 4), (90, 60, 36))


face('carpet0', (130, 38, 36), carpet0, 7); face('carpet1', (176, 160, 130), carpet1, 7)

# ---------- новые текстуры 2.1: магазин, квартиры и школа ----------
def glass_alpha(name, base, alpha, frame=None):
    im = Image.new('RGBA', (16, 16), (base[0], base[1], base[2], alpha))
    d = ImageDraw.Draw(im)
    if frame:
        d.rectangle([0, 0, 15, 15], outline=frame + (255,))
    for i in range(2, 7):
        d.point((i, 8 - i), (235, 245, 248, min(255, alpha + 80)))
    for i in range(9, 13):
        d.point((i, 16 - i), (230, 242, 246, min(255, alpha + 65)))
    save(name, im)


glass_alpha('clear_glass', (178, 206, 214), 95, (140, 150, 154))
glass_alpha('vitrine_glass', (186, 206, 212), 90, (92, 54, 34))
glass_alpha('bottle_green', (62, 118, 72), 205)

mat('veneer', (104, 58, 36), 5, lambda d, im: [d.line([0, y, 15, y], fill=(86, 46, 28, 255)) for y in (2, 7, 13)])
mat('cheese', (212, 178, 86), 8, lambda d, im: [d.point(p, (186, 146, 62, 255)) for p in ((3, 4), (9, 6), (6, 11), (12, 9))])
mat('sausage', (164, 88, 76), 7, lambda d, im: [d.point(p, (224, 210, 198, 255)) for p in ((3, 5), (8, 8), (11, 4), (5, 12), (12, 11))])
mat('butter', (228, 220, 178), 4, lambda d, im: box(d, 0, 6, 15, 9, (92, 122, 156)))
mat('rye_crust', (88, 56, 36), 9, lambda d, im: [d.point(p, (198, 190, 172, 255)) for p in ((4, 3), (9, 5), (12, 7), (6, 10))])
mat('baton_crust', (176, 128, 66), 7, lambda d, im: [d.line([x, 3, x + 3, 12], fill=(128, 84, 38, 255)) for x in (2, 6, 10)])
mat('bottle_milk', (228, 226, 216), 3)
mat('plafond_off', (200, 204, 196), 4, lambda d, im: d.rectangle([0, 0, 15, 15], outline=(156, 160, 154, 255)))
mat('plafond_on', (248, 234, 186), 4, lambda d, im: (d.rectangle([0, 0, 15, 15], outline=(218, 196, 134, 255)), box(d, 4, 4, 11, 11, (255, 248, 220))))
mat('radiator_rib', (194, 200, 192), 6, lambda d, im: [d.line([x, 0, x, 15], fill=(166, 172, 166, 255)) for x in (0, 15)])
mat('desk_top', (148, 106, 56), 5, lambda d, im: (d.line([1, 2, 14, 2], fill=(104, 72, 36, 255)), box(d, 7, 1, 8, 2, (36, 36, 40)), d.line([0, 9, 15, 9], fill=(128, 88, 44, 255))))

face('fridge_case_front', (214, 218, 212), lambda d: (
    d.line([0, 0, 15, 0], (140, 148, 152)),
    box(d, 1, 2, 14, 4, (186, 194, 196)),
    [d.line([2, y, 13, y], (124, 132, 136)) for y in (8, 10, 12, 14)],
    d.rectangle([0, 0, 15, 15], outline=(154, 162, 166)),
), 3)

face('groat_buckwheat', (188, 158, 118), lambda d: (
    box(d, 2, 5, 13, 12, (226, 218, 196)),
    box(d, 3, 6, 12, 8, (146, 52, 42)),
    box(d, 4, 9, 11, 11, (92, 64, 44)),
    d.line([1, 2, 14, 2], (142, 114, 82)),
), 5)

face('groat_millet', (196, 174, 126), lambda d: (
    box(d, 2, 4, 13, 12, (216, 182, 86)),
    box(d, 2, 4, 13, 6, (66, 106, 74)),
    d.rectangle([2, 4, 13, 12], outline=(136, 112, 74)),
), 5)

face('groat_sugar', (216, 212, 200), lambda d: (
    box(d, 2, 5, 13, 10, (82, 112, 146)),
    box(d, 4, 7, 11, 8, (226, 224, 214)),
    d.line([2, 2, 13, 2], (152, 126, 92)),
), 4)

face('can_blue', (224, 226, 224), lambda d: (
    box(d, 0, 0, 15, 2, (150, 156, 160)),
    box(d, 0, 13, 15, 15, (150, 156, 160)),
    box(d, 0, 3, 15, 5, (64, 106, 158)),
    box(d, 0, 10, 15, 12, (64, 106, 158)),
    box(d, 3, 6, 12, 9, (94, 136, 186)),
), 3)

face('can_red', (168, 56, 46), lambda d: (
    box(d, 0, 0, 15, 2, (154, 158, 162)),
    box(d, 0, 13, 15, 15, (154, 158, 162)),
    box(d, 2, 5, 13, 10, (224, 210, 174)),
    box(d, 4, 7, 11, 8, (124, 52, 42)),
), 4)

face('can_green', (74, 118, 68), lambda d: (
    box(d, 0, 0, 15, 2, (152, 158, 162)),
    box(d, 0, 13, 15, 15, (152, 158, 162)),
    box(d, 2, 5, 13, 10, (214, 220, 186)),
    [d.point((x, 7 + x % 2), (62, 108, 54)) for x in range(4, 12, 2)],
), 4)

face('price_card', (232, 224, 200), lambda d: (
    box(d, 0, 0, 15, 3, (164, 48, 42)),
    d.rectangle([0, 0, 15, 15], outline=(116, 104, 88)),
    box(d, 2, 6, 4, 11, (48, 44, 42)),
    d.point((3, 8), (232, 224, 200)), d.point((3, 9), (232, 224, 200)),
    d.line([6, 9, 8, 9], (48, 44, 42)),
    box(d, 10, 6, 13, 11, (48, 44, 42)),
    d.point((11, 8), (232, 224, 200)), d.point((12, 9), (232, 224, 200)),
    d.line([2, 13, 13, 13], (156, 146, 130)),
), 2)

face('sideboard_doors', (104, 58, 36), lambda d: (
    d.rectangle([0, 0, 15, 15], outline=(68, 38, 22)),
    d.line([8, 1, 8, 14], (58, 32, 18)),
    d.line([1, 10, 14, 10], (58, 32, 18)),
    box(d, 6, 4, 6, 7, (192, 158, 86)),
    box(d, 9, 4, 9, 7, (192, 158, 86)),
    box(d, 6, 12, 9, 12, (192, 158, 86)),
), 4)

face('wall_phone_front', (52, 56, 58), lambda d: (
    d.rectangle([0, 0, 15, 15], outline=(34, 36, 38)),
    box(d, 3, 2, 12, 4, (132, 138, 140)),
    d.ellipse([4, 6, 11, 13], fill=(214, 208, 190), outline=(92, 92, 92)),
    d.ellipse([6, 8, 9, 11], fill=(52, 56, 58)),
), 3)

face('stove_front', (218, 220, 214), lambda d: (
    d.line([0, 3, 15, 3], (154, 160, 162)),
    [box(d, x, 1, x + 1, 2, (46, 46, 50)) for x in (2, 5, 9, 12)],
    d.rectangle([2, 5, 13, 12], fill=(202, 206, 202), outline=(140, 146, 148)),
    box(d, 4, 7, 11, 11, (48, 52, 56)),
    d.line([5, 8, 8, 8], (86, 94, 98)),
    d.line([2, 14, 13, 14], (154, 160, 162)),
), 3)

face('stove_top', (214, 218, 212), lambda d: (
    d.rectangle([0, 0, 15, 15], outline=(162, 166, 164)),
    [d.ellipse([x, y, x + 4, y + 4], fill=(42, 44, 48), outline=(74, 78, 82)) for x in (2, 9) for y in (2, 9)],
    [d.point((x + 2, y + 2), (104, 108, 112)) for x in (2, 9) for y in (2, 9)],
), 3)

face('sink_front', (216, 220, 214), lambda d: (
    d.rectangle([0, 0, 15, 15], outline=(156, 162, 164)),
    d.line([8, 1, 8, 14], (148, 154, 156)),
    box(d, 6, 4, 6, 6, (124, 130, 134)),
    box(d, 9, 4, 9, 6, (124, 130, 134)),
), 3)

face('sink_basin', (206, 214, 212), lambda d: (
    d.rectangle([0, 0, 15, 15], outline=(164, 174, 174)),
    box(d, 6, 6, 9, 9, (92, 100, 104)),
    d.point((7, 7), (46, 52, 56)), d.point((8, 8), (46, 52, 56)),
), 3)

face('chalkboard0', (42, 68, 54), lambda d: (
    d.rectangle([0, 0, 15, 15], outline=(112, 78, 48)),
    d.line([2, 3, 8, 3], (196, 206, 198)),
    d.line([2, 5, 11, 5], (170, 184, 174)),
    d.line([2, 7, 6, 7], (186, 196, 188)),
    d.polygon([(10, 12), (13, 12), (12, 8)], outline=(206, 214, 204)),
), 4)

face('chalkboard1', (42, 68, 54), lambda d: (
    d.rectangle([0, 0, 15, 15], outline=(112, 78, 48)),
    [d.line([3, y, 12, y], (64, 92, 76)) for y in (4, 8, 11)],
    d.line([4, 6, 9, 6], (164, 178, 168)),
), 5)


# ---------- модели. Лицо вещи смотрит на север (-z), стена за спиной: z=16 ----------
def el(a, b, side, front=None, top=None, uv=None):
    faces = {}
    for f in ('north', 'south', 'east', 'west', 'up', 'down'):
        t = front if f == 'north' and front else top if f == 'up' and top else side
        faces[f] = {"texture": '#' + t}
        if f == 'north' and uv: faces[f]["uv"] = uv
    return {"from": a, "to": b, "faces": faces}


def model(name, parts):
    tex = sorted({f['texture'][1:] for e in parts for f in e['faces'].values()})
    w(M / f'{name}.json', {"parent": "block/block", "textures": {t: B + t for t in tex} | {"particle": B + parts[0]['faces']['south']['texture'][1:]}, "elements": parts})


def ring(y0, y1, tex):
    return [el([2, y0, 2], [14, y1, 5], tex), el([2, y0, 11], [14, y1, 14], tex), el([2, y0, 5], [5, y1, 11], tex), el([11, y0, 5], [14, y1, 11], tex)]


def flat(name, x1, y1, x2, y2, art): model(name, [el([x1, y1, 15], [x2, y2, 16], 'dark', art, uv=[0, 0, 16, 16])])


model('tv', [el([1, 0, 3], [15, 11, 14], 'wood', 'tv_front'), el([5, 11, 8], [6, 15, 9], 'metal'), el([10, 11, 8], [11, 15, 9], 'metal'), el([4, 11, 7], [12, 12, 11], 'black')])
model('radiola', [el([1, 1, 4], [15, 8, 14], 'wood', 'radiola_front'), el([2, 0, 5], [4, 1, 7], 'dark'), el([12, 0, 5], [14, 1, 7], 'dark'), el([2, 8, 6], [14, 9, 13], 'dark')])
model('fridge', [el([2, 1, 3], [14, 16, 15], 'white', 'fridge_front'), el([3, 0, 4], [13, 1, 14], 'black')])
model('dishes', [el([3, 0, 3], [13, 1, 13], 'plate'), el([4, 1, 4], [12, 2, 12], 'plate'), el([4, 2, 4], [12, 3, 12], 'white'), el([6, 3, 6], [10, 7, 10], 'plate'), el([10, 4, 7.5], [12, 6, 8.5], 'white')])
model('jar_shelf', [el([0, 2, 10], [16, 3, 16], 'dark'), el([1, 0, 14], [2, 2, 16], 'metal'), el([14, 0, 14], [15, 2, 16], 'metal'),
                    el([1, 3, 11], [5, 9, 15], 'glass', 'jar_front'), el([1.5, 9, 11.5], [4.5, 10, 14.5], 'brass'), el([6, 3, 11], [10, 11, 15], 'glass', 'jar_green'), el([6.5, 11, 11.5], [9.5, 12, 14.5], 'metal'),
                    el([11, 3, 11], [15, 8, 15], 'glass', 'jar_front'), el([11.5, 8, 11.5], [14.5, 9, 14.5], 'red')])
model('scales', [el([3, 0, 5], [13, 2, 11], 'white'), el([4, 2, 7], [6, 6, 9], 'metal'), el([9, 2, 7], [13, 10, 9], 'red', 'dial', uv=[3, 3, 13, 13]), el([1.5, 6, 5], [8.5, 7, 11], 'brass'), el([3, 7, 6.5], [6, 9, 9.5], 'orange')])
for name, leg, extra in (('piano_left', 14.5, []), ('piano_right', 0.5, [el([3, 10, 6], [12, 15, 7], 'dark', 'paper')])):
    model(name, [el([0, 0, 8], [16, 16, 16], 'dark'), el([0, 7, 3], [16, 9, 8], 'black', top='keys'), el([leg, 0, 4], [leg + 1, 7, 5], 'dark'), el([0, 14, 7], [16, 15, 8], 'black')] + extra)
model('globe', [el([5, 0, 5], [11, 1, 11], 'dark'), el([7.5, 1, 7.5], [8.5, 4, 8.5], 'brass'), el([5, 4, 5], [11, 12, 11], 'globe_ball'), el([4, 5.5, 5.5], [12, 10.5, 10.5], 'globe_ball'), el([7.5, 12, 7.5], [8.5, 13, 8.5], 'brass')])
model('table_lamp', [el([5, 0, 5], [11, 1, 11], 'metal'), el([7.5, 1, 7.5], [8.5, 8, 8.5], 'brass'), el([4, 7, 4], [12, 9, 12], 'green'), el([5, 9, 5], [11, 11, 11], 'green'), el([6.5, 11, 6.5], [9.5, 12, 9.5], 'green')])
model('telephone', [el([4, 0, 5], [12, 3, 11], 'black', 'phone_front', uv=[3, 12, 13, 16]), el([5, 3, 7], [11, 4, 9], 'black'), el([3, 4, 6.5], [6, 6, 9.5], 'black'), el([10, 4, 6.5], [13, 6, 9.5], 'black'), el([6, 4.5, 7.5], [10, 5.5, 8.5], 'black')])
model('typewriter', [el([2, 0, 6], [14, 4, 13], 'olive'), el([3, 0, 3], [13, 2, 6], 'black', top='type_keys'), el([1, 4, 10], [15, 6, 12], 'black'), el([5, 5, 11], [11, 11, 11.5], 'paper')])
model('book_stack', [el([3, 0, 4], [13, 2.5, 12], 'red', 'books'), el([4, 2.5, 5], [12, 4.5, 12], 'green', 'books'), el([3.5, 4.5, 4.5], [11, 7, 11], 'blue', 'books')])
model('coat_hook', [el([3, 14, 15], [13, 16, 16], 'wood'), el([7.5, 13.5, 14], [8.5, 15, 15], 'metal'), el([6, 12, 13], [10, 14, 15], 'black'), el([4.5, 2, 13], [11.5, 12, 15.5], 'coat'), el([3, 5, 13.5], [4.5, 11.5, 15], 'coat'), el([11.5, 5, 13.5], [13, 11.5, 15], 'coat')])
model('suitcase', [el([1, 0, 6], [15, 9, 12], 'wood', 'case_front'), el([6, 9, 8.5], [7, 11, 9.5], 'dark'), el([9, 9, 8.5], [10, 11, 9.5], 'dark'), el([6, 10.5, 8.5], [10, 11.5, 9.5], 'dark')])
model('tyre', ring(0, 5, 'rubber') + ring(5, 10, 'rubber'))
model('valve', [el([6, 6, 14], [10, 10, 16], 'metal'), el([7.5, 7.5, 10], [8.5, 8.5, 14], 'metal'), el([3, 11, 9], [13, 13, 10], 'red'), el([3, 3, 9], [13, 5, 10], 'red'), el([3, 5, 9], [5, 11, 10], 'red'), el([11, 5, 9], [13, 11, 10], 'red'), el([5, 7.5, 9.2], [11, 8.5, 9.8], 'red'), el([7.5, 5, 9.2], [8.5, 11, 9.8], 'red')])
model('manometer', [el([7, 0, 13], [9, 4, 15], 'metal'), el([4, 4, 12], [12, 12, 15], 'brass', 'dial'), el([7, 7, 15], [9, 9, 16], 'metal')])
model('pipe', [el([0, 11, 11], [16, 15, 15], 'rust'), el([7, 10, 10], [9, 16, 16], 'metal')])
model('pipe_elbow', [el([0, 11, 11], [10, 15, 15], 'rust'), el([6, 11, 15], [10, 15, 16], 'rust'), el([5, 10, 15], [11, 16, 16], 'metal'), el([1, 10, 10], [3, 16, 16], 'metal')])
for i in range(4): flat(f'poster{i}', 2, 1, 14, 15, f'poster{i}')
for i in range(2): flat(f'wall_carpet{i}', 0, 0, 16, 16, f'carpet{i}')
flat('calendar', 3, 1, 13, 15, 'calendar')
model('mandarins', [el([1, 0, 2], [15, 4, 14], 'crate', 'crate_front')] + [el([x, 4, z], [x + 3.5, 6.5, z + 3.5], 'orange') for x in (2, 6.2, 10.4) for z in (3, 7, 10.5)] + [el([5, 6.5, 6], [8.5, 8.5, 9.5], 'orange'), el([6.5, 8.5, 7.5], [8, 9, 9], 'leaf')])
model('sewing_machine', [el([1, 0, 4], [15, 2, 12], 'wood'), el([11, 2, 6], [14, 9, 10], 'black'), el([3, 8, 6], [11, 11, 10], 'black'), el([3, 5, 6.5], [6, 8, 9.5], 'black'), el([4, 2, 7.5], [4.6, 5, 8.1], 'metal'), el([14, 5, 6], [15, 11, 10], 'brass'), el([7, 11, 7.5], [8, 13, 8.5], 'red')])
model('cash_register', [el([3, 0, 3], [13, 5, 13], 'brass', 'register_front', top='register_front'), el([4, 5, 8], [12, 10, 12], 'brass', 'register_top'), el([13, 2, 7], [14, 6, 8], 'metal')])
model('canister', [el([4, 0, 5], [12, 11, 11], 'olive', 'canister_front'), el([5, 11, 7], [9, 12, 9], 'olive'), el([10, 11, 7], [11.5, 12.5, 9], 'metal')])
model('drip', [el([4, 0, 7], [12, 1, 9], 'metal'), el([7, 0, 4], [9, 1, 12], 'metal'), el([7.5, 1, 7.5], [8.5, 16, 8.5], 'metal'), el([5, 15, 7.5], [11, 15.6, 8.5], 'metal'), el([4, 9, 7], [7.5, 14, 9], 'glass'), el([5.5, 2, 6.8], [5.9, 9, 7.2], 'white')])

# ---------- новые модели 2.1 ----------
def shelf_frame():
    return [
        el([0, 0, 15], [16, 16, 16], 'wood'),
        el([0, 0, 8], [1, 16, 15], 'wood'),
        el([15, 0, 8], [16, 16, 15], 'wood'),
        el([1, 0, 8], [15, 1.5, 15], 'dark'),
        el([1, 8, 8.5], [15, 9.5, 15], 'dark'),
        el([0, 15, 8.5], [16, 16, 15], 'dark'),
    ]


model('fridge_case', [
    el([0, 0, 1], [16, 8, 15], 'white', 'fridge_case_front', uv=[0, 0, 16, 16]),
    el([0, 8, 13], [16, 16, 15], 'white'),
    el([0, 15, 2], [16, 16, 15], 'metal'),
    el([0, 8, 1], [1, 16, 15], 'metal'),
    el([15, 8, 1], [16, 16, 15], 'metal'),
    el([1, 8, 2], [15, 9, 13], 'white'),
    el([1, 12, 6], [15, 12.6, 13], 'metal'),
    el([2, 9, 4], [5.5, 11.2, 8], 'butter'),
    el([6.5, 9, 4.5], [10.5, 11.8, 9], 'cheese'),
    el([11.2, 9, 4], [14.2, 11, 10], 'sausage'),
    el([3, 12.6, 7.5], [5, 15, 9.5], 'bottle_milk'),
    el([6, 12.6, 7.5], [8, 15, 9.5], 'bottle_milk'),
    el([10, 12.6, 7.5], [12, 15, 9.5], 'bottle_green'),
    el([1, 8, 1.2], [15, 15, 2], 'clear_glass', 'clear_glass', uv=[0, 0, 16, 16]),
])

model('shelf_groats', shelf_frame() + [
    el([1.5, 1.5, 9.5], [5.5, 7.4, 14.2], 'groat_buckwheat', 'groat_buckwheat', uv=[0, 0, 16, 16]),
    el([6, 1.5, 9.5], [10, 7, 14.2], 'groat_millet', 'groat_millet', uv=[0, 0, 16, 16]),
    el([10.5, 1.5, 9.5], [14.5, 7.4, 14.2], 'groat_sugar', 'groat_sugar', uv=[0, 0, 16, 16]),
    el([1.5, 9.5, 9.5], [5.2, 14.4, 14.2], 'groat_sugar', 'groat_sugar', uv=[0, 0, 16, 16]),
    el([5.8, 9.5, 10], [9.8, 14.2, 14.2], 'groat_buckwheat', 'groat_buckwheat', uv=[0, 0, 16, 16]),
    el([10.6, 9.5, 9.5], [14.5, 14.4, 14.2], 'groat_millet', 'groat_millet', uv=[0, 0, 16, 16]),
])

model('shelf_cans', shelf_frame() + [
    el([1.5, 1.5, 9.5], [4.5, 4.7, 12.5], 'can_blue', 'can_blue', top='metal', uv=[0, 0, 16, 16]),
    el([5, 1.5, 9.5], [8, 4.7, 12.5], 'can_blue', 'can_blue', top='metal', uv=[0, 0, 16, 16]),
    el([3.2, 4.7, 9.8], [6.2, 7.8, 12.8], 'can_blue', 'can_blue', top='metal', uv=[0, 0, 16, 16]),
    el([8.8, 1.5, 9.5], [11.6, 4.5, 12.5], 'can_red', 'can_red', top='metal', uv=[0, 0, 16, 16]),
    el([11.9, 1.5, 9.5], [14.7, 4.5, 12.5], 'can_red', 'can_red', top='metal', uv=[0, 0, 16, 16]),
    el([10.2, 4.5, 9.8], [13.2, 7.5, 12.8], 'can_red', 'can_red', top='metal', uv=[0, 0, 16, 16]),
    el([1.5, 9.5, 9.8], [4.5, 12.7, 12.8], 'can_green', 'can_green', top='metal', uv=[0, 0, 16, 16]),
    el([5, 9.5, 9.8], [8, 12.7, 12.8], 'can_green', 'can_green', top='metal', uv=[0, 0, 16, 16]),
    el([8.5, 9.5, 9.8], [11.5, 12.7, 12.8], 'can_red', 'can_red', top='metal', uv=[0, 0, 16, 16]),
    el([11.8, 9.5, 9.8], [14.7, 12.7, 12.8], 'can_blue', 'can_blue', top='metal', uv=[0, 0, 16, 16]),
])

model('shelf_bread', shelf_frame() + [
    el([1.5, 1.5, 9], [6, 5.2, 14.2], 'rye_crust'),
    el([6.5, 1.5, 9], [10.8, 5, 14.2], 'rye_crust'),
    el([11.2, 1.5, 9.5], [14.7, 4.8, 14], 'baton_crust'),
    el([1.5, 9.5, 9.5], [7.2, 12.6, 13.8], 'baton_crust'),
    el([7.8, 9.5, 9.5], [13.8, 12.6, 13.8], 'baton_crust'),
    el([4, 12.6, 10.5], [9.5, 14.8, 14], 'rye_crust'),
])

model('bottle_crate', [
    el([1, 0, 2], [15, 1.4, 14], 'crate'),
    el([1, 1.4, 2], [2.2, 7, 3.2], 'crate'), el([13.8, 1.4, 2], [15, 7, 3.2], 'crate'),
    el([1, 1.4, 12.8], [2.2, 7, 14], 'crate'), el([13.8, 1.4, 12.8], [15, 7, 14], 'crate'),
    el([1, 2, 2], [15, 3.6, 2.8], 'crate_front'), el([1, 5, 2], [15, 6.6, 2.8], 'crate_front'),
    el([1, 2, 13.2], [15, 3.6, 14], 'crate'), el([1, 5, 13.2], [15, 6.6, 14], 'crate'),
    el([1, 2, 2.8], [1.8, 6.6, 13.2], 'crate'), el([14.2, 2, 2.8], [15, 6.6, 13.2], 'crate'),
] + [
    part
    for idx, (bx, bz) in enumerate(((2.8, 3.6), (6.6, 3.6), (10.4, 3.6), (2.8, 9.2), (6.6, 9.2), (10.4, 9.2)))
    for tex, cap in ((('bottle_milk', 'metal') if idx < 3 else ('bottle_green', 'brass')),)
    for part in (
        el([bx, 1.4, bz], [bx + 2.6, 7.6, bz + 2.6], tex),
        el([bx + 0.6, 7.6, bz + 0.6], [bx + 2, 10.2, bz + 2], tex),
        el([bx + 0.5, 10.2, bz + 0.5], [bx + 2.1, 11, bz + 2.1], cap),
    )
])

model('price_tag', [
    el([3, 0, 9.5], [13, 1, 13.5], 'wood'),
    el([3.4, 1, 10.2], [7.6, 5.4, 11], 'paper', 'price_card', uv=[0, 0, 16, 16]),
    el([8.4, 1, 10.8], [12.6, 5.8, 11.6], 'paper', 'price_card', uv=[0, 0, 16, 16]),
])

model('sideboard_low', [
    el([1, 0, 5], [2.4, 2, 6.4], 'dark'), el([13.6, 0, 5], [15, 2, 6.4], 'dark'),
    el([1, 0, 13.6], [2.4, 2, 15], 'dark'), el([13.6, 0, 13.6], [15, 2, 15], 'dark'),
    el([0, 2, 4], [16, 16, 16], 'veneer', 'sideboard_doors', uv=[0, 0, 16, 16]),
])

model('sideboard_top', [
    el([0, 0, 14.5], [16, 16, 16], 'veneer'),
    el([0, 0, 4], [16, 1.4, 14.5], 'veneer'),
    el([0, 14.6, 4], [16, 16, 14.5], 'veneer'),
    el([0, 1.4, 4], [1.4, 14.6, 14.5], 'veneer'),
    el([14.6, 1.4, 4], [16, 14.6, 14.5], 'veneer'),
    el([1.4, 7.6, 5.2], [14.6, 8.6, 14.5], 'veneer'),
    el([2.4, 8.6, 8.2], [5, 13.2, 10.8], 'glass'),
    el([6.8, 8.6, 8.5], [11.2, 12.6, 12.8], 'plate'),
    el([11.8, 8.6, 8.8], [13.8, 11.4, 10.8], 'plate'),
    el([2.4, 1.4, 8], [7.8, 6.6, 13], 'red', 'books'),
    el([9.4, 1.4, 8.5], [12.4, 4.6, 11.5], 'plate'),
    el([1.4, 1.4, 4.2], [14.6, 14.6, 5], 'vitrine_glass', 'vitrine_glass', uv=[0, 0, 16, 16]),
])

model('wall_phone', [
    el([4.5, 3, 15], [11.5, 13, 16], 'dark'),
    el([5.2, 4, 12], [11.2, 12.2, 15], 'black', 'wall_phone_front', uv=[0, 0, 16, 16]),
    el([4.2, 9.2, 13], [5.2, 10.2, 14], 'metal'),
    el([3.4, 5.2, 12.4], [4.8, 11.4, 14], 'black'),
    el([3.2, 10.2, 12.2], [5, 12, 14.2], 'black'),
    el([3.2, 4.6, 12.2], [5, 6.2, 14.2], 'black'),
    el([4.4, 2.2, 13.4], [6.8, 4.4, 14.4], 'black'),
])

model('radiator', [
    el([1, 2.2, 12.6], [15, 3.4, 14], 'radiator_rib'),
    el([1, 8.8, 12.6], [15, 10, 14], 'radiator_rib'),
    el([2.6, 3, 14.8], [3.6, 4.2, 16], 'metal'),
    el([12.4, 8.2, 14.8], [13.4, 9.4, 16], 'metal'),
    el([14.8, 8.6, 12.6], [16, 10.2, 14.2], 'brass'),
] + [el([1.4 + i * 2.2, 1.4, 11.4], [2.9 + i * 2.2, 10.8, 15], 'radiator_rib') for i in range(6)])

model('gas_stove', [
    el([1, 0, 1.5], [15, 14.6, 15], 'white', 'stove_front', top='stove_top', uv=[0, 0, 16, 16]),
    el([1, 14.6, 13.8], [15, 16, 15], 'white'),
    el([4, 9.4, 0.8], [12, 10.4, 1.5], 'metal'),
    el([2, 14.6, 3], [14, 15.2, 4], 'black'),
    el([2, 14.6, 10.8], [14, 15.2, 11.8], 'black'),
    el([3, 14.6, 3], [4, 15.2, 11.8], 'black'),
    el([12, 14.6, 3], [13, 15.2, 11.8], 'black'),
])

model('sink', [
    el([1.5, 0, 3], [14.5, 12, 15.6], 'white', 'sink_front', uv=[0, 0, 16, 16]),
    el([1, 12, 2], [15, 14.8, 3.4], 'white'),
    el([1, 12, 13], [15, 14.8, 16], 'white'),
    el([1, 12, 3.4], [2.4, 14.8, 13], 'white'),
    el([13.6, 12, 3.4], [15, 14.8, 13], 'white'),
    el([2.4, 11.8, 3.4], [13.6, 12.6, 13], 'white', top='sink_basin'),
    el([7.3, 14.8, 13.8], [8.7, 16, 15], 'metal'),
    el([7.5, 15.3, 11.4], [8.5, 16, 14], 'metal'),
    el([5.4, 14.8, 13.8], [6.6, 15.6, 14.8], 'brass'),
    el([9.4, 14.8, 13.8], [10.6, 15.6, 14.8], 'brass'),
])

model('school_desk', [
    el([1, 0, 1], [2.4, 1.4, 15], 'dark'),
    el([13.6, 0, 1], [15, 1.4, 15], 'dark'),
    el([1, 1.4, 2.2], [2.4, 6.4, 3.6], 'dark'),
    el([13.6, 1.4, 2.2], [15, 6.4, 3.6], 'dark'),
    el([0.5, 6.4, 1], [15.5, 7.6, 5.4], 'wood'),
    el([1, 7.6, 1], [2.2, 10.6, 2], 'dark'),
    el([13.8, 7.6, 1], [15, 10.6, 2], 'dark'),
    el([0.5, 8.8, 1], [15.5, 10.6, 1.9], 'wood'),
    el([1, 1.4, 12], [2.4, 11.4, 13.8], 'dark'),
    el([13.6, 1.4, 12], [15, 11.4, 13.8], 'dark'),
    el([2, 4, 13.6], [14, 11.4, 14.6], 'wood'),
    el([2, 8.4, 8.6], [14, 9.4, 13.6], 'wood'),
    el([0, 11.4, 7.6], [16, 12.6, 15], 'wood', top='desk_top'),
    el([0, 12.4, 13], [16, 13.2, 15], 'wood', top='desk_top'),
])

for idx, extra in ((0, [el([3, 1.4, 13.5], [5.4, 2, 14.2], 'white')]), (1, [el([10, 1.4, 13.4], [13, 2.4, 14.6], 'dark'), el([3, 1.4, 13.6], [5, 2, 14.2], 'white')])):
    model(f'chalkboard{idx}', [
        el([0, 1, 14.8], [16, 16, 16], 'wood', f'chalkboard{idx}', uv=[0, 0, 16, 16]),
        el([0, 0, 13.2], [16, 1.4, 16], 'wood'),
    ] + extra)

model('coat_rack', [
    el([0, 12, 14.8], [16, 14, 16], 'wood'),
    el([0, 14, 11.6], [16, 15, 16], 'wood'),
    el([1, 12, 12.6], [2, 14, 14.8], 'metal'),
    el([14, 12, 12.6], [15, 14, 14.8], 'metal'),
    el([0, 1, 15], [16, 4, 16], 'wood'),
    el([2.4, 11, 13.6], [3.2, 12.8, 14.8], 'metal'),
    el([6, 11, 13.6], [6.8, 12.8, 14.8], 'metal'),
    el([9.6, 11, 13.6], [10.4, 12.8, 14.8], 'metal'),
    el([13.2, 11, 13.6], [14, 12.8, 14.8], 'metal'),
    el([1, 3, 12.4], [5.4, 11.4, 14.8], 'blue'),
    el([8.6, 5.6, 12.8], [12.8, 10.6, 14.8], 'wood', 'case_front'),
    el([5, 15, 12.2], [9.2, 16, 15.2], 'coat'),
])

for lit, tex in ((False, 'plafond_off'), (True, 'plafond_on')):
    dome = el([4, 12.5, 4], [12, 14.8, 12], tex)
    cap = el([5, 11.8, 5], [11, 12.5, 11], tex)
    if lit:
        dome['shade'] = False
        cap['shade'] = False
    model('ceiling_lamp_lit' if lit else 'ceiling_lamp', [
        el([4.5, 14.8, 4.5], [11.5, 16, 11.5], 'brass'),
        dome,
        cap,
    ])

# ---------- blockstates, предметы, добыча, имена ----------
NAMES = [('tv', 'Телевизор', 'Television', 'Fernseher'), ('radiola', 'Радиола', 'Radiogram', 'Musiktruhe'), ('fridge', 'Холодильник', 'Fridge', 'Kühlschrank'),
         ('dishes', 'Стопка посуды', 'Stack of Dishes', 'Geschirrstapel'), ('jar_shelf', 'Полка с банками', 'Shelf of Jars', 'Regal mit Gläsern'), ('scales', 'Весы', 'Shop Scales', 'Ladenwaage'),
         ('piano', 'Пианино', 'Piano', 'Klavier'), ('globe', 'Глобус', 'Globe', 'Globus'), ('table_lamp', 'Настольная лампа', 'Table Lamp', 'Tischlampe'), ('telephone', 'Телефон', 'Telephone', 'Telefon'),
         ('typewriter', 'Пишущая машинка', 'Typewriter', 'Schreibmaschine'), ('book_stack', 'Стопка книг', 'Stack of Books', 'Bücherstapel'), ('coat_hook', 'Пальто на крючке', 'Coat on a Hook', 'Mantel am Haken'),
         ('suitcase', 'Чемодан', 'Suitcase', 'Koffer'), ('tyre', 'Шины', 'Tyres', 'Reifen'), ('valve', 'Вентиль', 'Pipe Valve', 'Ventil'), ('pipe', 'Труба', 'Pipe', 'Rohr'), ('poster', 'Плакат', 'Poster', 'Plakat'),
         ('wall_carpet', 'Ковёр на стену', 'Wall Carpet', 'Wandteppich'), ('calendar', 'Календарь, декабрь 1986', 'Calendar, December 1986', 'Kalender, Dezember 1986'), ('mandarins', 'Ящик мандаринов', 'Crate of Tangerines', 'Mandarinenkiste'),
         ('sewing_machine', 'Швейная машинка', 'Sewing Machine', 'Nähmaschine'), ('cash_register', 'Касса', 'Cash Register', 'Registrierkasse'), ('canister', 'Канистра', 'Jerrycan', 'Kanister'), ('drip', 'Капельница', 'Drip Stand', 'Infusionsständer'),
         ('fridge_case', 'Витрина-холодильник', 'Display Fridge', 'Kühlvitrine'), ('shelf_groats', 'Полка с крупами', 'Shelf of Groats', 'Regal mit Grütze'), ('shelf_cans', 'Полка с консервами', 'Shelf of Canned Goods', 'Regal mit Konserven'),
         ('shelf_bread', 'Полка с хлебом', 'Bread Shelf', 'Brotregal'), ('bottle_crate', 'Ящик с бутылками', 'Crate of Bottles', 'Flaschenkiste'), ('price_tag', 'Ценник', 'Price Tag', 'Preisschild'),
         ('sideboard', 'Стенка-сервант', 'Sideboard Cabinet', 'Wohnwand'), ('wall_phone', 'Настенный телефон', 'Wall Telephone', 'Wandtelefon'), ('radiator', 'Батарея', 'Radiator', 'Heizkörper'),
         ('gas_stove', 'Газовая плита', 'Gas Stove', 'Gasherd'), ('sink', 'Раковина', 'Sink', 'Waschbecken'), ('school_desk', 'Школьная парта', 'School Desk', 'Schulbank'),
         ('chalkboard', 'Школьная доска', 'Chalkboard', 'Schultafel'), ('coat_rack', 'Вешалка в классе', 'Classroom Coat Rack', 'Klassengarderobe'), ('ceiling_lamp', 'Плафон', 'Ceiling Lamp', 'Deckenleuchte')]
TWIN = {'piano': ('piano_left', 'piano_right'), 'valve': ('valve', 'manometer'), 'pipe': ('pipe', 'pipe_elbow'), 'wall_carpet': ('wall_carpet0', 'wall_carpet1'),
        'sideboard': ('sideboard_low', 'sideboard_top'), 'chalkboard': ('chalkboard0', 'chalkboard1')}
TURN = dict(north=0, east=90, south=180, west=270)
for name, *_ in NAMES:
    if name == 'ceiling_lamp':
        w(R / 'blockstates/ceiling_lamp.json', {"variants": {"lit=false": {"model": B + "ceiling_lamp"}, "lit=true": {"model": B + "ceiling_lamp_lit"}}})
        w(R / 'models/item/ceiling_lamp.json', {"parent": B + "ceiling_lamp_lit"})
    else:
        kinds = {f'piece={i}': m for i, m in enumerate(TWIN[name])} if name in TWIN else {f'art={i}': f'poster{i}' for i in range(4)} if name == 'poster' else {'': name}
        w(R / f'blockstates/{name}.json', {"variants": {f'facing={f}' + (',' + k if k else ''): {"model": B + m} | ({"y": y} if y else {}) for f, y in TURN.items() for k, m in kinds.items()}})
        w(R / f'models/item/{name}.json', {"parent": B + list(kinds.values())[0]})
    w(ROOT / f'data/slaviki_park/loot_table/blocks/{name}.json', {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"slaviki_park:{name}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
for i, lang in enumerate(('ru_ru', 'en_us', 'de_de')):
    p = R / f'lang/{lang}.json'
    w(p, json.loads(p.read_text()) | {f'block.slaviki_park.{n[0]}': n[i + 1] for n in NAMES})

if len(sys.argv) > 1:  # лист всех текстур, чтобы посмотреть глазами
    files = sorted(T.glob('*.png')); S = 96
    sheet = Image.new('RGB', (S * 10, (S + 12) * ((len(files) + 9) // 10)), (90, 90, 100)); d = ImageDraw.Draw(sheet)
    for i, f in enumerate(files):
        x, y = i % 10 * S, i // 10 * (S + 12); sheet.paste(Image.open(f).resize((S - 4, S - 4), Image.NEAREST), (x + 2, y + 2)); d.text((x + 2, y + S - 2), f.stem, fill=(255, 255, 255))
    sheet.save(sys.argv[1])
