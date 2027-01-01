"""Позы на картинках без игры. tools/gait.sh с DUMP=папка и tools/poses.sh пишут позы, здесь они рисуются тем же смешением суставов, что в игре.
python render.py <папка дампа> <сцена> <куда.png|куда.mp4> [начало конец шаг_кадров] [spot=x,y,z look=x,y,z lens=40 follow=1 size=480]
Нужен модуль bpy (официальный Blender) и numpy."""
import bpy, math, os, subprocess, sys
import numpy as np
from mathutils import Matrix, Vector
args = [a for a in sys.argv[1:] if '=' not in a]; opt = dict(a.split('=') for a in sys.argv[1:] if '=' in a)
folder, scene, out = args[:3]; span = [float(a) for a in args[3:6]] or [0, 99, 6]
P = "head jaw body coat arm_l forearm_l hand_l leg_l shin_l arm_r forearm_r hand_r leg_r shin_r boot_l paw_l boot_r paw_r neck chest".split()
data = np.loadtxt(f'{folder}/{scene.replace(" ", "_")}.txt')
fps = float(opt.get('fps', 60)); size, foot = int(opt.get('size', 480)), opt.get('foot', 'paw')
here = os.path.dirname(os.path.abspath(__file__))
bpy.ops.wm.open_mainfile(filepath=here + '/../../blender/intruder.blend')
sc = bpy.context.scene
for o in list(sc.objects):
    if o.type in ('LIGHT', 'CAMERA'): bpy.data.objects.remove(o)
bg = next(n for n in sc.world.node_tree.nodes if n.type == 'BACKGROUND')
bg.inputs[0].default_value = (.42, .45, .52, 1); bg.inputs[1].default_value = 1
smooth = lambda v: (lambda c: c * c * (3 - 2 * c))(np.clip(v, 0, 1))
SHARE = {'body': ('body', 'chest', lambda g: smooth((g[:, 1] - 1.98) / .74)), 'neck': ('chest', 'neck', lambda g: smooth((g[:, 2] + .12) / .40))}
for s in 'lr':
    SHARE['hand_' + s] = ('forearm_' + s, 'hand_' + s, lambda g: 1 - smooth((g[:, 1] - 1.30) / .26))
    for f in ('paw_', 'boot_'):
        SHARE[f + s] = ('shin_' + s, f + s, lambda g: 1 - smooth((g[:, 1] - .11) / .22)) if opt.get('ankle', '1') == '1' else (f + s, f + s, lambda g: np.zeros(len(g)))
mesh = {}
for o in [o for o in sc.objects if o.type == 'MESH']:
    if o.name not in P or o.name.startswith('boot' if foot == 'paw' else 'paw'):
        o.hide_render = True; continue
    v = np.array([(o.matrix_world @ q.co)[:] for q in o.data.vertices]); g = np.stack([v[:, 0], v[:, 2], -v[:, 1], np.ones(len(v))], 1)
    a, b, w = SHARE.get(o.name, (o.name, o.name, lambda g: np.zeros(len(g))))
    mesh[o.name] = (o, g, P.index(a), P.index(b), w(g)[:, None]); o.matrix_world = Matrix()
m = bpy.data.materials.new('земля'); m.use_nodes = True; nt = m.node_tree; b = next(n for n in nt.nodes if n.type == 'BSDF_PRINCIPLED'); b.inputs['Roughness'].default_value = 1
ch = nt.nodes.new('ShaderNodeTexChecker'); ch.inputs['Scale'].default_value = 1; ch.inputs[1].default_value = (.17, .20, .16, 1); ch.inputs[2].default_value = (.27, .30, .25, 1)
geo = nt.nodes.new('ShaderNodeNewGeometry'); nt.links.new(geo.outputs['Position'], ch.inputs['Vector']); nt.links.new(ch.outputs[0], b.inputs['Base Color'])


def block(x0, x1, y0, y1, z0, z1):
    bpy.ops.mesh.primitive_cube_add(size=1, location=((x0 + x1) / 2, -(z0 + z1) / 2, (y0 + y1) / 2)); o = bpy.context.object
    o.scale = (x1 - x0, z1 - z0, y1 - y0); o.data.materials.append(m)


block(-60, 60, -1.003, -.003, -60, 60)
if scene == 'slab': block(-2, 2, 2, 2.5, -2, 3)
if scene.startswith('ступени'):
    for i in range(1, 7): block(-2, 2, 0, i * .5, 3 + i, 4 + i if i < 6 else 40)
VIEW = {'slab': ('4,1.1,5', '0,1,.5'), 'knock': ('-5.2,2.1,-.6', '0,1.8,.6'), 'window': ('.5,1.62,5.2', '0,1.5,0'), 'hold': ('3.2,1.7,3.4', '0,1.7,.5'), 'climb': ('-4.6,2.6,-2.8', '0,2,.3'), 'mantle': ('-5.6,2.6,-1.5', '0,2,.3'),
        'nod': ('1.6,2.9,4.2', '0,2.6,0'), 'fold': ('4.4,1.5,5.2', '0,1.2,0'), 'crawl': ('4.4,1.5,5.2', '0,.9,0'), 'peek_player': ('0,1.62,13.5', '0,2.3,0'), 'peek_side': ('3.4,2.7,-1.2', '.2,2.4,.8'), 'cross': ('0,1.9,7', '0,1.9,0'), 'hang': ('2,1.6,5', '0,1.9,0')}
if scene in VIEW: opt.setdefault('spot', VIEW[scene][0]); opt.setdefault('look', VIEW[scene][1])
if scene.startswith('peek'): block(-.5, .5, 0, 6, 1, 2)
if scene == 'knock': block(-2, 2, 0, 4, 1.5, 2.5)
if scene == 'climb': block(-2, 2, -1, 7, .95, 1.95)
if scene == 'window': [block(*w) for w in ((-2.5, 2.5, 0, 1, 1.5, 2.5), (-2.5, 2.5, 2, 4, 1.5, 2.5), (-2.5, -.5, 1, 2, 1.5, 2.5), (.5, 2.5, 1, 2, 1.5, 2.5))]
sun = bpy.data.objects.new('s', bpy.data.lights.new('s', 'SUN')); sun.data.energy = 3; sun.data.angle = .1; sun.rotation_euler = (.8, .3, .6); sc.collection.objects.link(sun)
cam = bpy.data.objects.new('c', bpy.data.cameras.new('c')); cam.data.lens = float(opt.get('lens', 45)); sc.collection.objects.link(cam); sc.camera = cam
vec = lambda s: np.array([float(q) for q in s.split(',')])
spot, look, follow = vec(opt.get('spot', '-7.5,1.9,1.5')), vec(opt.get('look', '0,1.75,0')), opt.get('follow', '1') == '1'
sc.render.engine = 'CYCLES'; sc.cycles.samples = int(opt.get('samples', 6)); sc.cycles.use_denoising = False; sc.cycles.max_bounces = 1; sc.render.use_persistent_data = True
sc.render.resolution_x = sc.render.resolution_y = size; sc.render.image_settings.file_format = 'PNG'; sc.view_settings.view_transform = 'Standard'
B = lambda v: Vector((float(v[0]), float(-v[2]), float(v[1])))
tmp = out + '.кадры'; os.makedirs(tmp, exist_ok=True); names = []
for k in range(int(span[0] * fps), min(len(data), int(span[1] * fps)), int(span[2])):
    row = data[k]; mats = row[4:].reshape(-1, 4, 4); r = math.radians(row[3]); c, s = math.cos(r), math.sin(r)
    W = np.array([[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [row[0], row[1], row[2], 1]])
    for o, g, a, b_, w in mesh.values():
        q = ((g @ mats[a]) * (1 - w) + (g @ mats[b_]) * w) @ W
        o.data.vertices.foreach_set('co', np.stack([q[:, 0], -q[:, 2], q[:, 1]], 1).astype('f').ravel()); o.data.update()
    base = np.array([row[0], row[1] if scene.startswith('ступени') else 0, row[2]]) if follow else 0
    cam.location = B(spot + base); cam.rotation_euler = (B(look) - B(spot)).to_track_quat('-Z', 'Y').to_euler()
    names.append(f'{tmp}/{len(names):04d}.png'); sc.render.filepath = names[-1]
    bpy.ops.render.render(write_still=True)
if out.endswith('.mp4'):
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-framerate', str(fps / span[2]), '-i', tmp + '/%04d.png', '-pix_fmt', 'yuv420p', '-crf', '24', out], check=True)
else:
    cols = int(opt.get('cols', 6))
    try: from PIL import Image
    except ImportError: Image = None        # без него лист склеит ffmpeg
if not out.endswith('.mp4') and Image is None:
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp + '/%04d.png', '-vf', f'tile={min(cols, len(names))}x{-(-len(names) // cols)}', '-frames:v', '1', '-update', '1', out], check=True)
elif not out.endswith('.mp4'):
    rows = -(-len(names) // cols); sheet = Image.new('RGB', (cols * size, rows * size))
    for i, n in enumerate(names): sheet.paste(Image.open(n).convert('RGB'), (i % cols * size, i // cols * size))
    sheet.save(out, quality=88)
for n in names: os.remove(n)
os.rmdir(tmp)
