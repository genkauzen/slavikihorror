"""Рисует сцену с камерой: python film.py <папка кадров> <куда.jpg> [view=side|lens|front|x,y,z look=x,y,z lens=40 size=360 cols=6 ticks=0,24,..]
view=lens - из самого объектива, как на планшете. Нужен модуль bpy."""
import bpy, math, os, sys
import numpy as np
from mathutils import Matrix, Vector
args = [a for a in sys.argv[1:] if '=' not in a]; opt = dict(a.split('=') for a in sys.argv[1:] if '=' in a)
folder, out = args[:2]; here = os.path.dirname(os.path.abspath(__file__)); res = here + '/../../src/main/resources/assets/'
bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene
raw = open(folder + '/mesh.bin', 'rb').read(); n, parts = np.frombuffer(raw, '<i4', 2); start = np.frombuffer(raw, '<i4', parts, 8); uv = np.frombuffer(raw, '<f4', n * 2, 8 + 4 * parts).reshape(-1, 2)
NAMES = "head jaw body coat arm_l forearm_l hand_l leg_l shin_l arm_r forearm_r hand_r leg_r shin_r boot_l paw_l boot_r paw_r neck".split()
B = lambda v: np.stack([v[:, 0], -v[:, 2], v[:, 1]], 1)


def paint(name, path, vertex=False):
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; b = next(q for q in nt.nodes if q.type == 'BSDF_PRINCIPLED'); b.inputs['Roughness'].default_value = 1
    if 'Specular IOR Level' in b.inputs: b.inputs['Specular IOR Level'].default_value = 0
    t = nt.nodes.new('ShaderNodeTexImage'); t.image = bpy.data.images.load(path); t.interpolation = 'Closest'; col = t.outputs[0]
    if vertex:
        a = nt.nodes.new('ShaderNodeVertexColor'); a.layer_name = 'c'; mix = nt.nodes.new('ShaderNodeMix'); mix.data_type = 'RGBA'; mix.blend_type = 'MULTIPLY'; mix.inputs[0].default_value = 1
        nt.links.new(col, mix.inputs[6]); nt.links.new(a.outputs[0], mix.inputs[7]); col = mix.outputs[2]
    nt.links.new(col, b.inputs['Base Color']); return m


def mesh(name, v, uv, mat, colors=None):
    me = bpy.data.meshes.new(name); q = len(v) // 4
    me.vertices.add(q * 4); me.vertices.foreach_set('co', v.astype('f').ravel()); me.loops.add(q * 4); me.loops.foreach_set('vertex_index', np.arange(q * 4))
    me.polygons.add(q); me.polygons.foreach_set('loop_start', np.arange(q) * 4)
    l = me.uv_layers.new(name='u'); w = uv.copy(); w[:, 1] = 1 - w[:, 1]; l.data.foreach_set('uv', w.astype('f').ravel())
    if colors is not None:
        c = me.color_attributes.new('c', 'FLOAT_COLOR', 'CORNER'); k = np.stack([(colors >> s & 255) / 255. for s in (16, 8, 0)] + [np.ones(len(colors))], 1) ** np.array([2.2, 2.2, 2.2, 1]); c.data.foreach_set('color', np.repeat(k, 4, 0).astype('f').ravel())
    me.update(calc_edges=True); me.validate(); me.materials.append(mat); o = bpy.data.objects.new(name, me); sc.collection.objects.link(o); return o


skip = [i for i, p in enumerate(NAMES) if p.startswith('boot')]
keep = np.concatenate([np.arange(start[i], start[i + 1]) for i in range(len(NAMES)) if i not in skip])
body = mesh('он', np.zeros((len(keep), 3)), uv[keep], paint('кожа', res + 'slavikihorror/textures/entity/intruder.png'))
cam_mat = paint('камера', res + 'slaviki_gear/textures/block/camera.png', True); left = []
for b in range(5):
    raw = np.fromfile(f'{folder}/camera{b}.bin', '<f4'); q = len(raw) // 33; v = raw[:q * 32].reshape(-1, 8); col = np.fromfile(f'{folder}/camera{b}.bin', '<i4')[q * 32:]
    left.append(mesh(f'к{b}', B(v[:, :3]), v[:, 3:5], cam_mat, col.astype('u4')))
gm = bpy.data.materials.new('земля'); gm.use_nodes = True; nt = gm.node_tree; b = next(q for q in nt.nodes if q.type == 'BSDF_PRINCIPLED'); b.inputs['Roughness'].default_value = 1
ch = nt.nodes.new('ShaderNodeTexChecker'); ch.inputs['Scale'].default_value = 1; ch.inputs[1].default_value = (.17, .20, .16, 1); ch.inputs[2].default_value = (.27, .30, .25, 1)
geo = nt.nodes.new('ShaderNodeNewGeometry'); nt.links.new(geo.outputs['Position'], ch.inputs['Vector']); nt.links.new(ch.outputs[0], b.inputs['Base Color'])


def box(a, c, mat, rot=None, at=None):
    bpy.ops.mesh.primitive_cube_add(size=1, location=[(a[i] + c[i]) / 2 for i in range(3)]); o = bpy.context.object; o.scale = [c[i] - a[i] for i in range(3)]; o.data.materials.append(mat)
    if rot: bpy.context.view_layer.update(); o.matrix_world = Matrix.Translation(at) @ Matrix.Rotation(rot[0], 4, rot[1]) @ Matrix.Translation([-q for q in at]) @ o.matrix_world
    return o


box((-60, -60, -1.003), (60, 60, -.003), gm)
leg = bpy.data.materials.new('ноги'); leg.use_nodes = True; next(q for q in leg.node_tree.nodes if q.type == 'BSDF_PRINCIPLED').inputs['Base Color'].default_value = (.02, .02, .02, 1)
tz = float(opt.get('stand', 2.4)); P = 1 / 16
F = lambda x0, y0, z0, x1, y1, z1: ((((x0 - 8) * P), -tz - (z1 - 8) * P, y0 * P), ((x1 - 8) * P, -tz - (z0 - 8) * P, y1 * P))
box(*F(6.5, 9.4, 6.5, 9.5, 10.4, 9.5), leg); box(*F(7.4, 5.5, 7.4, 8.6, 9.4, 8.6), leg); top = (0, -tz, 9.9 * P)
for ang, ax in ((.39, 'Y'), (-.39, 'Y'), (.39, 'X')): box(*F(7.5, -.7, 7.5, 8.5, 9.9, 8.5), leg, (ang, ax), top)
w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True; bg = next(q for q in w.node_tree.nodes if q.type == 'BACKGROUND'); bg.inputs[0].default_value = (.42, .45, .52, 1); bg.inputs[1].default_value = 1
sun = bpy.data.objects.new('s', bpy.data.lights.new('s', 'SUN')); sun.data.energy = 3; sun.data.angle = .1; sun.rotation_euler = (.8, -.3, 2.6 if opt.get('view') == 'lens' else .6); sc.collection.objects.link(sun)
cam = bpy.data.objects.new('c', bpy.data.cameras.new('c')); sc.collection.objects.link(cam); sc.camera = cam; cam.data.clip_start = .02
view = opt.get('view', 'side'); V = {'side': ((-5.2, 1.7, 1.9), (0, 1.35, 1.0)), 'front': ((1.6, 1.9, 5.6), (0, 1.5, .8)), 'left': ((5.0, 1.8, 2.6), (0, 1.35, 1.0)), 'hand': ((-1.6, 1.5, 3.4), (0, 1.2, 1.9))}
size = int(opt.get('size', 360)); lens = view == 'lens'; sc.render.resolution_x = int(size * 16 / 9) if lens else size; sc.render.resolution_y = size
sc.render.engine = 'CYCLES'; sc.cycles.samples = int(opt.get('samples', 8)); sc.cycles.use_denoising = False; sc.cycles.max_bounces = 1; sc.render.use_persistent_data = True; sc.view_settings.view_transform = 'Standard'; sc.render.image_settings.file_format = 'PNG'
if lens: cam.data.sensor_fit = 'VERTICAL'; cam.data.angle = math.radians(70)
else: cam.data.lens = float(opt.get('lens', 40))
rows = [l.split() for l in open(folder + '/frames.txt')]; want = opt.get('ticks'); want = want and set(want.split(',')); names = []; tmp = out + '.кадры'; os.makedirs(tmp, exist_ok=True)
C = Matrix(((1, 0, 0, 0), (0, 0, -1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))
for r in rows:
    if want and r[0] not in want: continue
    v = np.fromfile(f'{folder}/f{r[0]}.bin', '<f4').reshape(-1, 3); body.data.vertices.foreach_set('co', B(v[keep]).astype('f').ravel()); body.data.update()
    bites = int(r[1]); M = Matrix(np.array(r[2:], float).reshape(4, 4).T.tolist()); world = C @ M @ C.inverted()
    for i, o in enumerate(left): o.hide_render = lens or i != bites; o.matrix_world = world
    if lens: cam.matrix_world = C @ M @ Matrix.Translation((0, 0, -5.5 / 16))
    else:
        s, l = V[view] if view in V else ([float(q) for q in view.split(',')], [float(q) for q in opt['look'].split(',')]); s, l = Vector((s[0], -s[2], s[1])), Vector((l[0], -l[2], l[1])); cam.location = s; cam.rotation_euler = (l - s).to_track_quat('-Z', 'Y').to_euler()
    names.append((f'{tmp}/{len(names):04d}.png', r[0])); sc.render.filepath = names[-1][0]; bpy.ops.render.render(write_still=True)
from PIL import Image, ImageDraw
cols = int(opt.get('cols', 6)); W, H = sc.render.resolution_x, sc.render.resolution_y; sheet = Image.new('RGB', (min(cols, len(names)) * W, -(-len(names) // cols) * H))
for i, (f, t) in enumerate(names):
    im = Image.open(f).convert('RGB'); ImageDraw.Draw(im).text((6, 4), t, fill=(255, 255, 0)); sheet.paste(im, (i % cols * W, i // cols * H)); os.remove(f)
os.rmdir(tmp); sheet.save(out, quality=88)
