"""Лист лиц: каждое состояние из tools/face.sh на одной камере. Аргумент - папка с точками"""
import bpy, glob, os, sys
import numpy as np
from mathutils import Vector
import subprocess
try: from PIL import Image, ImageDraw, ImageFont
except ImportError: Image = None        # тогда лист без подписей склеит ffmpeg, порядок - как в rus
d = sys.argv[1]; here = os.path.dirname(os.path.abspath(__file__)); size = 420
bpy.ops.wm.open_mainfile(filepath=here + '/../../blender/intruder.blend'); sc = bpy.context.scene
for o in list(sc.objects):
    if o.type in ('LIGHT', 'CAMERA'): bpy.data.objects.remove(o)
    elif o.name not in ('head', 'jaw', 'neck', 'body', 'coat', 'arm_l', 'arm_r'): o.hide_render = True
bg = next(n for n in sc.world.node_tree.nodes if n.type == 'BACKGROUND'); bg.inputs[0].default_value = (.12, .13, .16, 1); bg.inputs[1].default_value = 1
l = bpy.data.objects.new('l', bpy.data.lights.new('l', 'AREA')); l.data.energy = 60; l.data.size = .6; l.location = (-1.2, -2.2, 4.1); l.rotation_euler = (Vector((0, -.5, 3.1)) - l.location).to_track_quat('-Z', 'Y').to_euler(); sc.collection.objects.link(l)
c = bpy.data.objects.new('c', bpy.data.cameras.new('c')); c.data.lens = 85; c.location = (-.55, -3.6, 3.25); c.rotation_euler = (Vector((0, -.5, 3.13)) - c.location).to_track_quat('-Z', 'Y').to_euler(); sc.collection.objects.link(c); sc.camera = c
sc.render.engine = 'CYCLES'; sc.cycles.samples = 24; sc.cycles.use_denoising = False; sc.cycles.max_bounces = 2
sc.render.resolution_x = sc.render.resolution_y = size; sc.view_settings.view_transform = 'Standard'
obj = {}
for part in ('head', 'jaw'):
    o = sc.objects[part]; obj[part] = (o, np.array(o.matrix_world.inverted()))
names = 'EMPTY LISTEN KNOWN STUDY PLEASED ANGRY SCREAM WEARS WEARS2 WEARS3'.split(); shots = []
rus = dict(EMPTY='пусто', LISTEN='слушает', KNOWN='узнал', STUDY='разглядывает', PLEASED='доволен', ANGRY='злится', SCREAM='крик', WEARS='примеряет 1', WEARS2='примеряет 2', WEARS3='примеряет 3')
order = {}
for n in names:
    for part, (o, inv) in obj.items():
        g = np.loadtxt(f'{d}/{n}_{part}.txt'); g = np.stack([g[:, 0], -g[:, 2], g[:, 1], np.ones(len(g))], 1)
        if part not in order:                   # порядок вершин в obj и blend сверяется по спокойному лицу
            w = np.array([(o.matrix_world @ q.co)[:] for q in o.data.vertices])
            key = lambda a: {tuple(np.round(r[:3], 4)): i for i, r in enumerate(a)}
            if len(w) == len(g) and np.abs(w - g[:, :3]).max() < 2e-3: order[part] = None
            else:
                from mathutils import kdtree
                k = kdtree.KDTree(len(g)); [k.insert(r[:3], i) for i, r in enumerate(g)]; k.balance(); order[part] = np.array([k.find(r)[1] for r in w])
        if order[part] is not None: g = g[order[part]]
        if n == 'SCREAM' and part == 'jaw':      # пасть распахнута, как в игре: State.jaw = 1.6
            a = .42 * 1.6; p = np.array([0, -.36, 3.04]); r = g[:, :3] - p; g = np.c_[p + np.stack([r[:, 0], r[:, 1] * np.cos(a) - r[:, 2] * np.sin(a), r[:, 1] * np.sin(a) + r[:, 2] * np.cos(a)], 1), g[:, 3]]
        o.data.vertices.foreach_set('co', (g @ inv.T)[:, :3].astype('f').ravel()); o.data.update()
    sc.render.filepath = f'{d}/{n}.png'; bpy.ops.render.render(write_still=True); shots.append((n, sc.render.filepath))
if Image is None:
    n = len(shots); at = '|'.join(f'{i % 5 * size}_{i // 5 * size}' for i in range(n))
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', *[x for _, f in shots for x in ('-i', f)], '-filter_complex', f'xstack=inputs={n}:layout={at}', '-frames:v', '1', '-update', '1', d + '/лица.jpg'], check=True); sys.exit(0)
sheet = Image.new('RGB', (size * 5, size * 2)); dr = ImageDraw.Draw(sheet); font = ImageFont.truetype('DejaVuSans.ttf', 26) if os.path.exists('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf') else ImageFont.load_default(26)
for i, (n, f) in enumerate(shots):
    at = (i % 5 * size, i // 5 * size); sheet.paste(Image.open(f).convert('RGB'), at); dr.text((at[0] + 12, at[1] + 8), rus[n], fill=(230, 230, 225), font=font)
sheet.save(d + '/лица.jpg', quality=90)
