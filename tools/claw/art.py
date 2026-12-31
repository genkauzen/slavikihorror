"""Борозды когтей: текстуры, модели, блокстейт. python3 tools/claw/art.py. Без библиотек: PNG пишет сам."""
import json, math, os, random, struct, zlib
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../src/main/resources/assets/slaviki_home")
W, H = 32, 64
DARK, EDGE, WOOD, PALE = (26, 17, 12), (58, 38, 25), (150, 112, 74), (198, 160, 112)


def png(path, rows):
    raw = b"".join(b"\0" + bytes(c for px in row for c in px) for row in rows)
    part = lambda k, d: struct.pack(">I", len(d)) + k + d + struct.pack(">I", zlib.crc32(k + d))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 6, 0, 0, 0)) + part(b"IDAT", zlib.compress(raw, 9)) + part(b"IEND", b""))


def cuts(seed, lean, curve):
    """Четыре пальца одной руки: идут рядом, начинаются и кончаются на разной высоте, посередине глубже"""
    g, a = random.Random(seed), [[(0, 0, 0, 0)] * W for _ in range(H)]
    for i, (top, end, deep) in enumerate([(9, 47, .8), (3, 58, 1.15), (5, 61, 1), (12, 52, .75)]):
        top, end = top + g.randint(-2, 2), end + g.randint(-3, 2)
        skip = g.randint(top + 12, end - 12)
        for y in range(top, end):
            t = (y - top) / (end - top)
            x = 6 + i * 6.4 + lean * (y / H - .5) + curve * math.sin(t * math.pi) + math.sin(y * .7 + i) * .3
            half = deep * 1.9 * min(1, t * 5, (1 - t) * 3) + g.uniform(-.15, .25)
            if skip <= y < skip + 2 and i != 1:
                half *= .45                         # соскочил на сучке
            for px in range(W):
                d = px + .5 - x
                if abs(d) > half + .75:
                    continue
                if d < -half + .55:
                    c = DARK                        # свет сверху слева, тень у левого края
                elif abs(d) > half:
                    c = EDGE
                else:
                    c = PALE if d > half * .25 and g.random() < .75 else WOOD
                a[y][px] = (*c, 255)
            if g.random() < .16 and half > .8:      # щепка сбоку
                px = int(x + half + 1)
                for k in range(g.randint(1, 3)):
                    if px + k < W and y - k >= 0:
                        a[y - k][px + k] = (*(PALE if k == 0 else WOOD), 255)
    return a


variants = {}
for n, (lean, curve) in enumerate([(-9, 1.5), (7, -2), (2, 2.5)]):
    a = cuts(40 + n, lean, curve)
    for half, rows in (("upper", a[:32]), ("lower", a[32:])):
        name = f"claw_marks_{n}_{half}"
        png(f"{ROOT}/textures/block/{name}.png", rows)
        json.dump({"textures": {"claw": f"slaviki_home:block/{name}", "particle": "#claw"},
                   "elements": [{"from": [0, 0, 15.9], "to": [16, 16, 15.9], "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#claw"}}}]},
                  open(f"{ROOT}/models/block/{name}.json", "w"))
        for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            key = f"cut={n},facing={facing},half={half},shown="
            variants[key + "true"] = {"model": f"slaviki_home:block/{name}", **({"y": y} if y else {})}
            variants[key + "false"] = {"model": "slaviki_home:block/claw_marks_none"}
json.dump({"textures": {"particle": "slaviki_home:block/claw_marks_0_upper"}}, open(f"{ROOT}/models/block/claw_marks_none.json", "w"))
json.dump({"variants": variants}, open(f"{ROOT}/blockstates/claw_marks.json", "w"))
for lang, text in (("ru_ru", "Следы когтей"), ("en_us", "Claw Marks"), ("de_de", "Krallenspuren")):
    f = f"{ROOT}/lang/{lang}.json"
    d = json.load(open(f))
    d["block.slaviki_home.claw_marks"] = text
    open(f, "w").write(json.dumps(d, ensure_ascii=False, indent="\t") + "\n")
