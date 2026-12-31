"""Снаряжение: текстуры, JSON-модели из кубиков, картинки экранов. Палитра та же, что у интерфейса.
blender -b --python blender/gear_art.py"""
import bpy, json, numpy as np, os

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources/assets/slaviki_gear")
g = np.random.default_rng(47)
INK, COAL, PLASTIC, STEEL, BONE = (.045, .040, .042), (.105, .100, .100), (.185, .180, .172), (.42, .40, .37), (.80, .72, .59)
RED, GREEN, LEATHER, COPPER = (.80, .16, .10), (.38, .50, .34), (.30, .185, .11), (.62, .36, .22)
MARKS = {"red": (.85, .31, .23), "yellow": (.90, .72, .25), "blue": (.37, .71, .85), "white": (.93, .90, .83)}


# ---------- рисование ----------
def write(path, a):
    path = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    h, w = a.shape[:2]
    im = bpy.data.images.new("t", w, h, alpha=True)
    im.pixels.foreach_set(np.flipud(np.clip(a, 0, 1)).astype(np.float32).ravel())
    im.filepath_raw, im.file_format = path, "PNG"
    im.save()
    bpy.data.images.remove(im)


def mix(a, b, t):
    return tuple(x + (y - x) * t for x, y in zip(a, b))


def fill(a, x, y, w, h, rgb, tones=.10):
    """Плоский цвет в три тона: шум есть, градиента нет"""
    t = 1 + tones * (g.choice([-1, 0, 0, 0, 1], (h, w, 1)))
    a[y:y + h, x:x + w, :3] = np.array(rgb) * t
    a[y:y + h, x:x + w, 3] = 1


def panel(a, x, y, w, h, rgb, tones=.10):
    """Деталь: тёмный край, светлая кромка сверху"""
    fill(a, x, y, w, h, rgb, tones)
    dark, light = mix(rgb, INK, .60), mix(rgb, BONE, .22)
    fill(a, x, y, w, 1, light, .06)
    for r in ((x, y + h - 1, w, 1), (x, y, 1, h), (x + w - 1, y, 1, h)):
        fill(a, *r, dark, .06)


def dots(a, rgb, *points):
    for x, y in points:
        a[y, x] = (*rgb, 1)


def art(a, x0, y0, rows, colors):
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c in colors:
                a[y0 + y, x0 + x] = (*colors[c], 1)


LENS = [".oooo.", "ommmmo", "omddho", "omdddo", "ommddo", ".oooo."]
LENS_C = {"o": INK, "m": (.16, .20, .23), "d": (.075, .095, .115), "h": (.62, .72, .74)}

# ---------- текстуры предметов ----------
cam = np.zeros((32, 32, 4))
panel(cam, 0, 0, 14, 9, PLASTIC)                       # бок: решётка, наклейка
for x in (2, 4, 6):
    fill(cam, x, 3, 1, 4, INK, 0)
fill(cam, 9, 2, 3, 2, mix(BONE, PLASTIC, .35)); dots(cam, INK, (9, 3), (11, 2))
panel(cam, 14, 0, 10, 14, mix(PLASTIC, INK, .15))        # верх
fill(cam, 17, 4, 4, 6, COAL); dots(cam, STEEL, (15, 1), (22, 1), (15, 12), (22, 12))
panel(cam, 0, 9, 10, 9, mix(PLASTIC, INK, .25))          # перед
panel(cam, 0, 18, 10, 9, mix(PLASTIC, INK, .10))         # зад: экранчик и кнопки
fill(cam, 2, 20, 4, 3, (.16, .22, .16)); dots(cam, (.45, .60, .40), (2, 20), (3, 21)); dots(cam, STEEL, (7, 20), (7, 22)); dots(cam, RED, (7, 24))
panel(cam, 24, 0, 6, 6, COAL)                            # тубус
fill(cam, 24, 3, 6, 1, STEEL)
fill(cam, 24, 6, 6, 6, INK, 0); art(cam, 24, 6, LENS, LENS_C)
fill(cam, 24, 12, 4, 4, (.26, .055, .045), .15)          # лампа не горит
fill(cam, 10, 18, 6, 6, INK); fill(cam, 11, 19, 4, 4, COAL)
fill(cam, 30, 0, 2, 32, STEEL, .12)                       # ноги
for y in (9, 10, 20):
    fill(cam, 30, y, 2, 1, INK, 0)
fill(cam, 16, 24, 14, 8, COAL)
write("textures/block/camera.png", cam)

mark = np.zeros((32, 32, 4))
panel(mark, 0, 0, 10, 10, PLASTIC)                        # подошва сверху
dots(mark, STEEL, (1, 1), (8, 1), (1, 8), (8, 8))
panel(mark, 0, 10, 10, 4, PLASTIC)                        # подошва сбоку: полоса как на технике
for x in range(1, 9):
    dots(mark, (.78, .58, .18) if x // 2 % 2 else INK, (x, 11), (x, 12))
panel(mark, 10, 0, 6, 8, mix(PLASTIC, BONE, .10))          # корпус
fill(mark, 11, 3, 4, 2, INK, 0); dots(mark, (.45, .60, .40), (12, 3), (13, 4))
fill(mark, 30, 0, 2, 20, STEEL)
for i, rgb in enumerate(MARKS.values()):                    # колпак по цветам, без света
    panel(mark, i * 4, 16, 4, 4, mix(rgb, INK, .42))
    fill(mark, 16 + i * 2, 0, 2, 8, mix(rgb, INK, .15))
write("textures/block/marker.png", mark)
lamp = np.zeros((16, 16, 4))
fill(lamp, 0, 0, 16, 16, (1, 1, 1), .04)
write("textures/block/lamp.png", lamp)

sens = np.zeros((32, 32, 4))
panel(sens, 0, 0, 12, 14, mix(PLASTIC, BONE, .08))          # лицо: решётка и лампа
for y in (7, 9, 11):
    fill(sens, 3, y, 6, 1, INK, 0)
fill(sens, 4, 2, 4, 3, INK, 0)
panel(sens, 12, 0, 5, 14, mix(PLASTIC, INK, .20))
fill(sens, 18, 0, 4, 4, (.26, .055, .045), .15)              # лампа не горит
fill(sens, 22, 0, 4, 4, (1, .20, .11), .05)                  # горит
write("textures/block/sensor.png", sens)

tab = np.zeros((32, 32, 4))
panel(tab, 0, 0, 26, 18, PLASTIC)
fill(tab, 3, 2, 20, 13, (.085, .115, .080), .12)            # экран: рельеф линиями
for y in range(13):
    for x in range(20):
        h = 3.1 * np.sin(x * .33 + 1) + 2.6 * np.cos(y * .47) + 1.7 * np.sin((x + y) * .21)
        n = 3.1 * np.sin((x + 1) * .33 + 1) + 2.6 * np.cos(y * .47) + 1.7 * np.sin((x + 1 + y) * .21)
        s = 3.1 * np.sin(x * .33 + 1) + 2.6 * np.cos((y + 1) * .47) + 1.7 * np.sin((x + y + 1) * .21)
        base = mix((.10, .14, .095), (.33, .42, .28), np.clip(round((h + 6) / 12 * 4) / 4, 0, 1))
        tab[y + 2, x + 3, :3] = mix(base, (.60, .72, .50), .55) if int(h // 2) != int(n // 2) or int(h // 2) != int(s // 2) else base
dots(tab, MARKS["red"], (9, 6), (10, 6), (9, 7), (10, 7)); dots(tab, MARKS["yellow"], (17, 10))
for x in (6, 12, 18):
    fill(tab, x, 16, 3, 1, COAL)
dots(tab, (.55, .75, .45), (24, 3))
panel(tab, 0, 18, 26, 14, mix(PLASTIC, INK, .25))
for y in (22, 24, 26):
    fill(tab, 4, y, 9, 1, INK, 0)
fill(tab, 17, 21, 6, 4, mix(BONE, PLASTIC, .45)); dots(tab, INK, (18, 22), (19, 22), (21, 23), (20, 23))
panel(tab, 26, 0, 6, 32, COAL)
write("textures/item/tablet.png", tab)

head = np.zeros((32, 32, 4))
panel(head, 0, 0, 19, 10, PLASTIC)                          # бок: окошко кассеты
fill(head, 3, 2, 9, 5, INK, 0); fill(head, 4, 3, 7, 3, (.10, .10, .11)); dots(head, STEEL, (5, 4), (9, 4)); dots(head, BONE, (14, 2), (15, 2), (16, 2)); dots(head, RED, (14, 6))
panel(head, 19, 0, 8, 19, mix(PLASTIC, INK, .15))
fill(head, 21, 3, 4, 5, COAL); dots(head, STEEL, (22, 11), (22, 13), (22, 15))
panel(head, 0, 10, 8, 10, mix(PLASTIC, INK, .25))
panel(head, 8, 10, 8, 10, mix(PLASTIC, INK, .10)); fill(head, 10, 12, 4, 4, INK, 0); dots(head, (.45, .60, .40), (11, 13))
panel(head, 0, 20, 7, 6, COAL); fill(head, 0, 22, 7, 1, STEEL)
fill(head, 7, 20, 6, 6, INK, 0); art(head, 7, 20, LENS, LENS_C)
fill(head, 0, 28, 28, 4, LEATHER, .14); fill(head, 0, 28, 28, 1, mix(LEATHER, INK, .45)); fill(head, 0, 31, 28, 1, mix(LEATHER, INK, .55))
for x in range(2, 28, 4):
    dots(head, mix(LEATHER, BONE, .45), (x, 29))
fill(head, 16, 20, 4, 6, STEEL); fill(head, 17, 21, 2, 4, INK, 0)
fill(head, 28, 0, 4, 4, (.26, .055, .045), .15)
write("textures/item/headcam.png", head)

tape = np.zeros((32, 32, 4))
panel(tape, 0, 0, 24, 15, COAL)                              # лицо: наклейка и два окошка
fill(tape, 3, 2, 18, 5, BONE, .05); fill(tape, 3, 2, 18, 1, (.62, .20, .14), .05)
for x in (5, 6, 8, 9, 10, 12, 14, 15, 16, 17):
    dots(tape, mix(BONE, INK, .70), (x, 4))
fill(tape, 5, 9, 5, 4, INK, 0); fill(tape, 14, 9, 5, 4, INK, 0)
for x in (6, 15):
    fill(tape, x, 10, 3, 2, (.30, .20, .14)); dots(tape, BONE, (x + 1, 10))
panel(tape, 0, 15, 24, 4, mix(COAL, INK, .25))
panel(tape, 0, 19, 24, 13, mix(COAL, INK, .15))
for x in (5, 15):
    fill(tape, x, 23, 4, 4, INK, 0); fill(tape, x + 1, 24, 2, 2, STEEL)
write("textures/item/tape.png", tape)

bat = np.zeros((16, 16, 4))
art(bat, 0, 0, ["................", "................", "..........oo....", ".........osso...", "........occcso..", ".......occcccso.",
                "......obbccccdo.", ".....obbbbccdo..", "....obbybbbdo...", "...obbyybbdo....", "..obbbybbdo.....", "..osbbbbdo......", "...ossbdo.......", "....osdo........", ".....oo.........", "................"],
    {"o": INK, "s": STEEL, "c": COPPER, "d": mix(COAL, INK, .4), "b": PLASTIC, "y": (.86, .66, .22)})
write("textures/item/battery.png", bat)
man = np.zeros((16, 16, 4))
art(man, 0, 0, ["................", "...ooooooooo....", "..obrrrrrrrdo...", "..obrwwwwwrdpo..", "..obrwkkkwrdpo..", "..obrwkgkwrdpo..", "..obrwkkkwrdpo..", "..obrwwwwwrdpo..",
                "..obrrrrrrrdpo..", "..obrlllllrdpo..", "..obrrrrrrrdpo..", "..obrlllrrrdpo..", "..obrrrrrrrdpo..", "...ooooooooopo..", "....oppppppppo..", ".....ooooooooo.."],
    {"o": INK, "b": mix(GREEN, INK, .65), "r": mix(GREEN, INK, .42), "d": mix(GREEN, INK, .60), "w": BONE, "k": COAL, "g": MARKS["red"], "l": mix(BONE, GREEN, .35), "p": mix(BONE, INK, .12)})
write("textures/item/manual.png", man)


# ---------- модели ----------
def box(lo, hi, faces, rot=None, glow=False):
    """faces: сторона -> (x, y, w, h) в пикселях листа 32x32; all - для остальных сторон"""
    e = {"from": list(lo), "to": list(hi), "faces": {}}
    for side in ("north", "east", "south", "west", "up", "down"):
        r = faces.get(side, faces.get("all"))
        if r is None:
            continue
        f = {"uv": [r[0] / 2, r[1] / 2, (r[0] + r[2]) / 2, (r[1] + r[3]) / 2], "texture": "#t"}
        if glow is not False:
            f["tintindex"] = glow
        e["faces"][side] = f
    if rot:
        e["rotation"] = {"origin": rot[0], "axis": rot[1], "angle": rot[2]}
    return e


def model(path, texture, elements, display=None, **extra):
    m = {**extra, "textures": {"t": texture, "particle": texture}, "elements": elements}
    if display:
        m["display"] = {k: {"rotation": v[0], "translation": v[1], "scale": [v[2]] * 3} for k, v in display.items()}
    save(f"models/{path}.json", m)


def save(path, data):
    path = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent="\t")
        f.write("\n")


LEG = {"all": (30, 0, 2, 21), "up": (30, 0, 2, 2), "down": (30, 9, 2, 2)}
legs = [
    box((6.5, 9.4, 6.5), (9.5, 10.4, 9.5), {"all": (16, 24, 6, 2), "up": (16, 24, 6, 6), "down": (16, 24, 6, 6)}),
    box((7.4, 5.5, 7.4), (8.6, 9.4, 8.6), LEG),
    box((7.5, -.7, 7), (8.5, 9.9, 8), LEG, ([8, 9.9, 7.5], "z", 22.5)),
    box((7.5, -.7, 7), (8.5, 9.9, 8), LEG, ([8, 9.9, 7.5], "z", -22.5)),
    box((7.5, -.7, 8), (8.5, 9.9, 9), LEG, ([8, 9.9, 8.5], "x", -22.5)),
]
SIDE, TOP = (0, 0, 14, 9), (14, 0, 10, 14)
heads = [
    box((5.5, 10.4, 5), (10.5, 14.9, 12), {"west": SIDE, "east": SIDE, "up": TOP, "down": TOP, "north": (0, 9, 10, 9), "south": (0, 18, 10, 9)}),
    box((6.5, 11, 2.6), (9.5, 14, 5), {"all": (24, 0, 6, 6), "north": (24, 6, 6, 6)}),
    box((6.2, 13.9, 3), (9.8, 14.3, 5), {"all": (16, 24, 8, 4)}),                     # козырёк
    box((10.5, 11.8, 8.5), (11.7, 14, 12.4), {"all": (16, 24, 8, 4), "south": (10, 18, 6, 6)}),
    box((6.6, 14.9, 7), (9.4, 15.7, 10.5), {"all": (16, 24, 7, 2), "up": (16, 24, 7, 7)}),
    box((9.2, 14.9, 5.2), (10.2, 15.9, 6.2), {"all": (24, 12, 4, 4)}),                # лампа
]
HANDS = {"thirdperson_righthand": ([75, 45, 0], [0, 2.5, 0], .5), "thirdperson_lefthand": ([75, 45, 0], [0, 2.5, 0], .5),
         "firstperson_righthand": ([0, 200, 0], [0, 2, 0], .5), "firstperson_lefthand": ([0, 200, 0], [0, 2, 0], .5),
         "ground": ([0, 0, 0], [0, 3, 0], .45), "fixed": ([0, 180, 0], [0, 0, 0], .9)}
model("block/camera", "slaviki_gear:block/camera", legs, ambientocclusion=False)
model("block/camera_head", "slaviki_gear:block/camera", heads, ambientocclusion=False)
model("block/camera_lamp", "slaviki_gear:block/lamp", [box((9.15, 14.95, 5.15), (10.25, 15.95, 6.25), {"all": (0, 0, 4, 4)}, glow=0)], ambientocclusion=False)
model("item/camera", "slaviki_gear:block/camera", legs + heads, {**HANDS, "gui": ([22, 40, 0], [0, 0, 0], .86)}, gui_light="side")

marks = [
    box((5.5, 0, 5.5), (10.5, 2, 10.5), {"all": (0, 10, 10, 4), "up": (0, 0, 10, 10), "down": (0, 0, 10, 10)}),
    box((6.5, 2, 6.5), (9.5, 6, 9.5), {"all": (10, 0, 6, 8), "up": (10, 5, 6, 3)}),
    box((9.6, 2, 9.6), (10.1, 9.5, 10.1), {"all": (30, 0, 1, 15)}),
]
for i, name in enumerate(MARKS):
    cap = [box((7, 6, 7), (9, 8, 9), {"all": (i * 4, 16, 4, 4)}), box((6.4, 4.8, 6.4), (9.6, 5.4, 9.6), {"all": (16 + i * 2, 0, 2, 1)})]
    model(f"block/marker_{name}", "slaviki_gear:block/marker", marks + cap, ambientocclusion=False)
model("block/marker_lamp", "slaviki_gear:block/lamp", [box((6.9, 6, 6.9), (9.1, 8.1, 9.1), {"all": (0, 0, 4, 4)}, glow=0)], ambientocclusion=False)
model("item/marker", "slaviki_gear:block/marker", marks + [box((7, 6, 7), (9, 8, 9), {"all": (0, 16, 4, 4)}), box((6.4, 4.8, 6.4), (9.6, 5.4, 9.6), {"all": (16, 0, 2, 1)})],
      {**{k: (r, [t[0], t[1] + 2, t[2]], s * 1.4) for k, (r, t, s) in HANDS.items()}, "gui": ([25, 40, 0], [0, 4.5, 0], 1.45)}, gui_light="side")

for name, at in (("sensor", 18), ("sensor_lit", 22)):
    model(f"block/{name}", "slaviki_gear:block/sensor", [
        box((5, 5, 13.8), (11, 12, 16), {"north": (0, 0, 12, 14), "all": (12, 0, 5, 14)}),
        box((7, 9.5, 13), (9, 11, 13.8), {"all": (at, 0, 4, 4)}),
        box((7.6, 12, 14.6), (8.4, 15.5, 15.4), {"all": (12, 0, 2, 10)})], ambientocclusion=False)
save("models/item/sensor.json", {"parent": "slaviki_gear:block/sensor", "gui_light": "side", "display": {
    "gui": {"rotation": [18, 28, 0], "translation": [3, -2, 0], "scale": [1.3] * 3}, "ground": {"translation": [0, 3, -3], "scale": [.6] * 3},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, -1, -6], "scale": [1] * 3},
    **{h: {"rotation": [0, 200, 0], "translation": [0, 3, -4], "scale": [.6] * 3} for h in ("thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand")}}})
save("blockstates/sensor.json", {"variants": {f"blinks={b},facing={f}": {"model": "slaviki_gear:block/sensor" + ("_lit" if b % 2 else ""), "y": r}
     for b in range(6) for f, r in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
EDGE = (26, 0, 6, 26)
RIM = (27, 1, 3, 3)
tablet = [box((1.5, 3.5, 7.4), (14.5, 12.5, 8.6), {"south": (0, 0, 26, 18), "north": (0, 18, 26, 14), "all": EDGE}),
          box((3, 5, 8.6), (13, 11.5, 8.65), {"south": (3, 2, 20, 13)}, glow=99),         # экран светится, см. GlowModel
          box((12, 12.5, 7.7), (12.8, 14.2, 8.3), {"all": (27, 1, 2, 4)})]
for x in (1.1, 13.1):                                                                       # резиновые углы
    for y in (3.1, 11.1):
        tablet.append(box((x, y, 7.1), (x + 1.8, y + 1.8, 8.9), {"all": RIM}))
model("item/tablet", "slaviki_gear:item/tablet", tablet, {
    "thirdperson_righthand": ([70, 0, 0], [0, 3, 1.5], .6), "thirdperson_lefthand": ([70, 0, 0], [0, 3, 1.5], .6),
    "firstperson_righthand": ([-12, -8, 2], [-1.5, 3.4, -1], .74), "firstperson_lefthand": ([-12, -8, 2], [-1.5, 3.4, -1], .74),
    "ground": ([90, 0, 0], [0, 2, 0], .55), "gui": ([12, -20, 0], [0, 0, 0], 1.12), "fixed": ([0, 0, 0], [0, 0, 0], 1.1)}, gui_light="front")

STRAP = (0, 28, 28, 4)
headcam = [
    box((1.1, 9.3, 1.1), (14.9, 11.3, 1.6), {"all": STRAP}), box((1.1, 9.3, 14.4), (14.9, 11.3, 14.9), {"all": STRAP}),
    box((1.1, 9.3, 1.1), (1.6, 11.3, 14.9), {"all": STRAP}), box((14.4, 9.3, 1.1), (14.9, 11.3, 14.9), {"all": STRAP}),
    box((7, 11.3, 1.1), (9, 14.9, 1.6), {"all": (0, 28, 4, 4)}), box((7, 11.3, 14.4), (9, 14.9, 14.9), {"all": (0, 28, 4, 4)}),
    box((7, 14.4, 1.1), (9, 14.9, 14.9), {"all": (0, 28, 4, 4), "up": (0, 28, 4, 4)}),
    box((6.4, 9, .8), (9.6, 11.6, 1.2), {"all": (16, 20, 4, 6)}),                                # пряжка на лбу
    box((14.9, 7.6, 3.2), (18.9, 12.6, 12.7), {"east": SIDE and (0, 0, 19, 10), "west": (0, 0, 19, 10), "up": (19, 0, 8, 19), "down": (19, 0, 8, 19), "north": (0, 10, 8, 10), "south": (8, 10, 8, 10)}),
    box((15.4, 8.6, -.4), (18.4, 11.6, 3.2), {"all": (0, 20, 7, 6), "north": (7, 20, 6, 6)}),
    box((15.1, 12.6, 5), (15.9, 13.4, 5.8), {"all": (28, 0, 4, 4)}),
]
model("item/headcam", "slaviki_gear:item/headcam", headcam, {
    "head": ([0, 0, 0], [0, 0, 0], 1), "gui": ([20, -38, 0], [-1.2, -1.5, 0], .72), "ground": ([0, 0, 0], [0, 2, 0], .5), "fixed": ([0, -60, 0], [0, -2, 0], .8),
    "thirdperson_righthand": ([0, 0, 0], [0, 1, 1], .5), "thirdperson_lefthand": ([0, 0, 0], [0, 1, 1], .5),
    "firstperson_righthand": ([0, 200, 0], [1, 1, 0], .5), "firstperson_lefthand": ([0, 200, 0], [1, 1, 0], .5)}, gui_light="side")

model("item/tape", "slaviki_gear:item/tape", [box((2, 4, 7), (14, 11.5, 9), {"south": (0, 0, 24, 15), "north": (0, 19, 24, 13), "all": (0, 15, 24, 4)})], {
    "thirdperson_righthand": ([70, 0, 0], [0, 3, 1], .5), "thirdperson_lefthand": ([70, 0, 0], [0, 3, 1], .5),
    "firstperson_righthand": ([0, -15, 0], [0, 3, 0], .6), "firstperson_lefthand": ([0, -15, 0], [0, 3, 0], .6),
    "ground": ([90, 0, 0], [0, 2, 0], .5), "gui": ([18, -24, 0], [0, .4, 0], 1.12), "fixed": ([0, 0, 0], [0, 0, 0], 1)}, gui_light="front")
# объёмную модели battery и manual собирает tools/items/art.py
save("blockstates/camera.json", {"variants": {"": {"model": "slaviki_gear:block/camera"}}})
save("blockstates/marker.json", {"variants": {f"color={n}": {"model": f"slaviki_gear:block/marker_{n}"} for n in MARKS}})


# ---------- экраны ----------
def shell(w, h, b, rgb):
    """Корпус с дыркой под экран, режется на девять частей: углы целые, стороны повторяются"""
    a = np.zeros((h, w, 4))
    fill(a, 0, 0, w, h, rgb, .07)
    fill(a, 0, 0, w, 1, mix(rgb, BONE, .30)); fill(a, 0, 1, w, 1, mix(rgb, BONE, .12)); fill(a, 0, h - 2, w, 2, mix(rgb, INK, .65))
    fill(a, 0, 0, 1, h, mix(rgb, INK, .5)); fill(a, w - 1, 0, 1, h, mix(rgb, INK, .6))
    fill(a, b - 3, b - 3, w - 2 * b + 6, h - 2 * b + 6, mix(rgb, INK, .55), .05)
    fill(a, b - 1, b - 1, w - 2 * b + 2, h - 2 * b + 2, INK, 0)
    fill(a, b - 3, h - b + 2, w - 2 * b + 6, 1, mix(rgb, BONE, .18))
    a[b:h - b, b:w - b] = 0
    return a


def cut(a, n):
    """Скруглить углы ступеньками"""
    h, w = a.shape[:2]
    for y in range(n):
        k = n - int(round((n * n - (n - y - .5) ** 2) ** .5))
        for yy in (y, h - 1 - y):
            a[yy, :k] = 0; a[yy, w - k:] = 0


frame = shell(96, 96, 16, (.155, .150, .143))
for x, y in ((5, 5), (88, 5), (5, 88), (88, 88)):                         # винты
    fill(frame, x - 1, y - 1, 4, 4, INK, 0); fill(frame, x, y, 2, 2, STEEL); dots(frame, INK, (x, y))
for _ in range(14):                                                        # царапины только в углах: стороны повторяются
    x, y = g.choice([g.integers(2, 11), g.integers(82, 90)]), g.choice([g.integers(3, 11), g.integers(84, 92)])
    fill(frame, x, y, int(g.integers(2, 5)), 1, (.25, .24, .225), 0)
cut(frame, 6)
write("textures/gui/tablet.png", frame)

noise = np.ones((128, 128, 4)); noise[..., :3] = g.random((128, 128, 1)); noise[..., 3] = 1
write("textures/gui/noise.png", noise)

W, H = 320, 200                                                              # телевизор целиком, экран 232x150 в (18, 20)
tv = np.zeros((H, W, 4))
WOOD = (.215, .130, .080)
body = (4, 4, 312, 184)
fill(tv, *body, WOOD, .08)
for y in range(body[1], body[1] + body[3]):                                  # волокна дерева
    if g.random() < .45:
        x = int(g.integers(4, 200)); fill(tv, x, y, int(g.integers(30, 112)), 1, mix(WOOD, INK, .22 + .2 * g.random()), .04)
fill(tv, 4, 4, 312, 2, mix(WOOD, BONE, .25)); fill(tv, 4, 185, 312, 3, mix(WOOD, INK, .7)); fill(tv, 4, 4, 2, 184, mix(WOOD, INK, .5)); fill(tv, 314, 4, 2, 184, mix(WOOD, INK, .6))
for x in (30, 266):                                                          # ножки
    fill(tv, x, 188, 24, 6, mix(WOOD, INK, .55)); fill(tv, x, 193, 24, 1, INK, 0)
fill(tv, 11, 13, 246, 164, COAL, .06); fill(tv, 11, 13, 246, 1, mix(COAL, BONE, .25)); fill(tv, 11, 176, 246, 1, INK, 0)
fill(tv, 15, 17, 238, 156, INK, 0)
yy, xx = np.mgrid[0:150, 0:232]                                               # выпуклый кинескоп: углы закрыты рамкой
u, v = np.abs((xx + .5) / 116 - 1), np.abs((yy + .5) / 75 - 1)
tv[20:170, 18:250][(u ** 7 + v ** 7) < 1] = 0
fill(tv, 262, 13, 48, 164, (.135, .125, .118), .06); fill(tv, 262, 13, 48, 1, mix(COAL, BONE, .25)); fill(tv, 262, 176, 48, 1, INK, 0)
for cy in (38, 78):                                                          # ручки каналов
    for y in range(-13, 14):
        for x in range(-13, 14):
            r = (x * x + y * y) ** .5
            if r < 13.2:
                c = INK if r > 11.6 else mix(STEEL, INK, .35) if r > 9 else mix(PLASTIC, BONE, .10 if y < 0 else 0)
                tv[cy + y, 286 + x] = (*c, 1)
    fill(tv, 285, cy - 9, 2, 8, BONE, 0)
    for k in range(10):
        t = 2 * np.pi * k / 10
        dots(tv, mix(BONE, INK, .4), (int(286 + 16 * np.sin(t)), int(cy - 16 * np.cos(t))))
for y in range(104, 150, 4):                                                  # решётка динамика
    fill(tv, 268, y, 36, 2, INK, 0)
fill(tv, 270, 158, 10, 6, mix(STEEL, INK, .3)); fill(tv, 270, 163, 10, 1, INK, 0); dots(tv, RED, *((x, y) for x in (297, 298) for y in (160, 161)))
write("textures/gui/tv.png", tv)
print("GEAR ART DONE")
