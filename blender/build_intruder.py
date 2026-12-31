"""Строит The Intruder: геометрия + пиксельная текстура + .blend + .obj + рендеры.
Запуск: blender -b --python blender/build_intruder.py
Единицы: 1 = 1 блок. Z вверх, лицо смотрит в -Y."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mesh import *

# ---------- краски: f(локальная позиция Nx3, шум Nx2) -> цвет Nx3 ----------
_COAT = cloth((20, 20, 24), .06, .38)
# распоротые места: (точка, точка, ширина). Три когтя по груди, два по бедру, по одному на рукавах; x со знаком
RIPS = [((.06, 2.86), (.250, 2.57), .016), ((.02, 2.76), (.235, 2.44), .021), ((.01, 2.63), (.175, 2.36), .015),
        ((-.270, 2.02), (-.130, 1.66), .020), ((-.200, 2.06), (-.060, 1.74), .015), ((.30, 1.72), (.18, 1.42), .017)]
SLEEVE = [((.03, 2.86), (.14, 2.66), .016), ((.05, 2.78), (.15, 2.60), .013)]      # вдоль глубины (y, z), наружная сторона рукава


def COAT(p, n):
    c = _COAT(p, n)
    c = np.where((n[:, 0] > .82)[:, None], c * 1.24 + np.array([3, 4, 6.]), c)   # влажный отблеск на тёмном сукне
    x, y, z = p[:, 0], p[:, 1], p[:, 2]
    for lines, u, on in ((RIPS, x, (y < .0) & (abs(x) < .33)), (SLEEVE, y, x < -.44), (SLEEVE, y + .02, (x > .44) & (z < 2.8))):
        for (ax, az), (bx, bz), w in lines:
            dx, dz = bx - ax, bz - az
            q = np.clip(((u - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz), 0, 1)
            d = np.hypot(u - ax - dx * q, z - az - dz * q)
            ww = w * (.5 + .9 * np.sin(math.pi * q))
            c = np.where((on & (d < ww + .024) & (n[:, 1] > .30))[:, None], np.array([88, 82, 82.]) * (.68 + .55 * n[:, :1]), c)   # махры
            c = np.where((on & (d < ww))[:, None], np.array([9, 2, 3.]) * (.55 + .85 * n[:, :1]), c)
    return c


COAT_IN = cloth((7, 6, 8), 0, .22)
EDGE = cloth((38, 36, 39), .08, .34)
BOOT = cloth((19, 18, 20), 0, .36)
SOLE = cloth((9, 8, 9), 0)
HAIR = cloth((20, 18, 21), .12, .38)
BLACK = lambda p, n: np.full((len(p), 3), 1.5) + n[:, :1] * 2.0
SKIN_C = np.array([174, 172, 176.])


def pants(p, n):
    """Мятая грубая ткань: светлые изломы поперёк ноги"""
    c = np.array([27, 28, 32.]) * (.62 + .85 * n[:, :1] * n[:, 1:2] + .30 * n[:, 1:2])
    fold = np.sin(p[:, 2] * 62 + 5 * np.sin(p[:, 0] * 31 + p[:, 2] * 9) + 3 * np.sin(p[:, 1] * 27))
    return c * (1 + .48 * np.clip(fold - .30, 0, 1))[:, None]


def silver(p, n):
    return np.array([132, 132, 130.]) * (.76 + .38 * n[:, :1])


def skin(p, n):
    return SKIN_C * (.88 + .17 * (n[:, :1] * .5 + n[:, 1:2] * .5))


def hand_skin(p, n):
    c = skin(p, n)
    # к кончикам пальцев кожа чернеет
    k = np.clip((1.18 - p[:, 2:3]) / .30, 0, 1)
    k = np.floor((k + n[:, :1] * .12) * 6) / 6
    return cut_skin(c * (1 - .95 * np.clip(k, 0, 1)), p, n)


# порезы на предплечьях и тыльной стороне кистей: ломаные в мире, у каждой руки свои
CUTS = [([(-.60, -.115, 1.62), (-.545, -.150, 1.565), (-.470, -.130, 1.52)], .011), ([(-.585, -.115, 1.575), (-.530, -.140, 1.525), (-.465, -.125, 1.485)], .009),
        ([(-.60, -.04, 1.36), (-.60, -.06, 1.29), (-.585, -.02, 1.22)], .010), ([(-.575, -.09, 1.34), (-.58, -.09, 1.27)], .008),
        ([(.470, -.150, 1.60), (.530, -.150, 1.54), (.590, -.110, 1.47)], .012), ([(.61, -.03, 1.38), (.60, -.05, 1.30), (.585, -.05, 1.20)], .010)]


def cut_skin(c, p, n):
    for pts, w in CUTS:
        best = np.full(len(p), 9.)
        for a, b in zip(pts[:-1], pts[1:]):
            a, b = np.array(a), np.array(b)
            q = np.clip(((p - a) @ (b - a)) / ((b - a) @ (b - a)), 0, 1)
            best = np.minimum(best, np.linalg.norm(p - a - (b - a) * q[:, None], axis=1))
        c = mul(c, np.exp(-((best - .030) / .012) ** 2), (.72, .62, .65))
        c = np.where((best < w * 1.25)[:, None], np.array([30, 8, 9.]) * (.5 + .7 * n[:, :1]), c)
    return c


def nail(p, n):
    return np.array([10, 9, 11.]) * (.55 + 1.05 * n[:, :1])


def paw_skin(p, n):
    c = skin(p, n) * .94
    # пальцы чернеют к когтям, у земли кожа грязная
    k = np.clip((-.12 - p[:, 1:2]) / .22, 0, 1)
    k = np.floor((k + n[:, :1] * .14) * 6) / 6
    dirt = np.clip((.05 - p[:, 2:3]) / .05, 0, 1) * .45
    return c * (1 - .95 * np.clip(k, 0, 1)) * (1 - dirt)


# ---------- голова, локально: подбородок z=0, макушка z=.9, центр черепа y=0 ----------
interp = np.interp
Zs = [0, .10, .20, .365, .48, .60, .70, .82]
W = lambda z: interp(z, Zs, [.105, .180, .208, .226, .238, .240, .215, .15])
D0 = lambda z: interp(z, [0, .2, .36, .48, .58, .68, .74, .82], [.275, .285, .285, .29, .305, .288, .225, .06])
EYE = (.112, .50, .083, .074)


def eye_e(x, z):
    dx, dz = np.abs(x) - EYE[0], z - EYE[1]
    a = .06   # внешний край глаз чуть поднят: смотрит исподлобья
    u, w = dx * math.cos(a) + dz * math.sin(a), -dx * math.sin(a) + dz * math.cos(a)
    return np.sqrt((u / EYE[2]) ** 2 + (w / EYE[3]) ** 2)


def brow_z(x):
    # внутренние концы опущены к переносице, пик над глазом, хвост уходит к виску
    return interp(np.abs(x), [0, .03, .09, .15, .20, .24], [.556, .566, .596, .614, .600, .562])


def brow(x, z):
    d = z - brow_z(x)
    side = interp(abs(x), [0, .025, .07, .17, .24], [.030, .052, .064, .054, .032])
    # снизу дуга обрывается козырьком над глазницей, сверху плавно переходит в лоб
    return side * math.exp(-(d / (.050 if d > 0 else .017)) ** 2)


def seg_d(x, z, pts):
    """Расстояние до ломаной в плоскости лица (x по модулю)"""
    x, z = np.abs(x), np.asarray(z)
    best = np.full(np.shape(x), 9.)
    for (ax, az), (bx, bz) in zip(pts[:-1], pts[1:]):
        dx, dz = bx - ax, bz - az
        t = np.clip(((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz), 0, 1)
        best = np.minimum(best, np.hypot(x - ax - dx * t, z - az - dz * t))
    return best


FOLD = [(.046, .362), (.085, .338), (.128, .358), (.168, .402), (.200, .448)]       # носогубная складка
BAG = [(.045, .425), (.085, .398), (.13, .396), (.175, .425), (.205, .468)]         # мешок под глазом


# порезы на лице: (ломаная со знаком x, ширина). Четыре когтя наискось через бровь и глаз, один рассекает губу, старый шов на лбу
SCARS = [([(-.030, .735), (-.062, .640), (-.098, .575), (-.128, .455), (-.150, .385), (-.158, .300)], .0085),
         ([(-.078, .742), (-.108, .655), (-.142, .585), (-.172, .470), (-.186, .395)], .0070),
         ([(.020, .690), (-.006, .630), (-.026, .560)], .0055),
         ([(.080, .372), (.102, .318), (.112, .262)], .0075), ([(.118, .150), (.126, .100), (.120, .062)], .0070),
         ([(.128, .728), (.158, .690), (.196, .672)], .0055)]


def scar(x, z):
    """(глубина разреза 0..1, рваный край 0..1); x со знаком, числа или массивы"""
    x, z = np.asarray(x, float), np.asarray(z, float)
    cut, rim = np.zeros(np.shape(x)), np.zeros(np.shape(x))
    for pts, w in SCARS:
        best, along = np.full(np.shape(x), 9.), np.zeros(np.shape(x))
        n = len(pts) - 1
        for i, ((ax, az), (bx, bz)) in enumerate(zip(pts[:-1], pts[1:])):
            dx, dz = bx - ax, bz - az
            q = np.clip(((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz), 0, 1)
            d = np.hypot(x - ax - dx * q, z - az - dz * q)
            along = np.where(d < best, (i + q) / n, along)
            best = np.minimum(best, d)
        ww = w * (.35 + .65 * np.sin(math.pi * np.clip(along * .92 + .06, 0, 1)) ** .6)      # к концам сходит на нет
        cut = np.maximum(cut, np.exp(-(best / ww) ** 2))
        rim = np.maximum(rim, np.exp(-((best - ww * 2.0) / (ww * .8)) ** 2))
    return cut, rim


HOLLOW = [(.150, .372), (.182, .330), (.196, .270)]       # провал под скулой


def face_y(x, z):
    d = D0(z)
    ax = abs(x)
    y = d - (d - .09) * min(ax / W(z), 1) ** 2.7
    y -= .105 * math.exp(-eye_e(x, z) ** 4 * .8)
    y += .026 * math.exp(-(((ax - .150) / .050) ** 2 + ((z - .400) / .034) ** 2))    # яблоко щеки, поднятое улыбкой
    y -= .016 * math.exp(-(float(seg_d(x, z, FOLD)) / .011) ** 2)                    # складка
    y += .009 * math.exp(-(float(seg_d(x, z, BAG)) / .013) ** 2)                     # мешки
    y -= .014 * math.exp(-(((ax - .205) / .030) ** 2 + ((z - .665) / .045) ** 2))    # впалые виски
    y += .012 * math.exp(-(((ax - .075) / .055) ** 2 + ((z - .69) / .04) ** 2))      # лобные бугры
    y += brow(x, z)
    y += .015 * math.exp(-(float(seg_d(x, z, [(.120, .425), (.180, .452), (.225, .492)])) / .020) ** 2)   # острая скула
    y -= .024 * math.exp(-(((ax - .172) / .034) ** 2 + ((z - .205) / .070) ** 2))   # щека втянута между челюстями
    y += .012 * math.exp(-((ax / .055) ** 2 + ((z - .020) / .040) ** 2))            # подбородок клином
    cut, rim = scar(x, z)
    y += .007 * float(rim) - .013 * float(cut)
    return -y


def upper(t):
    return .205 * t, .238 + .152 * abs(t) ** 1.7


def lower(t):
    return .205 * t, .048 + .342 * abs(t) ** 1.25


def jaw(t):
    # мягкая дуга: округлый подбородок, угол челюсти уже скул
    x = .200 * t
    return x, .150 * abs(t) ** 2.1


def mouth_d(p):
    """Расстояние до линий губ (вниз по z)"""
    t = np.clip(np.abs(p[:, 0]) / .205, 0, 1)
    return np.minimum(np.abs(p[:, 2] - (.238 + .152 * t ** 1.7)), np.abs(p[:, 2] - (.048 + .342 * t ** 1.25)))


# вены: ломаные от глазниц и висков
VEINS = [[(.115, .418), (.120, .385), (.108, .350)], [(.150, .425), (.162, .392), (.158, .362), (.170, .335)],
         [(.200, .560), (.212, .610), (.200, .650), (.208, .700)], [(.200, .650), (.178, .680), (.172, .715)],
         [(.060, .615), (.052, .650), (.064, .690)], [(.196, .455), (.214, .425), (.218, .395)],
         [(.095, .060), (.120, .100), (.140, .165)], [(.120, .100), (.150, .118)]]


def blotch(p):
    """Крупные неровные пятна кожи"""
    x, z = p[:, 0], p[:, 2]
    return (np.sin(x * 31 + z * 17 + 1.3) + np.sin(x * -23 + z * 41 + .4) + np.sin(x * 53 - z * 29 + 2.1)) / 3


def tone(p):
    g = 1 - .26 * np.clip((np.abs(p[:, 0]) - .12) / .10, 0, 1)
    return g * (1 - .28 * np.clip((.30 - p[:, 2]) / .30, 0, 1)) * (1 + .075 * blotch(p))


def face_skin(p, n):
    # спокойнее шум, чем у рук: на лице должны читаться складки
    return SKIN_C * (.92 + .11 * (n[:, :1] * .4 + n[:, 1:2] * .6)) * tone(p)[:, None]


def eye_side(p):
    """Сторона лица и координаты относительно глаза; за краем лица щека продолжает ту же развёртку"""
    x = np.abs(p[:, 0]) + np.clip(p[:, 1] + .09, 0, None) * .8 * (p[:, 1] > -.09)
    return np.sign(p[:, 0]), x, p[:, 2]


def creep_lines():
    """Тёмные ветвящиеся жилки от края глазниц: у каждой стороны свои"""
    g = np.random.default_rng(77)
    out = {}
    for sg in (-1, 1):
        lines = []
        for a in np.concatenate([np.linspace(-172, -8, 13), np.linspace(18, 160, 6)]):     # вниз больше, вверх меньше
            a = math.radians(a + g.uniform(-6, 6))
            down = max(0, -math.sin(a))
            pt = np.array([EYE[0] + math.cos(a) * EYE[2] * 1.05, EYE[1] + math.sin(a) * EYE[3] * 1.05])
            todo = [(pt, a, .070 + .130 * down * g.uniform(.6, 1.15) + .045 * max(0, math.cos(a)), 1.)]
            while todo:
                q, ang, left, k = todo.pop()
                full = left
                while left > 0:
                    # жилки тянутся вниз, будто стекают
                    ang += g.uniform(-.42, .42) + .10 * math.sin(-math.pi / 2 - ang) * (down > .2)
                    w = q + np.array([math.cos(ang), math.sin(ang)]) * .013
                    f = k * (left / full) ** .6
                    lines.append((q, w, f))
                    if g.random() < .16 and k > .5 and left > .025:
                        todo.append((w, ang + g.choice([-1, 1]) * g.uniform(.5, .9), left * .55, k * .7))
                    q, left = w, left - .013
        out[sg] = lines
    return out


CREEP = creep_lines()


def eye_shadow(p, n):
    """0..1: насколько здесь черно от глаза"""
    sg, x, z = eye_side(p)
    e = eye_e(x, z)
    th = np.arctan2((z - EYE[1]) / EYE[3], (x - EYE[0]) / EYE[2])
    down = np.clip(-np.sin(th), 0, 1)
    out = np.clip(np.cos(th), 0, 1)
    # неровный край: языки разной длины, на двух сторонах разные
    w = .5 + .5 * np.sin(th * 7 + 1.9 * sg + .8 * np.sin(th * 3 - sg))
    w2 = .5 + .5 * np.sin(th * 17 - 1.1 * sg + e * 1.6)
    reach = 1.90 + 1.45 * down ** 1.2 + .55 * out + (.75 * w ** 2 + .35 * w2 ** 2) * (.45 + .75 * down)
    base = np.clip(1 - (e - 1.0) / (reach - 1.0), 0, 1) ** 1.35
    base = base * .94 + (n[:, 0] - .5) * .10 * (base > .02) + (n[:, 1] - .5) * .08 * (base > .02)
    vein = np.zeros(len(p))
    for side in (-1, 1):
        m = np.where(sg == side)[0]
        if not len(m):
            continue
        for a, b, f in CREEP[side]:
            d = b - a
            t = np.clip(((x[m] - a[0]) * d[0] + (z[m] - a[1]) * d[1]) / (d @ d), 0, 1)
            dist = np.hypot(x[m] - a[0] - d[0] * t, z[m] - a[1] - d[1] * t)
            vein[m] = np.maximum(vein[m], f * np.exp(-(dist / (.0036 + .0040 * f)) ** 2))
    s_ = 1 - (1 - np.clip(base, 0, 1)) * (1 - .94 * vein * (e > .95))
    return np.clip(np.round(s_ * 14) / 14, 0, 1)                                      # ступени, как в пиксельной текстуре


def shade_eye(c, p, n, power=1.):
    k = (eye_shadow(p, n) * power)[:, None]
    return c * (1 - k) + np.array([9, 7, 10.]) * k


# засохшие потёки с нижней губы: где и насколько длинный
DRIPS = [(-.158, .060), (-.112, .085), (-.064, .055), (-.018, .050), (.030, .060), (.078, .045), (.124, .100), (.160, .070)]


def wounds(c, p, n):
    x, z = p[:, 0], p[:, 2]
    skin_ = eye_e(x, z) > 1.22                                                     # в пустой глазнице резать нечего
    cut, rim = scar(x, z)
    c = mul(c, rim * .8 * skin_, (.58, .44, .47))                                  # старый воспалённый край
    c = mul(c, (n[:, 0] > .74) * rim * skin_, (1.5, 1.5, 1.5))                     # задранная кожа
    c = np.where(((cut > .42) & skin_)[:, None], np.array([28, 7, 8.]) * (.55 + .7 * n[:, :1]), c)
    c = np.where(((cut > .86) & skin_)[:, None], np.array([6, 2, 3.]), c)
    dry = np.zeros(len(p))
    for x0, ln in DRIPS:
        top = .050 + .342 * (abs(x0) / .205) ** 1.25
        run = np.clip((top - z) / ln, 0, 1)
        line = x0 + .012 * run * np.sign(x0) * -1 + .005 * np.sin(z * 70 + x0 * 90)
        dry = np.maximum(dry, np.exp(-((x - line) / (.0095 * (1 - .5 * run))) ** 2) * (z < top + .004) * (z > top - ln) * (1 - run ** 4))
    dry = np.maximum(dry, np.exp(-(mouth_d(p) / .019) ** 2) * (.45 + .55 * n[:, 1]) * .9)
    return mul(c, dry * .88, (.22, .11, .12))


def face_paint(p, n):
    x, z = np.abs(p[:, 0]), p[:, 2]
    c = face_skin(p, n)
    jit = (n[:, 0] - .5)
    e = eye_e(p[:, 0], z)
    b = z - brow_z(p[:, 0])
    # гребень надбровья светлее, над ним тень
    c = mul(c, ((b > -.008) & (b < .018)) * 1., (1.12, 1.11, 1.12))
    c = mul(c, np.exp(-((b - .040) / .012) ** 2), (.72, .70, .75))
    furrow = np.exp(-((x - .014) / .0045) ** 2) * ((b > -.012) & (b < .060))
    c = mul(c, furrow, (.56, .52, .55))
    for k, zz in enumerate((.655, .688, .722)):                                 # морщины лба
        d = z - (zz + .010 * np.cos(x * 16) - .02 * x)
        c = mul(c, np.exp(-(d / .0050) ** 2) * (x < .150 - k * .012) * .5, (.60, .57, .62))
    # запавшие глазницы: ступени, у самого края воспалённое веко
    below = z < EYE[1]
    c = mul(c, np.exp(-((e - 1.62) / .05) ** 2) * below * .85, (.54, .50, .53))  # складки под глазом
    c = mul(c, np.exp(-((e - 1.98) / .05) ** 2) * below * .65, (.66, .63, .66))
    for a, q in ((.20, .035), (-.15, .040), (-.55, .036)):                       # гусиные лапки
        c = mul(c, np.exp(-(seg_d(x, z, [(.198, .500 + a * .05), (.198 + q * math.cos(a), .500 + a * .05 + q * math.sin(a))]) / .0045) ** 2),
                (.50, .46, .50))
    for v in VEINS:
        c = mul(c, np.exp(-(seg_d(x, z, v) / .0052) ** 2) * (e > 1.3) * .85, (.70, .71, .79))
    c = mul(c, np.exp(-(seg_d(x, z, FOLD) / .0065) ** 2), (.46, .42, .45))        # носогубная складка
    c = mul(c, np.exp(-(seg_d(x, z, HOLLOW) / .028) ** 2) * .75, (.60, .57, .60)) # провал под скулой
    c = mul(c, np.exp(-(((x - .150) / .030) ** 2 + ((z - .405) / .018) ** 2)) * .85, (1.13, 1.10, 1.11))
    c = shade_eye(c, p, n)
    c = np.where((e + jit * .06 < 1.05)[:, None], np.array([2, 1, 2.]), c)
    c = wounds(c, p, n)
    # рот: натянутая потрескавшаяся кожа вокруг губ
    m = mouth_d(p)
    crack = (np.floor(p[:, 0] * HD).astype(int) % 3 == 0) * (n[:, 1] > .35)
    c = mul(c, (m < .034) * crack * .85, (.62, .55, .57))
    c = mul(c, np.clip(1 - m / .040, 0, 1), (.58, .53, .55))
    up = z > .238 + .152 * np.clip(x / .205, 0, 1) ** 1.7 - .004
    phil = np.exp(-((x - .012) / .005) ** 2) * up * (z < .30)                    # губной желобок
    c = mul(c, phil, (.66, .61, .63))
    return c


HEAD = (Matrix.Translation((0.0, -.40, 2.68))
        @ Matrix.Rotation(math.radians(9), 4, 'X') @ Matrix.Scale(1.10, 4))
HD = 96
_lx = np.linspace(0, .25, 400)
_ly = .285 - .195 * np.minimum(_lx / .242, 1) ** 2.7
_ll = np.concatenate([[0], np.cumsum(np.hypot(np.diff(_lx), np.diff(_ly)))])


def flat_u(x):
    """Длина дуги лица от середины: пиксели не растягиваются на боках"""
    return np.sign(x) * interp(np.abs(x), _lx, _ll)




def grid(rows, cols, fn, part, paint, center, dens=HD, mat=HEAD, sheet=None, smooth=True):
    """sheet: функция(вершина, s, t) -> (u, v) в блоках; весь кусок красится одним полотном"""
    st = [(i / (rows - 1), -1 + 2 * j / (cols - 1)) for i in range(rows) for j in range(cols)]
    vs = [fn(*a) for a in st]
    fs = [(i * cols + j, i * cols + j + 1, (i + 1) * cols + j + 1, (i + 1) * cols + j)
          for i in range(rows - 1) for j in range(cols - 1)]
    uv = [np.array(sheet(v, *a)) * dens for v, a in zip(vs, st)] if sheet else None
    add(part, vs, fs, paint, dens, mat, center, uv=uv, smooth=smooth)


front = lambda v, s, t: (float(flat_u(v[0])), v[2])


def f_face(s, t):
    top = .82 - .10 * abs(t) ** 3
    ux, uz = upper(t)
    z = top + (uz - top) * s
    w = W(z)
    x = t * (w + (.205 - w) * max(0, (s - .8) / .2))
    return x, face_y(x, z), z


def f_jaw(s, t):
    a, b = lower(t), jaw(t)
    x, z = a[0] + (b[0] - a[0]) * s, a[1] + (b[1] - a[1]) * s
    return x, face_y(x, z) - .008, z


axis = lambda fc: np.array([0, .05, fc[2]])
grid(42, 43, f_face, "head", face_paint, axis, sheet=front)
grid(12, 43, f_jaw, "jaw", face_paint, axis, sheet=front)


def f_under(s, t):  # низ челюсти, назад к черепу
    x, z = jaw(t)
    y0 = face_y(x, z) - .008
    return x * (1 - .12 * s), y0 + (.04 - y0) * s, z + (.30 - z * .75) * s * .9


grid(4, 43, f_under, "jaw", lambda p, n: skin(p, n) * .52, np.array([0, -.1, .45]))


# щека и угол челюсти: сплошная плоть от угла рта до уха, кость только угадывается
def flesh(p, n):
    y, z = p[:, 1], p[:, 2]
    c = face_skin(p, n) * (1 - .16 * np.clip((y + .09) / .12, 0, 1))[:, None]    # к уху чуть темнее
    # дуги растянутой кожи за углом рта
    d = np.hypot((y + .100) / 1.0, (z - .385) / 1.5)
    for q, k in ((.030, .8), (.054, .4)):
        c = mul(c, np.exp(-((d - q) / .0050) ** 2) * (y > -.092) * (y < -.040) * k, (.50, .43, .46))
    return shade_eye(mul(c, np.exp(-(d / .018) ** 2), (.54, .50, .52)), p, n)


for sg in (-1, 1):
    rs = []
    for z in (.128, .140, .160, .19, .225, .26, .30, .34, .39, .425, .46):
        if z > .39:
            xa = .205 + (W(z) - .205) * min(1, (z - .39) / .066)
        else:
            xa = .200 + .005 * np.clip((z - .15) / .24, 0, 1)
        ya = face_y(xa, z) - (.008 if z <= .39 else 0)
        tuck = interp(z, [.128, .140, .160, .19], [.030, .012, .003, 0])   # низ скруглён
        xa -= tuck
        xb = interp(z, [.128, .16, .225, .34, .46], [.172, .192, .205, .214, .226]) - tuck * .3
        yb = interp(z, [.128, .16, .225, .34, .46], [-.045, -.020, .004, .022, .032])
        ring = []
        for u in (0, .25, .5, .75, 1):
            ring.append((sg * (xa + (xb - xa) * u + .009 * math.sin(math.pi * u)), ya + (yb - ya) * u, z + .012 * u * (z < .2)))
        ring += [(sg * xb * .72, yb + .045, z + .012), (sg * xa * .55, -.02, z + .01)]
        rs.append(ring)
    # снаружи полотно в той же сетке, что и лицо; внутри чуть утопленное тело, чтобы не было дыр
    outer = [q[:5] for q in rs]
    vs = [v for q in outer for v in q]
    uv = []
    for q in outer:
        u = abs(float(flat_u(q[0][0])))
        for k, v in enumerate(q):
            if k:
                u += math.hypot(v[0] - q[k - 1][0], v[1] - q[k - 1][1])
            uv.append((sg * u * HD, v[2] * HD))
    fs = [(5 * i + j, 5 * i + j + 1, 5 * i + j + 6, 5 * i + j + 5) for i in range(len(outer) - 1) for j in range(4)]
    add("jaw", vs, fs, flesh, HD, HEAD, axis, uv=uv, smooth=True)
    rings("jaw", [[(x - sg * .002, y + .001, z + .001) for x, y, z in q] for q in rs], flesh, HD, HEAD)


def f_side(sg):
    def f(s, t):  # бок лица за скулой
        z = .43 + (.72 - .43) * (t + 1) / 2
        x0 = W(z)
        y0 = face_y(x0, z)
        return sg * x0 * (1 - .10 * s), y0 + (.10 - y0) * s, z
    return f


for sg in (-1, 1):
    grid(3, 7, f_side(sg), "head", lambda p, n: flesh(p, n) * .94, axis,
         sheet=lambda v, s, t, sg=sg: (sg * (abs(float(flat_u(W(v[2])))) + .17 * s), v[2]))


def f_roof(s, t):  # пасть: верх, задник, низ
    a, b = upper(t), lower(t)
    ya, yb = face_y(*a), face_y(*b) - .008
    if s < .3:
        return a[0], ya, a[1]
    if s < .6:
        return a[0] * .85, ya + .17 * (1 - abs(t) ** 4) + .012, a[1] + .02 * (1 - abs(t))
    if s < .9:
        return b[0] * .85, yb + .17 * (1 - abs(t) ** 4) + .012, b[1] + .11 * (1 - abs(t))
    return b[0], yb, b[1]


grid(4, 23, f_roof, "head", BLACK, np.array([0, -.9, .2]))


ROUND = [(-.30, .98), (.10, 1.0), (.42, .97), (.64, .86), (.80, .68), (.91, .46), (.975, .22)]
FANG = [(-.30, .98), (.10, 1.0), (.36, .90), (.58, .72), (.77, .50), (.90, .31), (.972, .15)]


def tooth(part, base, direction, length, w, out, fang=False):
    base, d = np.array(base, float), np.array(direction, float)
    d /= np.linalg.norm(d)
    s = np.cross(d, out)
    s /= np.linalg.norm(s)
    o = np.cross(s, d)
    rs = []
    for h, k in ((FANG if fang else ROUND) if tooth.dark == 1 else FANG[1::2]):
        c = base + d * length * h
        rs.append([c + s * w * k * .5 * math.cos(q) + o * w * (.25 + .75 * k) * k * .36 * math.sin(q)
                   for q in np.linspace(0, 2 * math.pi, 10 if tooth.dark == 1 else 5, endpoint=False)])

    def paint(p, n):
        h = np.clip(((p - base) @ d) / length, 0, 1)[:, None]
        root = np.array([58, 22, 20.])                                             # у десны бурые
        mid_ = np.array([196, 176, 128.])
        tip = np.array([244, 238, 212.])
        c = np.where(h < .35, root + (mid_ - root) * np.clip(h / .35, 0, 1), mid_ + (tip - mid_) * np.clip((h - .35) / .5, 0, 1))
        return c * (.80 + .28 * n[:, :1]) * (dark if (dark := getattr(tooth, "dark", 1.)) else 1)
    rings(part, rs, paint, 90, HEAD, smooth=True)


def tooth_row(part, curve, n, sign, dy, scale=1., inset=0., broken=(), wild=.22):
    # равный шаг по длине дуги
    ts = np.linspace(-.95, .95, 400)
    pts = np.array([[curve(t)[0], face_y(*curve(t)) + dy, curve(t)[1]] for t in ts])
    L = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(pts, axis=0), axis=1))])
    step = L[-1] / n
    for i in range(n):
        t = interp((i + .5) * step, L, ts)
        x, z = curve(t)
        y = face_y(x, z) + dy
        x *= 1 - .05 * abs(t) - inset
        big = (1 - .34 * abs(t) ** 1.6) * teeth.uniform(1 - wild, 1 + wild)
        gap = upper(t)[1] - lower(t)[1]
        fang = i in (n // 2 - 3, n // 2 + 3) if sign < 0 else i in (n // 2 - 4, n // 2 + 4)      # клыки длиннее остальных
        ln = min(.066 * big, gap * .46) * scale * (1.45 if fang else 1)
        if i in broken:
            ln *= .40                                                               # обломок
        lean = teeth.uniform(-.16, .16)
        tooth(part, (x, y - .004 * teeth.uniform(-1, 1), z), (-.16 * t * (1 if sign < 0 else .6) + lean, .05 + teeth.uniform(-.10, .06), sign), ln,
              step * (1.04 if fang else .90 * teeth.uniform(.84, 1.08)) * (1 - inset), (x * 2.2, -1, 0), i not in broken)


teeth = np.random.default_rng(41)      # свой, чтобы зубы не сдвинули рисунок остальной текстуры
tooth.dark = 1.
tooth_row("head", upper, 23, -1, .024, broken=(6, 15))
tooth_row("jaw", lower, 21, 1, .020, broken=(8, 17))
tooth.dark = .48                       # второй ряд сидит глубже и торчит между первыми
tooth_row("head", upper, 15, -1, .058, .95, .06, wild=.35)
tooth_row("jaw", lower, 13, 1, .052, .85, .06, wild=.35)


def lip_paint(p, n):
    c = np.array([42, 33, 36.]) * (.66 + .44 * n[:, :1])
    return np.where((n[:, 1:2] > .80), c * .42, c)                               # трещины


def gum_paint(p, n):
    c = np.array([46, 13, 15.]) * (.52 + .60 * n[:, 1:2])                         # воспалённые
    return c


for part, curve, sign, off in (("head", upper, -1, 0.), ("jaw", lower, 1, -.008)):
    ts = np.linspace(-1, 1, 33)
    limb(part, [(curve(t)[0], face_y(*curve(t)) + off + .002, curve(t)[1] - sign * .001) for t in ts],
         [(.018 - .009 * abs(t) ** 3, .0125 - .007 * abs(t) ** 2) for t in ts], lip_paint, HD, (0, 1, 0), HEAD, .30, True)

    def f_gum(s, t, curve=curve, sign=sign, off=off):
        t *= .97
        x, z = curve(t)
        gap = upper(t)[1] - lower(t)[1]
        # край десны волнистый: заходит между зубами
        h = min(.024, gap * .20) * (.85 + .15 * math.cos(t * 23 * math.pi))
        return x * (1 - .045 * abs(t)), face_y(x, z) + off + .013 + .010 * s, z + sign * h * s
    grid(3, 47, f_gum, part, gum_paint, np.array([0, .3, .2]))

# нос: длинный, с горбинкой, крючком, с крыльями и ноздрями
NOSE = [(.600, .012, .026, .010), (.550, .030, .021, .008), (.505, .050, .019, .008), (.470, .066, .022, .010), (.435, .071, .024, .010),
        (.395, .078, .026, .010), (.355, .090, .030, .012), (.325, .102, .034, .014), (.305, .104, .034, .014), (.294, .092, .028, .011)]
rs = []
for z, d, wb, wt in NOSE:
    y = -float(D0(z))
    half = [(wb, y + .030, 0), (wb * .92, y - d * .32, 0), (wt * 1.75, y - d * .78, 0), (wt * .75, y - d, 0)]
    dr = .016 if z < .33 else 0                                                  # кончик опущен
    left = [(-a, b, z - dr * max(0, (y - b) / d)) for a, b, _ in half]
    right = [(a, b, z - dr * max(0, (y - b) / d)) for a, b, _ in half[::-1]]
    rs.append(left + right)


def nose_paint(p, n):
    c = face_skin(p, n) * 1.08
    x, z = np.abs(p[:, 0]), p[:, 2]
    c = mul(c, np.clip((x - .012) / .016, 0, 1), (.66, .62, .65))
    c = mul(c, np.exp(-((z - .315) / .030) ** 2) * .6, (.88, .84, .85))
    c = mul(c, (z < .292) * 1., (.40, .32, .35))
    c = mul(c, np.exp(-((z - .552) / .005) ** 2), (.64, .61, .63))
    return shade_eye(c, p, n, .52)


rings("head", rs, nose_paint, HD, HEAD, smooth=True)


def blob(part, c, rad, paint, dens=HD, nu=8, nv=5):
    q = []
    for i in range(1, nv):
        a = math.pi * i / nv
        q.append([(c[0] + rad[0] * math.sin(a) * math.cos(b), c[1] + rad[1] * math.sin(a) * math.sin(b), c[2] + rad[2] * math.cos(a))
                  for b in np.linspace(0, 2 * math.pi, nu, endpoint=False)])
    rings(part, q, paint, dens, HEAD, smooth=True)


for sg in (-1, 1):
    y0 = -float(D0(.315))
    blob("head", (sg * .031, y0 - .024, .316), (.015, .042, .019), nose_paint)
    box("head", (sg * .018, y0 - .052, .2895), (.015, .036, .010), BLACK, (math.radians(-8), 0, sg * math.radians(10)), dens=HD, mat=HEAD)

# уши: завиток, углублённая раковина, мочка, острый кончик
EAR = [(.000, -.095), (.036, -.094), (.074, -.060), (.100, -.005), (.118, .055), (.150, .125), (.208, .225), (.122, .172), (.058, .136), (.008, .098), (-.014, .030), (-.012, -.040)]
for sg in (-1, 1):
    e1 = np.array([sg * .66, .75, .0])
    e2 = np.array([sg * .16, .02, .985])
    en = np.cross(e1, e2) * sg                                                  # наружу-вперёд
    en = en if en[1] < 0 else -en
    o0 = np.array([sg * .218, -.012, .435])
    P3 = lambda a, b, h: o0 + e1 * a + e2 * b + en * h
    mid = np.array([.050, .028])
    out_f = [P3(a, b, .010) for a, b in EAR]
    out_b = [P3(a, b, -.012) for a, b in EAR]
    rim = [P3(*(mid + (np.array(q) - mid) * .76), .012) for q in EAR]
    con = [P3(*(mid + (np.array(q) - mid) * .60), -.008) for q in EAR]
    K = len(EAR)
    vs = out_b + out_f + rim + con + [P3(*mid, -.020), P3(*mid, -.030)]
    fs = []
    for i in range(K):
        j = (i + 1) % K
        fs += [(i, j, K + j, K + i), (K + i, K + j, 2 * K + j, 2 * K + i), (2 * K + i, 2 * K + j, 3 * K + j, 3 * K + i),
               (3 * K + i, 3 * K + j, 4 * K), (j, i, 4 * K + 1)]

    def ear(p, n, o0=o0, e1=e1, e2=e2, mid=mid):
        a, b = (p - o0) @ e1, (p - o0) @ e2
        c = SKIN_C * (.80 + .12 * n[:, 1:2])
        h = (p - o0) @ en
        c = mul(c, np.clip((.006 - h) / .016, 0, 1), (.50, .44, .46))             # раковина темнее и краснее
        c = mul(c, np.clip((b - .12) / .08, 0, 1), (.78, .73, .75))               # кончик
        return mul(c, np.exp(-(np.hypot(a - .030, b + .005) / .016) ** 2), (.08, .05, .06))
    # нормали: лицевая сторона к en, задняя наоборот
    v = np.array(vs)
    good = []
    for q in fs:
        q = list(q)
        nn = newell(v[q])
        fc = v[q].mean(0)
        if q[-1] == 4 * K + 1:
            want = -en
        elif max(q) < 2 * K:
            want = fc - P3(*mid, 0)
        else:
            want = en
        good.append(q if np.dot(nn, want) > 0 else q[::-1])
    add("head", vs, good, ear, HD, HEAD, flip=False, smooth=True)

# волосы: гранёный череп, линия роста получается пересечением с лицом
vs, fs = [], []
NU, NV = 20, 12
for i in range(NV + 1):
    ph = math.pi * i / NV
    for j in range(NU):
        th = 2 * math.pi * j / NU
        vs.append((.272 * math.sin(ph) * math.cos(th), .05 + .30 * math.sin(ph) * math.sin(th), .605 + .30 * math.cos(ph)))
for i in range(NV):
    for j in range(NU):
        a, b, c, d = i * NU + j, i * NU + (j + 1) % NU, (i + 1) * NU + (j + 1) % NU, (i + 1) * NU + j
        fs.append((a, d, c) if i == 0 else ((a, b, d) if i == NV - 1 else (a, b, c, d)))
# спереди под лицом череп не нужен: иначе виден в глазницах
fs = [f for f in fs if not (np.mean([vs[i][1] for i in f]) < -.06 and np.mean([vs[i][2] for i in f]) < .64)]
add("head", vs, fs, HAIR, 40, HEAD, (0, .05, .605))

# объёмные волосы: каждая прядь - отдельная изогнутая форма, уложены слоями назад
def scalp(phi, a, h):
    """phi: вбок, a: 0 = лоб, 90 = макушка, 180 = затылок (градусы), h: высота над черепом"""
    phi, a = math.radians(phi), math.radians(a)
    return np.array([(.268 + h) * math.sin(phi), .05 - (.296 + h) * math.cos(phi) * math.cos(a),
                     .605 + (.296 + h) * math.cos(phi) * math.sin(a)])


def lock(phi, a0, a1, w, thick, lift, drift=0, tip=.02, drop=0.):
    n = 7
    pts, sz = [], []
    for i in range(n):
        k = i / (n - 1)
        h = -.030 * (1 - k) ** 4 + lift * math.sin(math.pi * min(1, .06 + k * .86)) ** .7 + tip * k ** 3
        q = scalp(phi + drift * k, a0 + (a1 - a0) * k, h)
        q[2] -= drop * k ** 2
        pts.append(q)
        g = (.30 + .70 * math.sin(math.pi * min(.5, .02 + k * 1.1))) * (1 - k ** 2.2 * .90)
        sz.append((w * g, thick * g))
    ph, am = math.radians(phi), math.radians((a0 + a1) / 2)
    side = (math.cos(ph), math.sin(ph) * math.cos(am), -math.sin(ph) * math.sin(am))
    tone = rng.uniform(.72, 1.35)
    c0 = np.array([0, .05, .605])

    def paint(p, nn):
        d = np.linalg.norm((p - c0) / np.array([.268, .296, .296]), axis=1)
        top = np.clip((d - 1.0) / .22, 0, 1)[:, None]         # в глубине темно, гребень пряди светлее
        return np.array([25, 22, 25.]) * tone * (.45 + 1.0 * top) * (.80 + .40 * nn[:, :1])
    limb("head", pts, sz, paint, 44, side, HEAD, .28)


J = lambda v: rng.uniform(-v, v)
# затылок (нижний слой), макушка, чёлка назад (верхний слой)
for phi in np.linspace(-68, 68, 13):
    lock(phi + J(3), 112 + J(9), 208 + J(12), .084 * rng.uniform(.8, 1.2), .056, .034 + J(.012), J(9), .040, .05)
for phi in np.linspace(-64, 64, 14):
    lock(phi + J(4), 62 + J(10), 152 + J(16), .078 * rng.uniform(.75, 1.25), .056, .046 + J(.014), J(12), .040)
for phi in np.linspace(-64, 64, 17):
    a0 = 24 + abs(phi) * .06
    lock(phi + J(2), a0 + J(4), a0 + 78 + J(16), .064 * rng.uniform(.75, 1.3), .052, .050 + J(.014), phi * .10 + J(9), .045)
# виски: зачёсаны назад над ухом и за ухо
for sg in (-1, 1):
    for z0, z1, y0, ln in ((.70, .62, -.10, .36), (.645, .52, -.085, .34), (.59, .42, -.055, .30)):
        pts, sz = [], []
        for k in np.linspace(0, 1, 5):
            y = y0 + ln * k
            z = z0 + (z1 - z0) * k ** 1.3
            e = max(.02, 1 - ((y - .05) / .296) ** 2 - ((z - .605) / .296) ** 2)
            pts.append((sg * (.268 * math.sqrt(e) + .004 + .026 * math.sin(math.pi * k)), y, z))
            g = (.35 + .65 * min(1, k * 3)) * (1 - k ** 2.5 * .88)
            sz.append((.046 * g, .080 * g))
        limb("head", pts, sz, HAIR, 44, (1, 0, 0), HEAD, .28)
# несколько прядей выбились на лоб
for x, ln, dx in ((-.085, .115, -.030), (-.045, .075, -.008), (.060, .100, .028)):
    pts = []
    for k in (0, .35, .7, 1):
        z = .755 - ln * k
        xx = x + dx * k
        pts.append((xx, min(face_y(xx, z), -.20) - .030 * math.sin(math.pi * (.25 + .6 * k)) - .006, z))
    limb("head", pts, [(.034, .030), (.030, .024), (.020, .016), (.005, .005)], HAIR, 44, mat=HEAD)
# длинные сальные пряди сзади
for x, y, ln, dx in ((-.215, .13, .56, -.02), (-.18, .20, .66, .01), (-.12, .26, .50, 0), (-.05, .29, .58, 0),
                     (.215, .13, .44, .02), (.18, .20, .60, -.01), (.12, .26, .54, 0), (.04, .29, .48, 0)):
    limb("head", [(x, y, .55), (x * 1.09, y + .02, .55 - ln * .35), (x * 1.06 + dx, y, .55 - ln * .7), (x + dx, y - .02, .55 - ln)],
         [(.062, .042), (.055, .036), (.036, .024), (.006, .006)], HAIR, 44, mat=HEAD, ch=.28)

# ---------- тело: пальто застёгнуто доверху, плечи покатые ----------
# шея - отдельная часть: от груди к черепу гнётся по всей длине (Skeleton.neckShare)
K = np.linspace(0, 1, 9)
limb("neck", [(0, .10 - .40 * k, 2.98 + .13 * k) for k in K], [(.215 - .045 * math.sin(math.pi * k * .8), .225 - .045 * math.sin(math.pi * k * .8)) for k in K],
     lambda p, n: skin(p, n) * .62, 34, ch=.30, smooth=True)
for sg in (-1, 1):                                                              # жилы от ушей к ключицам
    limb("neck", [(sg * (.082 - .030 * (1 - k)), -.002 - .30 * k - .075 * (1 - k), 2.95 + .10 * k) for k in K], [(.030, .030)] * 9, lambda p, n: skin(p, n) * .56, 34, ch=.30, smooth=True)


def oval(z, yc, hx, front, back, n=24):
    out = []
    for q in np.linspace(0, 2 * math.pi, n, endpoint=False) + math.pi / n:
        c, w = math.cos(q), math.sin(q)
        k = 2 / 2.7
        out.append(np.array([hx * np.sign(c) * abs(c) ** k, yc + (back if w > 0 else front) * np.sign(w) * abs(w) ** k, z]))
    return out


SPINE = [(1.90, .030, .205, .140, .140), (2.12, .030, .226, .148, .148), (2.35, .042, .238, .154, .158), (2.52, .055, .256, .162, .172),
         (2.68, .070, .282, .176, .188), (2.82, .084, .310, .190, .200), (2.95, .094, .334, .200, .204), (3.06, .096, .342, .202, .196),
         (3.14, .090, .330, .192, .178), (3.205, .078, .284, .172, .158), (3.255, .062, .214, .150, .136), (3.290, .046, .128, .124, .112)]
rings("body", [oval(*q) for q in SPINE], COAT, smooth=True)
rings("body", [octo(*r) for r in ((1.74, .03, .16, .115), (1.92, .03, .17, .120))], pants)
# стоячий воротник охватывает шею, спереди запахнут
col = []
for z, k, lean, low in ((3.215, 1.16, .000, .040), (3.285, 1.10, -.022, .060), (3.365, 1.12, -.050, .080), (3.367, 1.01, -.050, .080), (3.280, .97, -.018, .060)):
    col.append([np.array([.158 * k * math.cos(q), .012 + lean + .150 * k * math.sin(q), z - low * ((1 - math.sin(q)) / 2) ** 1.4]) for q in np.linspace(0, 2 * math.pi, 20, endpoint=False)])
rings("body", col[:3], EDGE, caps=False, smooth=True)
rings("body", col[2:4], EDGE, caps=False)
v = np.array(col[3] + col[4])
fs = [[j, (j + 1) % 20, 20 + (j + 1) % 20, 20 + j] for j in range(20)]
add("body", v, [f if np.dot(newell(v[f]), np.array([0, 0, 3.3]) - v[f].mean(0)) > 0 else f[::-1] for f in fs], COAT_IN, 28, flip=False)


def front_y(z):
    """Перед пальто: у торса и у подола одна поверхность"""
    if z >= 2.2:
        zs = [q[0] for q in SPINE]
        return float(interp(z, zs, [q[1] - q[3] for q in SPINE]))
    s = (2.2 - z) / .85
    return .030 - (.156 + .062 * s)


# борт: правая пола лежит на левой, край виден строчкой
def panel(part, zs, thick=.017):
    rs = []
    for z in zs:
        y = front_y(z)
        a, b = interp(z, [1.35, 2.2, 3.0, 3.2], [.128, .118, .138, .100]), interp(z, [1.35, 2.2, 3.0, 3.2], [.118, .110, .132, .096])
        bow = lambda x: .050 * (abs(x) / .24) ** 2
        xs = [-a, -a * .5, 0, b * .5, b]
        rs.append([np.array([x, y + bow(x) - thick, z]) for x in xs] + [np.array([x, y + bow(x) + .03, z]) for x in xs[::-1]])
    rings(part, rs, cloth((27, 26, 30), .08, .34), caps=False)


panel("body", (3.19, 3.10, 2.95, 2.75, 2.55, 2.35, 2.17))
panel("coat", (2.27, 2.20, 1.95, 1.70, 1.50, 1.365), .013)


def button(part, x, z, r=.027):
    y = front_y(z) + .050 * (abs(x) / .24) ** 2 - .016
    rs = [[(x + r * k * math.cos(q), y - h, z + r * k * math.sin(q)) for q in np.linspace(0, 2 * math.pi, 8, endpoint=False)] for h, k in ((-.004, 1.), (.008, 1.), (.017, .72), (.021, .28))]
    rings(part, rs, silver, 90, smooth=True)


for i, z in enumerate((3.02, 2.84, 2.66, 2.48, 2.30, 2.10, 1.90, 1.70)):
    for sg in (-1, 1):
        if (i, sg) == (0, -1):
            continue                                                            # одной не хватает: торчит нитка
        button("body" if z > 2.2 else "coat", sg * interp(z, [1.7, 2.3, 3.0], [.076, .080, .098]), z - (.018 if (i, sg) == (5, 1) else 0))
y = front_y(3.02)
limb("body", [(-.098, y - .008, 3.02), (-.100, y - .024, 3.005), (-.094, y - .026, 2.975)], [(.007, .007), (.006, .006), (.003, .003)], EDGE, 60)

# полы: сплошной колокол до колен, сзади разрез
N, HEM = 32, 1.36
hem = HEM + rng.uniform(-.014, .014, N + 1)
torn = np.random.default_rng(5)
for k in torn.choice(np.r_[2:13, 20:31], 11, replace=False):      # выдранные клинья; спереди край держит борт
    hem[k] += torn.uniform(.05, .17)


def skirt(k, z, inner=0.):
    s = (2.20 - z) / .85
    vent = math.radians(2 + 9 * max(0, s - .35) / .65)
    a = math.pi / 2 + vent + (2 * math.pi - 2 * vent) * k / N
    hx, hy = .232 + .082 * s ** 1.1 - inner, .156 + .062 * s - inner
    wave = 1 + .022 * s * math.sin(k * 2 * math.pi / N * 9)                     # складки ткани
    c, w = math.cos(a), math.sin(a)
    e = 2 / 2.5
    return np.array([hx * wave * np.sign(c) * abs(c) ** e, .030 + hy * wave * np.sign(w) * abs(w) ** e, z])


lev = [0, .22, .45, .70, 1.]
grid_ = lambda inner: [skirt(k, 2.20 - (2.20 - hem[k]) * q, inner) for q in lev for k in range(N + 1)]
fs = [(i * (N + 1) + k, i * (N + 1) + k + 1, (i + 1) * (N + 1) + k + 1, (i + 1) * (N + 1) + k) for i in range(len(lev) - 1) for k in range(N)]
ax = lambda fc: np.array([0, .03, fc[2]])
add("coat", grid_(0), fs, COAT, 28, None, ax, smooth=True)
vi = np.array(grid_(.016))
add("coat", vi, [f if np.dot(newell(vi[list(f)]), vi[list(f)].mean(0) - ax(vi[list(f)].mean(0))) < 0 else f[::-1] for f in fs], COAT_IN, 28, flip=False)
vo = np.array(grid_(0))
b0 = (len(lev) - 1) * (N + 1)
add("coat", np.concatenate([vo[b0:], vi[b0:]]), [(k, k + 1, N + 2 + k, N + 1 + k) for k in range(N)], EDGE, 28, None, lambda fc: fc + [0, 0, 1])

# ---------- руки и ноги ----------
for sg, sd in ((-1, "l"), (1, "r")):
    P = lambda x, y, z: (sg * x, y, z)
    # сустав под рукавом: поднятая рука не отрывается от тела
    limb("body", [P(.20, .085, 3.01), P(.33, .080, 3.03), P(.42, .078, 3.02), P(.475, .078, 3.00)], [(.22, .25), (.215, .235), (.19, .21), (.09, .11)], COAT, side=(0, 1, 0), ch=.30, smooth=True)
    # плечо продолжает покатую линию воротника
    sleeve = []
    for z, x, hx, hy in ((3.200, .318, .030, .045), (3.188, .330, .072, .085), (3.158, .350, .100, .118), (3.105, .373, .114, .134), (3.030, .390, .114, .134),
                         (2.900, .404, .104, .120), (2.700, .414, .094, .106), (2.540, .421, .086, .095), (2.460, .424, .080, .086)):
        sleeve.append([np.array(P(x, .078 - .028 * max(0, 3.0 - z) / .54, z)) + [hx * math.cos(q), hy * math.sin(q), 0] for q in np.linspace(0, 2 * math.pi, 14, endpoint=False) + math.pi / 14])
    rings(f"arm_{sd}", sleeve, COAT, smooth=True)
    limb(f"forearm_{sd}", [P(.424, .050, 2.53), P(.440, .032, 2.35), P(.466, .000, 2.10), P(.492, -.035, 1.85), P(.505, -.064, 1.655)],
         [(.150, .162), (.160, .170), (.160, .170), (.166, .176), (.178, .188)], COAT, ch=.30, smooth=True)
    limb(f"forearm_{sd}", [P(.504, -.062, 1.672), P(.506, -.066, 1.640)], [(.186, .196), (.186, .196)], EDGE, ch=.30)
    limb(f"forearm_{sd}", [P(.500, -.052, 1.74), P(.507, -.071, 1.60), P(.512, -.085, 1.47)], [(.112, .116), (.108, .112), (.056, .056)], skin, 34, ch=.30, smooth=True)
    for k in range(3):                                                          # три пуговицы на обшлаге
        c = np.array(P(.592 - .004 * k, -.040 - .002 * k, 1.70 + .055 * k))
        rings(f"forearm_{sd}", [[c + [sg * h, .015 * w * math.cos(q), .015 * w * math.sin(q)] for q in np.linspace(0, 2 * math.pi, 6, endpoint=False)] for h, w in ((-.012, 1), (.004, 1), (.009, .5))], silver, 90)

    # кисть крупнее и тоньше, чем у Intruder: длинные пальцы с узлами суставов
    a = math.radians(40)
    f_ = np.array([sg * math.sin(a), math.cos(a), 0])
    q_ = np.array([-sg * math.cos(a), math.sin(a), 0])
    c0 = np.array(P(.512, -.085, 1.46))
    sx = np.array([sg, 0, 0.])
    limb(f"hand_{sd}", [P(.505, -.066, 1.66), P(.508, -.075, 1.56), c0 + [0, 0, .01], c0 + [0, 0, -.06], c0 + [0, 0, -.13], c0 + [0, 0, -.20], c0 + q_ * .012 + [0, 0, -.27]],
         [(.104, .108), (.096, .100), (.106, .096), (.148, .092), (.190, .088), (.214, .082), (.212, .066)],
         hand_skin, 34, [sx * (1 - k) + f_ * k for k in (0, .15, .5, .8, 1, 1, 1)], ch=.30, smooth=True)
    for k, (o, ln, spread) in enumerate(((-.086, .44, -.95), (-.029, .53, -.30), (.029, .51, .35), (.086, .41, 1.05))):
        b = c0 + f_ * o + q_ * .012 + np.array([0, 0, -.250])
        sp = f_ * spread * .062
        at = lambda t, g: b + sp * t + q_ * g + [0, 0, -ln * t]
        limb(f"hand_{sd}", [b, at(.17, .004), at(.34, .016), at(.40, .020), at(.62, .046), at(.68, .054), at(.80, .076), at(1, .128)],
             [(.052, .056), (.033, .036), (.046, .052), (.042, .048), (.030, .033), (.038, .043), (.024, .026), (.012, .012)], hand_skin, 34, f_, ch=.24, smooth=True)
        limb(f"hand_{sd}", [at(.80, .070), at(.90, .098), at(1.02, .150), at(1.10, .212)], [(.030, .026), (.030, .030), (.019, .024), (.003, .004)], nail, 40, f_, ch=.24, smooth=True)
    b = c0 - f_ * .050 + np.array([0, 0, -.075])
    limb(f"hand_{sd}", [b, b - f_ * .066 + q_ * .022 + [0, 0, -.09], b - f_ * .108 + q_ * .055 + [0, 0, -.20], b - f_ * .118 + q_ * .080 + [0, 0, -.27], b - f_ * .104 + q_ * .112 + [0, 0, -.37]],
         [(.064, .066), (.050, .052), (.040, .042), (.028, .028), (.005, .005)], hand_skin, 34, f_, ch=.24, smooth=True)
    # жилы на тыльной стороне
    for o in (-.058, 0, .058):
        limb(f"hand_{sd}", [c0 + f_ * o * .5 - q_ * .043 + [0, 0, -.07], c0 + f_ * o * .9 - q_ * .043 + [0, 0, -.16], c0 + f_ * o * 1.15 - q_ * .031 + [0, 0, -.25]],
             [(.009, .008), (.011, .010), (.007, .006)], lambda p, n: skin(p, n) * .86, 34, f_)

    limb(f"leg_{sd}", [P(.088, .03, 1.86), P(.125, .00, 1.52), P(.165, -.04, 1.15)], [(.176, .200), (.160, .176), (.142, .152)], pants, 40, ch=.26, smooth=True)
    limb(f"shin_{sd}", [P(.165, -.04, 1.20), P(.178, -.018, .98), P(.192, .012, .72), P(.212, .05, .27)], [(.140, .150), (.140, .154), (.132, .146), (.138, .150)], pants, 40, ch=.26, smooth=True)
    # узкие сапоги: голенище, каблук, вытянутый нос
    out_ = math.radians(8)
    fw = np.array([sg * math.sin(out_), -math.cos(out_), 0])
    s_ = np.array([math.cos(out_), sg * math.sin(out_), 0])
    h0 = np.array(P(.214, .085, 0))
    up_v = np.array([0, 0, 1.])
    limb(f"boot_{sd}", [P(.211, .049, .33), P(.213, .050, .18), P(.215, .052, .07)], [(.156, .168), (.142, .160), (.150, .176)], BOOT, ch=.26, smooth=True)
    limb(f"boot_{sd}", [h0 - fw * .055 + up_v * .085, h0 + fw * .06 + up_v * .092, h0 + fw * .17 + up_v * .080, h0 + fw * .27 + up_v * .062, h0 + fw * .355 + up_v * .046],
         [(.110, .100), (.150, .122), (.164, .098), (.140, .066), (.050, .034)], BOOT, 28, s_, ch=.26, smooth=True)
    limb(f"boot_{sd}", [h0 + fw * .09 + up_v * .020, h0 + fw * .18 + up_v * .016, h0 + fw * .27 + up_v * .014, h0 + fw * .362 + up_v * .016],
         [(.120, .028), (.174, .028), (.150, .028), (.056, .024)], SOLE, 28, s_)
    box(f"boot_{sd}", h0 + fw * .005 + up_v * .026, (.130, .120, .052), SOLE, (0, 0, sg * out_), 1.08)

# ---------- лапы: стоят на месте ботинок, игра показывает одно из двух ----------
for sg, sd in ((-1, "l"), (1, "r")):
    P = lambda x, y, z: np.array((sg * x, y, z), float)
    out_ = math.radians(8)
    f_ = np.array([sg * math.sin(out_), -math.cos(out_), 0])     # куда смотрит стопа
    s_ = np.array([math.cos(out_), sg * math.sin(out_), 0])      # поперёк, к +X
    paw = f"paw_{sd}"
    h0 = P(.215, .085, 0)                                        # пятка
    up = np.array([0, 0, 1.])
    # худая щиколотка выходит из штанины и садится на пятку
    limb(paw, [P(.212, .05, .40), P(.213, .052, .27), P(.214, .060, .15), P(.215, .066, .055)],
         [(.118, .124), (.088, .098), (.092, .112), (.088, .118)], paw_skin, 34, s_, ch=.30)
    # длинная кость стопы: пятка, подъём, подушка перед пальцами
    limb(paw, [h0 - f_ * .045 + up * .040, h0 + f_ * .02 + up * .052, h0 + f_ * .12 + up * .080, h0 + f_ * .22 + up * .062, h0 + f_ * .305 + up * .044],
         [(.060, .058), (.096, .096), (.106, .118), (.152, .092), (.176, .062)], paw_skin, 34, s_, ch=.30)
    # четыре пальца веером: сустав горбом, коготь в землю
    for o, ln, fan in ((-.066, .190, -.30), (-.022, .235, -.10), (.022, .225, .10), (.066, .175, .32)):
        d_ = f_ * math.cos(fan) + s_ * math.sin(fan)
        b = h0 + f_ * .285 + s_ * o + up * .040
        limb(paw, [b, b + d_ * ln * .34 + up * .026, b + d_ * ln * .66 - up * .008, b + d_ * ln - up * .036],
             [(.050, .054), (.046, .052), (.036, .040), (.007, .008)], paw_skin, 34, s_)

# руки чуть шире и ниже точек вращения: плечи садятся в пальто
for i, (part, v, fs, paint, dens, m) in enumerate(pieces):
    if part[-2:] in ("_l", "_r"):
        d = (.030 if part[:3] in ("arm", "for", "han") else .010) * (1 if part[-1] == "r" else -1)
        pieces[i] = (part, v, fs, paint, dens, Matrix.Translation((d, 0, -.07 if abs(d) > .02 else 0)))

finish("intruder", (hand_skin, paw_skin, skin))
