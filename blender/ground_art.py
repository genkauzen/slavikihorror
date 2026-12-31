"""То, на что смотрят чаще всего, второй версией: крупные пятна вместо ряби, рисуем с нуля и без client.jar.
Запускать после world_art.py: tools/bpy.sh blender/ground_art.py. Нужен только numpy, он есть в Blender. Всё 16x16 и сходится на краях."""
import numpy as np, os, struct, zlib
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src/main/resources/resourcepacks/forest/assets/minecraft/textures/block")
Y, X = np.mgrid[0:16, 0:16]


def soft(seed, size, ax=1, ay=1):
    """Плавные пятна 0..1, бесшовные. ax, ay - насколько вытянуты"""
    n = np.random.default_rng(seed).random((16, 16))
    f = np.fft.fft2(n); ky, kx = np.meshgrid(np.fft.fftfreq(16), np.fft.fftfreq(16), indexing="ij")
    s = np.real(np.fft.ifft2(f * np.exp(-((kx * ax) ** 2 + (ky * ay) ** 2) * (size * 3.2) ** 2)))
    r = s.ravel().argsort().argsort().reshape(16, 16) / 255
    return r


def steps(v, colors, edges):
    """Мало тонов, границы пятен чёткие: так читается пиксель-арт"""
    return np.array(colors, float)[np.digitize(v, edges)]


def grain(a, seed, by=2.0):
    return a + np.random.default_rng(seed).normal(0, by, (16, 16))[..., None]


def dots(a, seed, count, color, shapes=((0, 0),), light=None):
    g = np.random.default_rng(seed)
    for _ in range(count):
        y, x = g.integers(0, 16, 2); flip = g.random() < .5
        for dy, dx in shapes:
            a[(y + (dx if flip else dy)) % 16, (x + (dy if flip else dx)) % 16] = color
        if light is not None:
            a[(y - 1) % 16, x] = light
    return a


def save(name, a, alpha=None):
    a = np.clip(np.round(a), 0, 255).astype(np.uint8)
    if alpha is not None:
        a = np.dstack([a, alpha.astype(np.uint8)])
    part = lambda kind, body: struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))
    rows = b"".join(b"\0" + row.tobytes() for row in a)
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 2 if alpha is None else 6, 0, 0, 0)) + part(b"IDAT", zlib.compress(rows, 9)) + part(b"IEND", b""))


# земля тёплая и заметно светлее сланца: в шахте при фонаре её нельзя путать с камнем
EARTH = [(74, 53, 36), (90, 65, 44), (104, 76, 52), (117, 87, 60)]
def earth(seed, colors=EARTH, edges=(.18, .55, .86)):
    return steps(soft(seed, 1.15), colors, edges)

a = dots(grain(earth(3), 4), 5, 3, (88, 84, 78), ((0, 0), (0, 1)), (102, 98, 91)); save("dirt", a)
a = dots(grain(earth(8, [(72, 55, 41), (90, 70, 52), (107, 86, 66), (122, 101, 80)]), 9, 2.5), 11, 6, (132, 126, 117), ((0, 0), (0, 1), (1, 0)), (152, 146, 136)); save("coarse_dirt", a)
a = earth(13); a = dots(a, 14, 5, (152, 120, 84), ((0, 0), (1, 0), (2, 1), (3, 1))); save("rooted_dirt", grain(a, 15))

# хвойный ковёр: тёмные прогалины, рыжая хвоя прядями, без отдельных ярких точек
a = steps(soft(21, 1.3), [(53, 42, 29), (61, 48, 32), (69, 53, 35), (76, 59, 39)], (.22, .6, .9))
a = dots(a, 22, 5, (83, 64, 41), ((0, 0), (0, 1), (0, 2))); a = dots(a, 23, 2, (54, 54, 36), ((0, 0), (0, 1), (1, 0), (1, 1)))
podzol = grain(a, 24); save("podzol_top", podzol)
a = grain(earth(3), 4); depth = np.array([3, 3, 4, 4, 3, 2, 3, 4, 5, 4, 3, 3, 2, 3, 4, 4])
a = np.where((Y < depth)[..., None], podzol, a); a[depth % 16, np.arange(16)] = a[depth % 16, np.arange(16)] * .72; save("podzol_side", a)

# снег: наметённые волны с голубой тенью
wave = .5 + .5 * np.sin((Y + 1.6 * np.sin(X * np.pi / 8 + .6)) * np.pi / 4)
v = .38 * wave + .62 * soft(31, 1.7, .8, 1.3)
snow = steps(v, [(214, 224, 234), (222, 231, 239), (229, 236, 243), (235, 241, 246)], (.27, .5, .74))
snow = grain(snow, 32, 1.0); save("snow", snow)
a = grain(earth(3), 4); depth = np.array([5, 5, 4, 4, 5, 6, 6, 5, 4, 3, 4, 5, 6, 6, 5, 5])
a = np.where((Y < depth)[..., None], snow, a); a[depth, np.arange(16)] = (150, 164, 180); a[depth + 1, np.arange(16)] *= .78; save("grass_block_snow", a)

# дёрн сбоку: та же земля, под травой темнее. Саму траву игра кладёт сверху и красит биомом
a = grain(earth(3), 4); a[:2] *= .62; a[2:5] *= .82; save("grass_block_side", a)

# камень: большие плиты. Резкая трещина повторялась в каждом блоке, и стена выходила заштрихованной: теперь это мягкая тень на краю плиты
v = soft(41, 1.7, .8, 1.5)
a = steps(v, [(99, 101, 103), (111, 113, 114), (122, 123, 123)], (.25, .75))
for y, x in ((3, 2), (3, 3), (4, 4), (11, 11), (11, 12)):
    a[y, x] = (100, 102, 104)
stone = grain(a, 42, 1.6); save("stone", stone)
STONES = [(3.2, 3, 3.4, 2.7), (10.6, 2.4, 3.7, 2.6), (6.4, 8, 3.6, 2.7), (14, 8, 3.2, 2.9), (2.6, 13, 3.3, 2.6), (10, 13.4, 3.7, 2.5)]
def cobble(name, tones, gap, seed, moss=0):
    best = np.full((16, 16), 9.); who = np.zeros((16, 16), int)
    for i, (cx, cy, rx, ry) in enumerate(STONES):
        dx, dy = (X - cx + 8) % 16 - 8, (Y - cy + 8) % 16 - 8
        d = (np.abs(dx / rx) ** 2.6 + np.abs(dy / ry) ** 2.6) ** (1 / 2.6)
        who = np.where(d < best, i, who); best = np.minimum(best, d)
    a = np.array(tones, float)[who % len(tones)]
    up = np.roll(best, 1, 0) > 1.0; down = np.roll(best, -1, 0) > 1.0
    a = np.where(up[..., None], a * 1.14, a); a = np.where(down[..., None], a * .82, a)
    a = np.where((best > 1.0)[..., None], gap, a)
    if moss:
        m = soft(seed + 9, 1.4) > 1 - moss; a = np.where(m[..., None], steps(soft(seed + 5, .9), [(52, 62, 42), (64, 75, 50)], (.5,)), a)
    save(name, grain(a, seed, 1.8))
cobble("cobblestone", [(108, 110, 111), (121, 122, 123), (99, 101, 103)], (62, 64, 67), 51)
cobble("mossy_cobblestone", [(108, 110, 111), (121, 122, 123), (99, 101, 103)], (54, 60, 58), 51, .38)
cobble("cobbled_deepslate", [(60, 62, 70), (70, 72, 80), (54, 56, 63)], (34, 35, 41), 61)

def bricks(name, tones, gap, seed, moss=0):
    a = np.zeros((16, 16, 3))
    for y in range(16):
        for x in range(16):
            row = y // 8; bx = (x + (0 if row else 8)) % 16; a[y, x] = tones[(row * 2 + ((x + (0 if row else 8)) // 16)) % len(tones)]
            if y % 8 == 7 or bx == 15: a[y, x] = gap
            elif y % 8 == 0: a[y, x] = a[y, x] * 1.12
            elif y % 8 == 6: a[y, x] = a[y, x] * .88
    face = (a != np.array(gap)).any(-1); a = np.where(face[..., None], a * (.95 + .10 * soft(seed, 1.5)[..., None]), a)
    if moss: a = np.where((soft(seed + 3, 1.3) > 1 - moss)[..., None], np.array((58, 68, 46)), a)
    save(name, grain(a, seed, 1.5))
bricks("stone_bricks", [(99, 104, 107), (106, 110, 113)], (62, 66, 71), 81)
bricks("mossy_stone_bricks", [(99, 104, 107), (106, 110, 113)], (58, 64, 62), 81, .32)
bricks("deepslate_bricks", [(58, 60, 68), (64, 66, 74)], (32, 33, 39), 86)

# кора: широкие чешуи, а не полоски через пиксель
def bark(name, tones, crack, seed, lichen=None, plates=((0, 5), (5, 4), (9, 4), (13, 3))):
    a = np.zeros((16, 16, 3)); g = np.random.default_rng(seed)
    for i, (x0, w) in enumerate(plates):
        cuts = sorted(((np.arange(2) * 8 + g.integers(0, 5)) % 16).tolist()); t = 0
        for y in range(16):
            t += y in cuts
            for x in range(x0, x0 + w):
                c = np.array(tones[(i + t) % len(tones)], float)
                c = c * (1.13 if x == x0 else .86 if x == x0 + w - 2 else 1)
                a[y, x] = crack if x == x0 + w - 1 or y in cuts and x > x0 else c
    if lichen is not None:
        a = np.where((soft(seed + 1, 1.2, 1, .7) > .9)[..., None], a * .45 + np.array(lichen) * .55, a)
    save(name, grain(a, seed, 1.6))
bark("spruce_log", [(56, 43, 32), (64, 50, 37), (50, 39, 30)], (32, 25, 20), 91, (66, 68, 56))
bark("oak_log", [(86, 72, 53), (95, 80, 59), (78, 66, 49)], (52, 43, 33), 96, (76, 76, 52))
bark("dark_oak_log", [(48, 40, 30), (55, 46, 34), (43, 36, 28)], (27, 23, 18), 101, (52, 54, 38))

# доски: четыре широкие, волокно длинными мазками, стыки вразбежку
def planks(name, tones, seed):
    a = np.zeros((16, 16, 3)); fibre = soft(seed, .9, 2.6, .5); joint = (3, 11, 6, 14)
    for y in range(16):
        r = y // 4
        for x in range(16):
            c = np.array(tones[r % len(tones)], float) * (.93 + .14 * (fibre[y, x] > .6))
            if y % 4 == 3: c = c * .70
            elif x == joint[r]: c = c * .76
            elif y % 4 == 0: c = c * 1.07
            a[y, x] = c
    save(name, grain(a, seed, 1.2))
planks("spruce_planks", [(92, 76, 56), (86, 71, 52), (97, 80, 59), (82, 67, 49)], 111)
planks("oak_planks", [(126, 110, 82), (119, 104, 78), (131, 114, 86), (114, 99, 74)], 116)
planks("dark_oak_planks", [(58, 42, 27), (53, 38, 25), (62, 45, 29), (50, 36, 23)], 121)

# хвоя: лапы сверху вниз с просветами; игра сама красит серое в холодную зелень
v = soft(131, 1.05, 1, 1); drop = (Y + 2 * np.sin(X * np.pi / 4)) % 5
g = np.where(v > .72, 168, np.where(v > .4, 134, 104)) - 9 * (drop > 3.2)
a = np.repeat(g[..., None], 3, -1).astype(float)
save("spruce_leaves", grain(a, 132, 3), np.where(soft(133, .8) < .2, 0, 255))


# ---------- шахта: породу и руду должно быть видно с одного взгляда ----------

# сланец: тёмный и холодный, лежит ломаными пластами
a = np.zeros((16, 16, 3)); g = np.random.default_rng(141)
for i, (y0, tall) in enumerate(((0, 4), (4, 3), (7, 5), (12, 4))):
    cut = (3, 11, 6, 14)[i]; long = (9, 7, 8, 9)[i]
    for x in range(16):
        tone = np.array([(72, 74, 84), (61, 63, 73), (67, 69, 79), (78, 80, 90), (64, 66, 75)][(i * 2 + ((x - cut) % 16 >= long)) % 5], float)
        drop = 1 if (x - cut) % 16 in range(long - 3, long) else 0          # край пласта сколот
        for k in range(tall):
            a[y0 + k, x] = (44, 45, 54) if k >= tall - 1 - drop and k > 0 else tone * (1.14 if k == 0 else 1)
        if (x - cut) % 16 == 0: a[y0:y0 + tall - 1, x] *= .8
slate = grain(a, 142, 1.6); save("deepslate", slate)
a = steps(soft(143, 1.3), [(60, 62, 72), (69, 71, 81), (77, 79, 89)], (.3, .74))
for y, x in ((2, 9), (3, 10), (4, 10), (5, 11), (9, 2), (9, 3), (10, 4), (11, 4), (12, 5)): a[y, x] = (46, 47, 56)
save("deepslate_top", grain(a, 144, 1.6))


def pebbles(name, stones, gap, tones, seed):
    """Галька: каждый камешек своего тона, сверху свет, снизу тень"""
    best = np.full((16, 16), 9.); who = np.zeros((16, 16), int)
    for i, (cx, cy, r) in enumerate(stones):
        dx, dy = (X - cx + 8) % 16 - 8, (Y - cy + 8) % 16 - 8
        d = np.hypot(dx / 1.15, dy) / r; who = np.where(d < best, i, who); best = np.minimum(best, d)
    a = np.array(tones, float)[who % len(tones)]
    a = np.where((np.roll(best, 1, 0) > 1)[..., None], a * 1.17, np.where((np.roll(best, -1, 0) > 1)[..., None], a * .8, a))
    save(name, grain(np.where((best > 1)[..., None], gap, a), seed, 1.6))


pebbles("gravel", [(2, 2, 2.1), (6.6, 1.6, 1.8), (11.3, 2.4, 2.3), (15, 5.4, 1.7), (4.2, 5.8, 2.1), (8.6, 6.2, 1.9), (12, 8, 2), (1, 9.4, 2), (5.6, 10.2, 1.9), (9.4, 11.4, 2.2), (14, 12, 2.1), (2.6, 13.4, 1.9), (6.4, 14.4, 1.6)],
        (66, 60, 55), [(126, 121, 116), (108, 98, 90), (142, 134, 124), (98, 97, 99), (120, 106, 93)], 151)

# соседи камня: у каждого свой цвет и своё пятно
a = steps(soft(161, .75), [(116, 122, 120), (130, 136, 133), (146, 151, 147)], (.35, .72)); save("andesite", grain(a, 162, 1.6))
a = steps(soft(165, .8), [(128, 129, 132), (166, 167, 169), (186, 187, 187)], (.3, .62)); save("diorite", grain(a, 166, 1.6))
a = steps(soft(169, .75), [(103, 70, 59), (128, 89, 75), (145, 104, 88)], (.3, .7)); save("granite", grain(a, 170, 1.8))
a = steps(soft(173, .95, 1.6, .8), [(68, 74, 66), (83, 90, 80), (98, 104, 92)], (.3, .72)); save("tuff", grain(a, 174, 1.6))
a = steps(soft(177, 1.3, 1.5, .8), [(134, 143, 154), (145, 154, 165), (154, 163, 173)], (.3, .75)); save("clay", grain(a, 178, 1))
a = steps(soft(181, 1.2, 1.7, .7), [(172, 158, 126), (184, 170, 138), (194, 181, 149)], (.28, .75)); save("sand", grain(a, 182, 1.8))
a = steps(soft(185, 1.2, 1, 1), [(172, 174, 172), (190, 192, 189), (204, 205, 201)], (.28, .72)); save("calcite", grain(a, 186, 1.4))
a = steps(soft(189, .9, 2.6, .6), [(94, 76, 65), (114, 93, 79), (132, 110, 93)], (.3, .72)); save("dripstone_block", grain(a, 190, 1.6))

# руда: гнёзда крупные и неровные, у каждой своя форма, чтобы различали и те, кто плохо видит цвета. # - тело, + - свет, - - тень
VEINS = {
    "coal": [(1, 1, [" +## ", "+####", "####-", " ##- "]), (10, 3, ["+## ", "####", " #--"]), (4, 8, ["+##", "##-"]), (9, 10, [" +### ", "+####-", " ###--"]), (1, 12, ["+#", "#-"])],
    "iron": [(1, 2, ["  +++", "+####", "##-- "]), (9, 1, ["+## ", " ##-"]), (7, 6, ["  +++ ", "+#####", "###-- "]), (1, 9, [" ++", "##-"]), (4, 12, [" +++ ", "####-", "#--  "]), (12, 12, ["+#", "#-"])],
    "copper": [(2, 1, ["+# ", "###", "+#-", " # "]), (10, 2, ["+##", "#+-", " # "]), (6, 7, [" +# ", "+##-", "##+-", " #- "]), (1, 10, ["+#", "#-", "# "]), (12, 10, ["+#", "+#", "#-", " -"])],
    "gold": [(2, 1, [" ++ ", "+##-", "###-", " -- "]), (11, 2, ["+#", "#-"]), (8, 6, [" +# ", "+###", "##--"]), (1, 9, ["+#", "#-"]), (4, 12, ["+##", "##-"]), (12, 11, [" + ", "+#-", " - "])],
    "diamond": [(1, 1, ["  +  ", " +## ", "+###-", " ##- ", "  -  "]), (10, 2, [" + ", "+#-", " - "]), (9, 8, ["  +  ", " +## ", "+###-", " ##- ", "  -  "]), (2, 10, [" + ", "+#-", " - "])],
    "redstone": [(1, 2, ["+#+#", " ## ", "#- -"]), (9, 1, ["+ +", " # ", "- #"]), (6, 6, ["+  + ", " +## ", " ##- ", "#  - "]), (1, 10, ["+ #", " # ", "#--"]), (10, 11, ["# + ", "+## ", " #-#"])],
    "lapis": [(1, 1, ["+### ", " +##-", "  +#-"]), (10, 2, ["+## ", " ##-"]), (5, 6, ["+### ", "+###-", "  ##-"]), (1, 11, ["+##", " #-"]), (9, 11, ["+### ", " +##-", "   #-"])],
    "emerald": [(2, 1, ["+# ", "+#-", "+#-", "## ", "-  "]), (10, 1, ["+#", "+-", "#-"]), (7, 6, [" +# ", " +#-", "+##-", "+#- ", "#-  "]), (1, 9, ["+#", "+-", "#-"]), (12, 10, ["+#", "+#", "#-", "- "])]}
TINTS = {"coal": ((27, 27, 31), (104, 104, 114), (14, 14, 17)), "iron": ((198, 146, 112), (232, 192, 162), (140, 95, 70)), "copper": ((194, 102, 64), (96, 172, 144), (130, 64, 42)),
         "gold": ((230, 180, 54), (255, 232, 134), (160, 110, 28)), "diamond": ((88, 204, 208), (208, 250, 248), (40, 130, 142)), "redstone": ((196, 32, 27), (246, 92, 76), (116, 16, 16)),
         "lapis": ((48, 84, 188), (106, 144, 230), (28, 46, 120)), "emerald": ((38, 172, 90), (140, 236, 170), (18, 102, 54))}


def ore(name, ground, veins, body, light, dark, shade):
    a = ground.copy(); hit = np.zeros((16, 16), bool)
    for x0, y0, shape in veins:
        for dy, line in enumerate(shape):
            for dx, c in enumerate(line):
                if c != " ":
                    at = (y0 + dy) % 16, (x0 + dx) % 16; hit[at] = True; a[at] = {"#": body, "+": light, "-": dark}[c]
    rim = (np.roll(hit, 1, 0) | np.roll(hit, -1, 0) | np.roll(hit, 1, 1) | np.roll(hit, -1, 1)) & ~hit
    a[rim] = a[rim] * shade          # тёмный ободок отрывает гнездо от породы даже при слабом свете
    save(name, a)


for kind, veins in VEINS.items():
    ore(f"{kind}_ore", stone, veins, *TINTS[kind], .74)
    ore(f"deepslate_{kind}_ore", slate, veins, *TINTS[kind], .64)


if __name__ == "__main__":
    print("нарисовано", len(os.listdir(OUT)))
