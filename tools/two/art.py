#!/usr/bin/env python3
"""Временные рисунки второй главы: чернила и размывка на старой бумаге. Имена и размеры постоянные, художник меняет файлы на месте.
Запуск: build/venv/bin/python tools/two/art.py [land.bin]   land.bin - сетка 744x744 (высота, лес, река, озеро), нужна только карте."""
import math, pathlib, random, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

GUI = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slaviki_two/textures/gui'
INK, WASH = (42, 32, 26), (96, 84, 70)
S = 2


def noise(w, h, cell, seed):
    r = np.random.default_rng(seed)
    small = (r.random((max(2, h // cell + 2), max(2, w // cell + 2))) * 255).astype('uint8')
    return np.asarray(Image.fromarray(small).resize((w, h), Image.BICUBIC)).astype('f4') / 255


def paper(w, h, seed=1, tone=(222, 206, 166)):
    n = noise(w, h, 90, seed) * .5 + noise(w, h, 22, seed + 1) * .3 + noise(w, h, 3, seed + 2) * .2
    a = np.array(tone, 'f4')[None, None] * (.9 + .16 * n[..., None])
    y, x = np.mgrid[0:h, 0:w]
    edge = np.minimum(np.minimum(x, w - x), np.minimum(y, h - y)) / min(w, h)
    a *= (1 - .22 * np.exp(-edge * 16))[..., None]
    return Image.fromarray(a.clip(0, 255).astype('uint8'), 'RGB')


class Art:
    def __init__(self, w, h, seed, tone=(222, 206, 166)):
        self.w, self.h, self.r = w, h, random.Random(seed)
        self.im = paper(w * S, h * S, seed, tone)

    def wash(self, pts, color, alpha=.5, blur=3, opaque=False):
        """Акварельное пятно: неровный край и разводы"""
        m = Image.new('L', self.im.size, 0)
        ImageDraw.Draw(m).polygon([(x * S + self.r.uniform(-2, 2), y * S + self.r.uniform(-2, 2)) for x, y in pts], fill=255)
        m = np.asarray(m.filter(ImageFilter.GaussianBlur(blur))).astype('f4') / 255
        rim = np.abs(m - .5) < .22
        n = noise(self.w * S, self.h * S, 150, self.r.randrange(9999)) * .6 + noise(self.w * S, self.h * S, 46, self.r.randrange(9999)) * .4
        a = (m * alpha * (.86 + .28 * n) + rim * .08 * (m > .1))[..., None].clip(0, 1)
        base = np.asarray(self.im).astype('f4')
        self.im = Image.fromarray((base * (1 - a) + (base * .15 + np.array(color, 'f4') * .85 if opaque else base * np.array(color, 'f4') / 255) * a).clip(0, 255).astype('uint8'))

    def glow(self, x, y, rad, color, alpha=.8):
        yy, xx = np.mgrid[0:self.h * S, 0:self.w * S]
        a = (np.exp(-((xx - x * S) ** 2 + (yy - y * S) ** 2) / (rad * S) ** 2) * alpha)[..., None]
        base = np.asarray(self.im).astype('f4')
        self.im = Image.fromarray((base * (1 - a) + np.array(color, 'f4') * a).clip(0, 255).astype('uint8'))

    def line(self, pts, w=1.6, color=INK, wob=.7):
        d = ImageDraw.Draw(self.im)
        for (x1, y1), (x2, y2) in zip(pts, pts[1:]):
            n = max(2, int(math.hypot(x2 - x1, y2 - y1) / 5))
            px, py = x1, y1
            for i in range(1, n + 1):
                k = i / n
                x, y = x1 + (x2 - x1) * k, y1 + (y2 - y1) * k
                if i < n: x += self.r.uniform(-wob, wob); y += self.r.uniform(-wob, wob)
                d.line([px * S, py * S, x * S, y * S], fill=color, width=max(1, round(w * S * self.r.uniform(.6, 1.1))))
                px, py = x, y

    def box(self, x, y, w, h, t=1.6, color=INK): self.line([(x, y), (x + w, y), (x + w, y + h), (x, y + h), (x, y)], t, color)

    def fill(self, pts, color): ImageDraw.Draw(self.im).polygon([(x * S, y * S) for x, y in pts], fill=color)

    def hatch(self, x, y, w, h, gap=5, t=.8, lean=.6):
        k = -h * lean
        while k < w:
            a, b = max(0, k), min(w, k + h * lean)
            if b > a: self.line([(x + a, y + (a - k) / lean), (x + b, y + (b - k) / lean)], t, WASH, .4)
            k += gap * self.r.uniform(.8, 1.25)

    def oval(self, x, y, rx, ry, t=1.6, color=INK, a0=0, a1=360):
        self.line([(x + rx * math.cos(math.radians(a)), y + ry * math.sin(math.radians(a))) for a in np.linspace(a0, a1, 30)], t, color, .35)

    def snow(self, n=160):
        d = ImageDraw.Draw(self.im)
        for _ in range(n):
            x, y, r = self.r.uniform(0, self.w * S), self.r.uniform(0, self.h * S), self.r.uniform(.8, 2.6)
            d.ellipse([x - r, y - r, x + r, y + r], fill=(240, 232, 212))

    def fir(self, x, y, h):
        for i in range(5):
            k = (i + 1) / 5
            self.line([(x - h * .24 * k, y - h * (1 - k * .9)), (x, y - h * (1 - k * .9) - h * .16), (x + h * .24 * k, y - h * (1 - k * .9))], 1.3)
        self.line([(x, y - h), (x, y)], 1.4)

    def man(self, x, y, h, color=INK):
        """Фигура в тулупе: ноги, колокол полы, сползшая шапка"""
        self.fill([(x - h * .17, y - h * .2), (x - h * .13, y - h * .76), (x + h * .13, y - h * .76), (x + h * .17, y - h * .2)], color)
        for s in (-1, 1): self.fill([(x + s * h * .03, y - h * .22), (x + s * h * .11, y - h * .22), (x + s * h * .1, y), (x + s * h * .02, y)], color)
        self.fill([(x - h * .08, y - h * .74), (x - h * .085, y - h * .96), (x + h * .07, y - h * .99), (x + h * .08, y - h * .74)], color)
        for s in (-1, 1): self.fill([(x + s * h * .12, y - h * .74), (x + s * h * .2, y - h * .36), (x + s * h * .14, y - h * .35), (x + s * h * .08, y - h * .7)], color)

    def steps(self, pts, bare=False):
        for i, (x, y, k) in enumerate(pts):
            dx = 4 * k * (1 if i % 2 else -1)
            if bare:
                for t in range(4): self.line([(x + dx + (t - 1.5) * 2 * k, y - 5 * k), (x + dx + (t - 1.5) * 1.2 * k, y)], 1.1 * k)
            else: self.oval(x + dx, y, 2.4 * k, 4 * k, 1.5 * k)

    def save(self, name):
        f = GUI / (name + '.png')
        f.parent.mkdir(parents=True, exist_ok=True)
        self.im.resize((self.w, self.h), Image.LANCZOS).save(f, optimize=True)
        (f.parent / (f.name + '.mcmeta')).write_text('{"texture": {"blur": true, "clamp": true}}\n')


def buran():
    a = Art(512, 384, 11)
    a.wash([(0, 0), (512, 0), (512, 300), (0, 300)], (120, 128, 138), .55)
    a.box(56, 60, 400, 214, 2.4); a.hatch(56, 60, 400, 34, 7)
    a.line([(36, 62), (256, 22), (476, 62)], 2.6)
    a.wash([(150, 110), (362, 110), (362, 274), (150, 274)], (40, 38, 40), .95, 2)
    a.box(150, 110, 212, 164, 2)
    for x in (76, 384): a.box(x, 130, 52, 46); a.line([(x + 26, 130), (x + 26, 176)]); a.hatch(x, 130, 52, 46, 6)
    a.wash([(0, 272), (512, 268), (512, 384), (0, 384)], (236, 236, 232), .4)
    # снегоход
    a.wash([(196, 226), (214, 196), (262, 190), (306, 212), (318, 232), (300, 250), (204, 250)], (168, 62, 46), .95, 1, True)
    a.line([(196, 226), (214, 196), (262, 190), (306, 212), (318, 232), (300, 250), (204, 250), (196, 226)], 2.4)
    a.line([(266, 190), (278, 166), (262, 160)], 2.4); a.line([(270, 262), (330, 262), (346, 248)], 3)
    a.box(190, 250, 82, 16, 2.2); a.hatch(190, 250, 82, 16, 7, 1, .3); a.oval(306, 224, 6, 6, 2)
    a.line([(222, 196), (256, 192)], 4)
    a.steps([(330 + i * 12, 286 + i * 9, 1 + i * .09) for i in range(8)])
    a.steps([(300 - i * 20, 288 + i * 9, 1 + i * .12) for i in range(8)], True)
    a.man(430, 272, 66, (58, 50, 46)); a.snow(); a.save('case/buran')


def dish(a, x, y, k):
    a.line([(x - 26 * k, y), (x - 8 * k, y - 60 * k), (x + 8 * k, y - 60 * k), (x + 26 * k, y)], 2.2); a.line([(x - 20 * k, y - 20 * k), (x + 14 * k, y - 42 * k)], 1.3); a.line([(x + 20 * k, y - 20 * k), (x - 14 * k, y - 42 * k)], 1.3)
    a.wash([(x - 66 * k, y - 118 * k), (x + 50 * k, y - 138 * k), (x + 40 * k, y - 84 * k), (x, y - 58 * k), (x - 44 * k, y - 70 * k)], (150, 150, 146), .7)
    a.line([(x - 66 * k, y - 118 * k), (x - 44 * k, y - 72 * k), (x, y - 58 * k), (x + 38 * k, y - 84 * k), (x + 50 * k, y - 138 * k)], 2.4); a.line([(x - 66 * k, y - 118 * k), (x + 50 * k, y - 138 * k)], 1.6)
    for d in (-30, 0, 24): a.line([(x + d * k, y - 64 * k), (x - 8 * k, y - 168 * k)], 1.1)
    a.oval(x - 8 * k, y - 170 * k, 4 * k, 4 * k, 2)


def bearing():
    a = Art(512, 384, 12)
    a.wash([(0, 0), (512, 0), (512, 250), (0, 280)], (70, 82, 110), .75)
    for _ in range(46): x, y = a.r.uniform(0, 512), a.r.uniform(0, 170); a.glow(x, y, 1.6, (240, 232, 204), .9)
    a.line([(0, 286), (120, 268), (300, 274), (512, 252)], 2)
    dish(a, 150, 276, 1); dish(a, 378, 266, .8)
    a.line([(0, 190), (512, 366)], 1.4, (52, 74, 120), .2); a.line([(512, 176), (60, 384)], 1.4, (52, 74, 120), .2); a.line([(286, 0), (262, 384)], 1.6, (150, 44, 30), .2)
    a.man(262, 356, 52); a.snow(90); a.save('case/bearing')


def truck(a, x, y, k, fade):
    c = tuple(int(i + (190 - i) * fade) for i in INK); w = 2.4 * k
    a.box(x, y - 70 * k, 92 * k, 52 * k, w, c); a.box(x - 40 * k, y - 54 * k, 40 * k, 36 * k, w, c); a.box(x - 34 * k, y - 50 * k, 20 * k, 14 * k, w * .7, c)
    for d in (-24, 22, 70): a.oval(x + d * k, y - 10 * k, 11 * k, 11 * k, w, c)
    a.line([(x, y - 70 * k), (x + 46 * k, y - 84 * k), (x + 92 * k, y - 70 * k)], w, c)


def convoy():
    a = Art(512, 384, 13, (214, 208, 190))
    for i in range(5): truck(a, 400 - i * 62 + i * i * 2, 190 + i * 32, .55 + i * .19, .86 - i * .17)
    a.wash([(0, 0), (512, 0), (512, 190), (0, 150)], (236, 236, 232), .3)
    a.glow(74, 246, 74, (232, 84, 52), .55); a.glow(74, 246, 20, (255, 214, 160), .9)
    a.man(96, 332, 100); a.line([(84, 268), (74, 248)], 3)
    a.glow(478, 120, 26, (222, 70, 48), .55); a.glow(478, 120, 7, (255, 210, 160), .8)
    a.line([(0, 344), (250, 356), (512, 380)], 1.6); a.snow(260); a.save('case/convoy')


def house(a, x, y, w, h, lit):
    a.line([(x - 6, y - h), (x + w / 2, y - h * 1.7), (x + w + 6, y - h)], 2.2); a.box(x, y - h, w, h, 1.8)
    for d in (.16, .58):
        q = [(x + w * d, y - h * .74), (x + w * (d + .26), y - h * .74), (x + w * (d + .26), y - h * .3), (x + w * d, y - h * .3)]
        if lit: a.glow(x + w * (d + .13), y - h * .52, w * .3, (246, 190, 96), .75); a.fill(q, (250, 214, 130))
        else: a.fill(q, (62, 62, 70))
        a.line(q + q[:1], 1.3)


def heat():
    a = Art(512, 384, 14)
    a.wash([(0, 0), (512, 0), (512, 290), (0, 290)], (44, 54, 84), .92)
    a.wash([(0, 284), (512, 276), (512, 384), (0, 384)], (150, 166, 190), .5)
    for x, y, w, h, lit in ((20, 292, 54, 34, 1), (92, 286, 48, 30, 1), (372, 288, 50, 32, 1), (440, 296, 56, 36, 0), (30, 356, 74, 46, 1), (416, 366, 78, 48, 0)):
        house(a, x, y, w, h, lit); a.line([(x + w * .8, y - h * 1.5), (x + w * .8, y - h * 1.9)], 3)
        if lit: a.line([(x + w * .8 + math.sin(i * .8) * 5, y - h * 1.9 - i * 8) for i in range(9)], 1.6, (168, 168, 172))
    a.wash([(168, 200), (338, 200), (338, 348), (168, 348)], (128, 66, 50), .95, 1, True); a.box(168, 200, 170, 148, 2.6); a.hatch(168, 200, 170, 26, 6)
    a.box(292, 46, 30, 154, 2.4); [a.line([(292, y), (322, y)], 4, (200, 186, 160)) for y in (60, 76, 92)]
    a.line([(307 + math.sin(i * .5) * i * 1.2, 44 - i * 4) for i in range(12)], 7, (150, 150, 158))
    a.glow(226, 300, 60, (252, 176, 74), .8); a.fill([(204, 268), (248, 268), (248, 348), (204, 348)], (252, 208, 118)); a.man(226, 348, 62)
    a.man(372, 372, 92, (24, 22, 26)); a.snow(150); a.save('case/heat')


def roll():
    a = Art(512, 384, 15); a.wash([(0, 0), (512, 0), (512, 240), (0, 240)], (88, 96, 100), .7)
    for i in range(6):
        x, y, k = 60 + i * 66, 330 - i * 20, 1.2 - i * .13
        a.box(x, y - 34 * k, 74 * k, 22 * k, 2); a.line([(x, y - 62 * k), (x, y)], 3); a.line([(x + 74 * k, y - 50 * k), (x + 74 * k, y)], 3)
        if i == 3: a.wash([(x + 6, y - 50 * k), (x + 60 * k, y - 54 * k), (x + 70 * k, y - 34 * k), (x + 2, y - 34 * k)], (50, 46, 46), .95, 1)
    a.line([(400, 30), (470, 10), (470, 80), (400, 60), (400, 30)], 3); a.oval(470, 45, 9, 35, 2.4); [a.oval(470, 45, 30 + i * 18, 40 + i * 18, 1.1, WASH, -50, 50) for i in range(2)]
    a.save('case/roll')


def train():
    a = Art(512, 384, 16); a.wash([(0, 0), (512, 0), (512, 260), (0, 260)], (74, 78, 92), .8)
    a.glow(200, 196, 110, (246, 220, 160), .55); a.box(140, 110, 120, 170, 3); a.box(160, 128, 34, 34); a.box(206, 128, 34, 34); a.hatch(140, 180, 120, 90, 7)
    for x in (172, 228): a.oval(x, 200, 12, 12, 2.6); a.glow(x, 200, 20, (255, 240, 196), .95)
    for s in (-1, 1): a.line([(200 + s * 40, 280), (200 + s * 200, 384)], 3)
    for i in range(6): a.line([(150 - i * 24, 290 + i * 17), (250 + i * 24, 290 + i * 17)], 2.4)
    a.line([(400, 100), (400, 320)], 4); a.oval(400, 80, 36, 36, 3); a.line([(400, 80), (400, 54)], 2.6); a.line([(400, 80), (396, 56)], 2); a.man(352, 330, 78); a.snow(140); a.save('case/train')


def census():
    a = Art(512, 384, 17); a.wash([(0, 0), (512, 0), (512, 320), (0, 320)], (60, 66, 84), .85)
    for x, w, n in ((24, 190, 5), (236, 120, 7), (376, 116, 5)):
        h = n * 42; a.wash([(x, 340 - h), (x + w, 340 - h), (x + w, 340), (x, 340)], (130, 128, 124), .6, 1); a.box(x, 340 - h, w, h, 2.4)
        for i in range(n):
            for j in range(w // 30):
                wx, wy = x + 8 + j * 30, 340 - h + 10 + i * 42; lit = a.r.random() < .14
                if lit: a.glow(wx + 8, wy + 10, 16, (248, 196, 104), .7)
                a.fill([(wx, wy), (wx + 16, wy), (wx + 16, wy + 20), (wx, wy + 20)], (252, 214, 130) if lit else (48, 48, 58)); a.line([(wx + 8, wy), (wx + 8, wy + 20)], .8)
    a.man(296, 372, 54); a.snow(150); a.save('case/census')


def voice():
    a = Art(512, 384, 18); a.wash([(0, 250), (512, 240), (512, 384), (0, 384)], (110, 84, 62), .7)
    a.oval(256, 120, 52, 66, 3); a.hatch(212, 66, 88, 108, 8); a.line([(206, 110), (306, 110)], 3); a.line([(256, 186), (256, 290)], 5); a.line([(200, 292), (312, 292)], 5)
    for i in range(1, 5): a.oval(256, 120, 52 + i * 34, 66 + i * 30, 1.2, (150, 52, 38) if i == 3 else WASH, -34, 34); a.oval(256, 120, 52 + i * 34, 66 + i * 30, 1.2, WASH, 146, 214)
    for x in (80, 380): a.box(x, 300, 60, 40, 2.4); a.oval(x + 18, 320, 10, 10); a.oval(x + 42, 320, 10, 10)
    a.save('case/voice')


def midnight():
    a = Art(512, 384, 19); a.wash([(0, 0), (512, 0), (512, 300), (0, 300)], (38, 44, 70), .92); a.glow(256, 200, 150, (246, 186, 96), .42)
    for i in range(7):
        k = (i + 1) / 7; a.line([(256 - 92 * k, 60 + 220 * k), (256, 40 + 190 * k), (256 + 92 * k, 60 + 220 * k)], 2.6)
        for s in np.linspace(-.85, .85, 3 + i): a.glow(256 + 92 * k * s, 56 + 214 * k, 7, a.r.choice([(250, 90, 60), (255, 220, 120), (140, 200, 240)]), .95)
    a.glow(256, 40, 16, (255, 236, 170), 1); a.line([(256, 40), (256, 318)], 3)
    for i in range(9): a.man(58 + i * 49 + (20 if i > 4 else 0), 352 + (i % 2) * 8, 62)
    a.snow(200); a.save('case/midnight')


def side(n):
    a = Art(512, 384, 30 + n); a.wash([(0, 0), (512, 0), (512, 260), (0, 270)], ((120, 130, 146), (70, 80, 108), (150, 128, 104))[n], .6)
    a.line([(0, 270), (170, 244), (340, 262), (512, 240)], 2)
    for i in range(9): a.fir(a.r.uniform(10, 500), a.r.uniform(250, 300), a.r.uniform(50, 120))
    if n == 0: house(a, 200, 330, 110, 64, 1)
    elif n == 1: a.line([(256, 380), (256, 210)], 6); [a.line([(200, 220 + i * 26), (320, 220 + i * 26), (338, 232 + i * 26), (320, 244 + i * 26), (200, 244 + i * 26), (200, 220 + i * 26)], 2.2) for i in range(2)]
    else: a.steps([(140 + i * 26, 370 - i * 13, 1.5 - i * .1) for i in range(10)]); a.man(420, 262, 40)
    a.snow(); a.save(f'case/side_{n}')


def faces():
    for i, (name, hat, tone) in enumerate((('vera', 'scarf', (120, 96, 96)), ('semyon', 'ushanka', (110, 98, 74)), ('kolya', 'phones', (92, 104, 124)), ('tikhon', 'cap', (88, 92, 84)))):
        a = Art(128, 160, 50 + i, (226, 214, 184)); a.wash([(6, 6), (122, 6), (122, 154), (6, 154)], tone, .4)
        a.wash([(18, 154), (30, 118), (98, 118), (110, 154)], tone, .9, 1); a.line([(18, 154), (30, 118), (52, 110), (76, 110), (98, 118), (110, 154)], 1.8)
        a.wash([(40, 60), (88, 60), (86, 94), (64, 110), (42, 94)], (232, 206, 180), .9, 2, True); a.line([(40, 60), (42, 92), (64, 110), (86, 92), (88, 60)], 1.6)
        for x in (53, 75): a.line([(x - 6, 73), (x + 6, 73)], 1.8); a.oval(x, 77, 2, 2, 1.8)
        a.line([(64, 78), (62, 90), (66, 91)], 1.2); a.line([(56, 99), (72, 99)], 1.4)
        if hat == 'scarf': a.wash([(30, 112), (30, 40), (64, 24), (98, 40), (98, 112), (84, 60), (44, 60)], (150, 70, 62), .9, 1); a.line([(34, 112), (32, 44), (64, 26), (96, 44), (94, 112)], 2); a.line([(42, 62), (64, 48), (86, 62)], 1.6)
        if hat == 'ushanka': a.wash([(30, 62), (32, 28), (96, 28), (98, 62)], (84, 66, 48), 1, 1); a.line([(30, 64), (32, 28), (96, 28), (98, 64), (30, 64)], 2); [a.line([(x, 62), (x - 3, 96), (x + 9, 98), (x + 10, 62)], 1.8) for x in (30, 88)]; a.hatch(44, 98, 40, 12, 3)
        if hat == 'phones': a.line([(36, 74), (38, 40), (64, 26), (90, 40), (92, 74)], 2.4); [a.oval(x, 78, 7, 11, 3) for x in (36, 92)]; a.line([(44, 56), (52, 40), (62, 54), (72, 38), (84, 56)], 2)
        if hat == 'cap': a.wash([(34, 58), (30, 38), (64, 24), (98, 38), (94, 58)], (54, 60, 66), 1, 1); a.line([(34, 58), (30, 38), (64, 24), (98, 38), (94, 58), (34, 58)], 2); a.line([(36, 62), (92, 62)], 3.4); a.line([(50, 96), (64, 92), (78, 96)], 3)
        a.save('face/' + name)


def papers():
    w, h = 190, 232
    def start(seed, tone): return Art(w, h, seed, tone)
    a = start(70, (226, 212, 174)); [a.line([(14, y), (178, y)], .5, (150, 158, 176), .1) for y in range(34, 222, 11)]; a.line([(27, 6), (27, 226)], .8, (186, 96, 84), .1); [a.oval(9, y, 2.4, 2.4, 1) for y in (40, 116, 192)]; a.save('paper/diary')
    a = start(71, (212, 216, 194)); a.box(8, 8, 174, 216, 1.2); a.line([(8, 38), (182, 38)], 1); [a.line([(x, 8), (x, 38)], .8) for x in (66, 124)]; a.hatch(70, 12, 50, 22, 4, .5); [a.line([(14, y), (176, y)], .4, (140, 146, 130), .1) for y in range(54, 212, 11)]; a.oval(150, 198, 17, 17, 1.2, (70, 84, 140)); a.oval(150, 198, 12, 12, .8, (70, 84, 140)); a.save('paper/waybill')
    a = start(72, (230, 224, 206)); a.box(10, 10, 170, 212, 1.4); a.wash([(10, 10), (180, 10), (180, 34), (10, 34)], (196, 92, 70), .8, 1); [a.oval(x, 22, 8, 8, 1.6) for x in (64, 126)]; a.line([(72, 22), (118, 22)], 1); [a.line([(22, y), (168, y)], .4, (150, 150, 160), .1) for y in range(50, 204, 11)]; a.save('paper/tape')
    a = start(73, (204, 210, 186)); [a.line([(8, y), (182, y)], .5, (128, 148, 124), .1) for y in range(26, 226, 11)]; [a.line([(x, 8), (x, 226)], .7, (168, 92, 78), .1) for x in (26, 176)]; a.wash([(120, 196), (168, 190), (174, 224), (126, 226)], (120, 92, 60), .25); a.oval(146, 208, 19, 17, 1.4, (150, 120, 84)); a.save('paper/ledger')
    a = start(74, (226, 222, 208)); a.line([(14, 28), (176, 28)], 1.4); a.line([(14, 31), (176, 31)], .5); [a.line([(14, y), (176, y)], .35, (170, 166, 154), .05) for y in range(50, 220, 9)]; [a.oval(6, y, 1.6, 1.6, .8) for y in range(12, 228, 14)]; [a.oval(184, y, 1.6, 1.6, .8) for y in range(12, 228, 14)]; a.save('paper/list')
    a = start(75, (230, 206, 160)); a.box(10, 10, 170, 212, 2.6, (130, 40, 30)); a.box(15, 15, 160, 202, .8, (130, 40, 30)); a.wash([(16, 16), (174, 16), (174, 34), (16, 34)], (176, 62, 46), .8, 1); [a.oval(x, y, 2.2, 2.2, 1.6) for x in (14, 176) for y in (14, 218)]; a.wash([(0, 200), (40, 232), (0, 232)], (90, 70, 50), .5); a.save('paper/poster')


def asks():
    # 42 стакана в подстаканниках: 4 ряда по 11, в последнем 9; один полный, над ним пар
    a = Art(512, 192, 80); a.wash([(0, 0), (512, 0), (512, 192), (0, 192)], (96, 104, 116), .45)
    n = 0
    for row in range(4):
        y = 44 + row * 42; a.line([(14, y + 8), (498, y + 8)], 2)
        for i in range(11 if row < 3 else 9):
            x = 34 + i * 44 + (row % 2) * 6; n += 1
            a.fill([(x - 9, y - 22), (x + 9, y - 22), (x + 7, y + 6), (x - 7, y + 6)], (206, 204, 190)); a.line([(x - 9, y - 22), (x - 7, y + 6), (x + 7, y + 6), (x + 9, y - 22)], 1.5); a.oval(x, y - 22, 9, 2.6, 1.1)
            a.line([(x - 9, y - 8), (x + 9, y - 8)], 1.6, (120, 96, 60)); a.oval(x + 12, y - 5, 4, 6, 1.5, (120, 96, 60))
            if row == 2 and i == 7: a.fill([(x - 8, y - 16), (x + 8, y - 16), (x + 7, y + 5), (x - 7, y + 5)], (150, 82, 40)); [a.line([(x + d + math.sin(t) * 2, y - 26 - t * 3) for t in range(6)], 1.2, (240, 236, 224)) for d in (-4, 3)]
    assert n == 42
    a.save('ask/glasses')
    a = Art(512, 192, 81); a.wash([(0, 0), (512, 0), (512, 192), (0, 192)], (190, 196, 200), .5); a.wash([(150, 20), (362, 20), (362, 170), (150, 170)], (176, 176, 170), .9, 1); a.box(150, 20, 212, 150, 3); a.line([(256, 20), (256, 170)], 2.4); a.line([(244, 90), (244, 112)], 5); a.line([(268, 90), (268, 112)], 5)
    for x, y, r in ((206, 78, 9), (214, 104, 7), (200, 120, 10)): a.oval(x, y, r, r * .8, 1.4); a.hatch(x - r, y - r, r * 2, r * 2, 4, .6)
    a.snow(120); a.save('ask/van')
    a = Art(512, 192, 82); a.wash([(0, 0), (512, 0), (512, 192), (0, 192)], (36, 42, 66), .95); a.box(196, 12, 120, 176, 3); a.glow(256, 100, 60, (190, 206, 226), .5); a.line([(256, 12), (256, 188)], 2); a.line([(196, 96), (316, 96)], 2)
    for i in range(7): a.man(40 + i * 72, 186, 78 + (i % 3) * 10, (18, 18, 24))
    a.snow(200); a.save('ask/beg')


def routes():
    """Схемы шестого дела. Биты те же, что Train.ROUTES: бит i - стрелка i+1 ведёт на соседний путь"""
    red = (168, 40, 30)
    for n, bits in enumerate((0b1010, 0b1001, 0b0110, 0b0101)):
        a = Art(512, 192, 100 + n, (210, 206, 180)); ys = (52, 98, 144); xs = (404, 312, 220, 128)
        for y in ys: a.line([(46, y), (486, y)], 2.2, (86, 78, 70)); [a.line([(x, y - 5), (x, y + 5)], .9, (130, 120, 106)) for x in range(52, 486, 12)]
        for x in xs: [a.line([(x, ys[k]), (x - 42, ys[k + 1])], 1.6, (110, 100, 90)) for k in range(2)]
        a.fill([(10, 124), (40, 118), (46, 164), (10, 164)], (48, 42, 40)); a.oval(40, 144, 8, 20, 2.4); a.box(486, 34, 20, 34, 2.4); a.hatch(486, 34, 20, 34, 4, .8)
        way, k = [(486, ys[0])], 0
        for i, x in enumerate(xs):
            way.append((x, ys[k]))
            if bits >> i & 1: k += 1; way.append((x - 42, ys[k]))
        way.append((46, ys[k])); assert k == 2
        a.line(way, 5.5, red, .4)
        for i, x in enumerate(xs):
            y = 20; a.oval(x - 20, y, 12, 12, 1.8)
            # цифры чертим линиями: шрифт зависел бы от системы
            d = {0: [[(-3, -3), (1, -7), (1, 7)]], 1: [[(-4, -4), (0, -7), (4, -4), (-4, 7), (5, 7)]], 2: [[(-4, -7), (4, -7), (0, -1), (4, 3), (0, 7), (-4, 5)]], 3: [[(2, 7), (2, -7), (-5, 3), (5, 3)]]}[i]
            for s in d: a.line([(x - 20 + u, y + v) for u, v in s], 2.2, INK, .2)
            a.line([(x - 20, 33), (x - 20, ys[0] - 6)], .9, (120, 110, 96))
        a.line([(18, 178), (494, 178)], 1); a.save(f'ask/route{n}')


def small():
    a = Art(268, 128, 90); im = np.asarray(paper(268, 128, 91, (226, 210, 170))).astype('f4'); im = (im + im[::-1]) / 2
    Image.fromarray(im.astype('uint8')).save(GUI / 'sheet.png', optimize=True)
    # рамка плашки: снег лежит на верхней планке, сосульки по углам
    im = Image.new('RGBA', (64, 48)); d = ImageDraw.Draw(im)
    frost, ice = (196, 212, 222, 255), (132, 152, 168, 230)
    d.rectangle([2, 3, 61, 44], outline=ice); d.line([4, 5, 59, 5], fill=(90, 108, 124, 120)); d.line([4, 42, 59, 42], fill=(90, 108, 124, 120))
    d.line([2, 2, 61, 2], fill=frost); d.line([1, 1, 62, 1], fill=(228, 236, 242, 255))
    for x, n in ((2, 6), (4, 3), (6, 4), (9, 2), (61, 6), (59, 3), (57, 5), (54, 2)): d.line([x, 3, x, 3 + n], fill=(214, 228, 238, 220))
    for x, y in ((2, 44), (61, 44)): d.point([(x, y - 1), (x, y + 1), (x - 1, y), (x + 1, y)], fill=frost)
    for x in (0, 1, 2, 3, 60, 61, 62, 63): d.point((x, 0), fill=(236, 242, 246, 200))
    im.save(GUI / 'plaque.png')
    im = Image.new('RGBA', (16, 16)); d = ImageDraw.Draw(im); d.ellipse([0, 0, 15, 15], fill=(15, 19, 24, 235), outline=(196, 212, 222, 255)); d.line([4, 8, 7, 11], fill=(176, 200, 140, 255), width=2); d.line([7, 11, 12, 4], fill=(176, 200, 140, 255), width=2); im.save(GUI / 'done.png')
    # пеленгатор: рамка-антенна, корпус, стрелочный прибор
    im = Image.new('RGBA', (32, 32)); d = ImageDraw.Draw(im)
    d.ellipse([7, 0, 24, 17], outline=(70, 66, 58, 255), width=3); d.ellipse([8, 1, 23, 16], outline=(150, 142, 120, 255))
    d.rectangle([14, 16, 17, 19], fill=(60, 58, 54, 255)); d.rectangle([5, 19, 26, 30], fill=(74, 84, 66, 255), outline=(38, 42, 34, 255)); d.line([6, 20, 25, 20], fill=(104, 116, 92, 255))
    d.rectangle([8, 22, 17, 28], fill=(222, 212, 176, 255), outline=(40, 40, 36, 255)); d.line([12, 27, 15, 23], fill=(160, 44, 30, 255)); d.ellipse([20, 22, 24, 26], fill=(50, 50, 46, 255)); d.point((22, 23), fill=(190, 184, 160, 255)); d.point((22, 28), fill=(210, 70, 40, 255))
    f = GUI.parent / 'item/finder.png'; f.parent.mkdir(exist_ok=True); im.save(f)


def park(land):
    n = 744; g = np.fromfile(land, '>f4').reshape(n, n, 4).astype('f4'); high, wood, river, lake = (g[..., i].copy() for i in range(4))
    a = Art(n, n, 100, (224, 208, 168))
    base = np.asarray(a.im.resize((n, n), Image.LANCZOS)).astype('f4')
    gy, gx = np.gradient(np.asarray(Image.fromarray((high - 50).clip(0, 250).astype('uint8')).filter(ImageFilter.GaussianBlur(3))).astype('f4'))
    shade = (gx * .8 + gy * .6).clip(-2.2, 2.2); base *= (1 + shade * .07)[..., None]
    water = (lake < 1) | (river < 11); soft = np.asarray(Image.fromarray((water * 255).astype('uint8')).filter(ImageFilter.GaussianBlur(1.4))).astype('f4') / 255
    base = base * (1 - soft[..., None] * .62) + np.array((142, 164, 178), 'f4') * soft[..., None] * .62
    rim = (np.abs(soft - .5) < .2)[..., None]; base = base * (1 - rim * .55) + np.array((62, 82, 104), 'f4') * rim * .55
    a.im = Image.fromarray(base.clip(0, 255).astype('uint8')).resize((n * S, n * S), Image.LANCZOS)
    taken = []
    def free(x, y, r):
        if any(abs(x - u) < r + q and abs(y - v) < (r + q) * .7 for u, v, q in taken): return False
        taken.append((x, y, r)); return True
    spots = [(a.r.randrange(8, n - 8), a.r.randrange(8, n - 8)) for _ in range(9000)]
    for x, y in sorted(spots, key=lambda p: p[1]):
        if water[y, x]: continue
        t = high[y, x]
        if t > 116 and free(x, y, 9):
            k = 6 + (t - 116) * .16; a.line([(x - k, y + k * .6), (x, y - k), (x + k, y + k * .6)], 1.5); a.line([(x, y - k), (x + k * .2, y + k * .1)], .8); a.hatch(x, y - k * .2, k * .8, k * .8, 3, .5)
        elif t <= 116 and wood[y, x] > .46 and free(x, y, 4.2):
            a.line([(x, y + 4), (x, y - 5)], .8); a.line([(x - 3, y + 2), (x, y - 5), (x + 3, y + 2)], 1)
    a.im = a.im.resize((n, n), Image.LANCZOS).resize((n, n)); f = GUI / 'park.png'; a.im.save(f, optimize=True); (GUI / 'park.png.mcmeta').write_text('{"texture": {"blur": true, "clamp": true}}\n')


if __name__ == '__main__':
    GUI.mkdir(parents=True, exist_ok=True)
    for f in (buran, bearing, convoy, heat, roll, train, census, voice, midnight, faces, papers, asks, routes, small): f()
    for i in range(3): side(i)
    if len(sys.argv) > 1: park(sys.argv[1])
