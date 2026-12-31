"""Смотр построек без игры: блоки из build/story/*.json, модели и текстуры ванили и мода.
blender -b --factory-startup --python blender/story_render.py -- <jar клиента> <файл.json> <папка> [вид ...]
Вид: имя:азимут:высота:цель_y:дальность[:сечение], сечение - x<0, z>3, y<5 (показать только эту часть)"""
import bpy, json, math, os, re, sys, tempfile, zipfile
from collections import defaultdict
from mathutils import Matrix, Vector

jar, source, out, *views = sys.argv[sys.argv.index("--") + 1:]
ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources/assets")
ZIP = zipfile.ZipFile(jar)
NAMES = set(ZIP.namelist())
TMP = tempfile.mkdtemp()
FACES = {"north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
         "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)), "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
         "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)), "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1))}
DIRS = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
COLORS = {"white": (.8, .8, .8), "gray": (.12, .13, .14), "light_gray": (.35, .35, .33), "brown": (.17, .08, .03), "red": (.35, .02, .02), "black": (.012, .012, .015)}


def read(path):
    ns, rest = path.split("/", 1)
    local = os.path.join(ROOT, ns, rest)
    if os.path.exists(local):
        return open(local, "rb").read()
    name = f"assets/{path}"
    return ZIP.read(name) if name in NAMES else None


def split(ref):
    return ref.split(":") if ":" in ref else ("minecraft", ref)


MODELS, MATS, IMAGES = {}, {}, {}


def model(ref):
    if ref not in MODELS:
        ns, path = split(ref)
        raw = read(f"{ns}/models/{path}.json")
        m = json.loads(raw) if raw else {}
        tex, el = model(m["parent"]) if "parent" in m and "builtin" not in m["parent"] else ({}, None)
        MODELS[ref] = {**tex, **m.get("textures", {})}, m.get("elements", el)
    return MODELS[ref]


def material(ref, tint):
    key = (ref, tint)
    if key not in MATS:
        ns, path = split(ref)
        file = os.path.join(TMP, f"{ns}_{path.replace('/', '_')}.png")
        if not os.path.exists(file):
            raw = read(f"{ns}/textures/{path}.png")
            if raw is None:
                raw = read("minecraft/textures/block/stone.png")
            open(file, "wb").write(raw)
        m = bpy.data.materials.new(ref)
        m.use_nodes = True
        n, l = m.node_tree.nodes, m.node_tree.links
        t = n.new("ShaderNodeTexImage")
        t.image = bpy.data.images.load(file, check_existing=True)
        t.interpolation = "Closest"
        b = n["Principled BSDF"]
        b.inputs["Roughness"].default_value = 1
        b.inputs["Specular IOR Level"].default_value = 0
        color = t.outputs["Color"]
        if tint:
            mix = n.new("ShaderNodeMix")
            mix.data_type, mix.blend_type = "RGBA", "MULTIPLY"
            mix.inputs["Factor"].default_value = 1
            l.new(color, mix.inputs[6])
            mix.inputs[7].default_value = (.12, .2, .08, 1)
            color = mix.outputs[2]
        l.new(color, b.inputs["Base Color"])
        l.new(t.outputs["Alpha"], b.inputs["Alpha"])
        glow = "lit" in path or "lantern" in path or "candle_lit" in path or "copper_bulb_lit" in path
        if glow:
            l.new(color, b.inputs["Emission Color"])
            b.inputs["Emission Strength"].default_value = 3
        MATS[key] = m, t.image
    return MATS[key]


def flat(color):
    key = ("flat", color)
    if key not in MATS:
        m = bpy.data.materials.new("flat")
        m.use_nodes = True
        b = m.node_tree.nodes["Principled BSDF"]
        b.inputs["Base Color"].default_value = (*color, 1)
        b.inputs["Roughness"].default_value = 1
        MATS[key] = m, None
    return MATS[key]


def matches(cond, props):
    if "OR" in cond:
        return any(matches(c, props) for c in cond["OR"])
    if "AND" in cond:
        return all(matches(c, props) for c in cond["AND"])
    return all(props.get(k) in str(v).split("|") for k, v in cond.items())


def parts(state):
    """состояние -> [(модель, x, y)]"""
    m = re.match(r"([^\[]+)(?:\[(.*)\])?", state)
    ns, name = split(m[1])
    props = dict(p.split("=") for p in m[2].split(",")) if m[2] else {}
    raw = read(f"{ns}/blockstates/{name}.json")
    if raw is None:
        return name, props, []
    d = json.loads(raw)
    found = []
    if "variants" in d:
        for key, v in d["variants"].items():
            if all(props.get(k) == w for k, w in (p.split("=") for p in key.split(",") if p)):
                found.append(v)
                break
    for part in d.get("multipart", []):
        if "when" not in part or matches(part["when"], props):
            found.append(part["apply"])
    return name, props, [(v[0] if isinstance(v, list) else v) for v in found]


def quads(state):
    """грани блока: [(точки в долях блока, uv, материал, сторона у края или None)], сплошной ли куб"""
    name, props, use = parts(state)
    res = []
    full = False
    for v in use:
        tex, elements = model(v["model"])
        for e in elements or []:
            rot = Matrix.Rotation(math.radians(-v.get("y", 0)), 3, "Y") @ Matrix.Rotation(math.radians(-v.get("x", 0)), 3, "X")
            cube = e["from"] == [0, 0, 0] and e["to"] == [16, 16, 16]
            full = full or cube
            for face, f in e["faces"].items():
                pts = []
                for corner in FACES[face]:
                    p = Vector([e["to"][i] if corner[i] else e["from"][i] for i in range(3)])
                    r = e.get("rotation")
                    if r:
                        o = Vector(r["origin"])
                        p = Matrix.Rotation(math.radians(r["angle"]), 3, r["axis"].upper()) @ (p - o) + o
                    pts.append(tuple((rot @ (p - Vector((8, 8, 8))) + Vector((8, 8, 8))) / 16))
                a, b = e["from"], e["to"]
                uv = f.get("uv") or {"north": (16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]), "south": (a[0], 16 - b[1], b[0], 16 - a[1]),
                                     "west": (a[2], 16 - b[1], b[2], 16 - a[1]), "east": (16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]),
                                     "up": (a[0], a[2], b[0], b[2]), "down": (a[0], 16 - b[2], b[0], 16 - a[2])}[face]
                corners = [(uv[0], uv[1]), (uv[0], uv[3]), (uv[2], uv[3]), (uv[2], uv[1])]
                turn = f.get("rotation", 0) // 90
                corners = corners[turn:] + corners[:turn]
                ref = f["texture"]
                while ref.startswith("#"):
                    ref = tex.get(ref[1:], "minecraft:block/stone")
                n = rot @ Vector(DIRS[face])
                edge = None
                if "cullface" in f or cube:
                    edge = tuple(round(c) for c in n)
                res.append((pts, corners, (ref, "tintindex" in f), edge))
    if not res:
        res = fake(name, props)
    return res, full and not re.search("leaves|glass|spawner|bars|ice", name)


def box(x1, y1, z1, x2, y2, z2, color):
    a, b = (x1, y1, z1), (x2, y2, z2)
    return [([tuple((b if c[i] else a)[i] / 16 for i in range(3)) for c in corners], [(0, 0)] * 4, color, None) for corners in FACES.values()]


def fake(name, props):
    """то, что игра рисует кодом: кровати, знамёна, черепа"""
    color = next((v for k, v in sorted(COLORS.items(), key=lambda i: -len(i[0])) if name.startswith(k)), (.3, .2, .1))
    if name.endswith("_bed"):
        r = box(0, 3, 0, 16, 9, 16, color)
        if props["part"] == "head":
            dx, dz = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}[props["facing"]]
            r += box(2 + (5 if dx > 0 else 0), 9, 2 + (5 if dz > 0 else 0), 14 - (5 if dx < 0 else 0), 10.5, 14 - (5 if dz < 0 else 0), (.7, .7, .68))
        return r
    if "banner" in name:
        x1, z1, x2, z2 = {"north": (1, 14, 15, 15), "south": (1, 1, 15, 2), "west": (14, 1, 15, 15), "east": (1, 1, 2, 15)}[props["facing"]]
        return box(x1, -14, z1, x2, 13, z2, color)
    if "skull" in name:
        return box(4, 0, 4, 12, 8, 12, (.6, .6, .55))
    if name in ("water",):
        return box(0, 0, 0, 16, 14, 16, (.01, .03, .05))
    if name == "bell":
        return box(4, 4, 4, 12, 13, 12, (.6, .35, .05))
    return []


data = json.load(open(source))
cells = data["cells"]
world = {}
for i in range(0, len(cells), 4):
    world[tuple(cells[i:i + 3])] = cells[i + 3]
QUADS = [quads(state) for state in data["palette"]]
SHOW = [state for state in data["palette"]]


def build(cut):
    groups = defaultdict(lambda: ([], [], []))
    axis, sign, limit = (("xyz".index(cut[0]), cut[1], float(cut[2:])) if cut else (0, "<", 1e9))
    def seen(p):
        return p in world and ((p[axis] < limit) if sign == "<" else (p[axis] > limit))
    for p, id in world.items():
        if not seen(p):
            continue
        for pts, uv, mat, edge in QUADS[id][0]:
            if edge:
                q = (p[0] + edge[0], p[1] + edge[1], p[2] + edge[2])
                if seen(q) and QUADS[world[q]][1]:
                    continue
            verts, faces, uvs = groups[mat]
            k = len(verts)
            verts += [(p[0] + x, -(p[2] + z), p[1] + y) for x, y, z in pts]
            faces.append((k, k + 1, k + 2, k + 3))
            uvs += uv
    objects = []
    for mat, (verts, faces, uvs) in groups.items():
        m, image = flat(mat) if len(mat) == 3 else material(*mat)
        # анимированные текстуры - лента кадров
        tall = image.size[1] / image.size[0] if image and image.size[0] else 1
        mesh = bpy.data.meshes.new("m")
        mesh.from_pydata(verts, [], faces)
        layer = mesh.uv_layers.new()
        for i, (u, v) in enumerate(uvs):
            layer.data[i].uv = (u / 16, 1 - v / 16 / max(1, tall))
        mesh.materials.append(m)
        o = bpy.data.objects.new("m", mesh)
        bpy.context.scene.collection.objects.link(o)
        objects.append(o)
    return objects


for o in list(bpy.data.objects):
    bpy.data.objects.remove(o)
scene = bpy.context.scene
engines = [e.identifier for e in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items]
scene.render.engine = "BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in engines else "BLENDER_EEVEE"
try:
    scene.eevee.use_raytracing = False
    scene.eevee.use_fast_gi = True
except AttributeError:
    pass
scene.render.resolution_x = scene.render.resolution_y = 900
scene.view_settings.view_transform = "Standard"
w = bpy.data.worlds.new("w")
scene.world = w
w.use_nodes = True
w.node_tree.nodes["Background"].inputs[0].default_value = (.42, .5, .6, 1)
w.node_tree.nodes["Background"].inputs[1].default_value = .9
sun = bpy.data.objects.new("s", bpy.data.lights.new("s", "SUN"))
sun.data.energy = 3.2
sun.data.angle = .02
sun.rotation_euler = (math.radians(48), 0, math.radians(-35))
scene.collection.objects.link(sun)
cam = bpy.data.objects.new("c", bpy.data.cameras.new("c"))
cam.data.lens = 50
cam.data.clip_end = 2000
scene.collection.objects.link(cam)
scene.camera = cam
name = os.path.splitext(os.path.basename(source))[0]
os.makedirs(out, exist_ok=True)
for view in views or ["a:35:20:12:60"]:
    title, az, el, ty, dist, *cut = view.split(":")
    made = build(cut[0] if cut else None)
    az, el, dist = math.radians(float(az)), math.radians(float(el)), float(dist)
    tx = tz = 0
    if "," in ty:
        tx, ty, tz = ty.split(",")
    target = Vector((float(tx) + .5, -float(tz) - .5, float(ty)))
    cam.location = target + Vector((math.sin(az) * math.cos(el), -math.cos(az) * math.cos(el), math.sin(el))) * dist
    cam.rotation_euler = (target - cam.location).to_track_quat("-Z", "Y").to_euler()
    scene.render.filepath = os.path.join(out, f"{name}_{title}.png")
    bpy.ops.render.render(write_still=True)
    for o in made:
        bpy.data.objects.remove(o)
