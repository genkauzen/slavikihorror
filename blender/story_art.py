"""Ресурсы модуля «места и история»: текстуры, модели из кубиков, блокстейты, звуки.
blender -b --factory-startup --python blender/story_art.py"""
import bpy, json, os
import numpy as np

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources")
NS = "slaviki_story"
A = os.path.join(ROOT, "assets", NS)
RNG = np.random.default_rng(1922)


def write(path, data):
    path = os.path.join(A, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False)
        f.write("\n")


def rgb(h):
    return [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]


def save(name, px):
    """px: h x w x 4, строка 0 сверху"""
    path = os.path.join(A, "textures", name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    h, w = px.shape[:2]
    im = bpy.data.images.new(name, w, h, alpha=True)
    im.pixels = px[::-1].astype(np.float32).ravel()
    im.file_format = "PNG"
    im.filepath_raw = path
    im.save()


def noise(colors, weights, w=16, h=16, edge=None):
    px = np.ones((h, w, 4))
    pick = RNG.choice(len(colors), size=(h, w), p=np.array(weights) / sum(weights))
    for i, c in enumerate(colors):
        px[pick == i, :3] = rgb(c)
    if edge:
        px[0, :, :3] = px[:, 0, :3] = rgb(edge[0])
        px[-1, :, :3] = px[:, -1, :3] = rgb(edge[1])
    return px


def sprite(name, palette, rows, folder="item"):
    px = np.zeros((16, 16, 4))
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), (name, [len(r) for r in rows])
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                px[y, x] = [*rgb(palette[c]), 1]
    save(f"{folder}/{name}", px)


# ---------- текстуры блоков ----------
BRASS = ["b08a3e", "9a7433", "c7a352", "7d5c28"]
save("block/brass", noise(BRASS, [5, 4, 2, 1], edge=("d6b768", "5e431c")))
save("block/bakelite", noise(["231c19", "2b2320", "1b1513"], [5, 3, 3], edge=("3d332e", "0f0b0a")))
save("block/enamel", noise(["3c4a3c", "364336", "435243", "2c372d"], [6, 5, 2, 1], edge=("55664f", "20291f")))
save("block/iron", noise(["55524d", "4b4844", "605c56", "3e3b38"], [5, 5, 2, 2], edge=("736e66", "2b2927")))
paper = noise(["cdbd95", "c3b289", "d6c8a3"], [6, 3, 2])
for y in range(1, 16, 3):
    for x in range(2, 14):
        if RNG.random() < .7:
            paper[y, x, :3] = rgb("5a4a36")
save("block/tape", paper)
grille = noise(["5b4a30", "4c3d27"], [1, 1])
grille[::2, ::2, :3] = rgb("7a653f")
grille[1::2, 1::2, :3] = rgb("362b1b")
save("block/grille", grille)
copper = noise(["b4623f", "9c5233", "c9764f"], [5, 4, 2])
copper[::2, :, :3] = copper[::2, :, :3] * .72
save("block/winding", copper)
save("block/porcelain", noise(["cfc9ba", "c3bcab", "dbd6ca"], [6, 3, 3], edge=("e8e4da", "968f80")))


def screen(on):
    """круглый экран: латунный обод, стекло, на живом - развёртка с отметками вышек"""
    px = np.zeros((16, 16, 4))
    c = 7.5
    for y in range(16):
        for x in range(16):
            d = np.hypot(x - c, y - c)
            if d > 5.6:
                continue
            if d > 4.4:
                px[y, x] = [*rgb("c7a352" if y < 7 and x < 9 else "7d5c28" if y > 9 else "9a7433"), 1]
            elif on:
                base = np.array(rgb("1d4a2a")) * (1.25 - d * .12)
                px[y, x] = [*base, 1]
            else:
                px[y, x] = [*rgb("10150f" if (x + y) % 5 else "161d15"), 1]
    if on:
        for x in range(4, 12):
            px[8, x, :3] = rgb("3f9a55") if px[8, x, 3] and np.hypot(x - c, .5) < 4.4 else px[8, x, :3]
        for x, y, h in ((7, 7, "c8ffb0"), (8, 7, "8fe08a"), (5, 6, "9df59a"), (10, 9, "9df59a"), (9, 5, "5fc070"), (6, 10, "2f7a42")):
            px[y, x, :3] = rgb(h)
    else:
        px[5, 5, :3] = rgb("3a4a3c")
        px[5, 6, :3] = rgb("2a362c")
    save("block/screen_on" if on else "block/screen_off", px)


screen(False)
screen(True)


def dial(on):
    px = noise(["e0b25a", "d6a54c"] if on else ["6b5a3a", "5f5033"], [2, 1])
    for x in range(1, 16, 2):
        px[2:4 if x % 4 == 1 else 3, x, :3] = rgb("3a2a14")
    px[0, :, :3] = px[4:, :, :3] = rgb("7a5320" if on else "31281a")
    px[1:4, 9, :3] = rgb("b0301c")
    save("block/dial_on" if on else "block/dial_off", px)


dial(False)
dial(True)


def tube(on):
    px = np.zeros((16, 16, 4))
    for y in range(8):
        for x in range(4):
            h = "8a8f86" if x == 0 else "4c524d" if x == 3 else "666c65"
            if on and 2 <= y <= 5 and x in (1, 2):
                h = "ffb347" if y in (3, 4) else "d8752a"
            px[y, x] = [*rgb(h), 1]
    px[6:8, :4, :3] = rgb("2b2320")
    px[0, 1:3, :3] = rgb("a7aca3")
    save("block/tube_on" if on else "block/tube_off", px)


tube(False)
tube(True)


def gauge(on):
    px = noise(["cfc6ae", "c5bba1"], [2, 1])
    px[0, :6, :3] = px[5, :6, :3] = px[:6, 0, :3] = px[:6, 5, :3] = rgb("7d5c28")
    for x, y in ((1, 2), (2, 1), (3, 1), (4, 2)):
        px[y, x, :3] = rgb("3a2a14")
    for x, y in (((3, 3), (4, 2)) if on else ((2, 3), (1, 4))):
        px[y, x, :3] = rgb("b0301c")
    save("block/gauge_on" if on else "block/gauge_off", px)


gauge(False)
gauge(True)

stone = noise(["48484d", "424247", "4f4f55", "3a3a3f"], [6, 5, 3, 2], edge=("5d5d64", "2a2a2e"))
save("block/tomb_side", stone)
top = noise(["4a4a50", "44444a", "525259"], [6, 4, 3], edge=("5f5f66", "2c2c30"))
for x in range(2, 14):
    top[2, x, :3] = top[13, x, :3] = rgb("313136")
save("block/tomb_top", top)
save("block/tomb_pit", noise(["1c1c1f", "232327", "161618"], [5, 3, 3]))
earth = noise(["3a2a1c", "2e2116", "463424", "241a11", "57452f"], [6, 5, 3, 3, 1])
save("block/earth", earth)
cover = noise(["4b1f1a", "431a16", "552620"], [6, 4, 2], edge=("6a322a", "240d0a"))
cover[6:10, 5:11, :3] = rgb("8a6d3a")
cover[7:9, 6:10, :3] = rgb("4b1f1a")
save("block/ledger", cover)



# ---------- экраны ----------
def field(w, h, cell):
    """мягкие пятна 0..1 без градиентов: потом режутся на ступени палитры"""
    small = RNG.random((h // cell + 3, w // cell + 3))
    y, x = np.mgrid[0:h, 0:w] / cell
    y0, x0 = y.astype(int), x.astype(int)
    fy, fx = y - y0, x - x0
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
    return (small[y0, x0] * (1 - fy) + small[y0 + 1, x0] * fy) * (1 - fx) + (small[y0, x0 + 1] * (1 - fy) + small[y0 + 1, x0 + 1] * fy) * fx


def paper_sheet(w, h, colors, torn=2, dark="7d683f"):
    v = field(w, h, 34) * .6 + field(w, h, 11) * .3 + RNG.random((h, w)) * .16
    y, x = np.mgrid[0:h, 0:w]
    rim = np.minimum(np.minimum(x, w - 1 - x), np.minimum(y, h - 1 - y))
    v = v - np.clip((9 - rim) / 9, 0, 1) * .35
    px = np.ones((h, w, 4))
    steps = np.quantile(v, np.linspace(0, 1, len(colors) + 1)[1:-1])
    px[..., :3] = np.array([rgb(c) for c in colors])[np.digitize(v, steps)]
    if torn:
        ragged = (field(w, h, 5) * (torn + 1.5)).astype(int)
        px[rim < ragged] = 0
        px[(rim == ragged)] = [*rgb(dark), 1]
    return px


def put(canvas, px, x, y):
    h, w = px.shape[:2]
    a = px[..., 3:4]
    canvas[y:y + h, x:x + w] = canvas[y:y + h, x:x + w] * (1 - a) + px * a


OLD_PAPER = ["9c8558", "b39c6c", "c0aa7b", "cbb789", "d3c195"]
canvas = np.zeros((256, 256, 4))
sheet = paper_sheet(186, 230, OLD_PAPER, 3)
for fold in (76, 153):                        # лист был сложен втрое
    sheet[fold, :, :3] = sheet[fold, :, :3] * .8
    sheet[fold + 1, :, :3] = np.minimum(1, sheet[fold + 1, :, :3] * 1.07)
cy, cx = np.mgrid[0:230, 0:186]              # след от кружки
ring = np.abs(np.hypot(cx - 142, cy - 196) - 19 - field(186, 230, 9) * 2)
sheet[(ring < 1.2) & (sheet[..., 3] > 0), :3] = sheet[(ring < 1.2) & (sheet[..., 3] > 0), :3] * .84
put(canvas, sheet, 0, 0)
# сам лист записки и журнал теперь рисует tools/papers; расчёт оставлен, чтобы не сбить случайность у следующих картинок

canvas = np.zeros((256, 512, 4))
put(canvas, noise(["2b3529", "263024", "303b2d"], [5, 4, 2], 300, 196, edge=("475741", "151b14")), 0, 0)
for left in (True, False):
    page = paper_sheet(143, 184, OLD_PAPER, 0)
    for i in range(12):                       # тень у корешка
        col = 142 - i if left else i
        page[:, col, :3] = page[:, col, :3] * (.62 + i * .032)
    for y in range(26, 176, 10):              # графы ведомости
        page[y, 8:135, :3] = page[y, 8:135, :3] * .9
    page[:, 14 if left else 128, :3] = page[:, 14 if left else 128, :3] * [.98, .8, .76]
    put(canvas, page, 7 if left else 150, 6)

def wood_case(w, h):
    """деревянный корпус с латунной кромкой"""
    case = noise(["3a2615", "33210f", "422c19", "2b1b0c"], [5, 4, 2, 2], w, h, edge=("5d3f25", "160d05"))
    for y in range(0, h, 13):
        case[min(h - 1, y + (y // 13) % 3), 2:-2, :3] *= .72
    for t, color in ((3, "9a7433"), (4, "5e431c")):
        case[t, t:w - t, :3] = case[h - 1 - t, t:w - t, :3] = case[t:h - t, t, :3] = case[t:h - t, w - 1 - t, :3] = rgb(color)
    return case


# терминал: тёмное табло постов, лист сообщений, строка ввода
canvas = np.zeros((256, 256, 4))
put(canvas, wood_case(250, 210), 0, 0)
put(canvas, noise(["101811", "131d14", "0d140e"], [5, 3, 3], 234, 66, edge=("0a0705", "4a3a28")), 8, 8)
put(canvas, paper_sheet(234, 104, ["b39c6c", "c3ae7e", "cdb98b", "d6c599"], 0), 8, 80)
put(canvas, noise(["17120f", "1c1613"], [1, 1], 234, 16, edge=("0a0705", "4a3a28")), 8, 188)
save("gui/terminal", canvas)
# рация: слева место под кнопки (их рисует экран), справа лист со списком постов
canvas = np.zeros((256, 256, 4))
put(canvas, wood_case(246, 160), 0, 0)
put(canvas, paper_sheet(116, 142, OLD_PAPER[1:], 0), 122, 9)
save("gui/radio", canvas)

# ---------- предметы: рисунок по точкам ----------
sprite("coil", {"k": "1d1512", "d": "6e3820", "c": "b4623f", "l": "d98a5f", "h": "f0b48a", "i": "4b4844", "g": "77726a", "w": "9c5233"}, [
    "................",
    "..........ki....",
    ".........kgik...",
    "........kiigk...",
    ".......klkkik...",
    "......klclkk....",
    ".....klhcwlk....",
    "....klccwdck....",
    "...klhcwdlck....",
    "..kilccwlcdk....",
    "..kgkcwdcdk..kk.",
    "...kikwcdk..kck.",
    "...kgikdk..kck..",
    "....kkigkkkck...",
    "......kk.kkk....",
    "................"])
sprite("lamp", {"k": "1a1614", "g": "8f968c", "h": "d5dbcf", "s": "5d645c", "o": "c9702c", "y": "ffbe58", "b": "2b2320", "n": "40352f", "m": "b08a3e", "p": "77726a"}, [
    ".......kk.......",
    "......khgk......",
    ".....khggsk.....",
    "....khgggssk....",
    "....khgyggsk....",
    "....kgoyogsk....",
    "....kgyoygsk....",
    "....kgoyogsk....",
    "....kggpgssk....",
    "....kggpgssk....",
    "....kbnnnbbk....",
    "....kmmmmmmk....",
    "....kbnnnbbk....",
    ".....kpkkpk.....",
    ".....kp..pk.....",
    "................"])
sprite("fuse", {"k": "1d1a17", "w": "cfc9ba", "h": "eeeae0", "s": "968f80", "m": "b08a3e", "d": "7d5c28", "l": "d6b768", "r": "b0301c"}, [
    "................",
    "............kk..",
    "...........klmk.",
    "..........klmdk.",
    ".........khmdk..",
    "........khwsk...",
    ".......khwsk....",
    "......khrsk.....",
    ".....khrsk......",
    "....khwsk.......",
    "...khwsk........",
    "..klmsk.........",
    ".klmdk..........",
    ".kmdk...........",
    "..kk............",
    "................"])
sprite("memo", {"k": "3a2c1c", "p": "d3c8a6", "h": "e9dfc2", "s": "a8956b", "i": "4a5a4a", "r": "9a2a1c", "m": "b08a3e"}, [
    "................",
    ".....kkmmkk.....",
    "..kkkkkmmkkkkk..",
    "..khhhhhhhhhpk..",
    "..khrrrrrrhhpk..",
    "..khhhhhhhhhpk..",
    "..khiiiiiiihpk..",
    "..khhhhhhhhhpk..",
    "..khiiiiihhhpk..",
    "..khhhhhhhhhpk..",
    "..khiiiiiiihpk..",
    "..khhhhhhhhhpk..",
    "..khiiiihhhppk..",
    "..kppppppppssk..",
    "..kkkkkkkkkkkk..",
    "................"])
sprite("note", {"k": "3a2c1c", "p": "cdbd95", "h": "e2d5b2", "s": "a8956b", "i": "5a4a36", "f": "8b7850"}, [
    "................",
    "...kkkkkkkk.....",
    "..khhhhhhpskk...",
    "..khiiiihpsfk...",
    "..khhhhhhpkkkk..",
    "..khiiiiiihpsk..",
    "..kphhhhhhhpsk..",
    "..kpiiihiiipsk..",
    "..kssssssssssk..",
    "..khhhhhhhhpsk..",
    "..khiiiiihhpsk..",
    "..khhhhhhhppsk..",
    "..kpiiihhppsk...",
    "..kpppppsssk....",
    "...kkkkkkkk.....",
    "................"])
sprite("journal", {"k": "17120e", "g": "33402f", "l": "475741", "d": "232d21", "p": "cdbd95", "s": "a8956b", "b": "b08a3e", "e": "7d5c28", "r": "5a4a36"}, [
    "................",
    "...kkkkkkkkkk...",
    "..kdlllllllllk..",
    "..kdlggggggglk..",
    "..kdlgbbbbbglk..",
    "..kdlgeeeeeglk..",
    "..kdlggggggglk..",
    "..krrrrrrrrrrk..",
    "..kdlggggggglk..",
    "..kdlggggggglk..",
    "..kdlggggggglk..",
    "..kdlllllllllk..",
    "..kdppppppppsk..",
    "..kksssssssskk..",
    "...kkkkkkkkkk...",
    "................"])
sprite("ledger", {"k": "160907", "g": "4b1f1a", "l": "6a322a", "d": "2f110e", "p": "cdbd95", "s": "9a875e", "b": "c7a352", "e": "7d5c28"}, [
    "................",
    "..kkkkkkkkkkkk..",
    ".kebllllllllbek.",
    ".kdlggggggggglk.",
    ".kdlgbbbbbbgglk.",
    ".kdlgbggggbgglk.",
    ".kdlgbgbbgbgglk.",
    ".kdlgbggggbgglk.",
    ".kdlgbbbbbbgbbk.",
    ".kdlggggggggebk.",
    ".kdlggggggggbbk.",
    ".kebllllllllbek.",
    ".kdppppppppppsk.",
    ".kkppsppppsppsk.",
    "..kkkkkkkkkkkk..",
    "................"])
sprite("bell", {"k": "1d140a", "m": "b08a3e", "d": "7d5c28", "l": "d6b768", "h": "f2dda0", "i": "4b4844", "g": "77726a", "e": "553c17"}, [
    "................",
    "....kkkkk.......",
    "...kigggik......",
    "...kik.kgk......",
    "....k..kgk......",
    ".......kik......",
    "......kkgkk.....",
    ".....klhmmdk....",
    ".....klhmmdk....",
    "....klhmmmdek...",
    "....klhmmmdek...",
    "...klhmmmmddek..",
    "...kllllmmmddk..",
    "....kkkkkkkkk...",
    "......kgik......",
    ".......kk......."])
sprite("soil", {"k": "120c07", "e": "3a2a1c", "d": "2e2116", "l": "57452f", "h": "6d5839", "c": "a8956b", "s": "8b7850", "f": "cdbd95", "w": "bdb9ad"}, [
    "................",
    "................",
    "......kkkk......",
    "....kkelhekk....",
    "...kelhledlek...",
    "..kedlewlhedek..",
    "..kleddeledlek..",
    ".kkkkkkkkkkkkkk.",
    ".kfcccscccscfck.",
    "..kccscccsccck..",
    "..kfccccscccsk..",
    "...kcsccccsck...",
    "...kfccscccsk...",
    "....kkcccskk....",
    "......kkkk......",
    "................"])

# ---------- модели ----------
ALL = ("north", "south", "east", "west", "up", "down")


def span(a, b):
    size = min(16, b - a)
    start = min(a % 16, 16 - size)
    return start, start + size


def el(x1, y1, z1, x2, y2, z2, tex, faces=ALL, uv=None, rot=None):
    u = {"x": span(x1, x2), "z": span(z1, z2), "y": span(16 - y2, 16 - y1)}
    axes = {"north": "xy", "south": "xy", "east": "zy", "west": "zy", "up": "xz", "down": "xz"}
    e = {"from": [x1, y1, z1], "to": [x2, y2, z2], "faces": {
        f: {"uv": uv or [u[axes[f][0]][0], u[axes[f][1]][0], u[axes[f][0]][1], u[axes[f][1]][1]], "texture": "#" + tex} for f in faces}}
    if rot:
        e["rotation"] = rot
    return e


OWN = "brass bakelite enamel iron tape grille winding porcelain tomb_side tomb_top tomb_pit earth ledger screen_off dial_off tube_off tube_on gauge_off amber glass red black cable".split()
TEX = {n: f"{NS}:block/{n}" for n in OWN}
TEX |= {"wood": "minecraft:block/dark_oak_planks", "log": "minecraft:block/stripped_dark_oak_log", "particle": "minecraft:block/dark_oak_planks"}


def model(name, elements, particle=None, display=None):
    used = {f["texture"][1:] for e in elements for f in e["faces"].values()}
    tex = {k: v for k, v in TEX.items() if k in used}
    tex["particle"] = TEX[particle or "wood"]
    m = {"parent": "minecraft:block/block", "textures": tex, "elements": elements}
    if display:
        m["display"] = display
    write(f"models/block/{name}.json", m)


FRONT = ("north",)
model("terminal", [
    el(1, 0, 3, 15, 1, 15, "log"), el(1.5, 1, 3.5, 14.5, 8, 14.5, "wood"),
    el(1, 1, 3, 3, 8, 5, "log"), el(13, 1, 3, 15, 8, 5, "log"),
    el(0, 8, 1, 16, 10, 16, "log"),
    el(2, 10, 7, 14, 17, 15, "wood"), el(3, 17, 7, 13, 18.5, 15, "wood"), el(5, 18.5, 7, 11, 19.5, 15, "wood"),
    el(1.5, 10, 6.5, 2.5, 17, 15.5, "log"), el(13.5, 10, 6.5, 14.5, 17, 15.5, "log"),
    # экран: круг 11 точек, чуть вынесен из корпуса; за ним латунный стакан
    el(4, 10.5, 6, 12, 18.5, 7, "brass"),
    {"from": [0, 6.5, 5.9], "to": [16, 22.5, 5.9], "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#screen_off"}}},
    # лентопротяг и лента, свисающая с края
    el(10.5, 10, 2, 15, 12.5, 5, "bakelite"), el(11.5, 12.5, 2.5, 14, 13.5, 4.5, "brass"),
    el(11.7, 10.2, 1.2, 13.8, 10.5, 2, "tape", ("up",)), el(11.7, 3.5, .8, 13.8, 10.4, 1, "tape", ("north", "south", "up", "east", "west")),
    # ручки
    *[el(x, 10, 2.5, x + 1.6, 11.2, 4.1, "bakelite") for x in (1.5, 4.2, 6.9)],
    *[el(x + .5, 11.2, 3, x + 1.1, 11.6, 3.6, "brass") for x in (1.5, 4.2, 6.9)],
])
model("radio", [
    el(1, 0, 4, 15, 1, 14, "log"), el(1.5, 1, 4.5, 14.5, 10, 13.5, "wood"), el(1, 10, 4, 15, 11, 14, "log"),
    el(1, 1, 4, 2, 10, 5, "log"), el(14, 1, 4, 15, 10, 5, "log"),
    el(2.5, 4.5, 4.2, 9.5, 9.5, 4.5, "grille", FRONT),
    el(10, 4.5, 4.2, 13.5, 9.5, 4.5, "bakelite", ("north", "east", "west", "up", "down")),
    {"from": [3, 1.6, 4.1], "to": [11, 3.8, 4.1], "faces": {"north": {"uv": [0, 0, 16, 4.4], "texture": "#dial_off"}}},
    el(11.8, 1.8, 3.2, 13.4, 3.4, 4.5, "bakelite"),
    *[el(x, 7, 3.4, x + 1.2, 8.2, 4.4, "brass") for x in (10.6, 12.2)], el(11.2, 5, 3.6, 12.4, 6.2, 4.4, "brass"),
    # лампы под открытым верхом
    *[{"from": [x, 11, 11], "to": [x + 2, 15, 13], "faces": {f: {"uv": [0, 0, 4, 8] if f not in ("up", "down") else [1, 0, 3, 2], "texture": "#tube_off"} for f in ALL}} for x in (2.5, 5.5)],
    # трубка на рычаге
    el(9.5, 11, 7.5, 12.5, 12, 11.5, "bakelite"), el(10.5, 12, 8, 11.5, 13, 11, "brass"),
    el(7.5, 13, 8.7, 14.5, 14, 10.3, "bakelite"),
    el(7, 11.6, 8.2, 9, 13.6, 10.8, "bakelite"), el(13, 11.6, 8.2, 15, 13.6, 10.8, "bakelite"),
    # латунные уголки корпуса и заклёпки
    *[el(x, y, 3.9, x + 1.3, y + 1.3, 5.2, "brass") for x in (.8, 13.9) for y in (-.1, 9.9)],
    # наушники на крючке сбоку
    el(0, 9.2, 7.6, 1, 9.8, 8.4, "brass"), el(.2, 8.6, 6, .7, 9.2, 10, "iron"), el(.2, 5.5, 5.6, .7, 9, 6.1, "iron"), el(.2, 5.5, 9.9, .7, 9, 10.4, "iron"),
    el(0, 3.2, 4.8, 1, 5.8, 6.9, "bakelite"), el(0, 3.2, 9.1, 1, 5.8, 11.2, "bakelite"),
    # настольный микрофон
    el(12, 0, .4, 15, .7, 3.2, "iron"), el(13.2, .7, 1.5, 13.8, 4.6, 2.1, "brass"), el(12.4, 4.6, .8, 14.6, 7.2, 2.8, "grille"), el(12.2, 5.6, .6, 14.8, 6.2, 3, "brass"),
    # телеграфный ключ
    el(.8, 0, .4, 5, .6, 3.2, "log"), el(3.4, .6, 1.3, 4, 1.7, 2.3, "brass"), el(1.2, 1.2, 1.5, 4.6, 1.5, 2.1, "brass"), el(.9, 1.5, 1.2, 2.1, 2.3, 2.4, "bakelite"),
    # блокнот и карандаш
    el(6, 0, .4, 11, .3, 3.6, "tape"), el(7, .3, 1, 9.8, .6, 1.3, "amber"),
    # провода сзади и штырь антенны на изоляторе
    el(6.5, 2.5, 13.5, 9.5, 5.5, 14.3, "iron"), el(7.6, 0, 14.3, 8.4, 4.4, 15.1, "cable"), el(7.6, 0, 15.1, 8.4, .8, 16, "cable"),
    el(12.4, 11, 11.6, 13.8, 12.6, 13, "porcelain"), el(12.9, 12.6, 12.1, 13.3, 27, 12.5, "iron"),
])
SOCKETS = {"coil": 2.5, "lamp": 6.7, "fuse": 10.9}
model("generator", [
    el(1, 0, 3, 3, 1, 13, "iron"), el(13, 0, 3, 15, 1, 13, "iron"), el(1, 1, 4, 15, 2, 12, "iron"),
    el(2, 2, 4.5, 14, 8, 11.5, "enamel"), el(1.5, 2.5, 5.5, 2, 7.5, 10.5, "iron"),
    # маховик сзади и заводная ручка сбоку
    el(14, 3, 6, 15, 7, 10, "iron"), el(15, 4.5, 7.5, 16, 5.5, 8.5, "brass"), el(15.2, 1.5, 7.6, 15.8, 5.4, 8.4, "iron"), el(15.2, 1.3, 7.6, 17.5, 2.1, 8.4, "bakelite"),
    # бак: восьмигранник на двух хомутах
    el(1.5, 9, 5, 14.5, 15, 11, "enamel"), el(1.5, 10, 4, 14.5, 14, 12, "enamel"),
    el(3.5, 8, 3.8, 4.5, 15.2, 12.2, "iron"), el(11.5, 8, 3.8, 12.5, 15.2, 12.2, "iron"),
    el(7, 15, 7, 9, 16, 9, "brass"),
    el(12.8, 15, 8.8, 14.2, 18, 10.2, "iron"),
    {"from": [6, 10, 3.9], "to": [10, 14, 3.9], "faces": {"north": {"uv": [0, 0, 6, 6], "texture": "#gauge_off"}}},
    # три гнезда
    *[el(x, 2.8, 4, x + 2.8, 7.2, 4.5, "bakelite", ("north", "east", "west", "up", "down")) for x in SOCKETS.values()],
    *[el(x + .9, y, 3.7, x + 1.9, y + .7, 4, "brass") for x in SOCKETS.values() for y in (3.1, 6.2)],
], "enamel")
x = SOCKETS["coil"]
model("generator_coil", [el(x + .4, 3.4, 2.2, x + 2.4, 6.6, 4, "winding"), el(x + .2, 3, 2, x + 2.6, 3.4, 4, "bakelite"), el(x + .2, 6.6, 2, x + 2.6, 7, 4, "bakelite")], "iron")
x = SOCKETS["lamp"]
for on in ("off", "on"):
    model("generator_lamp_" + on, [el(x + .5, 3, 2.3, x + 2.3, 3.8, 4, "bakelite"),
                                   {"from": [x + .6, 3.8, 2.4], "to": [x + 2.2, 7, 4], "faces": {f: {"uv": [0, 0, 4, 6] if f not in ("up", "down") else [1, 0, 3, 2], "texture": "#tube_" + on} for f in ALL}}], "iron")
x = SOCKETS["fuse"]
model("generator_fuse", [el(x + .7, 3.8, 2.6, x + 2.1, 6.2, 4, "porcelain"), el(x + .6, 3.1, 2.5, x + 2.2, 3.8, 4, "brass"), el(x + .6, 6.2, 2.5, x + 2.2, 6.9, 4, "brass")], "iron")

# окошко уровня топлива на баке: стекло и янтарный столбик
for level in range(5):
    model(f"generator_fuel_{level}", [
        el(1.8, 9.6, 3.5, 3.4, 14.4, 4, "brass", ("north", "east", "west", "up", "down")),
        el(2, 9.9, 3.3, 3.2, 14.1, 3.5, "glass", ("north", "east", "west", "up", "down")),
        *([el(2.1, 10, 3.2, 3.1, 10 + level, 3.3, "amber", ("north", "east", "west", "up"))] if level else []),
    ], "brass")

# щиток: эмалевый ящик, открытая дверца, предохранители и рубильник (смотрит на север, висит на южной стене)
box_body = [
    el(3, 1, 14, 13, 15, 16, "enamel"), el(3, 14, 13.5, 13, 15, 14, "iron"), el(3, 1, 13.5, 13, 2, 14, "iron"),
    el(3, 2, 13.5, 4, 14, 14, "iron"), el(12, 2, 13.5, 13, 14, 14, "iron"),
    el(13, 1.5, 9.5, 13.6, 14.5, 13.8, "enamel"), el(12.8, 7, 9, 13.8, 9, 9.5, "brass"),
    el(4.5, 8.5, 13.5, 11.5, 9.2, 14, "brass"),
    el(4.6, 9.5, 13, 6.4, 12, 14, "porcelain"), el(4.9, 12, 13.2, 6.1, 12.6, 14, "brass"),
    el(7, 9.5, 13, 8.8, 12, 14, "porcelain"), el(7.3, 12, 13.2, 8.5, 12.6, 14, "brass"),
    el(10.2, 12.2, 13.4, 11.8, 13.8, 14, "brass"),
    el(5.5, 3, 13.4, 10.5, 7.5, 14, "bakelite", ("north", "east", "west", "up", "down")),
]
model("fuse_box", box_body, "enamel")
model("fuse_box_fuse", [el(9.4, 9.5, 13, 11.2, 12, 14, "porcelain"), el(9.7, 12, 13.2, 10.9, 12.6, 14, "brass"),
                        el(9.9, 10.4, 12.9, 10.7, 11.2, 13, "glass", ("north",))], "enamel")
model("fuse_box_blown", [el(9.4, 9.5, 13, 11.2, 12, 14, "black"), el(9.7, 12, 13.2, 10.9, 12.6, 14, "iron"),
                         el(9.8, 10, 12.9, 10.8, 11.6, 13, "red", ("north",))], "enamel")
for name, up in (("on", True), ("off", False)):
    y = 6 if up else 3.4
    model("fuse_box_" + name, [el(6.2, 4.8, 12.8, 9.8, 5.8, 13.4, "iron"),
                               el(6.6, 5 if up else 3.6, 12, 7.4, 7 if up else 5.6, 13, "iron"), el(8.6, 5 if up else 3.6, 12, 9.4, 7 if up else 5.6, 13, "iron"),
                               el(6, y, 10.8, 10, y + 1.2, 12, "red")], "enamel")

# выключатель: латунная пластинка с тумблером
for name, up in (("on", True), ("off", False)):
    model("light_switch_" + name, [
        el(5, 4, 15.2, 11, 12, 16, "brass"), el(6.5, 6.5, 14.4, 9.5, 9.5, 15.2, "bakelite"),
        el(7.4, 8.4 if up else 5.2, 13.4, 8.6, 10.8 if up else 7.6, 14.4, "iron"),
        el(7.1, 10.4 if up else 4.4, 13, 8.9, 11.6 if up else 5.6, 14.6, "porcelain"),
        el(7.6, 4.5, 15, 8.4, 5.3, 15.2, "iron", ("north",)) if up else el(7.6, 10.7, 15, 8.4, 11.5, 15.2, "iron", ("north",)),
    ], "brass")

PITS = {"ledger": 1.5, "bell": 6, "soil": 10.5}
rims, last = [], 0
for x in PITS.values():
    rims += [el(last, 10, 0, x, 13, 16, "tomb_top"), el(x, 10, 0, x + 4, 13, 5, "tomb_top"), el(x, 10, 11, x + 4, 13, 16, "tomb_top")]
    last = x + 4
model("sarcophagus", [el(0, 0, 0, 16, 2, 16, "tomb_side"), el(.5, 2, .5, 15.5, 10, 15.5, "tomb_side"),
                      el(0, 10, 0, 16, 10.1, 16, "tomb_pit", ("up", "down")), *rims, el(last, 10, 0, 16, 13, 16, "tomb_top")], "tomb_side")
x = PITS["ledger"]
model("sarcophagus_ledger", [el(x + .3, 10.1, 5.6, x + 3.7, 12.6, 10.4, "ledger"), el(x + .5, 10.5, 5.4, x + 3.5, 12.2, 5.7, "tape", FRONT)], "tomb_side")


def bell(cx, y, cz):
    return [el(cx - 1.9, y, cz - 1.9, cx + 1.9, y + .8, cz + 1.9, "brass"), el(cx - 1.5, y + .8, cz - 1.5, cx + 1.5, y + 3, cz + 1.5, "brass"),
            el(cx - 1, y + 3, cz - 1, cx + 1, y + 3.8, cz + 1, "brass"), el(cx - .4, y + 3.8, cz - .4, cx + .4, y + 4.6, cz + .4, "iron")]


model("sarcophagus_bell", bell(8, 10.1, 8), "tomb_side")
x = PITS["soil"]
model("sarcophagus_soil", [el(x + .2, 10.1, 5.2, x + 3.8, 11.2, 10.8, "earth"), el(x + .8, 11.2, 6.2, x + 3.2, 12.2, 9.8, "earth"), el(x + 1.3, 12.2, 7, x + 2.6, 12.9, 8.8, "earth")], "tomb_side")
model("bell", [el(6, 9, 15, 10, 13, 16, "iron"), el(7.4, 11, 8.6, 8.6, 12, 15, "iron"), el(7.4, 9.6, 8.6, 8.6, 11, 9.8, "iron"),
               *bell(8, 5, 9.2), el(7.5, 4, 8.7, 8.5, 5, 9.7, "iron")], "brass")

# ---------- блокстейты ----------
TURN = {"north": 0, "east": 90, "south": 180, "west": 270}


def ref(name, turn):
    return {"model": f"{NS}:block/{name}", **({"y": turn} if turn else {})}


write("blockstates/terminal.json", {"variants": {f"facing={d}": ref("terminal", t) for d, t in TURN.items()}})
write("blockstates/radio.json", {"variants": {f"facing={d}": ref("radio", t) for d, t in TURN.items()}})
write("blockstates/bell.json", {"variants": {f"facing={d}": ref("bell", t) for d, t in TURN.items()}})
write("blockstates/generator.json", {"multipart": [part for d, t in TURN.items() for part in (
    {"when": {"facing": d}, "apply": ref("generator", t)},
    {"when": {"facing": d, "coil": "true"}, "apply": ref("generator_coil", t)},
    {"when": {"facing": d, "lamp": "true", "lit": "false"}, "apply": ref("generator_lamp_off", t)},
    {"when": {"facing": d, "lamp": "true", "lit": "true"}, "apply": ref("generator_lamp_on", t)},
    {"when": {"facing": d, "fuse": "true"}, "apply": ref("generator_fuse", t)},
    *({"when": {"facing": d, "fuel": str(n)}, "apply": ref(f"generator_fuel_{n}", t)} for n in range(5)))]})
write("blockstates/fuse_box.json", {"multipart": [part for d, t in TURN.items() for part in (
    {"when": {"facing": d}, "apply": ref("fuse_box", t)},
    {"when": {"facing": d, "on": "true"}, "apply": ref("fuse_box_on", t)},
    {"when": {"facing": d, "on": "false"}, "apply": ref("fuse_box_off", t)},
    {"when": {"facing": d, "blown": "false"}, "apply": ref("fuse_box_fuse", t)},
    {"when": {"facing": d, "blown": "true"}, "apply": ref("fuse_box_blown", t)})]})
write("blockstates/light_switch.json", {"variants": {f"facing={d},on={v}": ref("light_switch_" + n, t)
                                                    for d, t in TURN.items() for v, n in (("true", "on"), ("false", "off"))}})
write("models/item/fuse_box.json", {"parent": f"{NS}:block/fuse_box"})
write("models/item/light_switch.json", {"parent": f"{NS}:block/light_switch_on"})
write("blockstates/sarcophagus.json", {"multipart": [part for d, t in TURN.items() for part in (
    {"when": {"facing": d}, "apply": ref("sarcophagus", t)},
    *({"when": {"facing": d, p: "true"}, "apply": ref("sarcophagus_" + p, t)} for p in PITS))]})
for name in ("terminal", "radio", "generator", "sarcophagus"):
    write(f"models/item/{name}.json", {"parent": f"{NS}:block/{name}"})
for name in ("note", "memo"):      # остальные вещи объёмные, их собирает tools/items/art.py
    write(f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{name}"}})

# новое рисуется в конце, чтобы не сдвигать шум старых картинок
save("block/needle_on", noise(["ff5030", "e8381c"], [2, 1]))
save("block/pilot_on", noise(["8dff8a", "5fd060", "c8ffc0"], [3, 2, 1]))
save("block/amber", noise(["ffb347", "e8912c", "ffc870"], [4, 2, 1]))
save("block/glass", noise(["1b211c", "222a23", "161b17"], [4, 2, 2]))
save("block/red", noise(["9a2a1c", "8a2418", "a83424"], [3, 2, 1], edge=("c04a36", "5a140c")))
save("block/black", noise(["141010", "1a1514"], [2, 1]))


# ---------- звуки: только из самой игры ----------
M = "minecraft:"


def sounds(*names, pitch=1.0, volume=1.0):
    return [{"name": M + n, "pitch": pitch, "volume": volume} for n in names]


S = {
    "switch": sounds("block/copper_bulb/toggle", pitch=.7, volume=.8),
    "generator.part": sounds("block/copper_bulb/place1", "block/copper_bulb/place2", "block/copper_bulb/place3", pitch=.8),
    "generator.coal": sounds("dig/gravel1", "dig/gravel2", "dig/gravel3", pitch=.7, volume=.7),
    "generator.crank": sounds("block/grindstone/grindstone1", "block/grindstone/grindstone2", "block/grindstone/grindstone3", pitch=.6, volume=.8),
    "generator.start": sounds("block/blastfurnace/blastfurnace1", "block/blastfurnace/blastfurnace3", pitch=.6),
    "generator.stop": sounds("tile/piston/in", pitch=.6, volume=.7),
    "generator.hum": sounds("block/blastfurnace/blastfurnace2", "block/blastfurnace/blastfurnace4", "block/blastfurnace/blastfurnace5", pitch=.5, volume=.7),
    "terminal.tape": sounds("ui/cartography_table/drawmap1", "ui/cartography_table/drawmap2", "ui/cartography_table/drawmap3", pitch=1.2, volume=.8),
    "tomb.stone": sounds("block/grindstone/grindstone2", "block/deepslate/break1", pitch=.45),
    "tomb.candle": sounds("random/fizz", pitch=.8, volume=.4),
    "bell": sounds("block/bell/bell_use01", "block/bell/bell_use02", pitch=2.0, volume=.6),
    "journal.pencil": sounds("item/book/open_flip1", "item/book/open_flip2", "item/book/open_flip3", pitch=1.1, volume=.8),
    "note.paper": sounds("item/book/open_flip1", "item/book/open_flip2", "item/book/open_flip3", pitch=1.3, volume=.7),
    "radio.tumbler": sounds("random/wood_click", pitch=.8, volume=.9),
    "radio.knob": sounds("random/wood_click", pitch=1.6, volume=.5),
    "radio.warmup": sounds("block/beacon/power1", pitch=.6, volume=.35),
    "radio.hiss": sounds("ambient/weather/rain1", "ambient/weather/rain3", pitch=2.0, volume=.12),
    "radio.key": sounds("random/wood_click", pitch=1.2, volume=.6),
    "radio.tail": sounds("random/fizz", pitch=1.9, volume=.18),
    "radio.static": sounds("block/respawn_anchor/ambient1", "block/sculk_sensor/sculk_clicking1", "block/sculk_sensor/sculk_clicking3", pitch=1.8, volume=.5),
    "radio.far_morse": sounds("note/flute", pitch=1.2, volume=.25),
    "radio.knock": sounds("mob/zombie/wood2", pitch=.7, volume=.5),
    "breaker": sounds("tile/piston/out", pitch=1.4, volume=.7),
    "blown": sounds("random/fizz", "random/fizz", pitch=.6, volume=.9),
    "light_switch": sounds("random/wood_click", pitch=1.9, volume=.7),
}
for one in S["radio.hiss"]:
    one["attenuation_distance"] = 6
write("sounds.json", {k: {"subtitle": f"subtitles.{NS}.{k}", "sounds": v} for k, v in S.items()})

# ---------- провод: лежит на любой из шести сторон, лучи a b c d как в CableBlock.ways ----------
save("block/cable", noise(["1a1817", "211e1c", "141211"], [4, 3, 2]))
VEC = {"down": (1, 0), "up": (1, 1), "north": (2, 0), "south": (2, 1), "west": (0, 0), "east": (0, 1)}   # ось и сторона
WAYS = {1: ("north", "east", "south", "west"), 0: ("up", "north", "down", "south"), 2: ("up", "east", "down", "west")}


def cable(name, *boxes):
    model(name, [el(*(b[i][0] for i in range(3)), *(b[i][1] for i in range(3)), "cable") for b in boxes], "cable")


def near(side, thick):
    return (16 - thick, 16) if side else (0, thick)


parts = []
for wall, (axis, side) in VEC.items():
    core = [(7, 9)] * 3
    core[axis] = near(side, 1.6)
    cable(f"cable_{wall}", core)
    parts.append({"when": {"wall": wall}, "apply": {"model": f"{NS}:block/cable_{wall}"}})
    for letter, way in zip("abcd", WAYS[axis]):
        along, end = VEC[way]
        flat = [(7.2, 8.8)] * 3
        flat[axis] = near(side, 1.4)
        flat[along] = (9, 16) if end else (0, 7)
        rise = [(7.2, 8.8)] * 3
        rise[along] = near(end, 1.4)
        rise[axis] = (0, 14.6) if side else (1.4, 16)
        cable(f"cable_{wall}_{letter}", flat)
        cable(f"cable_{wall}_{letter}_climb", flat, rise)
        parts.append({"when": {"wall": wall, letter: "flat"}, "apply": {"model": f"{NS}:block/cable_{wall}_{letter}"}})
        parts.append({"when": {"wall": wall, letter: "climb"}, "apply": {"model": f"{NS}:block/cable_{wall}_{letter}_climb"}})
write("blockstates/cable.json", {"multipart": parts})
sprite("cable", {"k": "141211", "d": "211e1c", "l": "3d3835", "c": "b4623f"}, [
    "................", "................", "....kkkkkkk.....", "...kldddddlk....", "..kldkkkkkdlk...", "..kdk.....kdk...", ".kldk.....kdlk..",
    ".kddk.....kddk..", ".kldk.....kdlk..", "..kdk.....kdk...", "..kldkkkkkdlk...", "...kldddddddkk..", "....kkkkkkkkldc.", "............kkc.",
    "................", "................"])
# объёмную модель собирает tools/items/art.py
# мягкое пятно света далёкой вышки
yy, xx = np.mgrid[0:64, 0:64] + .5
r = np.clip(np.hypot(xx - 32, yy - 32) / 32, 0, 1)
spot = np.ones((64, 64, 4))
spot[:, :, :3] = ((1 - r) ** 2.4)[:, :, None]
save("environment/far_light", spot)
# ---------- подвесная лампа под колпаком ----------
for name, tube in (("off", "glass"), ("on", "amber")):
    model("cage_lamp_" + name, [el(7.4, 13, 7.4, 8.6, 16, 8.6, "cable"), el(6, 15.2, 6, 10, 16, 10, "iron"), el(6, 11.8, 6, 10, 13.2, 10, "enamel"),
                                el(4.4, 10.6, 4.4, 11.6, 11.8, 11.6, "enamel"), el(3, 9.6, 3, 13, 10.6, 13, "enamel"),
                                el(6.6, 6.6, 6.6, 9.4, 9.6, 9.4, tube)]
          + [el(x, 6, z, x + .5, 9.6, z + .5, "iron") for x in (5.4, 10.1) for z in (5.4, 10.1)]
          + [el(5.4, 5.6, 5.4, 10.6, 6, 10.6, "iron")], "enamel")
write("blockstates/cage_lamp.json", {"variants": {f"lit={v},powered={p}": {"model": f"{NS}:block/cage_lamp_{n}"}
                                                 for v, n in (("true", "on"), ("false", "off")) for p in ("true", "false")}})
write("models/item/cage_lamp.json", {"parent": f"{NS}:block/cage_lamp_off"})

# ---------- стол радиста, карта, настольная лампа ----------
def ground(w):
    """карта леса: высоты горизонталями, река, тропы"""
    h = field(w, w, w // 3) * .7 + field(w, w, w // 7) * .3
    h = (h - h.min()) / (h.max() - h.min())
    px = noise(["c9bb8e", "c1b284", "d0c39a"], [5, 3, 2], w, w)
    px[h < .45, :3] = px[h < .45, :3] * [.80, .92, .74]                 # лес
    step = np.floor(h * 7)
    line = np.zeros((w, w), bool)
    line[:-1] |= step[:-1] != step[1:]
    line[:, :-1] |= step[:, :-1] != step[:, 1:]
    px[line, :3] = rgb("8a6f45")
    y = w * .62
    for x in range(w):                                                   # река
        y += (h[int(y) % w, x] - .5) * 2.4
        px[int(np.clip(y, 0, w - 1)), x, :3] = rgb("4f6f7c")
    return px


chart = ground(32)
chart[0, :, :3] = chart[-1, :, :3] = chart[:, 0, :3] = chart[:, -1, :3] = rgb("6e5a37")
for x, y in ((8, 7), (22, 11), (14, 23)):                                # три вышки: крест в кружке
    chart[y - 1:y + 2, x, :3] = chart[y, x - 1:x + 2, :3] = rgb("8e2f1e")
save("block/chart", chart)
TEX |= {"chart": f"{NS}:block/chart"}

model("desk", [
    el(0, 14, 0, 16, 16, 16, "log"), el(.5, 13.2, .8, 15.5, 14, 15.5, "wood"),
    el(.5, 2, 1.5, 6, 13.2, 15, "wood"), *[el(1, y, 1, 5.5, y + 3, 1.5, "log") for y in (2.6, 6.2, 9.8)], *[el(2.6, y, .5, 3.9, y + .6, 1, "brass") for y in (3.9, 7.5, 11.1)],
    *[el(x, 0, z, x + 1.4, 2 if x < 6 else 13.2, z + 1.4, "log") for x in (.6, 4.5, 14) for z in (1.6, 13.5)],
    el(6, 6, 13.8, 14, 13.2, 14.4, "wood"), el(14.4, 3, 3, 15, 4.2, 13.5, "log"),
])
model("chart", [
    el(0, 1.5, 15.2, 16, 14.5, 16, "log"),
    {"from": [.6, 2.1, 15.1], "to": [15.4, 13.9, 15.1], "faces": {"north": {"uv": [0, 0, 16, 13], "texture": "#chart"}}},
    el(0, 14.5, 15, 16, 15.1, 16, "brass"), el(0, .9, 15, 16, 1.5, 16, "brass"),
    # булавки и нитка между двумя вышками
    *[el(x, y, 14.3, x + .7, y + .7, 15.1, "red") for x, y in ((11.6, 9.6), (4.8, 7.8), (8.6, 3.6))],
    el(5.2, 9.0, 14.6, 12, 9.25, 14.8, "red", rot={"origin": [8.6, 9.1, 14.7], "axis": "z", "angle": 22.5}),
    el(1, 10.6, 14.9, 3.8, 13.4, 15, "tape", FRONT),
])
write("blockstates/chart.json", {"variants": {f"facing={d}": ref("chart", t) for d, t in TURN.items()}})
write("models/item/chart.json", {"parent": f"{NS}:block/chart"})

for name, tube_ in (("off", "glass"), ("on", "amber")):
    model("desk_lamp_" + name, [
        el(4.5, 0, 8.5, 11.5, .8, 15, "iron"), el(5.5, .8, 9.5, 10.5, 1.4, 14, "brass"),
        el(7.6, 1.4, 12, 8.4, 9.6, 12.8, "brass"), el(7.6, 9.2, 6.5, 8.4, 10, 12.8, "brass"),
        el(3.5, 8, 3.5, 12.5, 9, 9.5, "enamel"), el(4.5, 9, 4.4, 11.5, 10.2, 8.6, "enamel"), el(6, 10.2, 5.4, 10, 10.8, 7.6, "enamel"),
        el(6.4, 6.6, 5, 9.6, 8, 8, tube_), el(9.8, 1.4, 10.4, 10.4, 2, 11, "red"),
        el(7.6, 0, 15, 8.4, .8, 16, "cable"),
    ], "enamel")
write("blockstates/desk_lamp.json", {"variants": {f"facing={d},lit={v},powered={p}": ref("desk_lamp_" + n, t) for d, t in TURN.items()
                                                 for v, n in (("true", "on"), ("false", "off")) for p in ("true", "false")}})
write("models/item/desk_lamp.json", {"parent": f"{NS}:block/desk_lamp_off"})
write("blockstates/desk.json", {"variants": {f"facing={d}": ref("desk", t) for d, t in TURN.items()}})
write("models/item/desk.json", {"parent": f"{NS}:block/desk"})
print("готово")

# значок вышки на ванильной карте, 8x8
mark = np.zeros((8, 8, 4))
for y, row in enumerate(["...kk...", "..kbbk..", ".kbbbbk.", "kwyyyywk", ".kbbbbk.", ".kk..kk.", ".k.kk.k.", "kk....kk"]):
    for x, c in enumerate(row):
        if c != ".":
            mark[y, x] = [*rgb({"k": "2a1a12", "b": "8a2f1e", "w": "5a3a24", "y": "f0c860"}[c]), 1]
save("map/decorations/tower", mark)
