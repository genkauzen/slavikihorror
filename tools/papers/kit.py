"""Бумага, карандаш, фотографии и чертежи приборов для папок (журнал, инструкция, записки). Нужен numpy: питон из Blender, см. art.py.
Единица - точка экрана при масштабе 1, S - сколько точек картинки на неё приходится."""
import json, math, pathlib, struct, subprocess, zlib
import numpy as np

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES = ROOT / 'src/main/resources/assets'
S = 4
LEAD, RED, BLUE, INK, GREEN, BROWN = (58, 50, 44), (150, 44, 34), (48, 66, 104), (38, 28, 20), (62, 92, 52), (104, 68, 38)


# ---------- файлы ----------

def palette(a, colors):
    """Палитра вместе с прозрачностью: k-средних по выборке, потом ближайший цвет с лёгким упорядоченным шумом"""
    p = a.reshape(-1, 4).astype(np.float32); p[p[:, 3] == 0] = 0; r = np.random.default_rng(1); w = np.array([1, 1, 1, 1.4], np.float32)
    s = p[r.integers(0, len(p), 24000)] * w; c = s[r.choice(len(s), colors, replace=False)]
    near = lambda q, c: ((q * q).sum(1)[:, None] - 2 * q @ c.T + (c * c).sum(1)[None]).argmin(1)
    for _ in range(14):
        k = near(s, c); n = np.bincount(k, minlength=colors); m = np.stack([np.bincount(k, s[:, i], colors) for i in range(4)], 1); c = np.where(n[:, None] > 0, m / np.maximum(n, 1)[:, None], s[r.integers(0, len(s), colors)]).astype(np.float32)
    c[0] = 0; noise = (r.random((len(p), 1)) - .5) * np.array([5, 5, 5, 0], np.float32) * (p[:, 3:] > 0); q = (p + noise).astype(np.float32) * w
    index = np.concatenate([near(q[i:i + 40000], c) for i in range(0, len(q), 40000)]).astype(np.uint8); index[p[:, 3] == 0] = 0
    return np.clip(c / w + .5, 0, 255).astype(np.uint8), index.reshape(a.shape[:2])


def save(path, px, colors=0):
    """colors - сколько цветов оставить: большие листы ужимаются втрое, а глаз разницы не видит"""
    path.parent.mkdir(parents=True, exist_ok=True); a = (np.clip(px, 0, 1) * 255 + .5).astype(np.uint8); h, w = a.shape[:2]
    part = lambda k, b: struct.pack('>I', len(b)) + k + b + struct.pack('>I', zlib.crc32(k + b)); extra = b''
    if colors: table, a = palette(a, colors); extra = part(b'PLTE', table[:, :3].tobytes()) + part(b'tRNS', table[:, 3].tobytes())
    raw = np.concatenate([np.zeros((h, 1), np.uint8), a.reshape(h, -1)], 1).tobytes()
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 3 if colors else 6, 0, 0, 0)) + extra + part(b'IDAT', zlib.compress(raw, 9)) + part(b'IEND', b''))
    # без этого игра берёт ближайшую точку, и тонкие линии рвутся на масштабах, отличных от четырёх
    path.with_name(path.name + '.mcmeta').write_text('{"texture": {"blur": true, "clamp": true}}\n')


def load(path, w=None, h=None, extra=''):
    """Любая картинка как RGBA от 0 до 1"""
    d = subprocess.run(['ffprobe', '-v', 'error', '-select_streams', 'v', '-show_entries', 'stream=width,height', '-of', 'csv=p=0', str(path)], capture_output=True, text=True, check=True).stdout.split(',')
    f = (extra + ',' if extra else '') + (f'scale={w}:{h}:flags=area' if w else 'null')
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', str(path), '-vf', f, '-frames:v', '1', '-f', 'rawvideo', '-pix_fmt', 'rgba', '-'], capture_output=True, check=True).stdout
    w, h = w or int(d[0]), h or int(d[1])
    return np.frombuffer(raw, np.uint8).reshape(h, w, 4).astype(float) / 255


# ---------- шум и размытие ----------

def blur(a, r):
    if r <= 0: return a
    n = max(1, int(r * 3)); k = np.exp(-np.arange(-n, n + 1) ** 2 / (2 * r * r)); k /= k.sum()
    for ax in (0, 1):
        pad = [(0, 0)] * a.ndim; pad[ax] = (n, n)
        a = np.apply_along_axis(lambda v: np.convolve(v, k, 'valid'), ax, np.pad(a, pad, 'edge'))
    return a


def cloud(h, w, cell, seed, octaves=4):
    """Мягкие пятна 0..1"""
    r, out, amp, total = np.random.default_rng(seed), np.zeros((h, w)), 1., 0.
    for _ in range(octaves):
        gh, gw = int(h / cell) + 3, int(w / cell) + 3
        g = r.random((gh, gw)); y, x = np.arange(h) / cell, np.arange(w) / cell
        yi, xi = y.astype(int), x.astype(int); fy, fx = y - yi, x - xi
        fy, fx = (fy * fy * (3 - 2 * fy))[:, None], (fx * fx * (3 - 2 * fx))[None]
        a, b, c, d = g[yi][:, xi], g[yi][:, xi + 1], g[yi + 1][:, xi], g[yi + 1][:, xi + 1]
        out += amp * ((a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy); total += amp
        amp *= .5; cell = max(1.01, cell / 2.1)
    return out / total


def step(a, lo, hi):
    t = np.clip((a - lo) / (hi - lo), 0, 1); return t * t * (3 - 2 * t)


# ---------- лист, на котором рисуют ----------

class Art:
    """Размеры и координаты в единицах экрана, внутри в S раз мельче"""
    def __init__(self, w, h, seed=1, s=S):
        self.s, self.w, self.h = s, int(round(w * s)), int(round(h * s))
        self.px = np.zeros((self.h, self.w, 4)); self.r = np.random.default_rng(seed)
        g = np.random.default_rng(77).random((self.h, self.w)); self.grain = blur(g, .7); self.grain = (self.grain - self.grain.min()) / np.ptp(self.grain)

    def over(self, rgb, alpha, y=0, x=0):
        """Краска поверх того, что есть"""
        h, w = alpha.shape
        y0, x0, y1, x1 = max(0, y), max(0, x), min(self.h, y + h), min(self.w, x + w)
        if y1 <= y0 or x1 <= x0: return
        cut = (slice(y0 - y, y1 - y), slice(x0 - x, x1 - x)); a = np.clip(alpha[cut], 0, 1)[..., None]
        c = np.asarray(rgb, float); c = c / 255 if c.ndim == 1 else c[cut]
        old = self.px[y0:y1, x0:x1]; oa = old[..., 3:]; na = a + oa * (1 - a)
        self.px[y0:y1, x0:x1] = np.concatenate([np.where(na > 0, (c * a + old[..., :3] * oa * (1 - a)) / np.maximum(na, 1e-6), 0), na], 2)

    def paste(self, art, x, y, angle=0, shadow=0, scale=1.):
        """Другой лист серединой в (x, y), повёрнутый; тень вниз и вправо"""
        src = art.px if isinstance(art, Art) else art; h, w = src.shape[:2]; a = math.radians(angle); c, s = math.cos(a), math.sin(a)
        R = int(math.hypot(w, h) * scale / 2) + 12 + int(shadow * 3); cx, cy = x * self.s, y * self.s
        gy, gx = np.mgrid[int(cy) - R:int(cy) + R, int(cx) - R:int(cx) + R].astype(float)
        dx, dy = (gx + .5 - cx) / scale, (gy + .5 - cy) / scale
        u, v = dx * c + dy * s + w / 2 - .5, -dx * s + dy * c + h / 2 - .5
        ui, vi = np.floor(u).astype(int), np.floor(v).astype(int); fu, fv = (u - ui)[..., None], (v - vi)[..., None]
        pre = src.copy(); pre[..., :3] *= pre[..., 3:]
        def at(j, i):
            ok = (i >= 0) & (j >= 0) & (i < w) & (j < h); return np.where(ok[..., None], pre[np.clip(j, 0, h - 1), np.clip(i, 0, w - 1)], 0)
        p = (at(vi, ui) * (1 - fu) + at(vi, ui + 1) * fu) * (1 - fv) + (at(vi + 1, ui) * (1 - fu) + at(vi + 1, ui + 1) * fu) * fv
        al = p[..., 3]
        if shadow: self.over((16, 10, 6), blur(al, shadow * self.s / 2.4) * .55, int(cy) - R + int(shadow * self.s * .55), int(cx) - R + int(shadow * self.s * .4))
        self.over(p[..., :3] / np.maximum(al, 1e-6)[..., None], al, int(cy) - R, int(cx) - R)

    # карандаш

    def line(self, pts, size=.32, dark=.8, color=LEAD, shake=.12, tooth=.75, ends=True):
        """Ломаная от руки: дрожит, нажим плавает, грифель пропускает ямки бумаги"""
        r = self.r; s = self.s; P = []; run = 0; p = r.random(4) * 9
        for a, b in zip(pts, pts[1:]):
            far = math.dist(a, b); n = max(1, int(far / .8))
            for k in range(n + (b is pts[-1])):
                t = k / n; q = run + far * t
                P.append(((a[0] + (b[0] - a[0]) * t + shake * (math.sin(q / 5.1 + p[0]) + .5 * math.sin(q / 1.9 + p[1]))) * s, (a[1] + (b[1] - a[1]) * t + shake * (math.sin(q / 4.3 + p[2]) + .5 * math.sin(q / 1.7 + p[3]))) * s, q))
            run += far
        P = np.array(P); rad = size * s
        x0, y0 = np.floor(P[:, :2].min(0) - rad - 2).astype(int); x1, y1 = np.ceil(P[:, :2].max(0) + rad + 2).astype(int)
        x0, y0, x1, y1 = max(0, x0), max(0, y0), min(self.w, x1), min(self.h, y1)
        if x1 <= x0 or y1 <= y0: return self
        cover = np.zeros((y1 - y0, x1 - x0))
        for (ax, ay, q), (bx, by, _) in zip(P, P[1:]):
            press = .8 + .2 * math.sin(q / 6 + p[1])
            if ends: press *= min(1, .55 + q / 3, .55 + (run - q) / 3)
            lx, ly = max(x0, int(min(ax, bx) - rad - 2)), max(y0, int(min(ay, by) - rad - 2)); hx, hy = min(x1, int(max(ax, bx) + rad + 3)), min(y1, int(max(ay, by) + rad + 3))
            if hx <= lx or hy <= ly: continue
            gy, gx = np.mgrid[ly:hy, lx:hx] + .5; dx, dy = bx - ax, by - ay; L = dx * dx + dy * dy or 1
            t = np.clip(((gx - ax) * dx + (gy - ay) * dy) / L, 0, 1); d = np.hypot(gx - ax - dx * t, gy - ay - dy * t)
            part = cover[ly - y0:hy - y0, lx - x0:hx - x0]; np.maximum(part, np.clip(rad * (.8 + .2 * press) + .5 - d, 0, 1) * press, out=part)
        g = self.grain[y0:y1, x0:x1]; self.over(color, cover * dark * (1 - tooth + tooth * step(g, .28, .56)), y0, x0)
        return self

    def poly(self, pts, **k): return self.line(list(pts) + [pts[0]], **k)

    def ring(self, x, y, rx, ry=None, a0=0, a1=370, **k):
        ry = rx if ry is None else ry; n = max(10, int((rx + ry) * abs(a1 - a0) / 200))
        return self.line([(x + math.cos(math.radians(a0 + (a1 - a0) * i / n)) * rx, y + math.sin(math.radians(a0 + (a1 - a0) * i / n)) * ry) for i in range(n + 1)], **k)

    def dot(self, x, y, r=.6, color=LEAD, dark=.95):
        s = self.s; gy, gx = np.mgrid[:self.h, :self.w] + .5; self.over(color, np.clip(r * s + .5 - np.hypot(gx - x * s, gy - y * s), 0, 1) * dark); return self

    def fill(self, pts, color=LEAD, dark=.5, tooth=.8):
        """Закрасить многоугольник боком грифеля"""
        s = self.s; P = [(x * s, y * s) for x, y in pts]; gy, gx = np.mgrid[:self.h, :self.w] + .5; inside = np.zeros((self.h, self.w), bool)
        for (ax, ay), (bx, by) in zip(P, P[1:] + P[:1]):
            if ay != by: inside ^= ((ay > gy) != (by > gy)) & (gx < (bx - ax) * (gy - ay) / (by - ay) + ax)
        self.over(color, blur(inside.astype(float), .6) * dark * (1 - tooth + tooth * step(self.grain, .3, .6))); return self

    def hatch(self, x, y, w, h, gap=1.1, **k):
        i = -h
        while i < w:
            a, b = max(0, i), min(w, i + h)
            if b > a: self.line([(x + a, y + (a - i)), (x + b, y + (b - i))], **({'size': .2, 'dark': .5, 'ends': False} | k))
            i += gap * self.r.uniform(.8, 1.25)
        return self


# ---------- предметы на столе ----------

def paper(w, h, seed, tone=(219, 204, 168), age=1., rough=.35, lines=None, grid=None, margin=None, folds=()):
    """Плотный лист: волокна, пятна по краям, обмятые кромки. lines - шаг строк, grid - шаг клетки, margin - красная черта"""
    a = Art(w, h, seed); H, W, s = a.h, a.w, a.s; r = np.random.default_rng(seed)
    y, x = np.mgrid[:H, :W].astype(float); edge = np.minimum(np.minimum(x, W - 1 - x), np.minimum(y, H - 1 - y)) / s
    c = np.ones((H, W, 3)) * np.array(tone) / 255
    c *= (1 + (cloud(H, W, 90, seed) - .5) * .16 * age + (r.random((H, W)) - .5) * .045 + (cloud(H, W, 3, seed + 1, 2) - .5) * .05)[..., None]
    fibre = blur(r.random((H, W)), .5); c *= (1 - .10 * (fibre > np.quantile(fibre, .995)))[..., None]
    wide = 13 + 9 * cloud(H, W, 60, seed + 2); side = lambda d: np.clip(1 - d / s / wide, 0, 1) ** 2
    dirt = 1 - (1 - side(x) * .8) * (1 - side(W - 1 - x) * .8) * (1 - side(y) * .8) * (1 - side(H - 1 - y) * .8); spots = step(cloud(H, W, 70, seed + 3), .62, .8)
    c = c * (1 - (dirt * .5 * age)[..., None] * np.array([.55, .75, 1.])) * (1 - (spots * .16 * age)[..., None] * np.array([.5, .8, 1.2]))
    ink = np.array([.42, .5, .62])
    if lines:
        for ly in np.arange(lines[0], h - 5, lines[1]): i = int(ly * s); c[i:i + 1] = c[i:i + 1] * .72 + ink * .28 * .8
    if grid:
        for v in np.arange(grid, w, grid): i = int(v * s); c[:, i:i + 1] = c[:, i:i + 1] * .86 + ink * .14
        for v in np.arange(grid, h, grid): i = int(v * s); c[i:i + 1] = c[i:i + 1] * .86 + ink * .14
    if margin: i = int(margin * s); c[:, i:i + 2] = c[:, i:i + 2] * .7 + np.array([.62, .2, .16]) * .3
    for axis, at in folds:      # складка: светлый гребень и тень рядом
        d = (x if axis == 'x' else y) / s - at + (cloud(H, W, 40, seed + 9, 2) - .5) * .5
        c *= (1 + .10 * np.exp(-(d + .35) ** 2 / .08) - .20 * np.exp(-(d - .3) ** 2 / .22) - .05 * np.exp(-d ** 2 / 9))[..., None]
    cut = edge + (cloud(H, W, 10, seed + 5, 3) - .5) * 2 * rough - rough * .6; alpha = np.clip(cut * s + .5, 0, 1)
    c *= (.86 + .14 * np.clip(edge / .8, 0, 1))[..., None]
    a.px = np.dstack([np.clip(c, 0, 1), alpha]); return a


def board(w, h, seed, tone, spine=None, radius=3.):
    """Картон обложки: ворс, потёртые углы, сгиб посередине"""
    a = Art(w, h, seed); H, W, s = a.h, a.w, a.s; r = np.random.default_rng(seed); y, x = np.mgrid[:H, :W].astype(float)
    ex, ey = np.minimum(x, W - 1 - x) / s, np.minimum(y, H - 1 - y) / s; edge = np.minimum(ex, ey)
    corner = np.where((ex < radius) & (ey < radius), radius - np.hypot(radius - ex, radius - ey), edge)
    c = np.ones((H, W, 3)) * np.array(tone) / 255
    c *= (1 + (cloud(H, W, 120, seed) - .5) * .34 + (cloud(H, W, 5, seed + 1, 3) - .5) * .20 + (r.random((H, W)) - .5) * .09)[..., None]
    scratch = np.zeros((H, W))
    for _ in range(46):
        x0, y0, ang, L = r.random() * W, r.random() * H, r.random() * 6.28, r.uniform(8, 60) * s / 4
        n = int(L); ix, iy = (x0 + np.cos(ang) * np.arange(n)).astype(int), (y0 + np.sin(ang) * np.arange(n)).astype(int); ok = (ix >= 0) & (iy >= 0) & (ix < W) & (iy < H); scratch[iy[ok], ix[ok]] = r.uniform(.2, .8)
    worn = np.clip(1 - corner / (1.1 + 2.2 * cloud(H, W, 26, seed + 4)), 0, 1) ** 1.5 + blur(scratch, .5) * .5
    c = c * (1 - worn[..., None] * .5) + np.array([.68, .60, .46]) * worn[..., None] * .5
    c *= (.62 + .38 * np.clip(corner / 1.2, 0, 1))[..., None]
    if spine:
        d = x / s - spine; c *= (1 - .55 * np.exp(-d ** 2 / 3) - .28 * np.exp(-d ** 2 / 40) + .10 * np.exp(-(abs(d) - 3.4) ** 2 / .5))[..., None]
    a.px = np.dstack([np.clip(c, 0, 1), np.clip(corner * s + .5, 0, 1)]); return a


def print_(gray, w, h, seed, border=2.2, low=2.4, tint=(1., .95, .84), fade=.10):
    """Карточка: белое поле, серое зерно, выгоревшие края. gray - картинка 0..1 любого размера, low - поле снизу"""
    a = paper(w, h, seed, (226, 219, 200), .5, .08); s = a.s; bw, bh = int((w - 2 * border) * s), int((h - border - low) * s); H, W = gray.shape
    yy, xx = np.linspace(0, H - 1, bh), np.linspace(0, W - 1, bw); yi, xi = np.minimum(yy.astype(int), H - 2), np.minimum(xx.astype(int), W - 2); fy, fx = (yy - yi)[:, None], (xx - xi)[None]
    g = (gray[yi][:, xi] * (1 - fx) + gray[yi][:, xi + 1] * fx) * (1 - fy) + (gray[yi + 1][:, xi] * (1 - fx) + gray[yi + 1][:, xi + 1] * fx) * fy
    r = np.random.default_rng(seed); v, u = np.mgrid[-1:1:bh * 1j, -1:1:bw * 1j]
    g = g * (1 - .32 * np.clip(u * u + v * v - .35, 0, 1)) + blur(r.normal(0, 1, (bh, bw)), .6) * .075
    g = fade + np.clip(g, 0, 1) * (.90 - fade) + (cloud(bh, bw, 50, seed + 3) - .5) * .08
    for _ in range(3):      # царапины эмульсии
        i = int(r.random() * bw); g[int(r.random() * bh * .5):int((.5 + r.random() * .5) * bh), i:i + 1] += .16
    a.over(np.clip(g[..., None] * np.array(tint), 0, 1), np.ones((bh, bw)), int(border * s), int(border * s)); return a


def tape(w, h, seed):
    """Пожелтевший скотч: просвечивает, рваные зубчики по коротким краям"""
    a = Art(w, h, seed); H, W, s = a.h, a.w, a.s; y, x = np.mgrid[:H, :W].astype(float); teeth = .5 * np.abs((y / s * 1.6) % 2 - 1)
    ex = np.minimum(x, W - 1 - x) / s - teeth; alpha = np.clip(ex * s + .5, 0, 1) * (.50 + .16 * cloud(H, W, 14, seed) + .12 * (np.minimum(y, H - 1 - y) / s < .4))
    c = np.ones((H, W, 3)) * np.array([.80, .70, .45]) * (1 + (cloud(H, W, 9, seed + 1) - .5) * .25 + .12 * (np.abs((x + y * .3) / s - w * .4) < .25))[..., None]
    a.px = np.dstack([np.clip(c, 0, 1), alpha]); return a


def clip(seed=3):
    """Скрепка: проволока со светлой стороной"""
    a = Art(9, 24, seed); path = [(6.6, 6), (6.6, 19)] + [(4.4 + 2.2 * math.cos(t), 19 + 2.2 * math.sin(t)) for t in np.linspace(0, math.pi, 9)] + [(2.2, 5)] + [(4.9 + 2.7 * math.cos(t), 5 - 2.7 * math.sin(t)) for t in np.linspace(math.pi, 0, 9)] + [(7.6, 5), (7.6, 17)]
    a.line(path, .62, 1, (52, 52, 54), 0, 0, False); a.line([(x - .14, y - .14) for x, y in path], .34, 1, (150, 150, 148), 0, 0, False); a.line([(x - .24, y - .24) for x, y in path], .12, .9, (228, 228, 220), 0, 0, False); return a


# ---------- модели игры ----------

def texture(ref, box={}):
    if ref not in box:
        ns, _, path = ref.rpartition(':'); f = RES / (ns or 'minecraft') / 'textures' / (path + '.png')
        if f.exists(): t = load(f); box[ref] = t[:t.shape[1]] if t.shape[0] > t.shape[1] else t
        else: box[ref] = np.dstack([np.full((16, 16, 3), .5), np.ones((16, 16))])
    return box[ref]


def model(ref):
    ns, _, path = ref.rpartition(':'); d = json.loads((RES / ns / 'models' / (path + '.json')).read_text())
    if 'elements' not in d and 'parent' in d and d['parent'].split(':')[0] in ('slaviki_story', 'slaviki_gear', 'slaviki_radio', 'slavikihorror', 'slaviki_home'):
        p = model(d['parent']); p['textures'] = p.get('textures', {}) | d.get('textures', {}); return p
    return d


AXES = {'north': ((1, 1, 0), (-1, 0, 0), (0, -1, 0), (0, 0, -1)), 'south': ((0, 1, 1), (1, 0, 0), (0, -1, 0), (0, 0, 1)), 'west': ((0, 1, 0), (0, 0, 1), (0, -1, 0), (-1, 0, 0)),
        'east': ((1, 1, 1), (0, 0, -1), (0, -1, 0), (1, 0, 0)), 'up': ((0, 1, 0), (1, 0, 0), (0, 0, 1), (0, 1, 0)), 'down': ((0, 0, 1), (1, 0, 0), (0, 0, -1), (0, -1, 0))}


def quads(parts):
    """parts: (модель, сдвиг). Грани: угол, два ребра, нормаль, картинка, uv"""
    for ref, shift in parts:
        d = model(ref); names = d.get('textures', {})
        for e in d.get('elements', []):
            lo, hi = np.array(e['from'], float), np.array(e['to'], float); size = hi - lo
            for face, f in e['faces'].items():
                o, du, dv, n = (np.array(v, float) for v in AXES[face]); p = lo + size * o; U, V = du * size, dv * size; t = f['texture']
                while t.startswith('#'): t = names.get(t[1:], 'x')
                x, y = lo, 16 - hi; uv = f.get('uv') or {'north': [16 - hi[0], 16 - hi[1], 16 - lo[0], 16 - lo[1]], 'south': [lo[0], 16 - hi[1], hi[0], 16 - lo[1]], 'west': [lo[2], 16 - hi[1], hi[2], 16 - lo[1]], 'east': [16 - hi[2], 16 - hi[1], 16 - lo[2], 16 - lo[1]], 'up': [lo[0], lo[2], hi[0], hi[2]], 'down': [lo[0], 16 - hi[2], hi[0], 16 - lo[2]]}[face]
                if 'rotation' in e:
                    q = e['rotation']; a = math.radians(q['angle']); k = 'xyz'.index(q['axis']); org = np.array(q['origin'], float); i, j = (k + 1) % 3, (k + 2) % 3
                    M = np.eye(3); M[i, i] = M[j, j] = math.cos(a); M[i, j], M[j, i] = -math.sin(a), math.sin(a); p, U, V, n = org + M @ (p - org), M @ U, M @ V, M @ n
                yield p + np.array(shift, float), U, V, n, texture(t), uv, f.get('rotation', 0)


def shoot(faces, w, h, yaw=30, pitch=25, zoom=1., center=(8, 8, 8), s=S, persp=0.):
    """Снимок граней: цвет, номер грани, глубина, нормаль. zoom - единиц экрана на точку модели"""
    W, H = int(w * s), int(h * s); a, b = math.radians(yaw), math.radians(pitch)
    R = np.array([[1, 0, 0], [0, math.cos(b), -math.sin(b)], [0, math.sin(b), math.cos(b)]]) @ np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
    col, idn, dep, nor = np.zeros((H, W, 4)), np.full((H, W), -1), np.full((H, W), -1e9), np.zeros((H, W, 3)); k = zoom * s
    for i, (p, U, V, n, tex, uv, rot) in enumerate(faces):
        n = R @ n
        if n[2] <= 1e-6 and not persp: continue
        P, u, v = R @ (p - np.array(center, float)), R @ U, R @ V
        corner = np.array([P, P + u, P + u + v, P + v]); f = 1 / (1 - corner[:, 2] * persp); X, Y = W / 2 + corner[:, 0] * k * f, H / 2 - corner[:, 1] * k * f
        x0, x1, y0, y1 = max(0, int(X.min())), min(W, int(X.max()) + 2), max(0, int(Y.min())), min(H, int(Y.max()) + 2)
        if x1 <= x0 or y1 <= y0: continue
        gy, gx = np.mgrid[y0:y1, x0:x1] + .5; sx, sy = (gx - W / 2) / k, -(gy - H / 2) / k
        # луч (sx, sy) через плоскость грани
        nn = np.cross(u, v); base = nn @ P; den = nn[2] - persp * (nn[0] * sx + nn[1] * sy)
        z = (base - nn[0] * sx - nn[1] * sy) / np.where(np.abs(den) < 1e-9, 1e-9, den); q = np.stack([sx * (1 - z * persp), sy * (1 - z * persp), z], -1) - P
        fu, fv = (q @ u) / (u @ u or 1), (q @ v) / (v @ v or 1); hit = (fu >= 0) & (fu <= 1) & (fv >= 0) & (fv <= 1) & (z > dep[y0:y1, x0:x1])
        for _ in range(rot // 90): fu, fv = fv, 1 - fu
        th, tw = tex.shape[:2]; c = tex[np.clip(((uv[1] + (uv[3] - uv[1]) * fv) / 16 * th).astype(int), 0, th - 1), np.clip(((uv[0] + (uv[2] - uv[0]) * fu) / 16 * tw).astype(int), 0, tw - 1)]
        hit &= c[..., 3] > .1
        for buf, val in ((col, c), (idn, i), (dep, z), (nor, n)): part = buf[y0:y1, x0:x1]; part[hit] = val[hit] if isinstance(val, np.ndarray) and val.shape[:2] == hit.shape else val
    return col, idn, dep, nor


def sketch(faces, w, h, color=LEAD, fine=.9, **k):
    """Чертёж карандашом: контур, рёбра, намёк на фактуру и косая штриховка в тени"""
    col, idn, dep, nor = shoot(faces, w, h, s=S * 2, **k); H, W = idn.shape; solid = idn >= 0; r = np.random.default_rng(5)
    lum = col[..., :3] @ np.array([.3, .59, .11]); light = np.clip(nor @ np.array([-.45, .72, .53]), 0, 1)
    def jump(a, lim): e = np.zeros((H, W), bool); d = np.abs(np.diff(a, axis=0)) > lim; e[:-1] |= d; e[1:] |= d; d = np.abs(np.diff(a, axis=1)) > lim; e[:, :-1] |= d; e[:, 1:] |= d; return e
    ring_ = jump(solid.astype(float), .5); depth = jump(np.where(solid, dep, -40), 1.1); fold = sum(jump(nor[..., i], .2) for i in range(3)) > 0; tex = jump(np.where(solid, lum, 0), .055) & solid
    grow = lambda e, q: np.clip(blur(e.astype(float), q) * 2.6, 0, 1)
    lit = lum * (.45 + .55 * light); lo, hi = np.quantile(lit[solid], [.03, .97]); tone = np.where(solid, .92 - .84 * np.clip((lit - lo) / max(hi - lo, .05), 0, 1), 0); y, x = np.mgrid[:H, :W].astype(float)
    wob = cloud(H, W, 60, 8, 2) * 5; h1 = np.abs(((x + y + wob) / 9) % 1 - .5) * 2; h2 = np.abs(((x - y * .8 + wob) / 10) % 1 - .5) * 2
    shade = step(h1, .5, .8) * step(tone, .5, .8) * .5 + step(h2, .55, .85) * step(tone, .74, .92) * .5 + step(tone, .35, .95) * .22
    a = np.maximum.reduce([grow(ring_, 1.5) * 1., grow(depth, 1.1) * .92, grow(fold, .9) * .8, grow(tex, .7) * .34 * fine, shade * solid])
    g = blur(r.random((H, W)), .9); g = (g - g.min()) / np.ptp(g); a *= .35 + .65 * step(g, .3, .58)
    out = Art(w, h); a = a.reshape(H // 2, 2, W // 2, 2).mean((1, 3)); out.over(color, np.clip(a * 1.12, 0, .95)[:out.h, :out.w]); return out


def spot(point, w, h, yaw=30, pitch=25, zoom=1., center=(8, 8, 8), **_):
    """Куда на картинке попадёт точка модели: для выносок"""
    a, b = math.radians(yaw), math.radians(pitch); R = np.array([[1, 0, 0], [0, math.cos(b), -math.sin(b)], [0, math.sin(b), math.cos(b)]]) @ np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
    p = R @ (np.array(point, float) - np.array(center, float)); return round(w / 2 + p[0] * zoom, 1), round(h / 2 - p[1] * zoom, 1)
