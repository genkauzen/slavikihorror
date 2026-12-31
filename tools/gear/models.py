"""Посмотреть модели снаряжения без игры: blender -b --python tools/gear/models.py -- build/gear
Читает те же JSON, что и игра, с её правилами поворота кубиков и положений в руке и в инвентаре."""
import bpy, json, math, os, sys
from mathutils import Matrix, Vector

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "src/main/resources/assets/slaviki_gear")
OUT = os.path.abspath(sys.argv[sys.argv.index("--") + 1])
os.makedirs(OUT, exist_ok=True)
TO_B = Matrix(((1, 0, 0, 0), (0, 0, -1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
FACES = {
    "north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
    "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)), "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
    "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)), "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1))}
mats = {}


def material(tex, glow):
    key = (tex, glow)
    if key not in mats:
        m = bpy.data.materials.new(str(key)); m.use_nodes = True
        n, l = m.node_tree.nodes, m.node_tree.links
        n.clear()
        img = n.new("ShaderNodeTexImage"); img.interpolation = "Closest"
        img.image = bpy.data.images.load(os.path.join(RES, "textures", tex.split(":")[1] + ".png"))
        out = n.new("ShaderNodeOutputMaterial")
        sh = n.new("ShaderNodeEmission") if glow else n.new("ShaderNodeBsdfDiffuse")
        if glow and glow is not True:
            mul = n.new("ShaderNodeMixRGB"); mul.blend_type = "MULTIPLY"; mul.inputs[0].default_value = 1; mul.inputs[2].default_value = (*glow, 1)
            l.new(img.outputs[0], mul.inputs[1]); l.new(mul.outputs[0], sh.inputs[0])
        else:
            l.new(img.outputs[0], sh.inputs[0])
        l.new(sh.outputs[0], out.inputs[0])
        mats[key] = m
    return mats[key]


def load(name, at=Matrix(), glow=None):
    data = json.load(open(os.path.join(RES, "models", name + ".json")))
    tex = data["textures"]["t"]
    for e in data["elements"]:
        lo, hi = Vector(e["from"]), Vector(e["to"])
        turn = Matrix()
        if "rotation" in e:
            r = e["rotation"]; o = Matrix.Translation(Vector(r["origin"]))
            turn = o @ Matrix.Rotation(math.radians(r["angle"]), 4, r["axis"].upper()) @ o.inverted()
        for side, f in e["faces"].items():
            pts = [turn @ Vector([hi[i] if c[i] else lo[i] for i in range(3)]) / 1 for c in FACES[side]]
            pts = [TO_B @ (at @ (p / 16)) for p in pts]
            me = bpy.data.meshes.new("f"); me.from_pydata(pts, [], [(0, 1, 2, 3)])
            u0, v0, u1, v1 = [c / 16 for c in f["uv"]]
            uv = me.uv_layers.new()
            for i, c in enumerate(((u0, v0), (u0, v1), (u1, v1), (u1, v0))):
                uv.data[i].uv = (c[0], 1 - c[1])
            shine = (glow or True) if "tintindex" in f else None
            me.materials.append(material(tex, shine))
            scene.collection.objects.link(bpy.data.objects.new("f", me))
    return data


def cube(lo, hi, rgb):
    bpy.ops.mesh.primitive_cube_add(size=1)
    o = bpy.context.object
    lo, hi = Vector(lo) / 16, Vector(hi) / 16
    c = (lo + hi) / 2; s = hi - lo
    o.location = TO_B @ c; o.scale = (s.x, s.z, s.y)
    m = bpy.data.materials.new("c"); m.use_nodes = True
    m.node_tree.nodes["Principled BSDF"].inputs[0].default_value = (*rgb, 1); m.node_tree.nodes["Principled BSDF"].inputs["Roughness"].default_value = 1
    o.data.materials.append(m)
    return o


def shot(name, eye, target, w=900, h=600, ortho=None, lens=50):
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); scene.collection.objects.link(cam)
    eye, target = TO_B @ Vector(eye), TO_B @ Vector(target)
    cam.location = eye; cam.rotation_euler = (target - eye).to_track_quat("-Z", "Y").to_euler()
    cam.data.lens = lens; cam.data.clip_start = .01
    if ortho:
        cam.data.type = "ORTHO"; cam.data.ortho_scale = ortho
    world = bpy.data.worlds.new("w"); world.use_nodes = True; world.node_tree.nodes["Background"].inputs[0].default_value = (.35, .37, .38, 1); scene.world = world
    sun = bpy.data.objects.new("s", bpy.data.lights.new("s", "SUN")); sun.data.energy = 3.2; sun.rotation_euler = (.75, .25, .5); scene.collection.objects.link(sun)
    scene.camera = cam; scene.render.engine = "CYCLES"; scene.cycles.samples = 24; scene.view_settings.view_transform = "Standard"
    scene.render.resolution_x, scene.render.resolution_y = w, h
    scene.render.filepath = os.path.join(OUT, name + ".png")
    bpy.ops.render.render(write_still=True)
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)


T, R = Matrix.Translation, lambda deg, ax: Matrix.Rotation(math.radians(deg), 4, ax)
PIVOT = 12.5 / 16


def tripod(x, z, yaw, pitch, lamp=True):
    """Поворот головы - как в TripodRenderer"""
    load("block/camera", T((x, 0, z)))
    turn = T((x + .5, PIVOT, z + .5)) @ R(180 - yaw, "Y") @ R(-pitch, "X") @ T((-.5, -PIVOT, -.5))
    load("block/camera_head", turn)
    if lamp:
        load("block/camera_lamp", turn, (1, .12, .06))


tripod(0, 0, 0, 0); tripod(1.4, 0, -50, 30); tripod(2.8, 0, 160, -30, False)
cube((-20, -1, -20), (90, 0, 40), (.16, .18, .13))
shot("camera", (2.6, 1.5, 4.2), (1.9, .5, .4), 1100, 520)

for i, (n, c) in enumerate((("red", (.85, .1, .05)), ("yellow", (.9, .5, .06)), ("blue", (.12, .5, .8)), ("white", (.95, .9, .8)))):
    load("block/marker_" + n, T((i * .55, 0, 0)))
    if i < 3:
        load("block/marker_lamp", T((i * .55, 0, 0)), c)
cube((-20, -1, -20), (60, 0, 40), (.16, .18, .13))
shot("marker", (1.7, 1.0, 2.2), (1.3, .25, .5), 1000, 420)

head = cube((1.6, 1.6, 1.6), (14.4, 14.4, 14.4), (.45, .29, .20))
for x in (4, 9.6):
    cube((x, 6.2, 1.5), (x + 2.4, 7.8, 1.7), (.8, .8, .8))
load("item/headcam")
cube((1.6, -20, 4.8), (14.4, 1.6, 11.2), (.10, .16, .18))
shot("headcam", (2.4, 1.1, -1.4), (.62, .45, .45), 760, 620)

ICONS = ["tablet", "camera", "marker", "headcam", "tape"]
for i, n in enumerate(ICONS):
    d = json.load(open(os.path.join(RES, f"models/item/{n}.json")))["display"]
    for row, key in ((0, "gui"), (1, "firstperson_righthand"), (2, "thirdperson_righthand")):
        v = d[key]; r = v["rotation"]
        m = T(Vector(v["translation"]) / 16) @ R(r[0], "X") @ R(r[1], "Y") @ R(r[2], "Z") @ Matrix.Scale(v["scale"][0], 4) @ T((-.5, -.5, -.5))
        load("item/" + n, T((i * 1.15, -row * 1.15, 0)) @ m)
shot("items", (2.3, -1.15, 6), (2.3, -1.15, 0), 1150, 700, ortho=5.9)
print("MODELS DONE")
