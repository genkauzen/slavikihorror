"""Иней на окнах. Тёплая комната: тонкая кромка у рамы и перья из углов, середина стекла чистая.
Холодная: ледяные перья по всему стеклу, узор повторяется через два блока.
python3 blender/frost_art.py - только стандартная библиотека"""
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


def fern(a, x, y, way, long, curl, barbs, g, size):
    """Ледяное перо: стебель закручивается, от него бородки под острым углом, на крупных - свои мелкие. Через край переходит на другую сторону"""
    def dot(x, y, v):
        i, j = int(x) % size, int(y)
        j = j % size if size > N else j
        if 0 <= j < size:
            a[size - 1 - j][i] = max(a[size - 1 - j][i], v)
    for k in range(int(long * 2)):
        fade = 1 - k / (long * 2)
        dot(x, y, .55 + .45 * fade)
        if k % 7 == 3:
            for side in (-1, 1):
                reach = barbs * (fade ** .7) * (.75 + .5 * g.random())
                turn = way + side * .95
                bx, by = x, y
                for j in range(int(reach * 2)):
                    bx += math.cos(turn) / 2
                    by += math.sin(turn) / 2
                    turn -= side * .03      # бородки загибаются вслед за стеблем
                    dot(bx, by, (.5 + .4 * fade) * (1 - j / (reach * 2 + 1) * .5))
        x += math.cos(way) / 2
        y += math.sin(way) / 2
        way += curl / 2 * (1 + k / long)


def dense(name, size, tone, low, high):
    """Сплошной иней: между перьями стекло мутное, но не прозрачное - сквозь него не видно"""
    rows = b""
    for y in range(size):
        rows += b"\0"
        for x in range(size):
            v = round(min(1, tone[y][x]) * 10) / 10
            rows += bytes(int(c * 255 + .5) for c in (.50 + .42 * v, .60 + .34 * v, .72 + .25 * v, low + (high - low) * v))
    def part(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))
    with open(f"{OWN}/{name}.png", "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)) + part(b"IDAT", zlib.compress(rows, 9)) + part(b"IEND", b""))


# всё стекло: 64 точки на два блока, бесшовно
S, g = 2 * N, random.Random(12)
full = [[0.] * S for _ in range(S)]
for x, y, way, long, curl, barbs in ((4, 2, 1.25, 46, -.014, 13), (36, 30, 1.9, 44, .016, 13), (30, 4, .55, 34, .02, 10), (62, 44, 2.7, 26, -.02, 8), (14, 46, .25, 20, .03, 6)):
    fern(full, x, y, way, long, curl, barbs, g, S)
noise = [[g.random() for _ in range(S)] for _ in range(S)]
for _ in range(3):
    noise = [[sum(noise[(y + j) % S][(x + i) % S] for j in (-1, 0, 1) for i in (-1, 0, 1)) / 9 for x in range(S)] for y in range(S)]
for y in range(S):
    for x in range(S):
        near = max(full[(y + j) % S][(x + i) % S] for j in (-1, 0, 1) for i in (-1, 0, 1))
        mist = min(1, max(0, (noise[y][x] - .5) * 7 + .5))
        full[y][x] = max(full[y][x] * .95, near * .30, .06 + .20 * mist)
dense("frost", S, full, .80, .96)

# холодное окно у рамы: плотная наледь и завитые перья вверх
edge, g = blank(), random.Random(5)
for x, way, long, curl, barbs in ((6, 1.35, 23, .012, 8), (17, 1.8, 13, -.03, 5), (26, 1.7, 20, -.012, 7)):
    fern(edge, x, 0, way, long, curl, barbs, g, N)
for x in range(N):
    high = 3 + 2.5 * wave[x]
    for k in range(int(high) + 3):
        edge[N - 1 - k][x] = max(edge[N - 1 - k][x], 1 - .7 * k / (high + 3))
write("frost_edge", halo(edge), .92)
print("готово")
