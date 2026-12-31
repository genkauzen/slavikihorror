#!/usr/bin/env python3
"""Рисунки на обороте записок: карандаш и мелки. tools/notes/draw.py -> textures/gui/draw/<номер>.png, лист 450x570 с прозрачностью."""
import math, os, random, struct, zlib
W, H = 450, 570
OUT = os.path.join(os.path.dirname(__file__), '../../src/main/resources/assets/slaviki_story/textures/gui/draw')
LEAD, RED, BLUE, BROWN, GREEN, BLACK, ORANGE = (58, 50, 44), (150, 44, 34), (52, 74, 122), (104, 68, 38), (62, 92, 52), (28, 24, 24), (176, 104, 34)

class Sheet:
    def __init__(self, seed):
        self.r = random.Random(seed)
        self.a = [0.0] * (W * H)
        self.c = [LEAD] * (W * H)
        g = random.Random(77)      # зерно бумаги: грифель цепляет бугры и пропускает ямки
        raw = [g.random() for _ in range(W * H)]
        self.grain = [(raw[i] * 2 + raw[i - 1] + raw[(i + 1) % (W * H)] + raw[i - W] + raw[(i + W) % (W * H)]) / 6 for i in range(W * H)]

    def dab(self, x, y, size, dark, color, wax):
        for py in range(max(0, int(y - size - 1)), min(H, int(y + size + 2))):
            for px in range(max(0, int(x - size - 1)), min(W, int(x + size + 2))):
                cover = min(1, max(0, size + .5 - math.hypot(px - x, py - y)))
                if cover <= 0: continue
                i = py * W + px
                tooth = min(1, max(0, (self.grain[i] - (.5 if wax else .38)) * (7 if wax else 5) + .55))
                add = cover * dark * tooth
                if add > .02:
                    if add > self.a[i] * .5: self.c[i] = color
                    self.a[i] = self.a[i] + (1 - self.a[i]) * add

    def line(self, pts, size=1.1, dark=.34, color=LEAD, wax=False, shake=1.0, loose=True):
        """Ломаная от руки: дрожит, нажим плавает, концы чуть не сходятся"""
        r = self.r; total = sum(math.dist(a, b) for a, b in zip(pts, pts[1:])) or 1
        p1, p2, p3 = r.random() * 9, r.random() * 9, r.random() * 9; run = 0
        for a, b in zip(pts, pts[1:]):
            long = math.dist(a, b); n = max(1, int(long / (size * .55 + .3)))
            for k in range(n + 1):
                t = k / n; s = run + long * t
                x = a[0] + (b[0] - a[0]) * t + shake * (math.sin(s / 23 + p1) * .9 + math.sin(s / 7.3 + p2) * .35)
                y = a[1] + (b[1] - a[1]) * t + shake * (math.sin(s / 19 + p3) * .9 + math.sin(s / 6.1 + p1) * .35)
                press = .78 + .22 * math.sin(s / 31 + p2)
                if loose: press *= min(1, .35 + s / 14, .35 + (total - s) / 14)
                self.dab(x, y, size * (.85 + .15 * press), dark * press, color, wax)
            run += long

    def twice(self, pts, **k):
        self.line(pts, **k)
        self.line([(x + self.r.uniform(-1.6, 1.6), y + self.r.uniform(-1.6, 1.6)) for x, y in pts], **k)

    def ring(self, x, y, rx, ry=None, turns=1.08, **k):
        ry = ry or rx; from_ = self.r.random() * 6.28; n = max(14, int((rx + ry) * .9 * turns))
        self.line([(x + math.cos(from_ + 6.283 * turns * i / n) * rx, y + math.sin(from_ + 6.283 * turns * i / n) * ry) for i in range(n + 1)], **k)

    def scrub(self, x, y, w, h, gap=5, angle=-.9, **k):
        """Штриховка зигзагом внутри прямоугольника"""
        d = math.tan(angle); pts = []; i = 0
        at = -abs(h / d) if d else 0
        while at < w:
            top, low = (at + abs(h / d), y), (at, y + h)
            seg = []
            for px, py in (top, low):
                px = min(max(px, 0), w); py2 = y + h - (px - at) * abs(d); seg.append((x + px, min(max(py2, y), y + h)))
            pts += seg if i % 2 else seg[::-1]; at += gap * self.r.uniform(.75, 1.3); i += 1
        if len(pts) > 1: self.line(pts, loose=False, **k)

    def save(self, name):
        raw = bytearray()
        for y in range(H):
            raw.append(0)
            for x in range(W):
                i = y * W + x; raw += bytes((*self.c[i], int(min(1, self.a[i]) * 235)))
        def part(kind, body): return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
        os.makedirs(OUT, exist_ok=True)
        open(os.path.join(OUT, name + '.png'), 'wb').write(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', W, H, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(bytes(raw), 9)) + part(b'IEND', b''))

def fir(s, x, y, h, **k):
    s.line([(x, y), (x + 2, y - h)], **k)
    for i in range(5):
        t = i / 5; w = h * .3 * (1 - t) + 4; yy = y - h * (.15 + t * .8)
        s.line([(x - w, yy + w * .45), (x + 1, yy - w * .35), (x + w, yy + w * .45)], **k)

def man(s, x, y, h, color, arms=.32, smile=True, **k):
    """Человек, как рисуют в шесть лет"""
    k = dict(color=color, wax=True, size=2.5, dark=.5, shake=1.6) | k
    head = h * .15; s.ring(x, y - h + head, head, **k)
    s.line([(x, y - h + head * 2), (x, y - h * .34)], **k)
    s.line([(x, y - h * .34), (x - h * .16, y)], **k); s.line([(x, y - h * .34), (x + h * .15, y)], **k)
    s.line([(x - h * arms, y - h * .5), (x, y - h * .62), (x + h * arms, y - h * .5)], **k)
    for dx in (-.4, .4): s.dab(x + head * dx, y - h + head * .85, 2.2, .9, BLACK, True)
    m = head * .5
    s.line([(x - m, y - h + head * (1.3 if smile else 1.45)), (x, y - h + head * (1.6 if smile else 1.35)), (x + m, y - h + head * (1.3 if smile else 1.45))], **(k | dict(size=1.6)))

def house():
    """4. Наш дом, мама, папа и папа в колодце. Который дома, тот выше."""
    s = Sheet(4); w = dict(wax=True, size=2.7, dark=.5, shake=2)
    s.twice([(40, 400), (40, 210), (232, 206), (236, 398), (38, 402)], color=BROWN, **w)
    s.twice([(24, 216), (134, 104), (252, 208)], color=RED, **w)
    s.scrub(66, 158, 140, 46, gap=13, color=RED, wax=True, size=2.4, dark=.32, shake=2)
    s.line([(182, 150), (182, 96), (206, 96), (206, 172)], color=BROWN, **w)
    for i in range(4): s.ring(200 + i * 13, 78 - i * 17, 9 + i * 3, 7 + i * 2, color=LEAD, wax=True, size=1.8, dark=.35)
    s.line([(62, 252), (62, 300), (110, 300), (110, 250), (60, 252)], color=BLUE, **w); s.line([(86, 252), (86, 300)], color=BLUE, **w); s.line([(62, 276), (110, 276)], color=BLUE, **w)
    s.scrub(64, 254, 44, 44, gap=8, color=ORANGE, wax=True, size=2.4, dark=.35)
    man(s, 98, 470, 104, RED); s.line([(98, 418), (76, 446), (120, 446), (98, 418)], color=RED, **w)
    man(s, 188, 474, 196, BLACK, arms=.3, smile=True)      # ростом под крышу
    # колодец: из-под крышки видно голову и руки
    s.twice([(318, 404), (322, 486), (424, 486), (428, 402)], color=BROWN, **w); s.ring(373, 402, 55, 15, color=BROWN, **w)
    for y in (428, 456): s.line([(320, y), (426, y + 2)], color=BROWN, **w)
    s.line([(330, 398), (330, 310), (416, 308), (418, 398)], color=BROWN, **w); s.twice([(312, 314), (372, 272), (434, 312)], color=BROWN, **w)
    s.ring(372, 376, 17, color=BLUE, **w); s.dab(366, 372, 2.4, .9, BLACK, True); s.dab(379, 372, 2.4, .9, BLACK, True); s.ring(372, 384, 4, 5, color=BLUE, wax=True, size=1.8, dark=.6)
    s.line([(352, 398), (344, 366)], color=BLUE, **w); s.line([(392, 398), (402, 364)], color=BLUE, **w)
    s.line([(8, 480), (120, 474), (300, 482), (442, 490)], color=GREEN, **w)
    s.scrub(10, 484, 430, 40, gap=17, angle=-1.2, color=GREEN, wax=True, size=2.4, dark=.3)
    s.ring(404, 62, 28, color=ORANGE, **w); [s.line([(404 + math.cos(a) * 36, 62 + math.sin(a) * 36), (404 + math.cos(a) * 54, 62 + math.sin(a) * 54)], color=ORANGE, **w) for a in (1.2, 1.9, 2.6, 3.3, 4.0)]
    s.save('4')

def lines():
    """13. Три линейки сошлись на замке"""
    s = Sheet(13); towers = [(74, 96), (386, 140), (92, 452)]; hub = (268, 330)
    for h in range(3):      # горизонтали
        for cx, cy, r in ((330, 470, 40), (170, 220, 34), (400, 300, 26)):
            n = 40; s.line([(cx + math.cos(i / n * 6.4) * (r + h * 20) * (1 + .13 * math.sin(i / n * 18.8 + cx)), cy + math.sin(i / n * 6.4) * (r + h * 17) * (1 + .11 * math.cos(i / n * 12.6 + cy))) for i in range(n + 1)], size=.7, dark=.2)
    s.twice([(0, 262), (60, 276), (130, 318), (150, 380), (210, 430), (226, 500), (212, 569)], size=1, dark=.24, color=BLUE)
    s.line([(14, 250), (70, 262), (142, 306), (163, 372), (222, 420), (240, 498), (228, 569)], size=1, dark=.24, color=BLUE)
    for x, y in ((196, 60), (222, 74), (180, 86), (246, 52), (30, 180), (52, 200), (24, 214), (410, 404), (432, 424), (396, 432), (330, 40), (300, 226), (322, 238)): fir(s, x, y, 24, size=.8, dark=.28)
    for i, (x, y) in enumerate(towers):
        s.twice([(x - 12, y + 26), (x - 7, y - 12), (x + 7, y - 12), (x + 12, y + 26)], size=1.2, dark=.4); s.twice([(x - 13, y - 12), (x - 13, y - 28), (x + 13, y - 28), (x + 13, y - 12), (x - 14, y - 12)], size=1.2, dark=.4)
        s.line([(x - 17, y - 28), (x, y - 42), (x + 17, y - 28)], size=1.2, dark=.4); s.line([(x - 10, y + 12), (x + 9, y - 2)], size=.9, dark=.3)
        dx, dy = hub[0] - x, hub[1] - y; far = math.hypot(dx, dy); over = 1 + 46 / far      # чуть дальше точки: линейку вели с запасом
        s.line([(x + dx / far * 34, y + dy / far * 34), (x + dx * over, y + dy * over)], size=1.3, dark=.5, color=RED, shake=.25)
        s.ring(x, y - 6, 34, 38, size=.8, dark=.28)
    x, y = hub
    s.twice([(x - 26, y + 18), (x - 26, y - 16), (x - 14, y - 16), (x - 14, y - 4), (x + 12, y - 4), (x + 12, y - 28), (x + 26, y - 28), (x + 26, y + 18), (x - 28, y + 18)], size=1.5, dark=.55, color=BLACK)
    s.line([(x + 9, y - 28), (x + 19, y - 48), (x + 29, y - 28)], size=1.5, dark=.55, color=BLACK)
    for _ in range(3): s.ring(x, y - 6, 48 + s.r.uniform(-3, 3), 46 + s.r.uniform(-3, 3), size=1.4, dark=.42, color=RED)
    s.save('13')

def crates():
    """14. Шесть ящиков, пять вычеркнуты"""
    s = Sheet(14)
    for i in range(6):
        x, y = 52 + i % 2 * 190, 62 + i // 2 * 162; w, h, d = 122, 74, 26; last = i == 5
        ink = dict(size=1.5 if last else 1.1, dark=.55 if last else .36, color=BLACK if last else LEAD)
        s.twice([(x, y + d), (x + w, y + d), (x + w, y + d + h), (x, y + d + h), (x, y + d)], **ink)
        s.twice([(x, y + d), (x + d, y), (x + w + d, y), (x + w, y + d)], **ink); s.twice([(x + w + d, y), (x + w + d, y + h), (x + w, y + d + h)], **ink)
        for k in (1, 2): s.line([(x, y + d + h * k / 3), (x + w, y + d + h * k / 3), (x + w + d, y + h * k / 3)], **(ink | dict(dark=.26)))
        for nx in (8, w - 8):
            for k in range(3): s.dab(x + nx, y + d + h * (k + .5) / 3, 1.7, .6, LEAD, False)
        s.scrub(x + w + 1, y + d + 2, d - 4, h - 18, gap=4, size=.8, dark=.26)
        if last:
            for _ in range(3): s.scrub(x + 3, y + d + 3, w - 6, h - 6, gap=5, angle=-s.r.uniform(.7, 1.2), size=1.3, dark=.42, color=BLACK)
            # земля просыпалась и лежит не так, как сыплется
            for _ in range(150): s.dab(x + s.r.gauss(w * .55, 46), y + d + h + 10 + abs(s.r.gauss(0, 9)), s.r.uniform(.7, 1.9), .6, BLACK, False)
            s.ring(x + 74, y + 56, 104, 80, turns=2.1, size=1.6, dark=.4, color=RED)
        else:
            s.twice([(x - 8, y + 4), (x + w + d + 6, y + d + h + 6)], size=1.6, dark=.42); s.twice([(x + w + d + 4, y + 2), (x - 6, y + d + h + 8)], size=1.6, dark=.42)
    s.save('14')

def table():
    """24. Стол на пятнадцать: кто где сидит, вид сверху"""
    s = Sheet(24); x0, x1, y0, y1 = 150, 300, 92, 486
    s.twice([(x0, y0), (x1, y0 + 2), (x1 - 2, y1), (x0 + 2, y1 + 2), (x0, y0 - 2)], size=1.4, dark=.45)
    for k in (1, 2, 3): s.line([(x0 + 150 * k / 4, y0 + 4), (x0 + 150 * k / 4, y1 - 3)], size=.8, dark=.2)
    seats = [(x0 - 38, y0 + 34 + i * 54, x0 + 26) for i in range(7)] + [(x1 + 38, y0 + 34 + i * 54, x1 - 26) for i in range(7)]
    for i, (x, y, p) in enumerate(seats):
        s.twice([(x - 14, y - 14), (x + 14, y - 14), (x + 14, y + 14), (x - 14, y + 14), (x - 14, y - 15)], size=1.1, dark=.4)
        back = x - 19 if x < 200 else x + 19; s.twice([(back, y - 15), (back, y + 15)], size=1.6, dark=.45)
        s.ring(p, y, 13, size=1, dark=.34); s.ring(p, y, 8, size=.7, dark=.22)
        for k in range(1 if i != 9 else 0): s.line([(x - 6, y + 1), (x - 1, y + 7), (x + 9, y - 8)], size=1.3, dark=.42)      # отмечен: пришёл
    x, y = seats[9][:2]; s.twice([(x - 9, y - 9), (x + 9, y + 9)], size=1.4, dark=.5); s.twice([(x + 9, y - 9), (x - 9, y + 9)], size=1.4, dark=.5)      # Дарья Ильинична
    x, y = 225, 528      # пятнадцатый, во главе. Выше остальных и с тарелкой
    s.twice([(x - 19, y - 17), (x + 19, y - 17), (x + 19, y + 17), (x - 19, y + 17), (x - 19, y - 18)], size=1.7, dark=.6, color=BLACK); s.twice([(x - 24, y + 24), (x + 24, y + 24)], size=2.2, dark=.6, color=BLACK)
    s.scrub(x - 17, y - 15, 34, 30, gap=4, size=1.1, dark=.4, color=BLACK); s.ring(x, 458, 15, size=1.5, dark=.55, color=BLACK); s.ring(x, 458, 9, size=1, dark=.4, color=BLACK)
    for _ in range(3): s.ring(x, y + 2, 42 + s.r.uniform(-3, 3), 37 + s.r.uniform(-2, 3), size=1.4, dark=.42, color=RED)
    for g in range(3):      # счёт палочками: три пятёрки
        for k in range(4): s.line([(40 + g * 44 + k * 8, 24), (38 + g * 44 + k * 8, 56)], size=1.2, dark=.45)
        s.line([(32 + g * 44, 50), (72 + g * 44, 28)], size=1.2, dark=.45)
    s.save('24')

def snowmen():
    """25. Снеговики смотрят туда, где он ходит"""
    s = Sheet(25); w = dict(wax=True, size=2.5, dark=.5, shake=1.8)
    s.line([(0, 420), (110, 410), (250, 424), (449, 408)], color=BLUE, **w)
    for x, y, h in ((330, 404, 190), (374, 410, 236), (430, 404, 206), (300, 402, 130)): fir(s, x, y, h, color=GREEN, **w)
    # он между ёлок: длинный, руки до колен
    k = dict(wax=True, size=3.4, dark=.62, color=BLACK, shake=1.2); x, y = 402, 440
    s.twice([(x, 210), (x - 2, 330)], **k); s.twice([(x - 2, 330), (x - 13, y)], **k); s.twice([(x - 2, 330), (x + 12, y)], **k); s.twice([(x, 226), (x - 20, 280), (x - 24, 372)], **k); s.twice([(x, 226), (x + 19, 282), (x + 22, 370)], **k)
    s.ring(x, 190, 13, 18, turns=3, **k); s.scrub(x - 9, 176, 18, 30, gap=4, wax=True, size=3, dark=.6, color=BLACK)
    for i, (x, y, z) in enumerate(((52, 470, 1), (136, 446, .8), (214, 482, 1.02), (96, 548, 1.12), (270, 546, 1.1))):
        s.ring(x, y - 22 * z, 27 * z, 24 * z, color=BLUE, **w); s.ring(x + 1, y - 60 * z, 19 * z, 17 * z, color=BLUE, **w); s.ring(x + 2, y - 90 * z, 14 * z, 13 * z, color=BLUE, **w)
        s.twice([(x + 13 * z, y - 90 * z), (x + 33 * z, y - 96 * z)], color=ORANGE, **w)      # нос показывает, куда смотрит
        for e in (4, 11): s.dab(x + e * z, y - 95 * z, 2.1, .95, BLACK, True)
        s.line([(x - 16 * z, y - 62 * z), (x - 40 * z, y - 78 * z)], color=BROWN, **w); s.line([(x + 18 * z, y - 62 * z), (x + 40 * z, y - 76 * z)], color=BROWN, **w)
    # своё окно, в нём кто-то спит
    s.twice([(34, 330), (34, 196), (186, 192), (190, 328), (32, 332)], color=BROWN, **w); s.twice([(18, 204), (108, 120), (206, 198)], color=RED, **w)
    s.line([(78, 236), (78, 296), (148, 296), (148, 234), (76, 236)], color=BLUE, **w); s.scrub(80, 238, 66, 56, gap=9, color=ORANGE, wax=True, size=2.4, dark=.33); s.ring(104, 278, 9, color=BLACK, **w); s.line([(116, 284), (146, 284)], color=BLACK, **w)
    for _ in range(46): s.dab(s.r.uniform(6, 444), s.r.uniform(10, 400), 2.6, .5, BLUE, True)
    s.save('25')

def person(s, x, y, h, color=LEAD, dark=.42, lean=0, size=1.3):
    """Взрослый набросок: пальто, плечи, без лица"""
    k = dict(color=color, dark=dark, size=size); top = y - h; x2 = x + lean
    s.ring(x2, top + h * .08, h * .055, h * .075, turns=1.6, **k)
    s.twice([(x2 - h * .03, top + h * .16), (x2 - h * .12, top + h * .21), (x - h * .14, y - h * .33), (x + h * .14, y - h * .33), (x2 + h * .12, top + h * .21), (x2 + h * .03, top + h * .16)], **k)
    s.line([(x2 - h * .11, top + h * .23), (x - h * .17, y - h * .44)], **k); s.line([(x2 + h * .11, top + h * .23), (x + h * .17, y - h * .44)], **k)
    for d in (-1, 1): s.line([(x + d * h * .06, y - h * .33), (x + d * h * .07, y), (x + d * h * .12, y + 2)], **k)

def shade(s, x, y, h):
    """Он: та же фигура, но заштрихована дочерна и выше прочих"""
    person(s, x, y, h, color=BLACK, dark=.6, size=1.6)
    for a in (-.9, -1.2): s.scrub(x - h * .12, y - h * .79, h * .24, h * .46, gap=4, angle=a, size=1.4, dark=.45, color=BLACK)
    s.ring(x, y - h * .92, h * .03, h * .045, turns=4, size=1.8, dark=.6, color=BLACK)

def hatch():
    """27. Вышка в разрезе: люк закрыт, он стоит под ним"""
    s = Sheet(27); k = dict(size=1.3, dark=.42)
    s.twice([(96, 226), (96, 96), (354, 96), (354, 226)], **k); s.twice([(70, 100), (225, 34), (380, 100)], **k)
    s.twice([(48, 228), (188, 228)], **(k | dict(size=1.8))); s.twice([(262, 228), (402, 228)], **(k | dict(size=1.8))); s.line([(48, 240), (188, 240)], **k); s.line([(262, 240), (402, 240)], **k)
    for x in (50, 400): s.line([(x, 226), (x, 184)], **k)
    s.line([(50, 186), (94, 186)], **k); s.line([(356, 186), (400, 186)], **k)
    s.twice([(126, 122), (126, 168), (176, 168), (176, 122), (125, 122)], **k); s.line([(151, 122), (151, 168)], **k)
    for _ in range(3): s.twice([(190, 230), (260, 230)], size=2.2, dark=.55, color=RED)      # крышка
    s.ring(225, 224, 6, size=1.2, dark=.5, color=RED); s.ring(225, 232, 62, 30, turns=2.1, size=1.4, dark=.42, color=RED)
    person(s, 306, 226, 92)
    s.twice([(92, 242), (62, 552)], **k); s.twice([(358, 242), (388, 552)], **k)
    for a, b in ((330, 440), (440, 330)): s.line([(82, a), (370, b)], size=.9, dark=.26)
    for i in range(11): s.twice([(190 - i * 1.5, 262 + i * 27), (260 + i * 1.5, 262 + i * 27)], size=1.1, dark=.36)
    s.line([(188, 244), (172, 552)], **k); s.line([(262, 244), (278, 552)], **k)
    shade(s, 225, 446, 172)
    for y in (478, 512): s.twice([(316, y), (316, y + 26)], size=1.6, dark=.5, color=RED); s.line([(306, y + 16), (316, y + 28), (326, y + 16)], size=1.6, dark=.5, color=RED)
    s.line([(10, 554), (150, 548), (300, 556), (442, 550)], **k)
    s.save('27')

def between():
    """28. Просека сверху вниз: Дорохов ушёл, я стою, а посередине он"""
    s = Sheet(28); k = dict(size=1.1, dark=.32)
    s.line([(40, 566), (150, 300), (196, 96)], **k); s.line([(424, 566), (304, 300), (246, 96)], **k)
    for x, y, h in ((30, 330, 150), (76, 262, 128), (112, 208, 104), (146, 158, 78), (170, 118, 54), (420, 336, 156), (374, 258, 128), (336, 200, 100), (298, 150, 74), (270, 112, 50), (18, 470, 170), (436, 480, 176)): fir(s, x, y, h, size=1, dark=.34)
    person(s, 220, 128, 40, size=1); s.ring(220, 108, 26, 30, size=1.1, dark=.4)
    person(s, 226, 552, 172)
    shade(s, 232, 306, 128)
    for _ in range(2): s.ring(232, 244, 62, 82, turns=1.1, size=1.5, dark=.45, color=RED)
    s.twice([(262, 164), (264, 146), (252, 124)], size=1.4, dark=.45, color=RED); s.line([(266, 128), (250, 121), (249, 138)], size=1.4, dark=.45, color=RED)
    for _ in range(90): s.dab(s.r.uniform(6, 444), s.r.uniform(6, 560), 1.3, .4, LEAD, False)
    s.save('28')

def fire():
    """31. Нас двое, а у огня трое"""
    s = Sheet(31); k = dict(size=1.3, dark=.42)
    for x, y, h in ((36, 214, 176), (92, 200, 140), (150, 194, 104), (300, 194, 110), (360, 200, 150), (420, 214, 186)): fir(s, x, y, h, size=1, dark=.3)
    s.line([(4, 226), (150, 214), (300, 216), (446, 226)], **k)
    for a, b in (((186, 408), (268, 384)), ((184, 384), (270, 410)), ((206, 418), (246, 376))): s.twice([a, b], size=2.2, dark=.5, color=BROWN)
    for w, h in ((34, 96), (22, 68), (11, 40)): s.twice([(227 - w, 384), (227 - w * .8, 384 - h * .4), (227 - w * .2, 384 - h * .62), (227, 384 - h), (227 + w * .4, 384 - h * .55), (227 + w * .9, 384 - h * .42), (227 + w, 384)], size=1.6, dark=.5, color=ORANGE)
    person(s, 86, 424, 150, lean=10); person(s, 368, 424, 150, lean=-10)
    s.line([(98, 330), (150, 352)], **k); s.line([(356, 330), (304, 352)], **k)
    shade(s, 226, 290, 168)      # за огнём, руки к теплу
    s.twice([(206, 170), (176, 236), (188, 296)], size=1.8, dark=.6, color=BLACK); s.twice([(246, 170), (278, 236), (266, 296)], size=1.8, dark=.6, color=BLACK)
    for x, n in ((86, 1), (362, 2)):      # сосчитали: первый, второй, а этот лишний
        for j in range(n): s.twice([(x + j * 14, 474), (x - 3 + j * 14, 512)], size=1.7, dark=.5)
    for _ in range(2): s.twice([(200, 474), (252, 516)], size=1.7, dark=.5, color=RED); s.twice([(252, 474), (200, 516)], size=1.7, dark=.5, color=RED)
    for _ in range(80): s.dab(s.r.uniform(6, 444), s.r.uniform(6, 560), 1.4, .4, LEAD, False)
    s.save('31')

if __name__ == '__main__':
    for each in (house, lines, crates, table, snowmen, hatch, between, fire): each()
