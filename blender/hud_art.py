"""Интерфейс в игре: показатели, хотбар, окна инвентаря, потухший факел. Палитра та же, что у меню.
blender -b --python blender/hud_art.py"""
import bpy, numpy as np, os

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources/assets")
GUI = os.path.join(ROOT, "minecraft/textures/gui")
HUD = "sprites/hud/"
g = np.random.default_rng(31)
DARK, MID, BONE, DIM = (.050, .042, .043), (.140, .108, .098), (.80, .72, .59), (.27, .225, .20)
EDGE = (.17, .14, .125)
HOLE = (.060, .053, .054)


def write(path, a):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    h, w = a.shape[:2]
    im = bpy.data.images.new("t", w, h, alpha=True)
    im.pixels.foreach_set(np.flipud(np.clip(a, 0, 1)).astype(np.float32).ravel())
    im.filepath_raw, im.file_format = path, "PNG"
    im.save()
    bpy.data.images.remove(im)


def put(name, a):
    write(os.path.join(GUI, name + ".png"), a)


def rect(a, x, y, w, h, rgb, alpha=1, noise=.0):
    a[y:y + h, x:x + w, :3] = np.array(rgb) * (1 - noise / 2 + noise * g.random((h, w, 1)))
    a[y:y + h, x:x + w, 3] = alpha


def frame(a, x, y, w, h, rgb, alpha=1):
    for r in ((x, y, w, 1), (x, y + h - 1, w, 1), (x, y, 1, h), (x + w - 1, y, 1, h)):
        rect(a, *r, rgb, alpha)


def art(rows, colors):
    a = np.zeros((len(rows), max(map(len, rows)), 4))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c in colors:
                a[y, x] = (*colors[c], 1)
    return a


def mix(a, b, t):
    return tuple(x + (y - x) * t for x, y in zip(a, b))


# ---------- сердца: силуэт привычный, чтобы читались боковым зрением, внутри тёмная жила ----------
HEART = [".oo...oo.",
         "ohmo.omdo",
         "ohhmommdo",
         "ohmmdmmdo",
         "ommmdmddo",
         ".ommmddo.",
         "..ommdo..",
         "...odo...",
         "....o...."]
BLACK = (.045, .030, .032)
KINDS = {"": (.60, .085, .070), "poisoned": (.40, .43, .13), "withered": (.21, .19, .20), "frozen": (.47, .64, .72), "absorbing": (.78, .57, .24), "vehicle": (.52, .26, .14)}


def heart(rgb, blink, hard):
    if blink:
        rgb = mix(rgb, (1, .95, .88), .45)
    a = art([r.replace("o", ".") for r in HEART], {"m": rgb, "h": mix(rgb, (1, .9, .8), .38), "d": mix(rgb, (0, 0, 0), .38), "a": mix(rgb, BONE, .30)})
    if hard:                                                                # хардкор: трещина через всё сердце
        for x, y in ((3, 2), (4, 3), (3, 4), (4, 5), (3, 6), (4, 7)):
            a[y, x] = (*BLACK, 1)
    return a


for kind, rgb in KINDS.items():
    pre = kind + "_" if kind else ""
    for hard in ((False,) if kind == "vehicle" else (False, True)):
        for blink in ((False,) if kind == "vehicle" else (False, True)):
            full = heart(rgb, blink, hard)
            half = full.copy(); half[:, 5:] = 0
            tail = ("hardcore_" if hard else "") + "%s" + ("_blinking" if blink else "")
            put(HUD + "heart/" + pre + tail % "full", full)
            put(HUD + "heart/" + pre + tail % "half", half)
for name, edge, fill in (("container", DIM, BLACK), ("container_blinking", BONE, BLACK), ("container_hardcore", (.30, .10, .09), BLACK), ("container_hardcore_blinking", BONE, BLACK), ("vehicle_container", EDGE, BLACK)):
    put(HUD + "heart/" + name, art(HEART, {c: edge if c == "o" else fill for c in "oahmd"}))

# ---------- голод: кость с мясом ----------
FOOD = ["..ooo....",
        ".ohmmo...",
        "ohmmmmo..",
        "ommmmmdo.",
        "ommmmddo.",
        ".odmddo..",
        "..ooobbo.",
        ".....obbo",
        "......oo."]
for tail, meat in (("", (.46, .20, .11)), ("_hunger", (.33, .36, .13))):
    full = art([r.replace("o", ".") for r in FOOD], {"m": meat, "h": mix(meat, (1, .85, .7), .35), "d": mix(meat, (0, 0, 0), .35), "b": BONE})
    half = full.copy()
    for y in range(9):
        for x in range(9):
            if x + y < 7:
                half[y, x] = 0
    put(HUD + "food_full" + tail, full)
    put(HUD + "food_half" + tail, half)
    put(HUD + "food_empty" + tail, art(FOOD, {c: (DIM if not tail else (.20, .21, .10)) if c == "o" else BLACK for c in "ohmdb"}))

# ---------- броня: нагрудник, воздух: пузырь ----------
ARMOR = ["oo.....oo",
         "ohoooooho",
         "ohmmhmmdo",
         "omomhmodo",
         ".oommmoo.",
         "..ohmdo..",
         "..ohmdo..",
         "..ommdo..",
         "...ooo..."]
steel = (.50, .47, .43)
full = art(ARMOR, {"o": BLACK, "m": steel, "h": mix(steel, BONE, .6), "d": mix(steel, (0, 0, 0), .35)})
empty = art(ARMOR, {"o": DIM, "m": BLACK, "h": BLACK, "d": BLACK})
half = empty.copy(); half[:, :5] = full[:, :5]
put(HUD + "armor_full", full); put(HUD + "armor_empty", empty); put(HUD + "armor_half", half)
AIR = [".........", "..ooooo..", ".o.....o.", ".o.hh..o.", ".o.h...o.", ".o.....o.", ".o.....o.", "..ooooo..", "........."]
put(HUD + "air", art(AIR, {"o": (.42, .56, .60), "h": (.78, .84, .82)}))
put(HUD + "air_bursting", art([".........", "..o...o..", ".o.....o.", ".........", ".........", ".........", ".o.....o.", "..o...o..", "........."], {"o": (.42, .56, .60)}))


# ---------- хотбар ----------
def slot(a, x, y, w, h, alpha=.74):
    rect(a, x, y, w, h, HOLE, alpha, .5)
    rect(a, x, y, w, 1, (.010, .008, .010), min(1, alpha + .2))
    rect(a, x, y, 1, h, (.010, .008, .010), min(1, alpha + .2))


a = np.zeros((22, 182, 4))
rect(a, 0, 0, 182, 22, DARK, .86, .5)
frame(a, 0, 0, 182, 22, tuple(c * .62 for c in DIM), .95)
for i in range(9):
    slot(a, 3 + i * 20, 3, 16, 16)
a[-1, 2:-2][g.random(178) < .20, 3] = 0                                      # рваный низ, как у кнопок
put(HUD + "hotbar", a)
a = np.zeros((23, 24, 4))
frame(a, 0, 0, 24, 23, (.02, .015, .015), .9)
frame(a, 1, 1, 22, 21, BONE)
a[1:22, 1:23, :3] *= .84 + .22 * g.random((21, 22, 1))
rect(a, 2, 20, 20, 2, mix(BONE, DIM, .35), 1, .3)                             # тяжёлый низ: видно боковым зрением
put(HUD + "hotbar_selection", a)
for side, x0 in (("left", 0), ("right", 7)):
    a = np.zeros((24, 29, 4))
    rect(a, x0, 1, 22, 22, DARK, .86, .5)
    frame(a, x0, 1, 22, 22, tuple(c * .62 for c in DIM), .95)
    slot(a, x0 + 3, 4, 16, 16)
    put(HUD + "hotbar_offhand_" + side, a)


# ---------- полосы ----------
def bar(fill, back):
    a = np.zeros((5, 182, 4))
    rect(a, 0, 1, 182, 3, back, .85)
    if fill:
        rect(a, 0, 1, 182, 3, fill, 1, .35)
        a[1, :, :3] = np.clip(a[1, :, :3] * 1.35, 0, 1)
    for x in range(18, 182, 18):                                             # зарубки, как дни на стене
        rect(a, x, 0 if x % 90 == 0 else 1, 1, 5 if x % 90 == 0 else 3, (.02, .016, .016), .95)
    return a


put(HUD + "experience_bar_background", bar(None, (.10, .084, .078)))
put(HUD + "experience_bar_progress", bar(mix(BONE, DIM, .30), DARK))
put(HUD + "jump_bar_background", bar(None, (.07, .058, .055)))
put(HUD + "jump_bar_progress", bar((.48, .15, .11), DARK))
put(HUD + "jump_bar_cooldown", bar((.20, .18, .17), DARK))
# прицел: точка с четырьмя короткими засечками, рисуется инверсией цвета
a = np.zeros((15, 15, 4))
for x, y, w, h in ((7, 7, 1, 1), (7, 4, 1, 1), (7, 10, 1, 1), (4, 7, 1, 1), (10, 7, 1, 1)):
    rect(a, x, y, w, h, (.86, .82, .74))
put(HUD + "crosshair", a)


# ---------- окна ----------
def window(h):
    a = np.zeros((256, 256, 4))
    rect(a, 0, 0, 176, h, (.092, .076, .072), .97, .22)
    frame(a, 0, 0, 176, h, (.015, .012, .013))
    frame(a, 1, 1, 174, h - 2, DIM)
    rect(a, 1, 1, 3, h - 2, mix(BONE, DIM, .45), 1, .3)                       # костяная кромка слева
    return a


def cell(a, x, y, s=16):
    o = (s - 16) // 2
    rect(a, x - 1 - o, y - 1 - o, s + 2, s + 2, EDGE)
    rect(a, x - o, y - o, s, s, HOLE, 1, .35)
    rect(a, x - o, y - o, s, 1, (.008, .006, .008)); rect(a, x - o, y - o, 1, s, (.008, .006, .008))


def grid(a, x, y, w, h):
    for j in range(h):
        for i in range(w):
            cell(a, x + i * 18, y + j * 18)


def bag(a, y):
    grid(a, 8, y, 9, 3)
    grid(a, 8, y + 58, 9, 1)


def arrow(a, x, y, w, h, rgb=DIM):
    m, head = h // 2, h // 2 + 1
    rect(a, x, y + m - 1, w - head, 3, rgb)
    for i in range(head):
        n = head - 1 - i
        rect(a, x + w - head + i, y + m - n, 1, 2 * n + 1, rgb)


a = window(166)
grid(a, 8, 8, 1, 4); cell(a, 77, 62)
rect(a, 25, 7, 51, 72, EDGE); rect(a, 26, 8, 49, 70, (.012, .010, .012), 1, .5)
grid(a, 98, 18, 2, 2); arrow(a, 135, 29, 16, 13); cell(a, 154, 28)
bag(a, 84); put("container/inventory", a)
a = window(222); grid(a, 8, 18, 9, 6); bag(a, 140); put("container/generic_54", a)
a = window(166); grid(a, 30, 17, 3, 3); arrow(a, 90, 35, 22, 15); cell(a, 124, 35, 24); bag(a, 84); put("container/crafting_table", a)
FLAME = ["......f.......", "......ff......", "..f...fff.....", "..f..ffff...f.", ".ff..fffff..f.", ".fff.fffff.ff.", ".ffffffffffff.", ".ffffffffffff.", "..fffffffffff.", "..ffffffffff..", "...ffffffff...", "....ffffff...."]
for name in ("furnace", "blast_furnace", "smoker"):
    a = window(166)
    cell(a, 56, 17); cell(a, 56, 53); cell(a, 116, 35, 24)
    arrow(a, 80, 35, 22, 15)
    f = art(FLAME, {"f": EDGE}); on = f[..., 3] > 0
    a[37:37 + f.shape[0], 57:57 + f.shape[1]][on] = f[on]
    bag(a, 84); put("container/" + name, a)

# ---------- потухший факел ----------
a = np.zeros((16, 16, 4))
wood = [(.36, .27, .17), (.27, .20, .125)]
for y in range(6, 16):
    for x in (7, 8):
        c = np.array(wood[x - 7]) * (.85 + .3 * g.random())
        if y < 9:
            c = np.array(((.055, .050, .050), (.095, .085, .080), (.16, .12, .09))[y - 6]) * (.8 + .5 * g.random())
        a[y, x] = (*c, 1)
write(os.path.join(ROOT, "slavikihorror/textures/block/unlit_torch.png"), a)
print("HUD DONE")
