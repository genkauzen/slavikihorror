"""Окна картинкой без игры: та же геометрия, что в client/glass/Windows.java, наши текстуры, поза из tools/poses.
python tools/glass/render.py <папка поз> <куда.jpg>. Нужны bpy, numpy, pillow. Свет приблизительный: это проверка формы и порядка слоёв, а не кадр из игры."""
import bpy, math, os, sys
import numpy as np
from mathutils import Matrix, Vector
folder, out = sys.argv[1:3]
here = os.path.dirname(os.path.abspath(__file__)); root = here + '/../..'
R = root + '/src/main/resources/'; PACK = R + 'resourcepacks/forest/assets/minecraft/textures/block/'; OWN = R + 'assets/slavikihorror/textures/block/'
HOOD, W, H = 1.85, 640, 420
data = np.loadtxt(f'{folder}/window.txt'); row = data[int(len(data) * .62)]
P = "head jaw body coat arm_l forearm_l hand_l leg_l shin_l arm_r forearm_r hand_r leg_r shin_r boot_l paw_l boot_r paw_r neck chest".split()
bpy.ops.wm.open_mainfile(filepath=root + '/blender/intruder.blend'); sc = bpy.context.scene
for o in list(sc.objects):
    if o.type in ('LIGHT', 'CAMERA'): bpy.data.objects.remove(o)
bg = next(n for n in sc.world.node_tree.nodes if n.type == 'BACKGROUND'); bg.inputs[0].default_value = (.05, .07, .13, 1)
smooth = lambda v: (lambda c: c * c * (3 - 2 * c))(np.clip(v, 0, 1))
SHARE = {'body': ('body', 'chest', lambda g: smooth((g[:, 1] - 1.98) / .74)), 'neck': ('chest', 'neck', lambda g: smooth((g[:, 2] + .12) / .40))}
for s in 'lr':
    SHARE['hand_' + s] = ('forearm_' + s, 'hand_' + s, lambda g: 1 - smooth((g[:, 1] - 1.30) / .26)); SHARE['paw_' + s] = ('shin_' + s, 'paw_' + s, lambda g: 1 - smooth((g[:, 1] - .11) / .22))
mats = row[4:].reshape(-1, 4, 4); him = []
for o in [o for o in sc.objects if o.type == 'MESH']:
    if o.name not in P or o.name.startswith('boot'): o.hide_render = True; continue
    v = np.array([(o.matrix_world @ q.co)[:] for q in o.data.vertices]); g = np.stack([v[:, 0], v[:, 2], -v[:, 1], np.ones(len(v))], 1)
    a, b, w = SHARE.get(o.name, (o.name, o.name, lambda g: np.zeros(len(g)))); w = w(g)[:, None]
    him.append((o, ((g @ mats[P.index(a)]) * (1 - w) + (g @ mats[P.index(b)]) * w)[:, :3])); o.matrix_world = Matrix()
B = lambda q: np.stack([q[..., 0], -q[..., 2], q[..., 1]], -1)


def material(name, image=None, color=(1, 1, 1), alpha=None, glow=0, tint=1, stretch=False):
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; b = next(n for n in nt.nodes if n.type == 'BSDF_PRINCIPLED')
    b.inputs['Roughness'].default_value = 1; b.inputs['Specular IOR Level'].default_value = 0; b.inputs['Base Color'].default_value = (*color, 1)
    if image:
        t = nt.nodes.new('ShaderNodeTexImage'); t.image = bpy.data.images.load(image) if isinstance(image, str) else image; t.interpolation = 'Closest'
        nt.links.new(t.outputs[0], b.inputs['Base Color'])
        if alpha is None: nt.links.new(t.outputs[1], b.inputs['Alpha'])
    if alpha is not None: b.inputs['Alpha'].default_value = alpha
    if glow: b.inputs['Emission Color'].default_value = (*color, 1); b.inputs['Emission Strength'].default_value = glow
    return m


def quads(name, faces, mat, uv=None):
    v = np.array(faces, float).reshape(-1, 3); me = bpy.data.meshes.new(name); me.from_pydata(B(v).tolist(), [], [list(range(i, i + 4)) for i in range(0, len(v), 4)])
    layer = me.uv_layers.new(); flat = np.tile([[0, 0], [1, 0], [1, 1], [0, 1]], (len(faces), 1)) if uv is None else np.array(uv, float).reshape(-1, 2)
    layer.data.foreach_set('uv', flat.ravel()); me.materials.append(mat); o = bpy.data.objects.new(name, me); sc.collection.objects.link(o); return o


def cube(x, y, z, sx=1, sy=1, sz=1):
    a, b = np.array((x, y, z), float), np.array((x + sx, y + sy, z + sz), float); f = []
    for ax in range(3):
        u, w = [(2, 1), (0, 2), (0, 1)][ax]
        for end in (a, b):
            q = np.tile(end if end is a else b, (4, 1)); q[:, u] = a[u], b[u], b[u], a[u]; q[:, w] = a[w], a[w], b[w], b[w]; q[:, ax] = end[ax]; f.append(q)
    return f


planks, log, snow = material('доски', PACK + 'spruce_planks.png', alpha=1), material('ствол', PACK + 'spruce_log.png', alpha=1), material('снег', PACK + 'snow.png', alpha=1)
X0, X1, Y0, Y1, Z = -2, 1, 1, 3, 2.0       # окно 3x2, стекло посередине стены
wall = [f for x in range(-6, 6) for y in range(-1, 4) if not (X0 <= x < X1 and Y0 <= y < Y1) for f in cube(x, y, 1.5)]
room = [f for x in range(-6, 6) for z in range(2, 10) for y in (-1, 4) for f in cube(x, y, z + .5)] + [f for x in (-7, 6) for z in range(2, 10) for y in range(0, 4) for f in cube(x, y, z + .5)] + [f for x in range(-6, 6) for y in range(0, 4) for f in cube(x, y, 10.5)]
quads('стена', wall, planks); quads('комната', room, planks)
quads('двор', [[(x, -.02, z), (x + 1, -.02, z), (x + 1, -.02, z + 1), (x, -.02, z + 1)] for x in range(-14, 14) for z in range(-22, 2)], snow)
quads('лес', [f for x, z in ((-7, -7), (-4, -12), (2, -9), (5, -6), (8, -13), (-10, -15), (0, -16)) for y in range(0, 9) for f in cube(x, y, z)], log)
panes = [(x, y) for x in range(X0, X1) for y in range(Y0, Y1)]; sheet = lambda x, y, z: [(x, y, z), (x + 1, y, z), (x + 1, y + 1, z), (x, y + 1, z)]
quads('рама', [sheet(x, y, Z) for x, y in panes], material('рама', PACK + 'glass.png')); quads('пыль', [sheet(x, y, Z + .012) for x, y in panes], material('пыль', OWN + 'glass_dust.png'))
hood = [sheet(x, y, Z - HOOD) for x, y in panes]      # как в Windows.hood: без боковых стенок, иначе они режут отражение того, кто стоит сбоку
dark = quads('чернота', hood, material('чернота', color=(.001, .001, .002), alpha=.965))


# иней по клеткам, как в Windows.frost: та же ладонь, что в Glass.palm
def seg(x, y, a, b, c, d):
    dx, dy = c - a, d - b; t = np.clip(((x - a) * dx + (y - b) * dy) / (dx * dx + dy * dy), 0, 1); return np.hypot(x - a - dx * t, y - b - dy * t)
def palm(x, y):
    d = np.hypot(x, y / 1.15) - .105
    for f in ((-.075, .10, -.115, .33), (-.025, .12, -.035, .40), (.028, .12, .045, .38), (.075, .09, .115, .30), (-.09, -.01, -.205, .115)): d = np.minimum(d, seg(x, y, *f) - .021)
    return smooth((np.maximum(d, np.hypot(x, y) - .506) + .012) / .042)
def pixels(name):
    im = bpy.data.images.load(OWN + name); a = np.empty(im.size[0] * im.size[1] * 4, 'f'); im.pixels.foreach_get(a); return a.reshape(im.size[1], im.size[0], 4)     # строка 0 - низ
matte, edge = pixels('frost.png'), pixels('frost_edge.png')
def ice(x, y):
    c = matte.copy(); over = lambda e: c.__setitem__(slice(None), np.dstack([c[..., :3] * (1 - e[..., 3:]) + e[..., :3] * e[..., 3:], 1 - (1 - c[..., 3:]) * (1 - e[..., 3:])]))
    if y == Y0: over(edge)
    if y == Y1 - 1: over(edge[::-1, ::-1])
    if x == X0: over(np.rot90(edge, 1)[::1])
    if x == X1 - 1: over(np.rot90(edge, -1))
    gy, gx = (np.mgrid[:32, :32] + .5) / 32
    for px, py in ((-.74, 1.22), (-.30, 2.42)): c[..., 3] *= palm(gx + x - px, gy + y - py)
    im = bpy.data.images.new('иней', 32, 32, alpha=True); im.pixels.foreach_set(c.astype('f').ravel()); im.pack(); return im
frost = [quads('иней', [sheet(x, y, Z + .02)], material('иней', ice(x, y))) for x, y in panes]


def person(at, mirror=None):
    """Игрок из шести коробок; mirror - глаз: рисуется отражение, поджатое к глазу"""
    parts = [(cube(-.25, 1.4, -.25, .5, .5, .5), (.45, .30, .22)), (cube(-.25, .7, -.125, .5, .7, .25), (.10, .28, .30)), (cube(-.5, .7, -.125, .25, .7, .25), (.40, .27, .2)), (cube(.25, .7, -.125, .25, .7, .25), (.40, .27, .2)), (cube(-.25, 0, -.125, .25, .7, .25), (.10, .11, .22)), (cube(0, 0, -.125, .25, .7, .25), (.10, .11, .22))]
    return [quads('друг', [place(np.array(f), at, mirror) for f in faces], material('друг', color=tuple(np.array(c) * (.34 if mirror is not None else 1)), glow=.10 if mirror is not None else 0)) for faces, c in parts]
def place(q, at, eye):
    q = q + np.array(at)
    if eye is None: return q
    q = q * (1, 1, -1) + (0, 0, 2 * Z); near = at[2] - Z - .55; s = (eye[2] - Z + .03) / (eye[2] - Z + max(.03, near)); return np.array(eye) + (q - np.array(eye)) * s
ghosts = []
def intruder(at, turn=False, eye=None):
    for o, q in him:
        if eye is None:
            v = q + np.array(at); o.data.vertices.foreach_set('co', B(v).astype('f').ravel()); o.data.update(); o.hide_render = False
        else:
            c = bpy.data.objects.new('лишний', o.data.copy()); v = place(q * ((-1, 1, -1) if turn else (1, 1, 1)), at, eye); c.data.vertices.foreach_set('co', B(v).astype('f').ravel())
            c.data.materials.clear(); c.data.materials.append(material('тень', color=(.10, .085, .075), glow=.06)); c.data.update(); sc.collection.objects.link(c); ghosts.append(c)


def light(kind, at, power, color, size=.3):
    l = bpy.data.objects.new('л', bpy.data.lights.new('л', kind)); l.data.energy = power; l.data.color = color; l.location = B(np.array(at, float))
    if kind == 'POINT': l.data.shadow_soft_size = size
    sc.collection.objects.link(l); return l
lamp = light('POINT', (.5, 3.3, 5.5), 260, (1, .72, .42)); moon = light('SUN', (0, 9, 0), .35, (.55, .68, 1)); moon.rotation_euler = (.7, .2, .4)
glow = quads('свет на снегу', [[(X0, .0, 1.5 - i), (X1, .0, 1.5 - i), (X1, .0, .5 - i), (X0, .0, .5 - i)] for i in range(4)], material('пятно', color=(1, .55, .2), alpha=.22, glow=.5))
cam = bpy.data.objects.new('c', bpy.data.cameras.new('c')); sc.collection.objects.link(cam); sc.camera = cam
sc.render.engine = 'CYCLES'; sc.cycles.samples = 40; sc.cycles.use_denoising = False; sc.cycles.max_bounces = 3; sc.cycles.transparent_max_bounces = 24; sc.render.resolution_x, sc.render.resolution_y = W, H; sc.view_settings.view_transform = 'Standard'
EYE = (-.2, 1.62, 5.6); names = []
def shot(eye, look, lens, lit, black, ice_on, bright=1):
    dark.hide_render = not black; lamp.data.energy = 260 if lit else 0; glow.hide_render = not lit; bg.inputs[1].default_value = bright
    for o in frost: o.hide_render = not ice_on
    cam.data.lens = lens; cam.location = B(np.array(eye, float)); cam.rotation_euler = (Vector(B(np.array(look, float))) - cam.location).to_track_quat('-Z', 'Y').to_euler()
    names.append(f'{out}.{len(names)}.png'); sc.render.filepath = names[-1]; bpy.ops.render.render(write_still=True)
AIM = (-.45, 1.9, 2)
intruder((0, 0, -60)); own = person(EYE[:1] + (0,) + EYE[2:], EYE)
shot(EYE, AIM, 34, True, True, False)
intruder((EYE[0] - .75, 0, EYE[2] + 1.15), True, EYE); shot(EYE, AIM, 34, True, True, False)
for o in ghosts + own: o.hide_render = True
intruder((1.2, 0, -3.5)); shot(EYE, AIM, 34, False, False, False, 1.6)
intruder((-.5, 0, .45)); shot(EYE, AIM, 34, True, True, False)
intruder((-.3, 0, .3)); shot((-.4, 1.62, 4.4), AIM, 34, True, True, True)
intruder((0, 0, -60)); shot((3.8, 1.7, -7), (-.6, 1.4, 1.5), 34, True, False, False)
from PIL import Image
pic = Image.new('RGB', (W * 3, H * 2))
for i, n in enumerate(names): pic.paste(Image.open(n).convert('RGB'), (i % 3 * W, i // 3 * H)); os.remove(n)
pic.save(out, quality=88)
