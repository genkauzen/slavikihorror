#!/usr/bin/env python3
"""Тень упряжки на луне: assets/slavikihorror/textures/environment/sleigh.png, 192x120, три полосы по 40:
галоп А, галоп Б и третья, где в санях стоит кто-то другой. Рисуется из кругов, линий и многоугольников."""
import math, pathlib, struct, zlib
ROOT = pathlib.Path(__file__).resolve().parents[2]
W, H, S = 192, 40, 4


def strip(phase, other):
    g = [[False] * (W * S) for _ in range(H * S)]

    def blob(cx, cy, rx, ry):
        for y in range(int((cy - ry) * S), int((cy + ry) * S) + 1):
            for x in range(int((cx - rx) * S), int((cx + rx) * S) + 1):
                if 0 <= x < W * S and 0 <= y < H * S and ((x / S - cx) / rx) ** 2 + ((y / S - cy) / ry) ** 2 <= 1: g[y][x] = True

    def line(pts, w):
        for (x1, y1), (x2, y2) in zip(pts, pts[1:]):
            n = max(1, int(math.hypot(x2 - x1, y2 - y1) * 3))
            for i in range(n + 1): blob(x1 + (x2 - x1) * i / n, y1 + (y2 - y1) * i / n, w / 2, w / 2)

    def poly(p):
        for y in range(H * S):
            v = y / S
            xs = sorted(a[0] + (v - a[1]) / (b[1] - a[1]) * (b[0] - a[0]) for a, b in zip(p, p[1:] + p[:1]) if (a[1] <= v) != (b[1] <= v))
            for a, b in zip(xs[::2], xs[1::2]):
                for x in range(max(0, int(a * S)), min(W * S, int(b * S))): g[y][x] = True

    def deer(x, y, run):
        blob(x, y, 8, 3.6); blob(x + 5.5, y - .8, 3.6, 4); blob(x - 6, y - .2, 3.2, 3.6)
        line([(x + 7, y - 1.5), (x + 11, y - 7.5)], 3.4); line([(x + 10.6, y - 8.2), (x + 15.4, y - 6.4)], 2.8)
        line([(x - 8.6, y - 1.5), (x - 10.6, y - 3.2)], 1.6)
        line([(x + 10.4, y - 9), (x + 7.4, y - 13), (x + 8.4, y - 16.4)], 1.2); line([(x + 8, y - 12.4), (x + 11.4, y - 15)], 1.1)
        line([(x + 11, y - 9), (x + 12.4, y - 12.6), (x + 14.6, y - 14.6)], 1.1)
        legs = ([((5, 2), (11, 5.5), (14, 9)), ((6, 2), (9.4, 7.4), (8, 12)), ((-6, 2), (-11, 5), (-14.6, 8.6)), ((-5, 2), (-8, 7), (-6.4, 11.6))] if run else
                [((5, 2), (8.4, 7), (5, 10.6)), ((6, 2), (5, 7.6), (1.4, 10)), ((-6, 2), (-4.6, 7), (-1, 10.4)), ((-5, 2), (-7.6, 7.4), (-4.6, 11.4))])
        for leg in legs: line([(x + a, y + b) for a, b in leg], 1.5)

    for i in range(4):
        deer(66 + i * 34, 21 + math.sin(i * 1.7 + phase * 2) * 1.2 - i * .7, (i + phase) % 2 == 0)
    # сани с загнутым полозом, мешок
    poly([(6, 17), (9, 27), (33, 27), (39, 18), (35, 19), (31, 22.5), (17, 22), (12, 15)])
    line([(5, 32), (34, 32), (40, 30), (43, 26), (41, 23)], 1.5); line([(12, 27), (11, 32)], 1.2); line([(29, 27), (30, 32)], 1.2)
    blob(13, 14.5, 6.6, 6.6); blob(11, 8.6, 2, 2.4)
    if other:
        # не он: стоит во весь рост, руки до полозьев, голова повёрнута к вам
        line([(26, 24), (25.4, 8)], 4); blob(25.6, 4.2, 2.5, 3.4); line([(24, 9.4), (20.6, 18), (21.6, 28.6)], 1.7); line([(27, 9.4), (31.6, 17), (31, 27.6)], 1.7)
    else:
        blob(25, 18, 4.6, 5.4); blob(26, 11, 2.9, 3); line([(24.6, 8.8), (21, 6.4), (19, 8)], 2.4); line([(27, 16), (34, 16.4)], 2)
        line([(34, 16.4), (60, 19), (160, 18)], .8)
    return [[sum(g[y * S + j][x * S + i] for j in range(S) for i in range(S)) >= S * S * .4 for x in range(W)] for y in range(H)]


rows = strip(0, False) + strip(1, False) + strip(1, True)
raw = b''.join(b'\0' + b''.join(bytes((255, 255, 255, 255 if v else 0)) for v in row) for row in rows)
def chunk(t, d): return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
out = ROOT / 'src/main/resources/assets/slavikihorror/textures/environment/sleigh.png'
out.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', W, H * 3, 8, 6, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))
