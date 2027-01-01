"""Встроенный пак «Мокрый лес». Запуск после world_art.py: tools/bpy.sh blender/ground_art.py
Для сравнения материалов передай --preview. Все координаты периодические, карта высот общая с цветом."""
import struct
import sys
import zlib
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/resourcepacks/forest/assets/minecraft/textures/block"
N = 32
Y, X = np.mgrid[:N, :N]
KY, KX = np.meshgrid(np.fft.fftfreq(N), np.fft.fftfreq(N), indexing="ij")
tiles = {}


def write(path, a):
    h, w, channels = a.shape
    assert channels in (3, 4) and np.isfinite(a).all()
    a = np.clip(np.rint(a), 0, 255).astype(np.uint8)

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))

    rows = b"".join(b"\0" + row.tobytes() for row in a)
    header = struct.pack(">IIBBBBB", w, h, 8, 2 if channels == 3 else 6, 0, 0, 0)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


def noise(seed, x=0, y=None):
    """Бесшовное поле с единичным отклонением. x и y задают длину зерна в пикселях."""
    a = np.random.default_rng(seed).standard_normal((N, N))
    if x:
        kernel = np.exp(-18 * ((KX * x)**2 + (KY * (y or x))**2))
        a = np.fft.ifft2(np.fft.fft2(a) * kernel).real
    return (a - a.mean()) / a.std()


def tint(color, light):
    return np.array(color) + light[..., None]


def mix(a, b, strength):
    return a + (np.asarray(b) - a) * np.clip(strength, 0, 1)[..., None]


def relief(h):
    # Скользящий рассеянный свет, короткая тень под сколом.
    return (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * .65 + (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * .35


def chips(seed, count, stretch=1, warp=.4):
    """Неровные камни. Разница расстояний до двух ближайших центров задаёт глубину шва."""
    g = np.random.default_rng(seed)
    x = X + warp * noise(seed + 1, 1.25)
    y = Y + warp * noise(seed + 2, 1.25)
    dx, dy = [(a - g.uniform(0, N, (count, 1, 1)) + N/2) % N - N/2 for a in (x, y)]
    d = np.sqrt((dx / stretch)**2 + dy**2)
    near, far = np.partition(d, 1, axis=0)[:2]
    return far - near, g.uniform(-1, 1, count)[d.argmin(axis=0)]


def rock(seed, color, scale=1, layers=1, speck=1):
    field = noise(seed, 3 * layers, 2.4)
    grit = noise(seed + 1, 1.1 * layers, .8)
    sand = noise(seed + 2)
    edge, plate = chips(seed + 3, 16, layers, .7)
    cracks = np.clip(1 - edge * 1.7, 0, 1) * np.clip(.42 - .3 * field + .2 * grit, 0, 1)
    h = 4 * field + 3.3 * grit + 4 * plate - 14 * cracks
    face = tint(color, scale * (h + .8 * relief(h) + speck * (4.4 * sand + 4 * np.sign(grit))))
    return face + (noise(seed + 6, 2) * 2.2)[..., None] * (1, .3, -.7)


stone = tiles["stone"] = rock(41, (110, 113, 115), layers=1.45)
slate = tiles["deepslate"] = rock(61, (64, 66, 74), 1.04, 2.8, .75)
tiles["deepslate_top"] = rock(71, (66, 68, 75), 1.06)
for i, (name, params) in enumerate({
    "andesite": ((124, 130, 128), 1.04, 1.1, 1.6),
    "diorite": ((166, 167, 163), 1.32, 1, 2.35),
    "granite": ((131, 94, 79), 1.24, 1, 1.7),
    "tuff": ((83, 91, 82), 1.12, 1.2, 1.35),
    "calcite": ((187, 190, 186), .90, 1.1, .8),
    "dripstone_block": ((117, 97, 83), 1.02, .54, .7),
    "sand": ((183, 170, 143), .57, 2, 1.8),
    "clay": ((141, 151, 160), .55, 2, .8),
}.items()):
    tiles[name] = rock(120 + i * 10, *params)


def rubble(seed, color, small=False):
    edge, plate = chips(seed, 92 if small else 12, 1.18, .33 if small else .54)
    h = np.minimum(edge * (1.3 if small else .72), 1)
    grain = 4 * noise(seed + 3) + 4 * noise(seed + 4, 1)
    tone = (26 if small else 14) * plate
    return tint(color, tone + grain + 39 * (h - .72) + 18 * relief(h))


def moss(a, seed):
    growth = noise(seed, 2.8) + .4 * noise(seed + 1, .85) + .23 * noise(seed + 2)
    return mix(a, a * (.52, .62, .42) + (7, 10, 3), (growth - .14) * 2)


tiles["gravel"] = rubble(251, (118, 109, 101), True)
tiles["cobblestone"] = rubble(261, (109, 111, 112))
tiles["mossy_cobblestone"] = moss(tiles["cobblestone"], 271)
tiles["cobbled_deepslate"] = rubble(281, (65, 67, 74))


def masonry(base, seed):
    row = Y // 16
    x = (X + row * 16) % 32
    y = Y % 16
    seam = np.minimum(np.minimum(x, 31 - x), np.minimum(y, 15 - y))
    bevel = np.clip((seam + .38 * noise(seed, .8)) / 1.7, 0, 1)
    return base * (.67 + .31 * bevel + .13 * relief(bevel) - .05 * row)[..., None]


tiles["stone_bricks"] = masonry(stone, 290)
tiles["mossy_stone_bricks"] = moss(tiles["stone_bricks"], 291)
tiles["deepslate_bricks"] = masonry(slate, 292)
fault, _ = chips(295, 8, 1, .65)
tiles["cracked_stone_bricks"] = tiles["stone_bricks"] * (1 - .4 * np.clip(1 - fault, 0, 1) * np.clip(noise(298, 3) + .25, 0, 1))[..., None]

# Мокрая земля с комками, гравием и редкими кусочками хвои.
clods = noise(301, 1.2) + .55 * noise(302, 3)
soil = tint((101, 74, 53), 9.5 * clods + 5 * relief(clods) + 7 * noise(303))
soil += noise(304, 2)[..., None] * (4, 1, -2)
grit = noise(305, .8) + .22 * noise(306)
tiles["dirt"] = mix(soil, tiles["gravel"], (grit - 1.52) * 2.4)
tiles["coarse_dirt"] = mix(soil + 3, tiles["gravel"] + 7, (grit - .4) * 2.5)
tiles["mud"] = tint((61, 56, 54), 4 * clods + 6 * noise(307, 2, 1) + 3 * noise(308))
roots = tiles["dirt"].copy()
g = np.random.default_rng(309)
for x, y, length in ((3, 24, 14), (20, 2, 20), (9, 11, 9), (25, 18, 8)):
    for step in range(length):
        x += g.choice([-1, 0, 0, 1])
        if step % 5 == 2:
            roots[(y+step-1) % N, (x+1) % N] = (141, 109, 74)
        roots[(y+step) % N, x % N] = np.array((148, 115, 78)) + g.normal(0, 7)
        roots[(y+step) % N, (x-1) % N] *= .74
tiles["rooted_dirt"] = roots

needles = np.maximum(noise(311, 2, .45), noise(312, .42, 2))
podzol = tiles["podzol_top"] = mix(soil * .68, tint((120, 84, 48), 8 * noise(314)), (needles - 1) * .85)
snow = tiles["snow"] = tint((224, 232, 239), 4.2 * noise(315, 4, 1.7) + 1.9 * noise(316))
for name, cover, depth in (("podzol_side", podzol, 6), ("grass_block_snow", snow, 8)):
    edge = depth + np.rint(1.2 * noise(317, 1.7)[0] + .65 * noise(318)[0])
    under = tiles["dirt"] * (1 - .27 * np.exp(-np.maximum(0, Y - edge) * .75))[..., None]
    tiles[name] = np.where((Y < edge)[..., None], cover * np.where(Y == edge - 1, .82, 1)[..., None], under)
tiles["grass_block_side"] = tiles["dirt"] * np.clip(.63 + Y * .05, .63, 1)[..., None]


def timber(name, seed, bark, wood):
    edge, flake = chips(seed, 38, .39, .48)
    scales = np.minimum(edge * .8, 1)
    grain = noise(seed + 3, .55, 3.7)
    trunk = tint(bark, 7 * grain + 8 * flake + 17 * (scales - .8) + 8 * relief(scales) + 3 * noise(seed + 4))
    lichen = noise(seed + 5, 2) + .52 * noise(seed + 6, .9)
    tiles[name + "_log"] = mix(trunk, trunk * .61 + (32, 38, 26), (lichen - 1.16) * .84)

    # Волокна обходят сучок, торцы соседних досок смещены.
    dx = ((X - seed + 16) % N - 16) / 2.7
    dy = (Y - 11 + 16) % N - 16
    ring = np.hypot(dx, dy) + .1 * grain
    wave = np.cos((Y + .47 * noise(seed + 7, 5, 2) - dy * np.exp(-ring**2 / 6)) * np.pi * .75)
    streak = 5 * noise(seed + 8, 5, .5) + 4 * wave + 3.8 * noise(seed + 9)
    streak += np.where(ring < 2, -12 * np.cos(ring * 3.32) - 6, 0)
    board = Y // 8
    joint = (X - np.array([6, 22, 12, 28])[board]) % N
    bevel = np.where((Y % 8 == 7) | (joint == 0), .58, np.where((Y % 8 == 0) | (joint == 1), 1.11, 1))
    tiles[name + "_planks"] = tint(wood, streak + np.array([2, -5, 6, -2])[board]) * bevel[..., None]


timber("spruce", 341, (61, 48, 38), (94, 74, 53))
timber("oak", 361, (86, 73, 54), (130, 110, 79))
timber("dark_oak", 381, (49, 41, 31), (63, 46, 33))

# Хвойный цвет задаёт биом. В просветах сохраняем цвет для дальних mip-уровней.
sprigs = .6 * noise(401, 1.4, 2) + .65 * noise(402, .55, 1.3) + .38 * noise(403)
leaves = tint((126, 126, 126), 21 * sprigs + 8 * relief(sprigs))
tiles["spruce_leaves"] = np.dstack((leaves, np.where(sprigs < -.98, 0, 255)))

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


def ore(ground, kind, seed):
    # Сохраняем силуэты жил из палитры 16×16, на новом масштабе дробим кромки.
    pattern = np.zeros((16, 16), int)
    for x, y, shape in VEINS[kind]:
        for dy, line in enumerate(shape):
            for dx, mark in enumerate(line):
                if mark != " ":
                    pattern[y + dy, x + dx] = " #+-".index(mark)
    def fracture(axis, salt):
        return ((axis + np.rint(.78 * noise(seed + salt, 1.24)).astype(int)) % N) // 2
    cells = pattern[fracture(Y, 100), fracture(X, 200)]
    mineral = np.array([TINTS[kind][0], *TINTS[kind]])[cells]
    shell = (cells > 0).astype(float)
    around = sum(np.roll(shell, step, axis) for step in (-1, 1) for axis in (0, 1)) / 4
    height = .56 * shell + .44 * around + .21 * noise(seed, .68)
    coverage = np.clip((height - .34) * 3.4, 0, 1) * np.maximum(shell, around)
    vein = mineral * .74 + ground * .26 + (17 * noise(seed + 1) + 11 * relief(height))[..., None]
    return mix(ground * (1 - .39 * around)[..., None], vein, coverage)


for i, kind in enumerate(VEINS):
    tiles[kind + "_ore"] = ore(stone, kind, 420 + i * 3)
    tiles["deepslate_" + kind + "_ore"] = ore(slate, kind, 420 + i * 3)


def preview():
    rows = [
        ("stone", "cobblestone", "stone_bricks", "deepslate", "gravel"),
        ("dirt", "coarse_dirt", "rooted_dirt", "podzol_side", "grass_block_snow"),
        ("spruce_log", "spruce_planks", "oak_log", "oak_planks", "mossy_cobblestone"),
        ("coal_ore", "iron_ore", "copper_ore", "deepslate_gold_ore", "deepslate_diamond_ore"),
    ]
    def sample(name):
        return np.pad(np.tile(tiles[name], (2, 2, 1)), ((1, 1), (1, 1), (0, 0)), constant_values=23)
    sheet = np.vstack([np.hstack([sample(name) for name in row]) for row in rows])
    path = ROOT / "build" / "forest.png"
    path.parent.mkdir(exist_ok=True)
    write(path, sheet.repeat(4, 0).repeat(4, 1))


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name, tile in tiles.items():
        assert tile.shape[:2] == (N, N)
        write(OUT / (name + ".png"), tile)
    if "--preview" in sys.argv:
        preview()
    print("Материалов:", len(tiles))
