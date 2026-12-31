"""Рация: текстуры и показ модели так, как её видит игра.
blender -b --python blender/radio_art.py            текстуры
blender -b --python blender/radio_art.py -- show    ещё и картинка blender/renders/radio.png: инвентарь, третье лицо, вид из глаз"""
import bpy, json, math, numpy as np, os, sys
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(os.path.dirname(HERE), "src/main/resources/assets/slaviki_radio")
g = np.random.default_rng(7)
# палитра: корпус болотно-серый, металл, кость, ржавчина
BODY = [(.205, .222, .184), (.246, .266, .220), (.292, .314, .258), (.365, .388, .315)]
EDGE = (.118, .126, .110)
METAL = [(.30, .292, .272), (.42, .408, .378), (.56, .54, .495)]
BONE, RUST, BLACK = (.78, .71, .58), (.45, .225, .115), (.066, .066, .064)


def write(name, a):
    path = os.path.join(RES, "textures/item", name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    h, w = a.shape[:2]
    im = bpy.data.images.new("t", w, h, alpha=True)
    im.pixels.foreach_set(np.flipud(a).astype(np.float32).ravel())
    im.filepath_raw, im.file_format = path, "PNG"
    im.save()
    bpy.data.images.remove(im)


t = np.zeros((32, 32, 4)); t[..., 3] = 1; t[..., :3] = BLACK


def dots(x, y, w, h, shades, weights):
    t[y:y + h, x:x + w, :3] = np.array(shades)[g.choice(len(shades), (h, w), p=weights)]


def px(x, y, c, w=1, h=1):
    t[y:y + h, x:x + w, :3] = c


def panel(x, y, w, h):
    """Крашеный пластик: шум из трёх оттенков, светлый верх, тёмный край, потёртые углы"""
    dots(x, y, w, h, BODY[:3], (.2, .6, .2))
    px(x, y, BODY[3], w, 1); px(x, y + h - 1, EDGE, w, 1)
    px(x, y, BODY[2], 1, h); px(x + w - 1, y, EDGE, 1, h)


panel(0, 0, 10, 18)
px(1, 1, METAL[1], 2, 1); px(1, 2, METAL[0])                      # краска слезла до металла
px(8, 16, RUST); px(7, 17, RUST); px(1, 16, METAL[0])
panel(10, 0, 6, 18)
for y in (11, 13, 15): px(11, y, EDGE, 4, 1)                        # насечка под пальцы
px(11, 1, METAL[1]); px(14, 16, RUST)
panel(16, 0, 10, 18)
px(17, 15, EDGE, 8, 1); px(18, 16, METAL[1]); px(23, 16, METAL[1])  # крышка батарейки с винтами
px(24, 14, RUST); px(24, 13, RUST)
panel(16, 18, 10, 6)
# решётка динамика
dots(0, 18, 8, 7, METAL[:2], (.6, .4))
px(0, 18, METAL[2], 8, 1); px(0, 24, EDGE, 8, 1)
for y in (19, 21, 23): px(1, y, BLACK, 6, 1)
px(6, 20, RUST)
# пластинка с кнопками и каналом
dots(8, 18, 7, 5, [EDGE, BLACK], (.6, .4))
px(8, 18, METAL[0], 7, 1)
px(9, 19, BONE, 5, 1); px(9, 20, (.60, .54, .43), 5, 1); px(11, 19, BLACK); px(13, 20, BLACK); px(10, 20, BLACK)
for x in (9, 11, 13): px(x, 22, METAL[1])
# антенна: резина с витками, медный колпачок
for y in range(13): px(28, y, (.175, .175, .18) if y % 2 else (.105, .105, .11), 1, 1); px(29, y, (.085, .085, .09))
px(28, 13, (.55, .31, .18), 2, 1); px(28, 14, (.36, .19, .11), 2, 1)
# ручка: бок с насечкой, сверху риска
for x in range(3): px(26 + x, 18, METAL[2 if x == 0 else 1]); px(26 + x, 19, METAL[x % 2]); px(26 + x, 20, EDGE)
dots(29, 18, 3, 3, METAL[:2], (.4, .6)); px(30, 18, BONE, 1, 2)
# кнопка «говорить»: выцветшая красная
dots(10, 24, 3, 5, [(.50, .135, .105), (.42, .11, .088)], (.6, .4)); px(10, 24, (.62, .20, .15), 3, 1); px(10, 28, (.22, .06, .05), 3, 1)
# скоба
dots(16, 24, 5, 8, METAL[:2], (.5, .5)); px(16, 24, METAL[2], 5, 1); px(16, 31, EDGE, 5, 1); px(18, 29, RUST)
# кольцо у антенны
dots(0, 26, 3, 2, METAL, (.3, .4, .3)); px(0, 27, EDGE, 3, 1)
write("radio", t)


def lamp(core, rim, glint):
    a = np.zeros((16, 16, 4)); a[..., 3] = 1; a[..., :3] = rim
    a[4:12, 4:12, :3] = core; a[4:8, 4:8, :3] = glint
    return a


write("radio_lamp_off", lamp((.16, .045, .035), (.075, .03, .025), (.24, .085, .065)))
write("radio_lamp_on", lamp((.80, .46, .11), (.46, .22, .05), (1, .74, .33)))
write("radio_lamp_live", lamp((1, .16, .07), (.72, .05, .025), (1, .62, .42)))

if "show" not in sys.argv:
    sys.exit()

# ---------- показ ----------
sc = bpy.context.scene
for o in list(sc.objects): bpy.data.objects.remove(o)
base = json.load(open(os.path.join(RES, "models/item/radio_base.json")))
FACES = {"north": ((1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)), "south": ((0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)),
         "east": ((1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)), "west": ((0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)),
         "up": ((0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)), "down": ((0, 0, 1), (1, 0, 1), (1, 0, 0), (0, 0, 0))}
SHADE = {"north": .8, "south": .8, "east": .6, "west": .6, "up": 1, "down": .5}


def material(png, shade, plain=None):
    m = bpy.data.materials.new("m"); m.use_nodes = True
    n = m.node_tree.nodes; l = m.node_tree.links; n.clear()
    out, em = n.new("ShaderNodeOutputMaterial"), n.new("ShaderNodeEmission")
    em.inputs[1].default_value = shade
    if plain: em.inputs[0].default_value = (*plain, 1)
    else:
        tex = n.new("ShaderNodeTexImage"); tex.image = bpy.data.images.load(os.path.join(RES, "textures", png + ".png"), check_existing=True); tex.interpolation = "Closest"
        l.new(tex.outputs[0], em.inputs[0])
    l.new(em.outputs[0], out.inputs[0])
    return m


# игра: y вверх, z на нас. Blender: z вверх
AXES = Matrix(((1, 0, 0, 0), (0, 0, -1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))


def quad(points, uvs, mat, m):
    mesh = bpy.data.meshes.new("q"); mesh.from_pydata([AXES @ m @ Vector(p) for p in points], [], [(0, 1, 2, 3)])
    layer = mesh.uv_layers.new()
    for i, uv in enumerate(uvs): layer.data[i].uv = uv
    mesh.materials.append(mat); o = bpy.data.objects.new("q", mesh); sc.collection.objects.link(o)


def radio(state, m):
    texs = {"#radio": "item/radio", "#lamp": "item/radio_lamp_" + state}
    for e in base["elements"]:
        a, b = np.array(e["from"]) / 16, np.array(e["to"]) / 16
        for d, face in e["faces"].items():
            u0, v0, u1, v1 = [x / 16 for x in face["uv"]]
            quad([[a[i] if c[i] == 0 else b[i] for i in range(3)] for c in FACES[d]],
                 [(u0, 1 - v0), (u1, 1 - v0), (u1, 1 - v1), (u0, 1 - v1)],
                 material(texs[face["texture"]], 1 if face["texture"] == "#lamp" else SHADE[d]), m)


def display(name):
    d = base["display"][name]
    r = [math.radians(x) for x in d.get("rotation", (0, 0, 0))]
    return (Matrix.Translation(Vector(d.get("translation", (0, 0, 0))) / 16) @ Matrix.Rotation(r[0], 4, "X") @ Matrix.Rotation(r[1], 4, "Y") @ Matrix.Rotation(r[2], 4, "Z")
            @ Matrix.Diagonal((*d.get("scale", (1, 1, 1)), 1)) @ Matrix.Translation((-.5, -.5, -.5)))


def box(a, b, color, m):
    for d, cs in FACES.items():
        quad([[a[i] / 16 if c[i] == 0 else b[i] / 16 for i in range(3)] for c in cs], [(0, 0)] * 4, material(None, SHADE[d], color), m)


def shot(name, loc, look, lens=None, ortho=None, size=(560, 560)):
    sc.render.resolution_x, sc.render.resolution_y = size
    c = bpy.data.cameras.new("c")
    if ortho: c.type, c.ortho_scale = "ORTHO", ortho
    else: c.sensor_fit = "VERTICAL"; c.angle_y = math.radians(lens)
    c.clip_start = .01
    o = bpy.data.objects.new("c", c); sc.collection.objects.link(o); sc.camera = o
    loc, look = AXES @ Vector(loc), AXES @ Vector(look)
    o.location = loc; o.rotation_euler = (look - loc).to_track_quat("-Z", "Y").to_euler()
    sc.render.filepath = os.path.join(HERE, "renders", name); bpy.ops.render.render(write_still=True)
    for o in list(sc.objects): bpy.data.objects.remove(o)


sc.render.engine = "CYCLES"; sc.cycles.samples = 16; sc.cycles.device = "CPU"
sc.view_settings.view_transform = "Standard"
if not sc.world: sc.world = bpy.data.worlds.new("w")
sc.world.use_nodes = True
bg = next((n for n in sc.world.node_tree.nodes if n.type == "BACKGROUND"), None) or sc.world.node_tree.nodes.new("ShaderNodeBackground")
bg.inputs[0].default_value = (.10, .11, .13, 1)
os.makedirs(os.path.join(HERE, "renders"), exist_ok=True)

names = []
radio("on", display("gui")); shot("radio_gui.png", (0, 0, 3), (0, 0, 0), ortho=1.0); names.append("radio_gui.png")
radio("live", Matrix.Translation((.56, -.52, -.72)) @ display("firstperson_righthand"))
radio("on", Matrix.Translation((-.56, -.52, -.72)) @ display("firstperson_lefthand"))
shot("radio_first.png", (0, 0, 0), (0, 0, -1), 70, size=(1120, 630)); names.append("radio_first.png")
# третье лицо: рука с предметом, как в ItemInHandLayer
body = Matrix.Diagonal((-1, -1, 1, 1)) @ Matrix.Translation((0, -1.501, 0))
SKIN, SHIRT, LEG = (.42, .29, .22), (.13, .20, .24), (.10, .10, .16)
box((-4, -8, -4), (4, 0, 4), SKIN, body); box((-4, 0, -2), (4, 12, 2), SHIRT, body); box((-4, 12, -2), (4, 24, 2), LEG, body)
for side, hand in ((-1, "thirdperson_righthand"), (1, "thirdperson_lefthand")):
    arm = body @ Matrix.Translation((side * 5 / 16, 2 / 16, 0)) @ Matrix.Rotation(-math.pi / 10, 4, "X")
    box((-3 if side < 0 else -1, -2, -2), (1 if side < 0 else 3, 10, 2), SKIN, arm)
    radio("live", arm @ Matrix.Rotation(-math.pi / 2, 4, "X") @ Matrix.Rotation(math.pi, 4, "Y") @ Matrix.Translation((-side / 16, .125, -.625)) @ display(hand))
shot("radio_third.png", (-1.2, 1.5, -2.0), (0, .95, 0), 42); names.append("radio_third.png")

# всё в одну картинку: снизу вид из глаз
def load(n):
    im = bpy.data.images.load(os.path.join(HERE, "renders", n)); a = np.empty(im.size[0] * im.size[1] * 4, np.float32); im.pixels.foreach_get(a)
    os.remove(os.path.join(HERE, "renders", n))
    return a.reshape(im.size[1], im.size[0], 4)


pic = {n: load(n) for n in names}
sheet = np.concatenate([pic["radio_first.png"], np.concatenate([pic["radio_gui.png"], pic["radio_third.png"]], 1)], 0)
im = bpy.data.images.new("s", sheet.shape[1], sheet.shape[0]); im.pixels.foreach_set(sheet.ravel()); im.filepath_raw = os.path.join(HERE, "renders", "radio.png"); im.file_format = "PNG"; im.save()
