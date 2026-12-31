"""Облики Intruder: снежный (метель) и дед (31 декабря). python3 tools/guise/art.py. Повторный запуск даёт те же файлы.
Кожа - голова, челюсть, кисти, лапы - остаётся его. Перекрашивается только одежда, по высоте и наклону граней."""
import math, pathlib, random, struct, zlib

ASSETS = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slavikihorror'
SKIN = {'head', 'jaw', 'hand_l', 'hand_r', 'paw_l', 'paw_r', 'neck'}


def load(path):
    d = path.read_bytes(); i = 8; body = b''; w = h = kind = 0
    while i < len(d):
        n, k = struct.unpack('>I4s', d[i:i + 8]); c = d[i + 8:i + 8 + n]; i += n + 12
        if k == b'IHDR': w, h, bits, kind = struct.unpack('>IIBB', c[:10]); assert bits == 8 and kind in (2, 6)
        if k == b'IDAT': body += c
    b = 4 if kind == 6 else 3; raw = zlib.decompress(body); rows = []; last = bytearray(w * b); p = 0
    for _ in range(h):
        f = raw[p]; line = bytearray(raw[p + 1:p + 1 + w * b]); p += 1 + w * b
        for x in range(w * b):
            a = line[x - b] if x >= b else 0; u = last[x]; c = last[x - b] if x >= b else 0
            if f == 1: line[x] = line[x] + a & 255
            elif f == 2: line[x] = line[x] + u & 255
            elif f == 3: line[x] = line[x] + (a + u >> 1) & 255
            elif f == 4:
                q = a + u - c; e = (abs(q - a), abs(q - u), abs(q - c)); line[x] = line[x] + (a if e[0] <= e[1] and e[0] <= e[2] else u if e[1] <= e[2] else c) & 255
        rows.append([tuple(line[x * b:x * b + b]) + ((255,) if b == 3 else ()) for x in range(w)]); last = line
    return rows


def save(path, px):
    h, w = len(px), len(px[0])
    rows = b''.join(b'\0' + b''.join(bytes(c if len(c) == 4 else (*c, 255)) for c in row) for row in px)
    def part(kind, body): return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(rows, 9)) + part(b'IEND', b''))


def mix(a, b, t):
    t = max(0, min(1, t)); return tuple(max(0, min(255, int(a[i] + (b[i] - a[i]) * t))) for i in range(3))


def noise(x, y, z, s):
    """Гладкий шум по месту на теле, а не по текстуре: пятна не рвутся на швах"""
    def h(i, j, k): return random.Random(i * 73856093 ^ j * 19349663 ^ k * 83492791).random()
    x, y, z = x * s, y * s, z * s; i, j, k = math.floor(x), math.floor(y), math.floor(z); u, v, w = x - i, y - j, z - k; r = 0
    for a in (0, 1):
        for b in (0, 1):
            for c in (0, 1): r += h(i + a, j + b, k + c) * (u if a else 1 - u) * (v if b else 1 - v) * (w if c else 1 - w)
    return r


def faces():
    v, vt, vn, out, cur = [], [], [], [], None
    for line in open(ASSETS / 'models/obj/intruder.obj'):
        p = line.split()
        if not p: continue
        if p[0] in ('v', 'vt', 'vn'): {'v': v, 'vt': vt, 'vn': vn}[p[0]].append(tuple(map(float, p[1:])))
        elif p[0] == 'o': cur = p[1]
        elif p[0] == 'f': out.append((cur, [tuple(map(int, a.split('/'))) for a in p[1:]]))
    for name, f in out:
        pts = [(v[a - 1], vt[b - 1], vn[c - 1]) for a, b, c in f]
        for i in range(1, len(pts) - 1): yield name, (pts[0], pts[i], pts[i + 1])


def texels(size):
    """Какое место одежды лежит в каждой точке текстуры: часть, точка тела, нормаль"""
    out, skin = {}, set()
    for name, tri in faces():
        uv = [(t[1][0] * size, (1 - t[1][1]) * size) for t in tri]
        (x0, y0), (x1, y1), (x2, y2) = uv; area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        for y in range(max(0, math.floor(min(p[1] for p in uv))), min(size, math.ceil(max(p[1] for p in uv)) + 1)):
            for x in range(max(0, math.floor(min(p[0] for p in uv))), min(size, math.ceil(max(p[0] for p in uv)) + 1)):
                px, py = x + .5, y + .5
                if abs(area) < 1e-6: continue
                b = ((px - x0) * (y2 - y0) - (x2 - x0) * (py - y0)) / area; c = ((x1 - x0) * (py - y0) - (px - x0) * (y1 - y0)) / area; a = 1 - b - c
                near = .55 / max(.55, math.sqrt(abs(area)))
                if min(a, b, c) < -near: continue
                inside = min(a, b, c) >= 0
                if name in SKIN:
                    if inside: skin.add((x, y))
                    continue
                if (x, y) in out and not inside: continue
                w = (a, b, c); out[x, y] = (name, tuple(sum(w[i] * tri[i][0][k] for i in range(3)) for k in range(3)), tri[0][2])
    return {k: d for k, d in out.items() if k not in skin}


def light(c): return (c[0] * .3 + c[1] * .59 + c[2] * .11) / 255


def snow(c, name, at, n):
    """Налип сверху и с плеч, к низу рваный: сквозь него проступает чёрное сукно"""
    cover = .62 + .5 * n[1] + .16 * (at[1] - 1.6) + .55 * (noise(*at, 7) - .5) + .45 * (noise(*at, 23) - .5)
    white = mix((236, 241, 247), (150, 168, 192), .75 * noise(*at, 31) + (.25 if n[1] < -.2 else 0))
    return mix(c, white, 0 if cover < .45 else .55 + (cover - .45) * 1.6)


def santa(c, name, at, n):
    x, y, z = at; worn = noise(x, y, z, 6); rough = noise(x, y, z, 40)
    red = mix((112, 14, 14), (44, 6, 8), .55 * rough + .7 * max(0, worn - .45))
    fur = mix((198, 192, 178), (120, 110, 96), .8 * rough + .5 * max(0, worn - .5))
    if name == 'coat': out = fur if y < 1.44 or abs(x) < .05 and z > .08 else red
    elif name == 'body': out = fur if y > 3.12 or abs(x) < .05 and z > 0 else (22, 18, 16) if 1.98 < y < 2.12 else red
    elif name.startswith('forearm'): out = fur if y < 1.58 else red
    elif name.startswith('arm'): out = red
    elif name.startswith('boot'): out = mix((26, 22, 20), (52, 44, 38), rough)
    else: out = mix((70, 12, 12), (30, 6, 8), rough)
    return mix(out, (20, 14, 12), .35 * max(0, 1.5 - y) + .5 * max(0, worn - .72))      # низ в земле


# ---------- накладные детали ----------
FUR, RED, SACK, ICE = (0, 0), (16, 0), (0, 16), (16, 16)


def cloth():
    rnd = random.Random(5); px = [[None] * 32 for _ in range(32)]
    for (u, v), a, b in ((FUR, (204, 198, 184), (128, 118, 102)), (RED, (116, 15, 15), (52, 7, 9)), (SACK, (96, 78, 54), (48, 38, 26)), (ICE, (238, 243, 248), (164, 180, 204))):
        for y in range(16):
            for x in range(16):
                t = rnd.random() * .7
                if (u, v) == SACK: t = .25 * ((x + y) % 2) + .5 * rnd.random() + (.4 if x % 8 == 0 else 0)     # холст и шов
                px[v + y][u + x] = mix(a, b, t)
    return px


class Obj:
    def __init__(self): self.v, self.t, self.n, self.lines = [], [], [], []

    def part(self, name): self.lines.append('o ' + name)

    def quad(self, pts, zone, size):
        """Тайл 16x16, один блок - 32 точки: пиксели той же величины, что на нём самом"""
        a, b, d = pts[0], pts[1], pts[-1]
        e = [b[i] - a[i] for i in range(3)]; f = [d[i] - a[i] for i in range(3)]
        n = [e[1] * f[2] - e[2] * f[1], e[2] * f[0] - e[0] * f[2], e[0] * f[1] - e[1] * f[0]]; l = math.sqrt(sum(q * q for q in n)) or 1
        self.n.append([q / l for q in n]); ids = []
        for p, (u, w) in zip(pts, ((0, 0), (1, 0), (1, 1), (0, 1))):
            self.v.append(p); self.t.append(((zone[0] + .3 + u * min(15.4, size[0] * 32)) / 32, 1 - (zone[1] + .3 + w * min(15.4, size[1] * 32)) / 32))
            ids.append(f'{len(self.v)}/{len(self.t)}/{len(self.n)}')
        self.lines.append('f ' + ' '.join(ids))

    def rings(self, rings, zone, sides=10, seed=1, rough=0.):
        """Тело из колец: (середина, радиус x, радиус z, наклон)"""
        rnd = random.Random(seed); loops = []
        for c, rx, rz, lean in rings:
            loop = []
            for i in range(sides):
                a = 2 * math.pi * i / sides; k = 1 + rough * (rnd.random() - .5)
                x, z = math.cos(a) * rx * k, math.sin(a) * rz * k
                loop.append((c[0] + x, c[1] - z * math.sin(lean), c[2] + z * math.cos(lean)))
            loops.append(loop)
        for low, high in zip(loops, loops[1:]):
            for i in range(sides):
                j = (i + 1) % sides
                q = [low[j], low[i], high[i], high[j]]
                self.quad(q, zone, (math.dist(q[0], q[1]), math.dist(q[1], q[2])))
        for loop, up in ((loops[0], False), (loops[-1], True)):
            c = tuple(sum(p[k] for p in loop) / sides for k in range(3))
            for i in range(0, sides, 2):
                q = [c, loop[i], loop[(i + 1) % sides], loop[(i + 2) % sides]]
                self.quad(q[::-1] if up else q, zone, (.3, .3))

    def write(self, path):
        f = lambda k, rows: [k + ' ' + ' '.join(f'{q:.4f}' for q in r) for r in rows]
        path.write_text('\n'.join(['# облики Intruder, tools/guise/art.py', *f('v', self.v), *f('vt', self.t), *f('vn', self.n), *self.lines]) + '\n')


def extras():
    o = Obj(); rnd = random.Random(3)
    o.part('hat')                             # меховой обод, колпак заваливается назад
    o.rings([((0, 3.42, .44), .47, .47, .12), ((0, 3.47, .44), .51, .51, .12), ((0, 3.60, .43), .49, .49, .12), ((0, 3.64, .43), .42, .42, .12)], FUR, 12, 2, .1)
    o.rings([((0, 3.60, .43), .43, .43, .12), ((.01, 3.82, .37), .35, .34, .3), ((.03, 4.00, .22), .25, .24, .7), ((.06, 4.05, .02), .17, .16, 1.2), ((.09, 3.95, -.16), .10, .10, 1.9), ((.10, 3.78, -.25), .06, .06, 2.5)], RED, 10, 3, .05)
    o.rings([((.10, 3.79, -.25), .03, .03, 0), ((.10, 3.74, -.26), .09, .09, 0), ((.10, 3.66, -.27), .10, .10, 0), ((.10, 3.60, -.27), .04, .04, 0)], FUR, 8, 4, .1)
    o.part('sack')                            # на спине, горловина у правого плеча, где её держит рука
    o.rings([((.02, 1.55, -.62), .16, .14, 0), ((.02, 1.64, -.66), .40, .32, 0), ((.02, 1.95, -.70), .50, .40, 0), ((.04, 2.35, -.68), .46, .38, 0), ((.08, 2.70, -.60), .33, .28, 0), ((.14, 2.95, -.48), .17, .15, 0), ((.18, 3.06, -.42), .09, .08, 0), ((.21, 3.18, -.38), .15, .12, 0)], SACK, 12, 5, .16)
    o.part('cap')                             # сугроб на темени: стоит давно
    o.rings([((0, 3.44, .42), .43, .42, 0), ((0, 3.52, .42), .46, .45, 0), ((.02, 3.70, .42), .38, .37, 0), ((.03, 3.84, .41), .24, .23, 0), ((.03, 3.90, .41), .08, .08, 0)], ICE, 11, 6, .16)
    o.part('drift')                           # снег на плечах и на спине
    for side in (-1, 1):
        o.rings([((side * .37, 3.02, -.09), .17, .19, 0), ((side * .36, 3.12, -.09), .19, .20, 0), ((side * .33, 3.21, -.08), .14, .15, 0), ((side * .30, 3.25, -.07), .06, .06, 0)], ICE, 10, 7 + side, .2)
    o.rings([((0, 2.90, -.22), .27, .13, 0), ((0, 3.08, -.20), .31, .17, 0), ((0, 3.22, -.14), .23, .15, 0), ((0, 3.29, -.11), .10, .07, 0)], ICE, 11, 9, .15)
    o.write(ASSETS / 'models/obj/guise.obj')


base = load(ASSETS / 'textures/entity/intruder.png'); size = len(base)
where = texels(size)
for file, paint in (('intruder_snow', snow), ('intruder_santa', santa)):
    px = [row[:] for row in base]
    for (x, y), (name, at, n) in where.items():
        px[y][x] = (*paint(px[y][x], name, at, n), px[y][x][3])
    save(ASSETS / f'textures/entity/{file}.png', px)
save(ASSETS / 'textures/entity/guise.png', cloth())
extras()
print(size, len(where))
