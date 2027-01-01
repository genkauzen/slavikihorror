"""Иней тёплой комнаты: тонкая кромка у рамы и перья из углов окна. Середина стекла остаётся чистой.
python3 blender/frost_art.py - только стандартная библиотека. Полный иней рисует glass_art.py"""
import math, os, random, struct, zlib
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OWN = os.path.join(ROOT, "src/main/resources/assets/slavikihorror/textures/block")
N = 32


def write(name, tone, top):
    rows = b""
    for y in range(N):
        rows += b"\0"
        for x in range(N):
            v = round(min(1, tone[y][x]) * 8) / 8
            rows += bytes(int(c * 255 + .5) for c in (.80 + .15 * v, .87 + .10 * v, .94 + .05 * v, v * top))
    def part(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))
    with open(f"{OWN}/{name}.png", "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", N, N, 8, 6, 0, 0, 0)) + part(b"IDAT", zlib.compress(rows, 9)) + part(b"IEND", b""))


def blank():
    return [[0.] * N for _ in range(N)]


def halo(a):      # вокруг пера изморозь потоньше
    b = blank()
    for y in range(N):
        for x in range(N):
            near = max((a[j][i] for j in range(y - 1, y + 2) for i in range(x - 1, x + 2) if 0 <= i < N and 0 <= j < N), default=0)
            b[y][x] = max(a[y][x], near * .34)
    return b


def frond(a, angle, long, curl, barbs, g):
    """Перо из нижнего левого угла: стебель гнётся, от него в обе стороны короткие иглы, к концу короче и прозрачнее"""
    x, y, way = 0., 0., angle
    for k in range(int(long * 2)):
        fade = 1 - k / (long * 2)
        put(a, x, y, .45 + .55 * fade)
        if k % 5 == 3 and k > 5:
            for side in (-1, 1):
                reach = barbs * fade * (.8 + .4 * g.random())
                for j in range(1, int(reach * 2) + 1):
                    put(a, x + math.cos(way + side * .95) * j / 2, y + math.sin(way + side * .95) * j / 2, (.75 * fade + .2) * (1 - j / (reach * 2 + 1) * .6))
        x += math.cos(way) / 2
        y += math.sin(way) / 2
        way += curl / 2


def put(a, x, y, v):
    i, j = int(x), N - 1 - int(y)
    if 0 <= i < N and 0 <= j < N:
        a[j][i] = max(a[j][i], v)


g = random.Random(31)
corner = blank()
frond(corner, .20, 27, .012, 5, g)
frond(corner, .62, 24, -.016, 6, g)
frond(corner, .98, 22, .018, 6, g)
frond(corner, 1.38, 26, -.010, 5, g)
for y in range(N):
    for x in range(N):
        d = math.hypot(x, N - 1 - y)
        corner[y][x] = max(corner[y][x], (1 - d / 9) * .9 if d < 9 else 0)
write("frost_corner", halo(corner), .82)

# кромка у рамы: рваная, местами короткая игла
rim, wave = blank(), [g.random() for _ in range(N)]
for _ in range(2):
    wave = [(wave[i - 1] + wave[i] + wave[(i + 1) % N]) / 3 for i in range(N)]
for x in range(N):
    high = 1.6 + 5.5 * wave[x] + (4 * g.random() if g.random() < .22 else 0)
    for k in range(int(high) + 1):
        rim[N - 1 - k][x] = max(.12, 1 - k / (high + .6))
write("frost_rim", rim, .74)
print("готово")
