"""Смотр моделей «дома» без игры: JSON-кубики с ванильными текстурами.
blender -b --factory-startup --python blender/home_render.py -- <jar клиента> <папка для картинок>"""
import bpy, json, math, os, sys, tempfile, zipfile
from mathutils import Matrix, Vector

jar, out = sys.argv[sys.argv.index("--") + 1:]
ASSETS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources/assets")
ZIP = zipfile.ZipFile(jar)
TMP = tempfile.mkdtemp()
MATS = {}


def texture(ref):
    ns, path = ref.split(":")
    if ref not in MATS:
        local = f"{ASSETS}/{ns}/textures/{path}.png"
        if not os.path.exists(local):
            local = os.path.join(TMP, path.replace("/", "_") + ".png")
            with open(local, "wb") as f:
                f.write(ZIP.read(f"assets/{ns}/textures/{path}.png"))
        m = bpy.data.materials.new(ref)
        m.use_nodes = True
        n = m.node_tree.nodes
        t = n.new("ShaderNodeTexImage")
        t.image = bpy.data.images.load(local)
        t.interpolation = "Closest"
        bsdf = n["Principled BSDF"]
        bsdf.inputs["Roughness"].default_value = 1
        bsdf.inputs["Specular IOR Level"].default_value = 0
        m.node_tree.links.new(t.outputs["Color"], bsdf.inputs["Base Color"])
        m.node_tree.links.new(t.outputs["Alpha"], bsdf.inputs["Alpha"])
        MATS[ref] = m
    return MATS[ref]


def load(name):
    ns, path = name.split(":")
    with open(f"{ASSETS}/{ns}/models/{path}.json") as f:
        m = json.load(f)
    textures, elements = {}, None
    if "parent" in m and not m["parent"].startswith("minecraft:"):
        textures, elements = load(m["parent"])
    textures = {**textures, **m.get("textures", {})}
    return textures, m.get("elements", elements)


# грань: четыре угла (из 8 по признакам x, y, z) в порядке uv: лев-верх, лев-низ, прав-низ, прав-верх
FACES = {"north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
         "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)), "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
         "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)), "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1))}


def block(name, at, turn=0, inside=False):
    """at - клетка в координатах игры (x, y вверх, z), turn - поворот блока как в blockstate"""
    textures, elements = load("slaviki_home:block/" + name)
    for e in elements:
        for face, f in e["faces"].items():
            points = []
            for corner in FACES[face]:
                p = Vector([e["to"][i] if corner[i] else e["from"][i] for i in range(3)])
                r = e.get("rotation")
                if r:
                    o = Vector(r["origin"])
                    p = Matrix.Rotation(math.radians(r["angle"]), 3, r["axis"].upper()) @ (p - o) + o
                p = Matrix.Rotation(math.radians(-turn), 3, "Y") @ (p - Vector((8, 8, 8))) + Vector((8, 8, 8))
                w = p / 16 + Vector(at)
                points.append((w.x, -w.z, w.y))      # игра -> Blender (z вверх)
            mesh = bpy.data.meshes.new("f")
            mesh.from_pydata(points, [], [(0, 1, 2, 3)])
            u1, v1, u2, v2 = f["uv"]
            uv = mesh.uv_layers.new()
            for i, (u, v) in enumerate(((u1, v1), (u1, v2), (u2, v2), (u2, v1))):
                uv.data[i].uv = (u / 16, 1 - v / 16)
            ref = textures[f["texture"][1:]]
            m = texture(ref)
            m.use_backface_culling = True
            mesh.materials.append(m)
            bpy.context.collection.objects.link(bpy.data.objects.new("f", mesh))


def vanilla(tex, x1, y1, z1, x2, y2, z2):
    """простой куб с ванильной текстурой - стены и пол для масштаба"""
    m = texture("minecraft:block/" + tex)
    for face, corners in FACES.items():
        pts = []
        for c in corners:
            g = [(x2, y2, z2)[i] if c[i] else (x1, y1, z1)[i] for i in range(3)]
            pts.append((g[0], -g[2], g[1]))
        mesh = bpy.data.meshes.new("v")
        mesh.from_pydata(pts, [], [(0, 1, 2, 3)])
        uv = mesh.uv_layers.new()
        for i, c in enumerate(((0, 1), (0, 0), (1, 0), (1, 1))):
            uv.data[i].uv = c
        mesh.materials.append(m)
        bpy.context.collection.objects.link(bpy.data.objects.new("v", mesh))


def shot(name, build, eye, look, size=(1100, 800), lens=50):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    MATS.clear()
    build()
    s = bpy.context.scene
    cam = bpy.data.objects.new("c", bpy.data.cameras.new("c"))
    s.collection.objects.link(cam)
    cam.data.lens = lens
    e, t = Vector((eye[0], -eye[2], eye[1])), Vector((look[0], -look[2], look[1]))
    cam.location = e
    cam.rotation_euler = (t - e).to_track_quat("-Z", "Y").to_euler()
    s.camera = cam
    sun = bpy.data.objects.new("s", bpy.data.lights.new("s", "SUN"))
    sun.data.energy = 2.5
    sun.rotation_euler = (math.radians(50), 0, math.radians(25))
    s.collection.objects.link(sun)
    s.world = bpy.data.worlds.new("w")
    s.world.use_nodes = True
    bg = s.world.node_tree.nodes["Background"]
    bg.inputs["Color"].default_value = (.35, .4, .5, 1)
    bg.inputs["Strength"].default_value = .8
    s.view_settings.view_transform = "Standard"
    s.render.engine = "BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in [i.identifier for i in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items] else "BLENDER_EEVEE"
    s.render.resolution_x, s.render.resolution_y = size
    s.render.filepath = os.path.join(out, name + ".png")
    bpy.ops.render.render(write_still=True)


def quad(points, uv, ref, alpha=1.0):
    """грань створки: points в блоках игры, uv в долях листа"""
    mesh = bpy.data.meshes.new("d")
    mesh.from_pydata([(p[0], -p[2], p[1]) for p in points], [], [(0, 1, 2, 3)])
    layer = mesh.uv_layers.new()
    for i, (u, v) in enumerate(uv):
        layer.data[i].uv = (u, 1 - v)
    m = texture(ref)
    m.use_backface_culling = True
    if alpha < 1:
        key = f"{ref}@{alpha}"
        if key not in MATS:
            g = m.copy()
            n = g.node_tree.nodes
            tex = next(x for x in n if x.type == "TEX_IMAGE")
            mul = n.new("ShaderNodeMath")
            mul.operation, mul.inputs[1].default_value = "MULTIPLY", alpha
            g.node_tree.links.new(tex.outputs["Alpha"], mul.inputs[0])
            g.node_tree.links.new(mul.outputs[0], n["Principled BSDF"].inputs["Alpha"])
            g.surface_render_method = "BLENDED"
            MATS[key] = g
        m = MATS[key]
    mesh.materials.append(m)
    bpy.context.collection.objects.link(bpy.data.objects.new("d", mesh))


# углы куба в порядке WardrobeRenderer.face
DOOR_FACES = {"north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
              "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)), "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
              "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)), "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1))}


def doors(wood, at, left, right, clear=0):
    """повторяет WardrobeRenderer: шкаф фасадом на север, управляющая клетка в at"""
    ref = f"slaviki_home:entity/wardrobe/{wood}"
    width, bottom, top = 13.73, .52, 30.48
    for side, opened in enumerate((left, right)):
        angle = math.radians(opened * 105) * (1 if side == 0 else -1)
        hinge = Vector(((2.02 if side == 0 else 29.98) / 16, 0, -.25 / 16)) + Vector(at)
        x0 = 0 if side == 0 else -width
        handle = x0 + (width - 2.5 if side == 0 else 1.5)

        def face(name, lo, hi, uv, alpha=1.0):
            pts = []
            for c in DOOR_FACES[name]:
                p = Vector([(hi if c[i] else lo)[i] / 16 for i in range(3)])
                pts.append(Matrix.Rotation(angle, 3, "Y") @ p + hinge)
            u0, v0, u1, v1 = uv
            quad(pts, [(u0 / 64, v0 / 64), (u0 / 64, v1 / 64), (u1 / 64, v1 / 64), (u1 / 64, v0 / 64)], ref, alpha)

        lo, hi = (x0, bottom, -.75), (x0 + width, top, 1)
        if clear > 0:
            face("south", lo, hi, (28, 0, 56, 60), 1 - clear * .65)
            continue
        for name, uv in (("north", (0, 0, 28, 60)), ("south", (28, 0, 56, 60)), ("west", (56, 0, 60, 60)), ("east", (56, 0, 60, 60)),
                         ("up", (56, 0, 60, 4)), ("down", (56, 0, 60, 4))):
            face(name, lo, hi, uv)
        h = top - bottom
        for f in ((0, 0, 2, h), (width - 2, 0, width, h), (2, 0, width - 2, 2.5), (2, 13, width - 2, 15.5), (2, h - 2.5, width - 2, h)):
            for name in DOOR_FACES:
                if name != "south":
                    face(name, (x0 + f[0], bottom + f[1], -1.25), (x0 + f[2], bottom + f[3], -.75),
                         (f[0] * 2, (h - f[3]) * 2, f[2] * 2, (h - f[1]) * 2))
        for name in DOOR_FACES:
            if name != "south":
                face(name, (handle, 13, -2.2), (handle + 1, 18, -1.25), (60, 0, 64, 8))


def wardrobe(wood, at, left=0, right=0, clear=0):
    for x in (0, 1):
        for y in (0, 1):
            block(f"{wood}_wardrobe_{x}{y}", (at[0] + x, at[1] + y, at[2]))
    doors(wood, at, left, right, clear)


def room():
    vanilla("stone_bricks", -3, -1, -5, 12, 0, 1)


def wall():
    room()
    vanilla("spruce_planks", -2, 0, 1, 11, 3, 1.3)


def wardrobes():
    wall()
    wardrobe("oak", (0, 0, 0))
    wardrobe("dark_oak", (3, 0, 0), .25, .25)
    wardrobe("spruce", (6, 0, 0), 1, 1)


def pair():
    """два впритык у стены: крыши и бока не должны мерцать"""
    wall()
    wardrobe("oak", (0, 0, 0))
    wardrobe("oak", (2, 0, 0))


def woods():
    room()
    for i, wood in enumerate(("birch", "jungle", "acacia", "mangrove", "cherry", "bamboo", "crimson", "warped")):
        wardrobe(wood, (i % 4 * 2.6 - 1, 0 if i < 4 else 2.4, 0))


def view_inside(clear):
    def build():
        room()
        vanilla("oak_planks", -1, 0, -4, 0, 2, -3)
        vanilla("red_wool", 1, 0, -3.5, 1.6, 2.4, -3)
        wardrobe("oak", (0, 0, 0), 0, 0, clear)
    return build


def box(tex, x1, y1, z1, x2, y2, z2):
    vanilla(tex, x1, y1, z1, x2, y2, z2)


def bed():
    """кровать вдоль x и человек под ней: прижат в 0.4 по высоте"""
    room()
    for x in (0, 1.8):
        for z in (0, .8):
            box("oak_planks", x, 0, z, x + .2, .1875, z + .2)
    box("red_wool", 0, .1875, 0, 2, .5625, 1)
    for tex, x1, x2, z1, z2, h in (("blue_wool", .1, .8, .28, .72, .09), ("cyan_wool", .8, 1.5, .26, .74, .09), ("terracotta", 1.5, 1.95, .27, .73, .185)):
        box(tex, x1, .001, z1, x2, h, z2)


def shutters():
    vanilla("stone_bricks", -2, -1, -1, 9, 0, 3)
    # стена за ставнями (юг), в ней окна из стекла
    for x in range(-1, 8):
        for y in range(0, 3):
            if not (x in (1, 4) and y == 1):
                vanilla("spruce_planks", x, y, 1, x + 1, y + 1, 1.4)
    for x in (1, 4):
        vanilla("glass", x, 1, 1.1, x + 1, 2, 1.2)
    block("oak_shutter", (1, 1, 0))
    block("oak_shutter_open", (4, 1, 0))
    block("birch_shutter", (6, 1, 0))


def hatches():
    vanilla("stone_bricks", -1, -2, -1, 7, -1, 3)
    for i, state in enumerate(("closed", "ajar", "open")):
        block(f"spruce_hatch_{state}", (i * 2, 0, 0))
    for i in range(3):
        block(f"mud_trail_{i}", (i * 2, -1, 1.6))


shot("wardrobes", wardrobes, (1.5, 2.4, -8), (4, 1, 0), size=(1400, 700), lens=40)
shot("wardrobe_close", wardrobes, (-.6, 1.9, -3), (1, 1, 0), size=(900, 900), lens=38)
shot("wardrobe_open", wardrobes, (5.8, 1.7, -3.2), (7, .9, .5), size=(900, 900), lens=38)
shot("wardrobe_pair", pair, (5.6, 3.3, -3.6), (2, 1.2, 0), size=(1100, 800), lens=45)
shot("wardrobe_woods", woods, (4, 2.8, -12), (4, 2, 0), size=(1300, 800), lens=45)
shot("inside_opaque", view_inside(0), (.7, 1.63, .5), (1, 1.4, -1), size=(1100, 700), lens=18)
shot("inside_clear", view_inside(1), (.7, 1.63, .5), (1, 1.4, -1), size=(1100, 700), lens=18)
shot("bed_friend", bed, (1.6, 1.0, -2.2), (1, .15, .5), size=(1100, 700), lens=45)
shot("bed_eye", bed, (1, .35, 1.08), (1, .35, 4), size=(1100, 700), lens=18)
shot("shutters", shutters, (.5, 2.2, -5.5), (3, 1.3, 1), lens=45)
shot("hatches", hatches, (-.5, 2.2, -4.2), (2.8, 0, .5), lens=40)
