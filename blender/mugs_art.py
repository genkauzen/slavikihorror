"""Кружки на столе: до шести, полные с чаем. python3 blender/mugs_art.py. Места те же, что SPOTS в MugsBlock"""
import json, os
R = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources/assets/slavikihorror")
SPOTS = [(4.5, 5), (11, 4), (8, 8.5), (3.5, 11.5), (12.5, 10), (8.5, 13)]
HANDLE = [(1, 0), (0, -1), (1, 0), (-1, 0), (0, 1), (-1, 0)]
MUG, TEA = "slaviki_story:block/enamel", "slavikihorror:block/tea_top"
def box(a, b, tex, sides="north south east west up down".split()):
    return {"from": [round(x, 2) for x in a], "to": [round(x, 2) for x in b], "faces": {s: {"texture": tex} for s in sides}}
def write(path, data):
    os.makedirs(os.path.dirname(f"{R}/{path}"), exist_ok=True)
    open(f"{R}/{path}", "w", encoding="utf-8").write(json.dumps(data, indent="\t") + "\n")
parts = []
for i, ((x, z), (hx, hz)) in enumerate(zip(SPOTS, HANDLE), 1):
    r, y = 1.25, -1        # на столе на пиксель ниже края блока, на полном блоке низ просто скрыт
    mug = [box((x - r, y, z - r), (x + r, 2.4, z - r + .35), "#mug"), box((x - r, y, z + r - .35), (x + r, 2.4, z + r), "#mug"),
           box((x - r, y, z - r + .35), (x - r + .35, 2.4, z + r - .35), "#mug"), box((x + r - .35, y, z - r + .35), (x + r, 2.4, z + r - .35), "#mug"),
           box((x - r + .3, y, z - r + .3), (x + r - .3, .2, z + r - .3), "#mug", ["up"])]
    cx, cz = x + hx * (r + .35), z + hz * (r + .35)
    wx, wz = (.35, .28) if hx else (.28, .35)
    mug.append(box((cx - wx, .2, cz - wz), (cx + wx, 1.7, cz + wz), "#mug"))
    write(f"models/block/mug_{i}.json", {"parent": "minecraft:block/block", "textures": {"mug": MUG, "particle": MUG}, "elements": mug})
    write(f"models/block/mug_tea_{i}.json", {"parent": "minecraft:block/block", "textures": {"tea": TEA, "particle": MUG}, "elements": [box((x - r + .3, 1.7, z - r + .3), (x + r - .3, 1.8, z + r - .3), "#tea", ["up"])]})
    shown = "|".join(str(n) for n in range(i, 7))
    parts.append({"when": {"count": shown}, "apply": {"model": f"slavikihorror:block/mug_{i}"}})
    parts.append({"when": {"hot": shown}, "apply": {"model": f"slavikihorror:block/mug_tea_{i}"}})
    # лишняя: последняя, полная, без пара
    parts.append({"when": {"count": str(i), "extra": "true"}, "apply": {"model": f"slavikihorror:block/mug_tea_{i}"}})
write("blockstates/mugs.json", {"multipart": parts})
from PIL import Image
im = Image.new("RGBA", (16, 16))
im.putdata([((112, 56, 20) if (x * 7 + y * 5) % 11 else (140, 76, 30)) + (255,) for y in range(16) for x in range(16)])
im.save(f"{R}/textures/block/tea_top.png")
# на столе вышки теперь настоящие кружки
T = os.path.join(R, "../slaviki_story/models/block/table.json")
d = json.load(open(T, encoding="utf-8"))
d["elements"] = [e for e in d["elements"] if all(f["texture"] != "#mug" for f in e["faces"].values())]
d["textures"].pop("mug", None)
open(T, "w", encoding="utf-8").write(json.dumps(d, indent="\t") + "\n")
