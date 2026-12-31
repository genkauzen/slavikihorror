"""Показ The Intruder рендером: blender -b blender/intruder.blend --python blender/show.py -- portrait turntable
Результат в blender/renders. Модель не меняет, .blend не сохраняет."""
import bpy, math, os, sys
from mathutils import Vector

what = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else ["portrait"]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "renders")
sc = bpy.context.scene
for o in list(sc.objects):
    if o.type in ("LIGHT", "CAMERA"):
        bpy.data.objects.remove(o)
bg = next(n for n in sc.world.node_tree.nodes if n.type == "BACKGROUND")
bg.inputs[0].default_value = (.012, .015, .021, 1)
sc.view_settings.view_transform = "AgX"

m = bpy.data.materials.new("floor")
m.use_nodes = True
b = next(n for n in m.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
b.inputs["Base Color"].default_value = (.030, .030, .034, 1)
b.inputs["Roughness"].default_value = .75
bpy.ops.mesh.primitive_plane_add(size=60)
bpy.context.object.data.materials.append(m)

rig = bpy.data.objects.new("rig", None)
sc.collection.objects.link(rig)


def light(loc, at, energy, size, color):
    l = bpy.data.lights.new("l", "AREA")
    l.energy, l.size, l.color = energy, size, color
    o = bpy.data.objects.new("l", l)
    o.location = loc
    o.rotation_euler = (Vector(at) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    o.parent = rig
    sc.collection.objects.link(o)


light((-2.6, -3.4, 4.6), (0, -.3, 2.9), 190, .8, (1, .90, .78))      # тёплый ключевой сверху сбоку
light((2.8, 2.6, 4.2), (0, 0, 2.6), 260, 1.0, (.55, .70, 1))         # холодный контур сзади
light((1.6, -4.5, 1.0), (0, -.3, 2.4), 22, 2.0, (.70, .80, 1))       # слабая подсветка снизу


def camera(loc, at, lens):
    c = bpy.data.cameras.new("c")
    c.lens = lens
    o = bpy.data.objects.new("c", c)
    o.location = loc
    o.rotation_euler = (Vector(at) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    o.parent = rig
    sc.collection.objects.link(o)
    sc.camera = o


if "portrait" in what:
    sc.render.engine = "CYCLES"
    sc.cycles.samples = 48
    sc.cycles.use_denoising = True
    for name, loc, at, lens, res in (("show_portrait", (.75, -2.75, 2.95), (0, -.35, 3.12), 62, (1400, 1200)),
                                     ("show_full", (1.6, -7.6, 1.5), (0, 0, 1.90), 58, (1000, 1300))):
        camera(loc, at, lens)
        sc.render.resolution_x, sc.render.resolution_y = res
        sc.render.filepath = os.path.join(OUT, name + ".png")
        bpy.ops.render.render(write_still=True)

if "turntable" in what:
    engines = [e.identifier for e in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items]
    sc.render.engine = next((e for e in ("BLENDER_EEVEE", "BLENDER_EEVEE_NEXT") if e in engines), "CYCLES")
    sc.eevee.taa_render_samples = 16
    camera((0, -7.4, 2.0), (0, 0, 1.90), 58)
    sc.render.resolution_x, sc.render.resolution_y = 800, 1080
    sc.render.fps = 24
    sc.frame_start, sc.frame_end = 1, 96
    for f, a in ((1, 0), (97, 360)):
        rig.rotation_euler = (0, 0, math.radians(a))
        rig.keyframe_insert("rotation_euler", frame=f)
    frames = os.path.join(OUT, "turntable_frames")
    os.makedirs(frames, exist_ok=True)
    act = rig.animation_data.action
    curves = act.fcurves if hasattr(act, "fcurves") else [c for l in act.layers for st in l.strips for bag in st.channelbags for c in bag.fcurves]
    for c in curves:
        for k in c.keyframe_points:
            k.interpolation = "LINEAR"
    sc.render.filepath = os.path.join(frames, "f_")
    bpy.ops.render.render(animation=True)
print("SHOWN")
