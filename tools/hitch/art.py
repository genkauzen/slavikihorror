"""Картинки второй главы у Intruder: маска зайца, иней на теле, мел, тулуп, занос, пятно. Только стандартная библиотека. Запуск: python3 tools/hitch/art.py"""
import pathlib, random, struct, zlib, math
ROOT = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/assets/slavikihorror/textures'


def save(path, rows):
    h, w = len(rows), len(rows[0])
    raw = b''.join(b'\0' + bytes(c for px in row for c in px) for row in rows)
    part = lambda k, d: struct.pack('>I', len(d)) + k + d + struct.pack('>I', zlib.crc32(k + d))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(raw, 9)) + part(b'IEND', b''))


def load(path):
    d = path.read_bytes(); i, body = 8, b''
    while i < len(d):
        n, = struct.unpack('>I', d[i:i + 4]); k = d[i + 4:i + 8]
        if k == b'IHDR': w, h = struct.unpack('>II', d[i + 8:i + 16])
        if k == b'IDAT': body += d[i + 8:i + 8 + n]
        i += 12 + n
    raw, out, last, s = zlib.decompress(body), [], bytearray(w * 4), w * 4
    for y in range(h):
        f, row = raw[y * (s + 1)], bytearray(raw[y * (s + 1) + 1:(y + 1) * (s + 1)])
        for x in range(s):
            a = row[x - 4] if x > 3 else 0; b = last[x]; c = last[x - 4] if x > 3 else 0
            if f == 1: p = a
            elif f == 2: p = b
            elif f == 3: p = (a + b) // 2
            elif f == 4:
                q = a + b - c; pa, pb, pc = abs(q - a), abs(q - b), abs(q - c)
                p = a if pa <= pb and pa <= pc else b if pb <= pc else c
            else: p = 0
            row[x] = (row[x] + p) & 255
        out.append(row); last = row
    return w, h, out


NONE = (0, 0, 0, 0)
R = random.Random(41)


def shade(c, by, a=255):
    return tuple(max(0, min(255, int(v + by))) for v in c[:3]) + (a,)


def canvas(w, h): return [[NONE] * w for _ in range(h)]


def noise(seed):
    r = random.Random(seed); t = [[r.random() for _ in range(64)] for _ in range(64)]
    def at(x, y):
        xi, yi = int(x) % 64, int(y) % 64; fx, fy = x - int(x), y - int(y)
        fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
        a = t[yi][xi] * (1 - fx) + t[yi][(xi + 1) % 64] * fx; b = t[(yi + 1) % 64][xi] * (1 - fx) + t[(yi + 1) % 64][(xi + 1) % 64] * fx
        return a * (1 - fy) + b * fy
    return at


# ---------- маска зайца, 64x64, 32 точки на блок. Старое папье-маше: краска стёрта, внутри ушей выцветший красный ----------
def hare():
    c = canvas(64, 64); paper, red, dark, n = (196, 189, 174), (132, 62, 56), (46, 40, 38), noise(5)
    def dab(x, y, col, by=0):
        c[y][x] = shade(col, by + (n(x * .6, y * .6) - .5) * 34 + R.randint(-4, 4))
    for y in range(26):
        half = 11 if 4 <= y <= 15 else 10 if y < 20 and y > 1 else 8 if y < 23 else 6
        for x in range(22):
            if abs(x - 10.5) < half: dab(x, y, paper, -18 if abs(x - 10.5) > half - 1.2 or y > 23 else 0)
    # прорези для глаз: миндалём, чуть разной высоты
    for side, top in ((-1, 9), (1, 10)):
        for x in range(4, 8):
            px = 13 - x if side < 0 else 8 + x
            for y in range(top, top + 3):
                if (x in (4, 7)) and y != top + 1: dab(px, y, dark); continue
                c[y][px] = NONE
        for x in range(4, 9):
            px = (13 - x) if side < 0 else (8 + x)
            if 0 <= px < 22: dab(px, top - 2, dark, 20)
    for x, y in ((2, 16), (3, 17), (4, 16), (17, 16), (18, 17), (19, 16), (3, 15), (18, 15)): dab(x, y, red, 30)      # румянец
    for x in range(7, 15): dab(x, 21, dark, 10)                   # рот: прямая черта, улыбка стёрлась
    dab(6, 20, dark, 14); dab(15, 20, dark, 14)
    for x, y in ((13, 1), (13, 2), (14, 3), (14, 4), (15, 5)): dab(x, y, dark, 40)      # трещина
    # уши 8x26: левое целое, правое с оторванным концом
    for k, left in enumerate((24, 34)):
        for y in range(26):
            half = 3.9 if 5 < y < 22 else 3 if y > 2 else 2
            for x in range(8):
                if abs(x - 3.5) >= half or k and y < 5 + (x * 7 % 3): continue
                inner = abs(x - 3.5) < half - 1.6 and y > 4
                dab(left + x, y, red if inner else paper, 12 if inner else -6)
    # мордочка: перед 10x7 и бок
    for y in range(7):
        for x in range(10): dab(x, 30 + y, paper, 8 if y < 5 else -12)
        for x in range(12, 16): dab(x, 30 + y, paper, -24)
    for x, y in ((4, 30), (5, 30), (3, 30), (6, 30), (4, 31), (5, 31)): dab(x, y, dark, 16)
    for y in range(32, 37): dab(4 if y % 2 else 5, y, dark, 30)
    for x, y in ((1, 33), (2, 34), (8, 33), (7, 34)): dab(x, y, dark, 50)
    for x in range(4, 6):
        for y in range(38, 42): dab(x, y, (220, 214, 196))         # два зуба
    save(ROOT / 'entity/hare_mask.png', c)


# ---------- тело в инее ----------
def rime():
    w, h, rows = load(ROOT / 'entity/intruder.png'); big, small = noise(17), noise(23); out = []
    for y in range(h):
        row, src = bytearray(), rows[y]
        for x in range(w):
            gx, gy = x // 3, y // 3
            f = big(gx * .12, gy * .12) * .5 + small(gx * .47, gy * .47) * .5
            k = max(0, min(.5, (f - .44) * 2.6)) + .07
            i = x * 4
            row += bytes((int(src[i] + (206 - src[i]) * k), int(src[i + 1] + (218 - src[i + 1]) * k), int(src[i + 2] + (230 - src[i + 2]) * k), src[i + 3]))
        out.append(row)
    raw = b''.join(b'\0' + bytes(r) for r in out)
    part = lambda k, d: struct.pack('>I', len(d)) + k + d + struct.pack('>I', zlib.crc32(k + d))
    # фильтр «вверх» жмёт заметно лучше
    last, raw = bytearray(w * 4), b''
    for r in out:
        raw += b'\2' + bytes((a - b) & 255 for a, b in zip(r, last)); last = r
    (ROOT / 'entity/intruder_rime.png').write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + part(b'IDAT', zlib.compress(raw, 9)) + part(b'IEND', b''))


DIGITS = {1: ['..#..', '.##..', '#.#..', '..#..', '..#..', '..#..', '..##.'], 2: ['.###.', '#...#', '....#', '...#.', '..#..', '.#...', '####.'], 3: ['####.', '...#.', '..#..', '.###.', '....#', '#...#', '.##..'],
          4: ['#..#.', '#..#.', '#..#.', '#####', '...#.', '...#.', '...#.'], 5: ['.####', '#....', '###..', '...#.', '....#', '#..#.', '.##..'], 6: ['..##.', '.#...', '#....', '###..', '#..#.', '#..#.', '.##..'],
          7: ['#####', '....#', '...#.', '..#..', '.###.', '..#..', '.#...'], 8: ['.##..', '#..#.', '#..#.', '.##..', '#..#.', '#...#', '.###.'], 9: ['.##..', '#..#.', '#..#.', '.###.', '...#.', '..#..', '##...']}


def chalk():
    white = (214, 212, 204)
    for count, art in DIGITS.items():
        c = canvas(16, 16)
        # под цифрой зарубки, как считают в тетради
        for y, line in enumerate(art):
            for x, on in enumerate(line):
                if on == '#':
                    X = 5 + x + (1 if y < 3 else 0)
                    c[3 + y][X] = shade(white, R.randint(-16, 14), R.choice((235, 255, 210)))
                    if R.random() < .35 and c[3 + y][min(15, X + 1)] == NONE: c[3 + y][X + 1] = shade(white, -14, 90)
        for x in range(3, 13):
            if R.random() < .86: c[12 + (x > 8)][x] = shade(white, R.randint(-20, 6), R.choice((150, 200, 120)))
        save(ROOT / f'block/chalk_mark_{count}.png', c)
    c = canvas(16, 16)
    for i in range(8):
        x, y = 4 + i, 11 - i
        for dx, dy, by in ((0, 0, 0), (1, 0, 10), (0, 1, -34), (1, 1, -22)): c[y + dy][x + dx] = shade((222, 220, 212), by + R.randint(-5, 5))
    for dx, dy in ((0, 0), (1, 0), (0, -1)): c[4 + dy][12 + dx] = shade((196, 192, 184), 0)
    for x, y in ((3, 14), (5, 14), (2, 13)): c[y][x] = shade((210, 208, 200), 0, 170)
    save(ROOT / 'item/chalk.png', c)


def sheepskin():
    c, skin, fur = canvas(16, 16), (122, 82, 52), (206, 192, 164)
    shape = ['......####......', '....########....', '...##########...', '..############..', '.##############.', '.##############.', '.###.######.###.', '.###.######.###.', '.###.######.###.', '.###.######.###.', '.###.######.###.', '.##..######..##.', '.....######.....', '.....######.....', '.....######.....', '................']
    for y, line in enumerate(shape):
        for x, on in enumerate(line):
            if on != '#': continue
            edge = any(not (0 <= x + a < 16 and 0 <= y + b < 16) or shape[y + b][x + a] != '#' for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            collar, hem, front = y < 2 and 5 < x < 10 or y == 2 and x in (5, 6, 9, 10), y == 14 or y in (10, 11) and (x < 4 or x > 11), x in (7, 8) and y > 1
            col = fur if collar or hem or front and x == 7 else skin
            c[y][x] = shade(col, (-26 if edge and col is skin else 0) + (8 if x < 6 else -8 if x > 10 else 0) + R.randint(-7, 7))
    for y in (5, 8, 11): c[y][8] = shade((58, 42, 34), 0)
    save(ROOT / 'item/sheepskin.png', c)


def drift():
    n = noise(9); c = canvas(16, 16)
    for y in range(16):
        for x in range(16): c[y][x] = shade((228, 234, 240), (n(x * .5, y * .5) - .5) * 26 + R.randint(-3, 3))
    save(ROOT / 'block/snow_figure.png', c)
    c = canvas(16, 16)
    for y in range(16):
        for x in range(16): c[y][x] = shade((118, 80, 52), (n(x * .7, y * .7) - .5) * 40 + R.randint(-6, 6))
    save(ROOT / 'block/snow_figure_coat.png', c)


def stain():
    n = noise(31); c = canvas(16, 16)
    for y in range(16):
        for x in range(16):
            f = math.hypot(x - 7.5, y - 7.5) / 7.6 + (n(x * .45, y * .45) - .5) * .9
            if f < .95:
                sheen = (74, 62, 78) if 3 < (x + y * 2) % 11 < 6 else (52, 50, 44)
                c[y][x] = shade(sheen, R.randint(-5, 5), 205 if f < .7 else 130)
    save(ROOT / 'block/fuel_stain.png', c)


hare(); chalk(); sheepskin(); drift(); stain()
if not (ROOT / 'entity/intruder_rime.png').exists(): rime()
