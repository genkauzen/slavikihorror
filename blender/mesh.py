"""Общие инструменты моделей: куски, краски, атлас, запись .obj, .png, .blend и рендеры. Единицы: 1 = 1 блок, Z вверх, лицо в -Y."""
import bpy, math, os
import numpy as np
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "blender")
ASSETS = os.path.join(ROOT, "src/main/resources/assets/slavikihorror")
rng = np.random.default_rng(13)
rng_paw = np.random.default_rng(29)   # свой, чтобы лапы не сдвинули рисунок остальной текстуры
pieces = []  # (часть, вершины, полигоны, краска, плотность текселей, матрица)
extra = []   # (uv вершин в текселях или None, сглаживать ли нормали)


def add(part, verts, faces, paint, dens=28, mat=None, center=None, flip=True, uv=None, smooth=False):
    """center: точка или функция(центр полигона) -> точка внутри тела, от неё нормали наружу"""
    v = np.array(verts, float)
    out = []
    for f in faces:
        f = list(f)
        if flip:
            p = v[f]
            n = newell(p)
            fc = p.mean(0)
            c = center(fc) if callable(center) else (np.array(center) if center is not None else v.mean(0))
            if np.dot(n, fc - c) < 0:
                f.reverse()
        out.append(f)
    pieces.append((part, v, out, paint, dens, mat or Matrix.Identity(4)))
    extra.append((None if uv is None else np.array(uv, float), smooth))


def newell(p):
    q = np.roll(p, -1, 0)
    n = np.array([((p[:, 1] - q[:, 1]) * (p[:, 2] + q[:, 2])).sum(),
                  ((p[:, 2] - q[:, 2]) * (p[:, 0] + q[:, 0])).sum(),
                  ((p[:, 0] - q[:, 0]) * (p[:, 1] + q[:, 1])).sum()])
    return n / (np.linalg.norm(n) + 1e-12)


def box(part, c, size, paint, rot=(0, 0, 0), taper=1.0, dens=28, mat=None):
    """taper: во сколько раз верх уже низа"""
    r = Matrix.Rotation(rot[2], 3, 'Z') @ Matrix.Rotation(rot[1], 3, 'Y') @ Matrix.Rotation(rot[0], 3, 'X')
    vs = []
    for z in (-.5, .5):
        k = taper if z > 0 else 1
        for x, y in ((-.5, -.5), (.5, -.5), (.5, .5), (-.5, .5)):
            vs.append(np.array(r @ Vector((x * size[0] * k, y * size[1] * k, z * size[2]))) + np.array(c))
    add(part, vs, [(0, 1, 2, 3), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)], paint, dens, mat)


def rings(part, rs, paint, dens=28, mat=None, caps=True, smooth=False):
    """Оболочка по кольцам одинаковой длины"""
    n = len(rs[0])
    vs = [p for r in rs for p in r]
    cs = [np.mean(r, 0) for r in rs]
    fs, cen = [], {}
    for i in range(len(rs) - 1):
        for j in range(n):
            fs.append((i * n + j, i * n + (j + 1) % n, (i + 1) * n + (j + 1) % n, (i + 1) * n + j))
    va = np.array(vs, float)
    ca = np.array(cs, float)

    def center(fc):
        # ближайшая точка оси
        best, bd = ca[0], 1e9
        for a, b in zip(ca[:-1], ca[1:]):
            d = b - a
            t = np.clip(np.dot(fc - a, d) / (np.dot(d, d) + 1e-9), 0.02, .98)
            q = a + d * t
            if np.linalg.norm(fc - q) < bd:
                best, bd = q, np.linalg.norm(fc - q)
        return best
    if caps:
        fs.append(tuple(range(n)))
        fs.append(tuple(range((len(rs) - 1) * n, len(rs) * n)))
    add(part, va, fs, paint, dens, mat, center, smooth=smooth)


def limb(part, pts, sizes, paint, dens=28, side=(1, 0, 0), mat=None, ch=0, smooth=False):
    """Труба по точкам. sizes: (ширина вдоль side, глубина), ch: доля скоса рёбер (0 = квадрат)"""
    pts = [np.array(p, float) for p in pts]
    rs = []
    for i, p in enumerate(pts):
        d = pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]
        d /= np.linalg.norm(d)
        s = np.array(side[i] if np.ndim(side) == 2 else side, float)
        s -= d * np.dot(s, d)
        s /= np.linalg.norm(s)
        t = np.cross(d, s)
        a, b = sizes[i][0] / 2, sizes[i][1] / 2
        if ch:
            k = 1 - ch * 2 * .5 - ch * .5
            rs.append([p + s * a * u + t * b * w for u, w in ((-k, -1), (k, -1), (1, -k), (1, k), (k, 1), (-k, 1), (-1, k), (-1, -k))])
        else:
            rs.append([p - s * a - t * b, p + s * a - t * b, p + s * a + t * b, p - s * a + t * b])
    rings(part, rs, paint, dens, mat, smooth=smooth)


def octo(z, yc, hx, hy, ch=.42):
    a, b = hx * (1 - ch), hy * (1 - ch)
    return [np.array(p, float) for p in ((-a, yc - hy, z), (a, yc - hy, z), (hx, yc - b, z), (hx, yc + b, z),
                                         (a, yc + hy, z), (-a, yc + hy, z), (-hx, yc + b, z), (-hx, yc - b, z))]


def cloth(base, brown=.5, amp=.30):
    base = np.array(base, float)

    def f(p, n):
        k = 1 + amp * (n[:, :1] * .65 + n[:, 1:2] * .35 - .5) * 2
        warm = np.where(n[:, 1:2] > 1 - brown * .5, 1, 0) * np.array([9, 3, 2.])
        return base * k + warm
    return f


def mul(c, mask, rgb):
    """Мягко (0..1) умножить цвет"""
    m = np.clip(mask, 0, 1)[:, None]
    return c * (1 - m + m * np.array(rgb))


SHOTS = [("feet", (-1.15, -1.75, .85), (0, -.12, .14), 62, (900, 700)),
         ("front", (0, -9, 2.1), (0, 0, 1.88), 76, (620, 1000)),
         ("side", (8.5, -2.5, 2.2), (0, 0, 1.88), 76, (620, 1000)),
         ("closeup", (-1.35, -2.9, 2.85), (-.02, -.2, 2.80), 62, (1000, 900)),
         ("face", (0, -3.2, 3.2), (0, -.4, 3.18), 78, (800, 900)),
         ("face34", (-1.5, -2.7, 3.2), (0, -.30, 3.14), 100, (900, 900)),
         ("face34r", (2.3, -2.1, 3.15), (0, -.30, 3.10), 100, (900, 900)),
         ("back", (2.0, 4.6, 3.3), (0, -.05, 2.35), 62, (800, 1000)),
         ("hand", (.9, -2.6, 1.25), (.5, -.05, 1.15), 85, (600, 700))]


def finish(name, soft=(), shots=SHOTS, renders=os.path.join(OUT, "renders")):
    """soft: краски кожи, на которых тень в щелях мягче"""
    # ================= сборка: мир, атлас, текстура =================
    def corner_normals(w, fs, smooth):
        fn = [newell(w[f]) for f in fs]
        if not smooth:
            return [[n] * len(f) for n, f in zip(fn, fs)]
        at = {}
        for i, f in enumerate(fs):
            for k in f:
                at.setdefault(k, []).append(i)
        out = []
        for i, f in enumerate(fs):
            row = []
            for k in f:
                m = sum(fn[j] for j in at[k] if np.dot(fn[j], fn[i]) > .60)
                row.append(m / np.linalg.norm(m))
            out.append(row)
        return out


    polys = []   # dict: part, p (мир), loc, n (по углам), uv (тексели внутри карты), chart
    charts = []  # dict: size, org (целочисленный сдвиг общей сетки), paint, polys
    for (part, v, fs, paint, dens, m), (uvs, smooth) in zip(pieces, extra):
        M = np.array(m)
        w = v @ M[:3, :3].T + M[:3, 3]
        fs = [f for f in fs if np.linalg.norm(np.cross(w[f][1] - w[f][0], w[f][2] - w[f][0]))
              + np.linalg.norm(np.cross(w[f][2] - w[f][0], w[f][-1] - w[f][0])) >= 1e-8]
        cn = corner_normals(w, fs, smooth)
        if uvs is not None:
            org = np.floor(uvs.min(0)).astype(int) - 1
            ch = dict(size=np.ceil(uvs.max(0)).astype(int) + 1 - org, org=org, paint=paint, polys=[], sheet=True)
            charts.append(ch)
        for f, nn in zip(fs, cn):
            p = w[f]
            if uvs is None:
                n = newell(p)
                up = np.array([0, 0, 1.]) if abs(n[2]) < .95 else np.array([0, -1., 0])
                u = np.cross(up, n); u /= np.linalg.norm(u)
                t = np.cross(n, u)
                uv = np.stack([(p - p[0]) @ u, (p - p[0]) @ t], 1) * dens
                uv = uv - uv.min(0) + 1
                ch = dict(size=np.maximum(np.ceil(uv.max(0) - 1 - 1e-6), 1).astype(int) + 2, org=(rng_paw if part[:3] == "paw" else rng).integers(0, 900, 2), paint=paint, polys=[], sheet=False)
                charts.append(ch)
            else:
                uv = uvs[f] - ch["org"]
            q = dict(part=part, p=p, loc=v[f], n=np.array(nn), uv=uv, chart=ch)
            ch["polys"].append(q)
            polys.append(q)

    order = sorted(charts, key=lambda c: -c["size"][1])
    for S in (256, 512, 1024, 2048):
        x = y = h = 0
        ok = True
        for c in order:
            s = c["size"]
            if x + s[0] > S:
                x, y, h = 0, y + h, 0
            if y + s[1] > S or s[0] > S:
                ok = False
                break
            c["at"] = np.array((x, y))
            x += s[0]
            h = max(h, s[1])
        if ok:
            break
    print("ATLAS", S, "POLYS", len(polys))
    _a = np.concatenate([q["p"] for q in polys])
    print("SIZE min", _a.min(0).round(2), "max", _a.max(0).round(2))   # рост держим ниже 4 блоков

    def tree(skip):
        av, af = [], []
        for q in polys:
            if q["part"][:-2] != skip:
                b = len(av)
                av += [tuple(c) for c in q["p"]]
                af.append(tuple(range(b, len(av))))
        return BVHTree.FromPolygons(av, af)


    bvh, bvh_paw = tree("paw"), tree("boot")     # лапа внутри ботинка тени на него не бросает, и наоборот
    dirs = rng.normal(size=(32, 3))
    dirs /= np.linalg.norm(dirs, axis=1)[:, None]


    def ao(p, n, bvh):
        o = Vector(p + n * .006)
        hit = tot = 0.
        for d in dirs:
            c = float(d @ n)
            if c < 0:
                d, c = d - 2 * c * n, -c
            r = bvh.ray_cast(o, Vector(d), .45)
            tot += c
            if r[0] is not None:
                hit += c * (1 - r[3] / .45)
        return 1 - hit / tot


    NOISE1, NOISE2 = rng.random((2048, 2048)), rng.random((1024, 1024))
    img = np.zeros((S, S, 4), np.float32)
    for c in charts:
        w, h = c["size"]
        pos, loc, nor = np.zeros((h, w, 3)), np.zeros((h, w, 3)), np.zeros((h, w, 3))
        got = np.zeros((h, w), bool)
        best = np.full((h, w), -1e9)
        gx, gy = np.meshgrid(np.arange(w) + .5, np.arange(h) + .5)
        for q in c["polys"]:
            uv = q["uv"]
            for k in range(1, len(uv) - 1):
                i = [0, k, k + 1]
                a, b, d = uv[i]
                den = (b[1] - d[1]) * (a[0] - d[0]) + (d[0] - b[0]) * (a[1] - d[1])
                if abs(den) < 1e-9:
                    continue
                x0, x1 = max(int(uv[i, 0].min()) - 1, 0), min(int(uv[i, 0].max()) + 3, w)
                y0, y1 = max(int(uv[i, 1].min()) - 1, 0), min(int(uv[i, 1].max()) + 3, h)
                X, Y = gx[y0:y1, x0:x1], gy[y0:y1, x0:x1]
                l0 = ((b[1] - d[1]) * (X - d[0]) + (d[0] - b[0]) * (Y - d[1])) / den
                l1 = ((d[1] - a[1]) * (X - d[0]) + (a[0] - d[0]) * (Y - d[1])) / den
                L = np.stack([l0, l1, 1 - l0 - l1], -1)
                m = L.min(-1)                                   # >=0 внутри; ближайший треугольник закрывает край
                upd = m > best[y0:y1, x0:x1]
                L = np.clip(L, .02, 1)
                L /= L.sum(-1, keepdims=True)
                for arr, src in ((pos, q["p"]), (loc, q["loc"]), (nor, q["n"])):
                    arr[y0:y1, x0:x1][upd] = (L @ src[i])[upd]
                best[y0:y1, x0:x1][upd] = m[upd]
                got[y0:y1, x0:x1] |= upd
        f = got.ravel()
        iy, ix = np.mgrid[0:h, 0:w]
        iy, ix = iy.ravel()[f] + c["org"][1], ix.ravel()[f] + c["org"][0]
        nz_ = np.stack([NOISE1[iy % 2048, ix % 2048], NOISE2[(iy // 2) % 1024, (ix // 2) % 1024]], 1)
        P_, L_, N_ = pos.reshape(-1, 3)[f], loc.reshape(-1, 3)[f], nor.reshape(-1, 3)[f]
        N_ = N_ / (np.linalg.norm(N_, axis=1)[:, None] + 1e-9)
        col = c["paint"](L_, nz_)
        a = np.array([ao(k, n, bvh_paw if c["polys"][0]["part"][:3] == "paw" else bvh) for k, n in zip(P_, N_)])
        if not c["sheet"]:
            a = np.maximum(a, np.median(a) * (.86 if c["paint"] in soft else .55))               # одиночные чёрные точки на стыках
        col = np.clip(col * (.30 + .70 * a[:, None]), 0, 255) / 255
        out = np.zeros((h * w, 4), np.float32)
        out[f, :3], out[f, 3] = col, 1
        X, Y = c["at"]
        img[Y:Y + h, X:X + w] = out.reshape(h, w, 4)
    for q in polys:
        q["uv"] = (q["uv"] + q["chart"]["at"]) / S

    bpy.ops.wm.read_factory_settings(use_empty=True)
    im = bpy.data.images.new(name, S, S, alpha=True)
    im.pixels.foreach_set(img.ravel())   # v снизу вверх, как в Blender
    tex = os.path.join(ASSETS, f"textures/entity/{name}.png")
    obj = os.path.join(ASSETS, f"models/obj/{name}.obj")
    for f in (tex, obj):
        os.makedirs(os.path.dirname(f), exist_ok=True)
    im.filepath_raw = tex
    im.file_format = 'PNG'
    im.save()
    im.pack()

    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nt = mat.node_tree
    bs = next(n for n in nt.nodes if n.type == 'BSDF_PRINCIPLED')
    bs.inputs['Roughness'].default_value = 1
    bs.inputs['Specular IOR Level'].default_value = 0
    tn = nt.nodes.new('ShaderNodeTexImage')
    tn.image, tn.interpolation = im, 'Closest'
    nt.links.new(tn.outputs['Color'], bs.inputs['Base Color'])

    # точки вращения частей: пригодятся для анимации
    PIV = {"head": (0, -.30, 3.11), "jaw": (0, -.36, 3.04), "body": (0, .03, 1.9), "coat": (0, .03, 2.2), "neck": (0, -.30, 3.11)}
    for sg, sd in ((-1, "l"), (1, "r")):
        PIV |= {f"arm_{sd}": (sg * .435, .08, 3.13), f"forearm_{sd}": (sg * .458, .045, 2.43), f"hand_{sd}": (sg * .542, -.085, 1.39),
                f"leg_{sd}": (sg * .085, .03, 1.86), f"shin_{sd}": (sg * .165, -.04, 1.18),
                f"boot_{sd}": (sg * .165, -.04, 1.18), f"paw_{sd}": (sg * .165, -.04, 1.18)}
    lines = [f"# {name}: 1 unit = 1 block, Y up, faces +Z"]
    vi = 0
    for part, piv in PIV.items():
        qs = [q for q in polys if q["part"] == part]
        if not qs:
            continue
        vs = [tuple(c - np.array(piv)) for q in qs for c in q["p"]]
        fs, k = [], 0
        for q in qs:
            fs.append(tuple(range(k, k + len(q["p"]))))
            k += len(q["p"])
        me = bpy.data.meshes.new(part)
        me.from_pydata(vs, [], fs)
        uvl = me.uv_layers.new(name="UV")
        uvl.data.foreach_set("uv", np.concatenate([q["uv"] for q in qs]).ravel())
        me.normals_split_custom_set([tuple(n) for q in qs for n in q["n"]])
        me.materials.append(mat)
        ob = bpy.data.objects.new(part, me)
        ob.location = piv
        bpy.context.scene.collection.objects.link(ob)
        lines.append(f"o {part}")
        for q in qs:
            for c, t, n in zip(q["p"], q["uv"], q["n"]):
                lines += [f"v {c[0]:.5f} {c[2]:.5f} {-c[1]:.5f}", f"vt {t[0]:.6f} {t[1]:.6f}", f"vn {n[0]:.4f} {n[2]:.4f} {-n[1]:.4f}"]
            lines.append("f " + " ".join(f"{vi + k + 1}/{vi + k + 1}/{vi + k + 1}" for k in range(len(q["p"]))))
            vi += len(q["p"])
    open(obj, "w").write("\n".join(lines) + "\n")

    # ================= свет, камеры, рендер =================
    sc = bpy.context.scene
    wd = bpy.data.worlds.new("w")
    sc.world = wd
    wd.use_nodes = True
    bg = next(n for n in wd.node_tree.nodes if n.type == 'BACKGROUND')
    bg.inputs[0].default_value = (.27, .27, .33, 1)
    bg.inputs[1].default_value = 1.0


    def light(loc, e, size):
        l = bpy.data.lights.new("l", 'AREA')
        l.energy, l.size = e, size
        o = bpy.data.objects.new("light", l)
        o.location = loc
        o.rotation_euler = (Vector((0, 0, 2.3)) - Vector(loc)).to_track_quat('-Z', 'Y').to_euler()
        sc.collection.objects.link(o)


    light((-2.5, -4, 5), 260, 2)
    light((3.5, -2, 3), 70, 2)
    sc.render.engine = 'CYCLES'
    sc.cycles.samples = int(os.environ.get("SAMPLES", 32))
    sc.cycles.use_denoising = "SAMPLES" in os.environ
    sc.view_settings.view_transform = 'Standard'


    # RENDERS=face,front - только нужные кадры, RENDERS=none - без рендера
    ONLY = os.environ.get("RENDERS")


    def shot(view, loc, at, lens, res):
        if ONLY and view not in ONLY.split(","):
            return
        c = bpy.data.cameras.new(view)
        c.lens = lens
        o = bpy.data.objects.new("cam_" + view, c)
        o.location = loc
        o.rotation_euler = (Vector(at) - Vector(loc)).to_track_quat('-Z', 'Y').to_euler()
        sc.collection.objects.link(o)
        sc.camera = o
        sc.render.resolution_x, sc.render.resolution_y = res
        sc.render.filepath = os.path.join(renders, view + ".png")
        bpy.ops.render.render(write_still=True)


    SHOES = os.environ.get("SHOES")       # что на ногах в кадре: по умолчанию лапы
    for sd in "lr":
        if ob := bpy.data.objects.get(("paw_" if SHOES else "boot_") + sd):
            ob.hide_render = True
    for view, *how in shots:
        shot(view, *how)
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, name + ".blend"))
    print("DONE")
