"""Ресурсы модуля «дом»: модели из кубиков, блокстейты, рецепты, добыча, языки, звуки, пятно грязи.
blender -b --python blender/home_art.py"""
import bpy, json, os
import numpy as np

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources")
NS = "slaviki_home"
A = os.path.join(ROOT, "assets", NS)
D = os.path.join(ROOT, "data", NS)

# вид: (бревно, по-русски, по-английски)
WOODS = {
    "oak": ("oak_log", "Дубов", "Oak"), "spruce": ("spruce_log", "Елов", "Spruce"), "birch": ("birch_log", "Берёзов", "Birch"),
    "jungle": ("jungle_log", "Тропическ", "Jungle"), "acacia": ("acacia_log", "Акациев", "Acacia"),
    "dark_oak": ("dark_oak_log", "Тёмно-дубов", "Dark Oak"), "mangrove": ("mangrove_log", "Мангров", "Mangrove"),
    "cherry": ("cherry_log", "Вишнёв", "Cherry"), "bamboo": ("bamboo_block", "Бамбуков", "Bamboo"),
    "crimson": ("crimson_stem", "Багров", "Crimson"), "warped": ("warped_stem", "Искажённ", "Warped"),
}
ALL = ("north", "south", "east", "west", "up", "down")
def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent="\t" if "lang" in path else None)
        f.write("\n")


def span(a, b):
    """кусок текстуры 0..16 той же длины, что и грань, даже если куб торчит за блок"""
    size = min(16, b - a)
    start = a % 16
    start = min(start, 16 - size)
    return start, start + size


def el(x1, y1, z1, x2, y2, z2, tex, faces=ALL, rot=None):
    u = {"x": span(x1, x2), "z": span(z1, z2), "y": span(16 - y2, 16 - y1)}
    axes = {"north": ("x", "y"), "south": ("x", "y"), "east": ("z", "y"), "west": ("z", "y"), "up": ("x", "z"), "down": ("x", "z")}
    e = {"from": [x1, y1, z1], "to": [x2, y2, z2],
         "faces": {f: {"uv": [u[axes[f][0]][0], u[axes[f][1]][0], u[axes[f][0]][1], u[axes[f][1]][1]], "texture": "#" + tex} for f in faces}}
    if rot:
        e["rotation"] = rot
    return e


# ---------- шкаф 2 в ширину, 1 в глубину, 2 в высоту, фасад смотрит на север ----------
# Весь шкаф в пикселях: x 0..32, y 0..32, z 0..16. Дверцы рисует WardrobeRenderer, здесь только корпус.
# Наружные грани отступают на .02: ни с полом, ни с соседней стеной они в одной плоскости не лежат.
def body():
    """(x1, y1, z1, x2, y2, z2, текстура, грани)"""
    side = ("north", "south", "east", "west", "down")
    b = [
        (2, .02, 0, 30, .5, 15, "inner", ("up", "north", "down")),                      # пол
        (.02, .02, 0, 2, 30.5, 15.98, "board", side),                                    # бока до самого пола
        (30, .02, 0, 31.98, 30.5, 15.98, "board", side),
        (2, .02, 15, 30, 30.5, 15.98, "inner", ("north", "south", "down")),             # задняя стенка
    ]
    # верх - плоская доска на пиксель шире и вперёд. Куски по блокам, чтобы текстура не растягивалась.
    # Правая половина на .02 ниже левой: крыши двух шкафов рядом не мерцают.
    for x1, x2, top, front, faces in ((-1, 0, 31.98, -1, ("west",)), (0, 16, 31.98, -1, ()), (16, 32, 31.96, -.98, ()),
                                      (32, 33, 31.96, -.98, ("east",))):
        for z1, z2, end in ((front, 0, ("north",)), (0, 15.98, ("south",))):
            b.append((x1, 30.5, z1, x2, top, z2, "trim", ("up", "down") + faces + end))
    return b


def cell(cx, cy):
    """Кусок корпуса в клетке: грани по линиям разреза не рисуются"""
    out = []
    for *box, tex, shown in body():
        lo, hi, faces = [box[0], box[1], box[2]], [box[3], box[4], box[5]], set(shown)
        inside = True
        for i, (index, minus, plus) in enumerate(((cx, "west", "east"), (cy, "down", "up"))):
            a, b = box[i] - index * 16, box[i + 3] - index * 16
            start = -16 if index == 0 else 0
            end = 32 if index == 1 else 16
            if a < start:
                faces.discard(minus)
            if b > end:
                faces.discard(plus)
            lo[i], hi[i] = max(a, start), min(b, end)
            # свес крыши принадлежит крайней клетке
            inside &= lo[i] < hi[i] and not (i == 0 and (index == 0 and a >= 16 or index == 1 and b <= 0))
        if inside and faces:
            out.append(el(*lo, *hi, tex, [f for f in ALL if f in faces]))
    return out


def wardrobe_item():
    """целиком, вдвое мельче, с закрытыми дверцами"""
    boxes = [box[:7] for box in body()]
    for x in (2, 16.15):
        boxes.append((x, .5, -1, x + 13.73, 30.5, .75, "board"))
        boxes += [(x + a, y1, -1.5, x + b, y2, -1, "trim") for a, b, y1, y2 in
                  ((0, 2, .5, 30.5), (11.73, 13.73, .5, 30.5), (2, 11.73, .5, 3), (2, 11.73, 13.5, 16), (2, 11.73, 28, 30.5))]
    boxes += [(13, 13, -2.4, 14, 18, -1.5, "brass"), (18, 13, -2.4, 19, 18, -1.5, "brass")]
    return [el(*[v / 2 for v in box], tex) for *box, tex in boxes]


# ---------- ставни: щит у южной стороны клетки, окно за ним ----------
def leaf(x0, latch):
    parts = [el(x0, 0, 14.5, x0 + 8, 16, 16, "planks")]
    for y in (2, 12):                                       # поперечины
        parts.append(el(x0 + .5, y, 13.8, x0 + 7.5, y + 2, 14.5, "trim"))
    for x in (x0, x0 + 7.25):                               # торцевые доски
        parts.append(el(x, 0, 14.1, x + .75, 16, 14.5, "log"))
    parts.append(el(x0 + latch, 7, 13.5, x0 + latch + 1.5, 9, 14.5, "log"))
    return parts


def shutter(opened):
    if opened:      # распахнуты и прижаты к стене по бокам
        return leaf(-8, 1) + leaf(16, 5.5)
    return leaf(0, 5.75) + leaf(8, .75)


def wide(low):
    """край широкого окна: одна створка во всю клетку на простенке сбоку"""
    parts = leaf(-8, 1) if low else leaf(16, 5.5)
    for e in parts:
        for end in ("from", "to"):
            x = e[end][0]
            e[end] = [2 * x if low else 2 * x - 16] + e[end][1:]
        for face, f in e["faces"].items():
            if face in ("north", "south", "up", "down"):
                a, b = span(e["from"][0], e["to"][0])
                f["uv"] = [a, f["uv"][1], b, f["uv"][3]]
    return parts


# ---------- откидная ставня: щит на петлях сверху, y отсчитывается от низа верхней клетки ----------
def awning(top, opened):
    """закрытый щит висит у южной стороны, открытый лежит под потолком наружу (к северу)"""
    boxes = []      # x1, x2, сколько вниз от петель (от, до), насколько выступает от стены (от, до), текстура
    a, b = (0, 16) if top else (16, 32)
    for x in (0, 5.4, 10.8):                                # три доски с щелями
        boxes.append((x, min(16, x + 5.2), a, b, .2, 1.4, "planks"))
    boxes.append((.02, 15.98, a, b, 0, .8, "trim"))
    for x in (0, 14.5):                                     # стойки рамы
        boxes.append((x, x + 1.5, a, b, 1.4, 2.2, "log"))
    rails = [(0, 2), (14.5, 16)] if top else [(16, 17.5), (30, 32)]
    for y1, y2 in rails:
        boxes.append((1.5, 14.5, y1, y2, 1.4, 2.1, "trim"))
    for i in range(6):                                      # раскос ступеньками в пиксель
        boxes.append((2 + i * 2, 4 + i * 2, a + 2.5 + i * 2, a + 4.5 + i * 2, 1.4, 1.9, "log"))
    if top:
        for x in (2.5, 11.5):                               # кованые петли
            boxes.append((x, x + 2, 0, 7, 2.1, 2.5, "iron"))
    else:
        boxes.append((6.5, 9.5, 28.5, 29.5, 2.1, 2.9, "iron"))
    out = []
    for x1, x2, d1, d2, w1, w2, tex in boxes:
        if opened:
            up = 32 if not top else 16
            out.append(el(x1, up - 2.95 + w1, 16 - d2, x2, up - 2.95 + w2, 16 - d1, tex))
        else:
            up = 16 if top else 32
            out.append(el(x1, up - d2, 16 - w2, x2, up - d1, 16 - w1, tex))
    if opened and top:                                      # подпорки от стены к щиту
        for x in (0, 15):
            out.append(el(x, 7.5, -1, x + 1, 8.5, 17, "iron", rot={"origin": [8, 8, 8], "axis": "x", "angle": 45}))
    return out


# ---------- люк: крышка у потолка клетки, петли с юга ----------
def hatch(state):
    if state == "open":
        parts = [el(0, 0, 13, 16, 16, 16, "planks")]
        for y in (2, 12):
            parts.append(el(0, y, 12.4, 16, y + 2, 13, "log"))
        return parts
    rot = {"origin": [8, 13, 16], "axis": "x", "angle": 22.5} if state == "ajar" else None
    parts = [el(0, 13, 0, 16, 16, 16, "planks", rot=rot)]
    for z in (2, 12):                                       # лаги снизу
        parts.append(el(0, 12.4, z, 16, 13, z + 2, "log", rot=rot))
    for x in (6, 9):                                        # скоба сверху
        parts.append(el(x, 16, 3, x + 1, 16.6, 4, "log", rot=rot))
    parts.append(el(6, 16.3, 3, 10, 16.9, 4, "log", rot=rot))
    return parts


def template(name, elements, display=None):
    model = {"parent": "minecraft:block/block", "textures": {"particle": "#planks"}, "elements": elements}
    if display:
        model["display"] = display
    write(f"{A}/models/block/{name}.json", model)


CELLS = [(x, y) for x in (0, 1) for y in (0, 1)]
for x, y in CELLS:
    template(f"template_wardrobe_{x}{y}", cell(x, y))
template("template_wardrobe_item", wardrobe_item(), {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [.625, .625, .625]},
    "fixed": {"scale": [.7, .7, .7]},
    "ground": {"scale": [.25, .25, .25]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 0, 0], "scale": [.25, .25, .25]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, -3, 0], "scale": [.25, .25, .25]},
})
template("template_shutter", shutter(False))
template("template_shutter_open", shutter(True))
template("template_shutter_low", wide(True))
template("template_shutter_high", wide(False))
template("template_shutter_none", [el(0, 0, 14.5, 16, 1, 16, "log")])     # середина широкого окна: створки разъехались
for half in ("top", "bottom"):
    for state in ("closed", "open"):
        template(f"template_awning_{half}_{state}", awning(half == "top", state == "open"))
for state in ("closed", "ajar", "open"):
    template(f"template_hatch_{state}", hatch(state))

TURN = {"north": 0, "east": 90, "south": 180, "west": 270}


def variant(model, facing):
    v = {"model": f"{NS}:block/{model}"}
    if TURN[facing]:
        v["y"] = TURN[facing]
    return v


ru, en = {}, {}
for wood, (log, r, e) in WOODS.items():
    tex = {"planks": f"minecraft:block/{wood}_planks", "log": f"minecraft:block/{log}", "trim": f"minecraft:block/stripped_{log}", "iron": "minecraft:block/anvil"}
    adj = "ий" if r.endswith("ск") else "ый"
    plural = "ие" if r.endswith("ск") else "ые"
    wtex = {k: f"{NS}:block/wardrobe_{wood}_{k}" for k in ("board", "trim", "inner")}
    wtex.update({"brass": f"{NS}:block/wardrobe_brass", "planks": f"{NS}:block/wardrobe_{wood}_board"})
    for x, y in CELLS:
        write(f"{A}/models/block/{wood}_wardrobe_{x}{y}.json", {"parent": f"{NS}:block/template_wardrobe_{x}{y}", "textures": wtex})
    for name, tmpl in [(f"{wood}_shutter", "template_shutter")] + \
            [(f"{wood}_shutter_{s}", f"template_shutter_{s}") for s in ("open", "low", "high", "none")] + \
            [(f"{wood}_awning_{h}_{s}", f"template_awning_{h}_{s}") for h in ("top", "bottom") for s in ("closed", "open")] + \
            [(f"{wood}_hatch_{s}", f"template_hatch_{s}") for s in ("closed", "ajar", "open")]:
        write(f"{A}/models/block/{name}.json", {"parent": f"{NS}:block/{tmpl}", "textures": tex})

    write(f"{A}/blockstates/{wood}_wardrobe.json", {"variants": {
        f"facing={f},x={x},y={y}": variant(f"{wood}_wardrobe_{x}{y}", f) for f in TURN for x, y in CELLS}})
    write(f"{A}/blockstates/{wood}_shutter.json", {"variants": {
        f"facing={f},leaf={k},open={str(o).lower()}": variant(f"{wood}_shutter" + (f"_{'open' if k == 'both' else k}" if o else ""), f)
        for f in TURN for k in ("both", "low", "high", "none") for o in (False, True)}})
    write(f"{A}/blockstates/{wood}_awning.json", {"variants": {
        f"facing={f},open={str(o).lower()},top={str(t).lower()}": variant(f"{wood}_awning_{'top' if t else 'bottom'}_{'open' if o else 'closed'}", f)
        for f in TURN for o in (False, True) for t in (False, True)}})
    write(f"{A}/models/item/{wood}_awning.json", {"parent": f"{NS}:block/{wood}_awning_top_closed"})
    write(f"{A}/blockstates/{wood}_hatch.json", {"variants": {
        f"ajar={str(a).lower()},facing={f},open={str(o).lower()}": variant(
            f"{wood}_hatch_" + ("open" if o else "ajar" if a else "closed"), f)
        for f in TURN for o in (False, True) for a in (False, True)}})

    write(f"{A}/models/item/{wood}_wardrobe.json", {"parent": f"{NS}:block/template_wardrobe_item", "textures": wtex})
    write(f"{A}/models/item/{wood}_shutter.json", {"parent": f"{NS}:block/{wood}_shutter"})
    write(f"{A}/models/item/{wood}_hatch.json", {"parent": f"{NS}:block/{wood}_hatch_closed"})

    planks = {"item": f"minecraft:{wood}_planks"}
    for kind, count, pattern, key in [
            ("wardrobe", 1, ["PPP", "T T", "PPP"], {"P": planks, "T": {"item": f"minecraft:{wood}_trapdoor"}}),
            ("shutter", 2, ["PS", "PS"], {"P": planks, "S": {"item": "minecraft:stick"}}),
            ("awning", 2, ["NN", "PP", "SS"], {"P": planks, "S": {"item": "minecraft:stick"}, "N": {"item": "minecraft:iron_nugget"}}),
            ("hatch", 1, ["PPP", "PNP"], {"P": planks, "N": {"item": "minecraft:iron_nugget"}})]:
        name = f"{wood}_{kind}"
        if wood in ("crimson", "warped"):
            dye = "red" if wood == "crimson" else "cyan"
            write(f"{D}/recipe/{name}.json", {
                "type": "minecraft:crafting_shapeless", "category": "building", "group": kind, "show_notification": False,
                "ingredients": [{"item": f"{NS}:oak_{kind}"}, {"item": f"minecraft:{dye}_dye"}],
                "result": {"id": f"{NS}:{name}", "count": 1}})
        else:
            write(f"{D}/recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "building", "group": kind,
                                              "pattern": pattern, "key": key, "result": {"id": f"{NS}:{name}", "count": count}})
        pool = {"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}],
                "conditions": [{"condition": "minecraft:survives_explosion"}]}
        if kind == "wardrobe":
            pool["conditions"].append({"condition": "minecraft:block_state_property", "block": f"{NS}:{name}",
                                       "properties": {"x": "0", "y": "0"}})
        write(f"{D}/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [pool]})

    ru[f"block.{NS}.{wood}_wardrobe"] = f"{r}{adj} шкаф"
    ru[f"block.{NS}.{wood}_shutter"] = f"{r}{plural} ставни"
    ru[f"block.{NS}.{wood}_awning"] = f"{r}ая откидная ставня"
    en[f"block.{NS}.{wood}_awning"] = f"{e} Awning Shutter"
    ru[f"block.{NS}.{wood}_hatch"] = f"{r}{adj} смотровой люк"
    en[f"block.{NS}.{wood}_wardrobe"] = f"{e} Wardrobe"
    en[f"block.{NS}.{wood}_shutter"] = f"{e} Shutters"
    en[f"block.{NS}.{wood}_hatch"] = f"{e} Lookout Hatch"

# тег топора общий: чужие строки (сюжет) оставляем
AXE = f"{ROOT}/data/minecraft/tags/block/mineable/axe.json"
with open(AXE, encoding="utf-8") as f:
    others = [v for v in json.load(f)["values"] if not v.startswith(NS + ":")]
write(AXE, {"replace": False, "values": [f"{NS}:{w}_{k}" for w in WOODS for k in ("wardrobe", "shutter", "awning", "hatch")] + others})

# ---------- дерево шкафа: 32 пикселя на блок ----------
TONE = {"oak": (.40, .29, .16), "spruce": (.27, .18, .10), "birch": (.62, .54, .36), "jungle": (.45, .31, .21),
        "acacia": (.50, .26, .13), "dark_oak": (.20, .13, .07), "mangrove": (.33, .13, .11), "cherry": (.66, .46, .43),
        "bamboo": (.60, .50, .22), "crimson": (.33, .15, .23), "warped": (.14, .34, .34)}


def png(path, a):
    im = bpy.data.images.new("t", a.shape[1], a.shape[0], alpha=True)
    im.pixels.foreach_set(np.flipud(a).astype(np.float32).ravel())
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.filepath_raw, im.file_format = path, "PNG"
    im.save()


def grain(g, h, w, base, vertical, board):
    """доски шириной board с волокном, щелями и потёртостями"""
    if not vertical:
        return np.transpose(grain(g, w, h, base, True, board), (1, 0, 2))
    a = np.ones((h, w, 4))
    for x0 in range(0, w, board):                                   # тон на всю доску, волокно длинное
        tone = g.choice([.92, .97, 1.0, 1.05])
        for x in range(x0, min(w, x0 + board)):
            a[:, x, :3] = np.array(base) * tone * g.choice([.95, 1, 1, 1.04])
    a[..., :3] *= g.choice([.94, 1, 1, 1.05], (h, w, 1), p=[.2, .35, .3, .15])
    for x in range(0, w, board):
        a[:, x, :3] = np.array(base) * .65
        if x + 1 < w:
            a[:, x + 1, :3] *= 1.12
    for _ in range(h * w // 90):                                   # царапины и стёртый лак
        x, y, n = g.integers(0, w), g.integers(0, h), g.integers(2, 6)
        a[y:y + n, x, :3] = np.clip(a[y:y + n, x, :3] * 1.25 + .03, 0, 1)
    return a


def edges(a, x0, y0, x1, y1, raised=True):
    """свет сверху-слева, тень снизу-справа - филёнка или паз"""
    lit, dark = (1.28, .6) if raised else (.6, 1.25)
    a[y0, x0:x1, :3] *= lit
    a[y0:y1, x0, :3] *= lit
    a[y1 - 1, x0:x1, :3] *= dark
    a[y0:y1, x1 - 1, :3] *= dark
    a[..., :3] = np.clip(a[..., :3], 0, 1)


brass = np.ones((16, 16, 4))
gb = np.random.default_rng(3)
brass[..., :3] = np.array([(.46, .35, .13), (.60, .47, .18), (.74, .61, .27)])[gb.choice(3, (16, 16), p=[.3, .5, .2])]
edges(brass, 0, 0, 16, 16)
png(f"{A}/textures/block/wardrobe_brass.png", brass)

for index, (wood, base) in enumerate(TONE.items()):
    g = np.random.default_rng(100 + index)
    png(f"{A}/textures/block/wardrobe_{wood}_board.png", grain(g, 32, 32, base, True, 8))
    png(f"{A}/textures/block/wardrobe_{wood}_trim.png", grain(g, 32, 32, tuple(v * .72 for v in base), False, 16))
    png(f"{A}/textures/block/wardrobe_{wood}_inner.png", grain(g, 32, 32, tuple(v * .5 for v in base), True, 8))

    # лист створки 64x64: перед 0..28, изнанка 28..56 (по высоте 60), торец 56..60, латунь 60..64 x 0..8
    sheet = np.zeros((64, 64, 4))
    for u, k in ((0, 1.0), (28, .7)):
        d = grain(g, 60, 28, tuple(v * k for v in base), True, 14)
        edges(d, 0, 0, 28, 60)
        for y0, y1 in ((0, 5), (29, 34), (55, 60)):                         # поперечины
            d[y0:y1, 4:24] = grain(g, y1 - y0, 20, tuple(v * k * .85 for v in base), False, 32)
            edges(d, 4, y0, 24, y1)
        for y0, y1 in ((5, 29), (34, 55)):                                  # две глухие филёнки
            edges(d, 4, y0, 24, y1, False)
            edges(d, 7, y0 + 3, 21, y1 - 3)
        for x0 in (0, 24):                                                  # стойки
            edges(d, x0, 0, x0 + 4, 60)
        sheet[0:60, u:u + 28] = d
    sheet[0:60, 56:60] = grain(g, 60, 4, tuple(v * .65 for v in base), True, 4)
    sheet[0:8, 60:64] = brass[0:8, 0:4]
    png(f"{A}/textures/entity/wardrobe/{wood}.png", sheet)

# ---------- грязь ----------
g = np.random.default_rng(7)
PAL = np.array([(.205, .142, .090), (.265, .185, .115), (.325, .235, .150), (.150, .104, .070)])
for n in range(3):
    a = np.zeros((16, 16, 4))
    yy, xx = np.mgrid[0:16, 0:16]
    for _ in range(7):
        cx, cy, rad = g.uniform(3, 13), g.uniform(2, 14), g.uniform(.8, 3.2)
        blob = (xx - cx) ** 2 + ((yy - cy) * .8) ** 2 < rad ** 2 * g.uniform(.6, 1.4, (16, 16))
        a[blob] = (*PAL[1], 1)
    inside = a[..., 3] > 0
    a[inside, :3] = PAL[g.choice(4, inside.sum(), p=[.3, .4, .18, .12])]
    edge = inside & ~(np.roll(inside, 1, 0) & np.roll(inside, -1, 0) & np.roll(inside, 1, 1) & np.roll(inside, -1, 1))
    a[edge, :3] = PAL[3]
    im = bpy.data.images.new("m", 16, 16, alpha=True)
    im.pixels.foreach_set(np.flipud(a).astype(np.float32).ravel())
    os.makedirs(f"{A}/textures/block", exist_ok=True)
    im.filepath_raw, im.file_format = f"{A}/textures/block/mud_trail_{n}.png", "PNG"
    im.save()
    write(f"{A}/models/block/mud_trail_{n}.json", {"textures": {"mud": f"{NS}:block/mud_trail_{n}", "particle": "#mud"},
                                                   "elements": [el(0, .25, 0, 16, .25, 16, "mud", ("up",))]})
write(f"{A}/blockstates/mud_trail.json", {"variants": {"": [
    {"model": f"{NS}:block/mud_trail_{n}", **({"y": y} if y else {})} for n in range(3) for y in (0, 90, 180, 270)]}})

for lang, table, extra in [("ru_ru", ru, {
        f"block.{NS}.mud_trail": "След грязи", f"entity.{NS}.corpse": "Тело", f"container.{NS}.corpse": "Тело: %s",
        f"hud.{NS}.skip": "Пробел - пропустить", "death.attack.slavikihorror.intruder": "%1$s не вернулся из леса",
        f"subtitles.{NS}.wardrobe.open": "Скрипнули дверцы", f"subtitles.{NS}.wardrobe.close": "Закрылись дверцы",
        f"subtitles.{NS}.scene.drag": "Волокут по листве", f"subtitles.{NS}.scene.creak": "Скрипят доски"}), ("en_us", en, {
        f"block.{NS}.mud_trail": "Mud Tracks", f"entity.{NS}.corpse": "Body", f"container.{NS}.corpse": "Body: %s",
        f"hud.{NS}.skip": "Space - skip", "death.attack.slavikihorror.intruder": "%1$s never came back from the woods",
        f"subtitles.{NS}.wardrobe.open": "Doors creak open", f"subtitles.{NS}.wardrobe.close": "Doors shut",
        f"subtitles.{NS}.scene.drag": "Dragging through leaves", f"subtitles.{NS}.scene.creak": "Boards creak"})]:
    write(f"{A}/lang/{lang}.json", {**table, **extra})


def snd(name, pitch, volume=1.0):
    return {"name": "minecraft:" + name, "pitch": pitch, "volume": volume}


write(f"{A}/sounds.json", {
    "wardrobe.open": {"subtitle": f"subtitles.{NS}.wardrobe.open", "sounds": [snd(f"block/barrel/open{i}", .75, .8) for i in (1, 2)]},
    "wardrobe.close": {"subtitle": f"subtitles.{NS}.wardrobe.close", "sounds": [snd("block/barrel/close", .75, .7)]},
    "scene.drag": {"subtitle": f"subtitles.{NS}.scene.drag",
                   "sounds": [snd(f"block/azalea_leaves/step{i}", .5, .8) for i in range(1, 6)] + [snd(f"block/rooted_dirt/step{i}", .5, .6) for i in (1, 2)]},
    "scene.creak": {"subtitle": f"subtitles.{NS}.scene.creak", "sounds": [snd(f"block/wooden_door/close{i}", .5, .5) for i in (1, 2, 3)]},
})
print("готово")
