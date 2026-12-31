"""Картинки меню и экрана загрузки: blender -b blender/intruder.blend --python blender/menu_art.py -- menu pano gui load logo ui
Кладёт их в pack/config/fancymenu/assets. Текстуры блоков нарисованы шумом, чужих картинок нет."""
import bpy, math, os, sys, random
import numpy as np
from mathutils import Matrix, Vector

what = sys.argv[sys.argv.index("--") + 1:]
OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "pack/config/fancymenu/assets")
GUI = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src/main/resources/assets/minecraft/textures/gui")
sc = bpy.context.scene
parts = [o for o in sc.objects if o.type == "MESH"]
for o in list(sc.objects):
    if o.type in ("LIGHT", "CAMERA"):
        bpy.data.objects.remove(o)
who = bpy.data.objects.new("intruder", None)
sc.collection.objects.link(who)
for o in parts:
    o.parent = who
bg = next(n for n in sc.world.node_tree.nodes if n.type == "BACKGROUND")
sc.render.engine = "CYCLES"
sc.cycles.use_denoising = True
sc.view_settings.view_transform = "AgX"
sc.render.image_settings.file_format = "PNG"
sc.cycles.device = "CPU"   # первый запуск на видеокарте компилирует ядра много минут


def light(kind, loc, at, energy, size, color):
    l = bpy.data.lights.new("l", kind)
    l.energy, l.color = energy, color
    if kind == "AREA":
        l.size = size
    else:
        l.shadow_soft_size = size
    o = bpy.data.objects.new("l", l)
    o.location = loc
    o.rotation_euler = (Vector(at) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    sc.collection.objects.link(o)
    return o


def camera(loc, at, lens, ortho=None):
    c = bpy.data.cameras.new("c")
    c.lens = lens
    if ortho:
        c.type, c.ortho_scale = "ORTHO", ortho
    o = bpy.data.objects.new("c", c)
    o.location = loc
    o.rotation_euler = (Vector(at) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    sc.collection.objects.link(o)
    sc.camera = o


def render(name, w, h, samples, clear=False):
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.render.film_transparent = clear
    sc.render.image_settings.color_mode = "RGBA" if clear else "RGB"
    sc.cycles.samples = samples
    sc.render.filepath = os.path.join(OUT, name + ".png")
    bpy.ops.render.render(write_still=True)


def pixel_mat(name, amount=.55, stretch=1.0, cells=16):
    """Блочная текстура 16 пикселей на блок: цвет вершин на шум по клеткам"""
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    b = next(x for x in n if x.type == "BSDF_PRINCIPLED")
    b.inputs["Roughness"].default_value = 1
    b.inputs["Specular IOR Level"].default_value = 0
    geo = n.new("ShaderNodeNewGeometry")
    mul = n.new("ShaderNodeVectorMath"); mul.operation = "MULTIPLY"
    mul.inputs[1].default_value = (cells, cells, cells * stretch)
    add = n.new("ShaderNodeVectorMath"); add.operation = "ADD"; add.inputs[1].default_value = (.013, .017, .011)
    fl = n.new("ShaderNodeVectorMath"); fl.operation = "FLOOR"
    wn = n.new("ShaderNodeTexWhiteNoise"); wn.noise_dimensions = "3D"
    mr = n.new("ShaderNodeMapRange")
    mr.inputs["To Min"].default_value, mr.inputs["To Max"].default_value = 1 - amount, 1 + amount * .6
    at = n.new("ShaderNodeVertexColor"); at.layer_name = "c"
    sc_ = n.new("ShaderNodeVectorMath"); sc_.operation = "SCALE"
    l.new(geo.outputs["Position"], mul.inputs[0]); l.new(mul.outputs[0], add.inputs[0]); l.new(add.outputs[0], fl.inputs[0])
    l.new(fl.outputs[0], wn.inputs["Vector"]); l.new(wn.outputs["Value"], mr.inputs["Value"])
    l.new(at.outputs["Color"], sc_.inputs[0]); l.new(mr.outputs["Result"], sc_.inputs["Scale"])
    l.new(sc_.outputs[0], b.inputs["Base Color"])
    return m


def boxes(name, items, mat):
    """items: (центр, размер, цвет)"""
    v, f, col = [], [], []
    for (x, y, z), (a, b, c), rgb in items:
        k = len(v)
        for dz in (-.5, .5):
            v += [(x - a / 2, y - b / 2, z + c * dz), (x + a / 2, y - b / 2, z + c * dz), (x + a / 2, y + b / 2, z + c * dz), (x - a / 2, y + b / 2, z + c * dz)]
        f += [(k, k + 3, k + 2, k + 1), (k + 4, k + 5, k + 6, k + 7), (k, k + 1, k + 5, k + 4), (k + 1, k + 2, k + 6, k + 5), (k + 2, k + 3, k + 7, k + 6), (k + 3, k, k + 4, k + 7)]
        col += [(*rgb, 1)] * 24
    me = bpy.data.meshes.new(name)
    me.from_pydata(v, [], f)
    ca = me.color_attributes.new("c", "FLOAT_COLOR", "CORNER")
    ca.data.foreach_set("color", np.array(col, np.float32).ravel())
    me.materials.append(mat)
    o = bpy.data.objects.new(name, me)
    sc.collection.objects.link(o)
    return o


def clear_scene():
    for o in list(sc.objects):
        if o not in parts and o is not who:
            bpy.data.objects.remove(o)


# ================= ночной лес: общий для меню и загрузки =================
def near_line(x, y, a, b):
    d = (b[0] - a[0], b[1] - a[1])
    t = max(0, min(1, ((x - a[0]) * d[0] + (y - a[1]) * d[1]) / (d[0] ** 2 + d[1] ** 2)))
    return math.hypot(x - a[0] - d[0] * t, y - a[1] - d[1] * t)


def forest(seed, cam, clear, fog, moon):
    """clear: точки, до которых из камеры не должно быть деревьев"""
    R = random.Random(seed)
    bg.inputs[0].default_value = (.010, .016, .024, 1)
    ground, wood, grass = [], [], []
    bend = lambda y: .8 * math.sin(y * .35)

    def h(x, y):
        if abs(x - bend(y)) < 2.2 or any(math.hypot(x - a, y - b) < 2.2 for a, b in clear):
            return 0
        return max(0, round(.7 * math.sin(x * .5 + 1) + .7 * math.cos(y * .43) + abs(x) * .10 - .4))
    for x in range(-17, 18):
        for y in range(-9, 26):
            z = h(x, y)
            path = abs(x - bend(y)) < 1.4
            c = R.choice([(.075, .052, .034), (.062, .046, .034)]) if path else R.choice([(.030, .048, .022), (.026, .042, .022), (.052, .036, .020), (.036, .050, .022)])
            ground.append(((x + .5, y + .5, z - 1.5), (1, 1, 3), c))
            if not path and R.random() < .40:
                for _ in range(R.randint(2, 5)):
                    t = R.uniform(.2, .6)
                    grass.append(((x + R.random(), y + R.random(), z + t / 2), (.0625, .0625, t), R.choice([(.040, .070, .028), (.070, .055, .026), (.030, .055, .026)])))
    spots = []
    for _ in range(1100):
        x, y = R.randint(-16, 16), R.randint(-6, 24)
        if abs(x - bend(y)) < 3 or any(near_line(x, y, cam, q) < 1.9 or math.hypot(x - q[0], y - q[1]) < 2.6 for q in clear) \
                or any(abs(x - a) + abs(y - b) < 4 for a, b in spots) or math.hypot(x - cam[0], y - cam[1]) < 4:
            continue
        spots.append((x, y))
        z, H = h(x, y), R.randint(9, 16)
        bark = R.choice([(.034, .025, .018), (.026, .021, .018)])
        wood.append(((x + .5, y + .5, z + H / 2), (1, 1, H), bark))
        for _ in range(R.randint(2, 5)):
            a, L, zz = R.choice([(1, 0), (-1, 0), (0, 1), (0, -1)]), R.randint(1, 3), z + R.randint(5, H - 1)
            wood.append(((x + .5 + a[0] * (L / 2 + .5), y + .5 + a[1] * (L / 2 + .5), zz + .5), (1 if a[1] else L, 1 if a[0] else L, .75), bark))
            wood.append(((x + .5 + a[0] * L, y + .5 + a[1] * L, zz + 1.5), (.25, .25, 1.6), bark))
        for a in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if R.random() < .5:
                wood.append(((x + .5 + a[0], y + .5 + a[1], z + .5), (1, 1, 1), bark))
    boxes("ground", ground, pixel_mat("g"))
    boxes("grass", grass, pixel_mat("gr", .3))
    boxes("wood", wood, pixel_mat("w", .6, .2))
    light("AREA", (-7, 17, 14), (1, 4, 1), moon, 3, (.45, .62, 1))                     # луна сзади
    bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 8, 7))
    box = bpy.context.object
    box.scale = (44, 44, 18)
    fm = bpy.data.materials.new("fog"); fm.use_nodes = True
    nt = fm.node_tree; nt.nodes.clear()
    o_, v_ = nt.nodes.new("ShaderNodeOutputMaterial"), nt.nodes.new("ShaderNodeVolumeScatter")
    v_.inputs["Density"].default_value, v_.inputs["Anisotropy"].default_value = fog, .35
    v_.inputs["Color"].default_value = (.70, .82, 1, 1)
    nt.links.new(v_.outputs[0], o_.inputs["Volume"]); box.data.materials.append(fm)
    sc.cycles.volume_step_rate = 6
    sc.cycles.volume_max_steps = 64


def lantern(x, y, on):
    """Столб с фонарём; возвращает способ его зажечь"""
    post = (.036, .025, .017)
    boxes("post", [((x + .85, y, 1.75), (.25, .25, 3.5), post), ((x + .4, y, 3.4), (1.1, .2, .2), post), ((x, y, 3.1), (.06, .06, .5), (.02, .02, .024)),
                   ((x, y, 2.86), (.22, .22, .08), (.03, .03, .036)), ((x, y, 2.44), (.36, .36, .06), (.03, .03, .036))], pixel_mat("p"))
    m = bpy.data.materials.new("lamp"); m.use_nodes = True
    b = next(q for q in m.node_tree.nodes if q.type == "BSDF_PRINCIPLED")
    b.inputs["Base Color"].default_value = (.05, .035, .02, 1)
    b.inputs["Emission Color"].default_value = (1, .45, .13, 1)
    bpy.ops.mesh.primitive_cube_add(size=.32, location=(x, y, 2.64)); bpy.context.object.data.materials.append(m)
    # не внутри стекла, иначе оно само перекроет свет
    lamps = [light("POINT", (x + a, y + c, 2.60), (0, 0, 0), 0, .1, (1, .50, .20)) for a, c in ((-.3, 0), (.3, 0), (0, -.3), (0, .3))]

    def fire(power):
        b.inputs["Emission Strength"].default_value = power / 9
        for l in lamps:
            l.data.energy = power / 4
    fire(on)
    return fire


N_ = int(os.environ.get("SAMPLES", 40))
TREE = (3.4, 6.2)
if "menu" in what:
    cam = (-.4, -7.6)
    forest(5, cam, [TREE, (5.2, 9.5)], .046, 5200)
    lantern(5.75, 9.6, 90)
    # толстое дерево, за которым он прячется
    bark = (.030, .023, .018)
    boxes("hide", [((TREE[0], TREE[1], 7), (1.1, 1.1, 14), bark), ((TREE[0] + 1.6, TREE[1], 6.4), (2.2, .7, .7), bark), ((TREE[0] + 2.5, TREE[1], 7.2), (.25, .25, 1.4), bark),
                   ((TREE[0] + .95, TREE[1] - .1, .4), (.8, .8, .8), bark)], pixel_mat("h", .6, .2))
    # направление взгляда камеры на дерево и «влево» от него
    dx, dy = TREE[0] - cam[0], TREE[1] - cam[1]
    n = math.hypot(dx, dy); dx, dy = dx / n, dy / n
    peek = float(os.environ.get("PEEK", .47))
    who.location = (TREE[0] + dx * 1.15 - dy * peek, TREE[1] + dy * 1.15 + dx * peek, 0)
    who.rotation_euler = (0, 0, -math.atan2(dx, dy))
    # голова наклонена из-за ствола
    tilt = Matrix.Translation((0, -.3, 3.05)) @ Matrix.Rotation(math.radians(-20), 4, "Y") @ Matrix.Translation((0, .3, -3.05))
    saved = {o: o.matrix_local.copy() for o in parts}
    for o in parts:
        if o.name in ("head", "jaw"):
            o.matrix_local = tilt @ o.matrix_local
    face = (who.location.x - dy * .5, who.location.y - .4, 3.3)
    lit = light("AREA", (face[0] - 2.2, face[1] - 3.4, 3.6), face, float(os.environ.get("FACE", 13)), .5, (.72, .82, 1))
    lit.visible_volume_scatter = False                                               # светит на лицо, но не видна в тумане
    camera((*cam, 1.55), (.35, 0, 2.05), 33)
    render("menu_background", 1920, 1080, N_)
    clear_scene()
    for o, m in saved.items():
        o.matrix_local = m
    who.location, who.rotation_euler = (0, 0, 0), (0, 0, 0)

# ================= панорама для остальных экранов: тот же лес вкруговую, без персонажа =================
if "pano" in what:
    for o in parts:
        o.hide_render = True
    forest(8, (0, 0), [(0, 6), (0, -6)], .050, 5200)
    lantern(1.2, 7.5, 110)
    dst = os.path.join(GUI, "title/background")
    os.makedirs(dst, exist_ok=True)
    c = bpy.data.cameras.new("c"); c.sensor_width = 36; c.lens = 18                       # ровно 90 градусов
    o = bpy.data.objects.new("c", c); o.location = (0, 0, 1.9)
    sc.collection.objects.link(o); sc.camera = o
    for k, (pitch, yaw) in enumerate(((0, 0), (0, -90), (0, 180), (0, 90), (90, 0), (-90, 0))):
        if os.environ.get("FACES") and str(k) not in os.environ["FACES"]:
            continue
        o.rotation_euler = (math.radians(90 + pitch), 0, math.radians(yaw))
        render(os.path.join(dst, "panorama_%d" % k), 1024, 1024, N_)
    clear_scene()

# ================= загрузка: пустая тропа, разгорается фонарь =================
if "load" in what:
    for o in parts:
        o.hide_render = True                                                        # персонажа тут нет
    cam = (-.3, -7.0)
    forest(21, cam, [(0, 1.5)], .050, 700)
    fire = lantern(0, 1.5, 0)
    camera((*cam, 1.5), (0, 1.5, 2.25), 36)
    render("loading_dark", 1920, 1080, N_)
    fire(150)
    render("loading_lit", 1920, 1080, N_)
    clear_scene()

# ================= логотип из кубиков =================
GLYPH = {
    "S": "01111 10000 10000 01110 00001 00001 11110", "L": "10000 10000 10000 10000 10000 10000 11111",
    "A": "01110 10001 10001 11111 10001 10001 10001", "V": "10001 10001 10001 10001 10001 01010 00100",
    "I": "111 010 010 010 010 010 111", "K": "10001 10010 10100 11000 10100 10010 10001",
    "H": "10001 10001 10001 11111 10001 10001 10001", "O": "01110 10001 10001 10001 10001 10001 01110",
    "R": "11110 10001 10001 11110 10100 10010 10001"}
if "logo" in what:
    for o in parts:
        o.hide_render = True
    bg.inputs[0].default_value = (.02, .02, .025, 1)
    R = random.Random(9)
    items, wide = [], 0
    for row, (word, s, z0) in enumerate((("SLAVIK", .56, 8.1), ("HORROR", 1.0, 0))):
        w = sum(len(GLYPH[c].split()[0]) + 1 for c in word) - 1
        x = -w * s / 2
        for c in word:
            g = GLYPH[c].split()
            for i, line in enumerate(g):
                for j, bit in enumerate(line):
                    if bit == "0":
                        continue
                    k = R.uniform(.72, 1.0)
                    z = z0 + (6 - i) * s
                    items.append(((x + (j + .5) * s, R.uniform(-.06, .06) * s, z), (s * 1.001, s, s * 1.001), (.52 * k, .45 * k, .39 * k)))
                    below = g[i + 1][j] if i < 6 else "0"
                    if below == "0" and (i == 6 or R.random() < .35) and R.random() < (.42 if row else .14):         # потёки вниз
                        n = R.uniform(.4, 1.9)
                        items.append(((x + (j + R.uniform(.3, .7)) * s, -.1 * s, z - s * (.5 + n / 2)), (s * .26, s * .5, s * n), (.20, .165, .145)))
            x += (len(g[0]) + 1) * s
    boxes("logo", items, pixel_mat("bone", .5, 1, 5))
    light("AREA", (-9, -14, 16), (0, 0, 4), 5200, 4, (1, .90, .78))
    light("AREA", (4, -16, 9), (3, 0, 4), 2600, 5, (.95, .90, .85))
    camera((0, -40, 4.9), (0, 0, 4.9), 50, 37)
    render("logo", 1480, 600, 48, True)
    clear_scene()

# ================= кнопки главного меню =================
def save(name, a):
    h, w = a.shape[:2]
    im = bpy.data.images.new(name, w, h, alpha=True)
    im.pixels.foreach_set(np.flipud(a).astype(np.float32).ravel())
    im.filepath_raw, im.file_format = os.path.join(OUT, name + ".png"), "PNG"
    im.save()


if "ui" in what:
    g = np.random.default_rng(4)
    for name, base, edge, alpha in (("button", (.055, .045, .045), (.30, .25, .22), .72), ("button_hover", (.15, .115, .105), (.86, .78, .64), .90)):
        w, h = 160, 20
        a = np.zeros((h, w, 4))
        n = g.random((h, w))[..., None]
        a[..., :3] = np.array(base) * (.75 + .5 * n)
        a[..., 3] = alpha
        a[0, :, :3] = a[-1, :, :3] = np.array(edge) * .55
        a[:, -1, :3] = np.array(edge) * .55
        a[:, :3, :3] = np.array(edge) * (.8 + .3 * n[:, :3])                    # костяная полоска слева
        for x in range(3, w):                                                 # рваный нижний край
            if g.random() < .22:
                a[-1, x, 3] = 0
        save(name, np.kron(a, np.ones((2, 2, 1))))


# ================= весь интерфейс игры в том же стиле =================
if "gui" in what:
    import json
    g = np.random.default_rng(12)
    DARK, MID, BONE, DIM = (.050, .042, .043), (.140, .108, .098), (.80, .72, .59), (.27, .225, .20)

    def put(name, a, border=None):
        f = os.path.join(GUI, name + ".png")
        os.makedirs(os.path.dirname(f), exist_ok=True)
        h, w = a.shape[:2]
        im = bpy.data.images.new("t", w, h, alpha=True)
        im.pixels.foreach_set(np.flipud(a).astype(np.float32).ravel())
        im.filepath_raw, im.file_format = f, "PNG"
        im.save()
        if border is not None:
            with open(f + ".mcmeta", "w") as m:
                json.dump({"gui": {"scaling": {"type": "nine_slice", "width": w, "height": h, "border": border}}}, m)

    def panel(w, h, fill, alpha, edge=None, bar=None, torn=False, noise=.5):
        a = np.zeros((h, w, 4))
        n = g.random((h, w, 1))
        a[..., :3] = np.array(fill) * (1 - noise / 2 + noise * n)
        a[..., 3] = alpha
        if edge is not None:
            e = np.array(edge)
            a[0, :, :3] = a[-1, :, :3] = e
            a[:, 0, :3] = a[:, -1, :3] = e
            a[0, :, 3] = a[-1, :, 3] = a[:, 0, 3] = a[:, -1, 3] = max(alpha, .9)
        if bar is not None:
            a[:, :3, :3] = np.array(bar) * (.78 + .30 * n[:, :3])
            a[:, :3, 3] = 1
        if torn:
            a[-1, 3:-3][g.random(w - 6) < .22, 3] = 0
        return a

    W = "sprites/widget/"
    dim = tuple(x * .62 for x in DIM)
    put(W + "button", panel(200, 20, DARK, .80, dim, DIM, True), 3)
    put(W + "button_highlighted", panel(200, 20, MID, .92, (.46, .40, .33), BONE, True), 3)
    put(W + "button_disabled", panel(200, 20, (.030, .028, .030), .62, (.07, .06, .06)), 1)
    put(W + "slider", panel(200, 20, DARK, .80, dim), 1)
    put(W + "slider_highlighted", panel(200, 20, DARK, .88, (.46, .40, .33)), 1)
    hb = {"left": 2, "top": 2, "right": 2, "bottom": 3}
    put(W + "slider_handle", panel(8, 20, DIM, 1, (.10, .08, .075)), hb)
    put(W + "slider_handle_highlighted", panel(8, 20, BONE, 1, (.24, .20, .17), noise=.25), hb)
    put(W + "text_field", panel(200, 20, (.022, .020, .022), .90, dim), 1)
    put(W + "text_field_highlighted", panel(200, 20, (.030, .026, .027), .94, BONE), 1)
    put(W + "scroller", panel(6, 32, DIM, 1, (.10, .08, .075)), 1)
    put(W + "scroller_background", panel(6, 32, (.018, .016, .018), .70), 1)
    tb = {"left": 2, "top": 2, "right": 2, "bottom": 0}
    for name, fill, al, ed_ in (("tab", DARK, .72, dim), ("tab_highlighted", MID, .85, (.46, .40, .33)), ("tab_selected", MID, .95, DIM), ("tab_selected_highlighted", MID, 1, BONE)):
        a = panel(130, 24, fill, al, ed_)
        a[-1, 1:-1, :3] = np.array(fill)
        if "selected" in name:
            a[:2, :, :3] = np.array(BONE)                                          # костяная кромка у открытой вкладки
        put(W + name, a, tb)
    for name, on, hot in (("checkbox", 0, 0), ("checkbox_highlighted", 0, 1), ("checkbox_selected", 1, 0), ("checkbox_selected_highlighted", 1, 1)):
        a = panel(20, 20, DARK, .92, BONE if hot else DIM)
        if on:
            for x, y in [(5, 10), (6, 11), (7, 12), (8, 13), (9, 12), (10, 11), (11, 10), (12, 9), (13, 8), (14, 7)]:
                a[y - 1:y + 2, x, :3] = np.array(BONE)
        put(W + name, a)
    for name, hot in (("cross_button", 0), ("cross_button_highlighted", 1)):
        a = panel(14, 14, MID if hot else DARK, .92, BONE if hot else DIM)
        for k in range(4, 10):
            a[k, k, :3] = a[k, 13 - k, :3] = np.array(BONE)
        put(W + name, a)
    for kind in ("locked", "unlocked"):
        for state, fill, ed_, ink in (("", DARK, DIM, (.60, .53, .44)), ("_highlighted", MID, BONE, BONE), ("_disabled", (.03, .028, .03), (.07, .06, .06), (.20, .18, .17))):
            a = panel(20, 20, fill, .9, ed_)
            a[9:15, 6:14, :3] = np.array(ink)
            a[11:13, 9:11, :3] = np.array(fill)
            s_ = 0 if kind == "locked" else 3
            a[5, 8 + s_:12 + s_, :3] = np.array(ink); a[6:9, 7 + s_, :3] = np.array(ink)
            if kind == "locked":
                a[6:9, 12, :3] = np.array(ink)
            put(W + kind + "_button" + state, a)
    # подложки экранов и списков
    def tile(rgb, alpha, noise=.35):
        return panel(16, 16, rgb, alpha, noise=noise)
    put("menu_background", tile((.012, .012, .016), .46))
    put("menu_list_background", tile((.004, .004, .006), .52))
    put("inworld_menu_background", tile((.010, .010, .013), .62))
    put("inworld_menu_list_background", tile((.004, .004, .006), .55))
    put("tab_header_background", tile((.008, .008, .011), .72))
    for pre in ("", "inworld_"):
        for name, rows in (("header_separator", (DIM, (.02, .02, .02))), ("footer_separator", ((.02, .02, .02), DIM))):
            a = np.ones((2, 32, 4)); a[0, :, :3], a[1, :, :3] = rows
            a[..., :3] *= .8 + .3 * g.random((2, 32, 1))
            put(pre + name, a)
    ov = np.zeros((128, 16, 4)); ov[..., 3] = (np.abs(np.linspace(-1, 1, 128)) ** 2 * .55)[:, None]
    put("title/background/panorama_overlay", ov)
print("ART DONE")
