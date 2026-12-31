"""Текстуры мира в настроении главного меню: те же ванильные рисунки, но мокрые, холодные, с мхом и лишайником.
Лежат отдельным встроенным паком «Slavik: лес», его можно выключить в списке текстур, тогда вернётся ваниль.
blender -b --python blender/world_art.py -- <client.jar>"""
import bpy, json, numpy as np, os, sys, tempfile, zipfile
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK = os.path.join(ROOT, "src/main/resources/resourcepacks/forest")
OWN = os.path.join(ROOT, "src/main/resources/assets/slavikihorror/textures/block")
jar = zipfile.ZipFile(sys.argv[-1])
g = np.random.default_rng(1922)


def write(path, a):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    h, w = a.shape[:2]
    im = bpy.data.images.new("t", w, h, alpha=True); im.colorspace_settings.name = "sRGB"
    im.pixels.foreach_set(np.flipud(np.clip(a, 0, 1)).astype(np.float32).ravel())
    im.filepath_raw, im.file_format = path, "PNG"; im.save(); bpy.data.images.remove(im)


def read(name):
    with tempfile.NamedTemporaryFile(suffix=".png") as f:
        f.write(jar.read(f"assets/minecraft/textures/{name}.png")); f.flush()
        im = bpy.data.images.load(f.name); w, h = im.size
        a = np.empty(w * h * 4, np.float32); im.pixels.foreach_get(a); bpy.data.images.remove(im)
    return np.flipud(a.reshape(h, w, 4)).copy()


def lum(a): return (a[..., :3] @ np.array([.2126, .7152, .0722]))[..., None]


def mood(a, sat=.72, dark=.86, cold=(.94, 1.0, 1.05), contrast=1.12):
    l = lum(a); c = l + (a[..., :3] - l) * sat
    m = c[a[..., 3] > 0].mean() if (a[..., 3] > 0).any() else .5
    a[..., :3] = ((c - m) * contrast + m) * dark * np.array(cold)
    return a


def spots(h, w, share, size):
    """Пятна, которые сходятся на краях тайла"""
    n = g.random((h, w)); s = n.copy()
    for _ in range(size):
        s = (s + np.roll(s, 1, 0) + np.roll(s, -1, 0) + np.roll(s, 1, 1) + np.roll(s, -1, 1)) / 5
    return s > np.quantile(s, 1 - share)


def moss(a, share, colors, size=2, where=None):
    h, w = a.shape[:2]; mask = spots(h, w, share, size) & (a[..., 3] > .5)
    if where is not None: mask &= where
    pick = np.array(colors)[g.integers(0, len(colors), (h, w))]
    a[..., :3] = np.where(mask[..., None], a[..., :3] * .42 + .58 * pick * (.7 + .5 * lum(a) / max(lum(a).max(), .01)), a[..., :3])
    return a


MOSS = [(.21, .25, .15), (.25, .29, .17), (.17, .20, .12)]
LICHEN = [(.42, .46, .40), (.36, .41, .35), (.50, .52, .44)]
LEAF = [(.34, .20, .09), (.41, .25, .10), (.27, .16, .08), (.22, .15, .08)]
out = lambda name, a: write(f"{PACK}/assets/minecraft/textures/{name}.png", a)
rows = np.arange(16)[:, None] * np.ones((1, 16), int)
for wood in "oak spruce birch dark_oak jungle acacia mangrove cherry".split():
    a = mood(read(f"block/{wood}_log"), dark=.84 if wood != "birch" else .90)
    a = moss(a, .11, LICHEN if wood in ("birch", "spruce") else MOSS, 1)
    out(f"block/{wood}_log", a)
    out(f"block/{wood}_planks", mood(read(f"block/{wood}_planks"), .68, .82))
for n, s, col in (("dirt", .10, LEAF), ("coarse_dirt", .12, LEAF), ("podzol_top", .16, LEAF), ("stone", .06, LICHEN), ("cobblestone", .14, MOSS),
                  ("andesite", .06, LICHEN), ("gravel", .08, LEAF), ("stone_bricks", .10, MOSS), ("deepslate_bricks", .05, LICHEN)):
    out(f"block/{n}", moss(mood(read(f"block/{n}")), s, col, 1))
for n in ("podzol_side", "farmland_moist", "sand", "clay", "bricks", "mossy_cobblestone", "mossy_stone_bricks", "cracked_stone_bricks", "cobbled_deepslate", "deepslate",
          "mud", "rooted_dirt", "hay_block_side", "hay_block_top", "snow", "ice", "packed_ice"):
    out(f"block/{n}", mood(read(f"block/{n}"), dark=.93 if n in ("snow", "ice", "packed_ice") else .86))
# трава и листва красятся биомом: сама карта цветов уходит в холодный серо-зелёный
for n in ("grass", "foliage"):
    out(f"colormap/{n}", mood(read(f"colormap/{n}"), .62, .80, (.95, 1.0, .98), 1.0))
# луна: большая, бледная, в пятнах
m = read("environment/moon_phases"); h, w = m.shape[:2]
if w == 128:
    on = lum(m)[..., 0] > .35
    m[..., :3] = np.where(on[..., None], np.array((.80, .82, .78)) * (.72 + .28 * g.random((h, w, 1))), m[..., :3] * .4)
    m[..., :3] = np.where((spots(h, w, .22, 3) & on)[..., None], m[..., :3] * .74, m[..., :3])
    out("environment/moon_phases", m)
json.dump({"pack": {"pack_format": 34, "description": {"translate": "pack.slavikihorror.forest"}}}, open(f"{PACK}/pack.mcmeta", "w"), ensure_ascii=False)
write(f"{PACK}/pack.png", np.kron(moss(mood(read("block/spruce_log")), .3, MOSS), np.ones((8, 8, 1))))
# стекло и иней: blender/glass_art.py
print("готово")
