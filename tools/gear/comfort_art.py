#!/usr/bin/env python3
"""Обогреватель, метеостанция и прожектор: текстуры, модели из кубиков, блокстейты, лут, рецепты, переводы.
python3 tools/gear/comfort_art.py   (только стандартная библиотека)"""
import json, pathlib, random, struct, zlib

RES = pathlib.Path(__file__).resolve().parent.parent.parent / 'src/main/resources'
ASSETS, DATA = RES / 'assets/slaviki_gear', RES / 'data/slaviki_gear'
rnd = random.Random(53)
N = 32

INK, COAL, STEEL, BONE = (14, 12, 12), (38, 36, 36), (108, 102, 94), (206, 186, 150)
ENAMEL, BRASS, WOOD, GLASS = (176, 164, 138), (168, 128, 60), (92, 60, 36), (30, 44, 54)


def mix(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


class Tex:
    def __init__(self):
        self.p = [[(0, 0, 0, 0)] * N for _ in range(N)]

    def dot(self, x, y, c):
        self.p[y][x] = (*c, 255)

    def fill(self, x, y, w, h, c, tones=.09):
        """Плоский цвет в три тона: шум есть, градиента нет"""
        for j in range(y, y + h):
            for i in range(x, x + w):
                t = 1 + tones * rnd.choice([-1, 0, 0, 0, 1])
                self.dot(i, j, tuple(min(255, round(v * t)) for v in c))

    def panel(self, x, y, w, h, c, tones=.09):
        """Деталь: светлая кромка сверху, тёмные бока и низ"""
        self.fill(x, y, w, h, c, tones)
        self.fill(x, y, w, 1, mix(c, BONE, .35), .05)
        dark = mix(c, INK, .55)
        self.fill(x, y + h - 1, w, 1, dark, .05)
        self.fill(x, y, 1, h, mix(c, INK, .30), .05)
        self.fill(x + w - 1, y, 1, h, dark, .05)

    def save(self, name):
        raw = b''.join(b'\0' + bytes(v for px in row for v in px) for row in self.p)
        chunk = lambda kind, part: struct.pack('>I', len(part)) + kind + part + struct.pack('>I', zlib.crc32(kind + part))
        path = ASSETS / f'textures/block/{name}.png'
        path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', N, N, 8, 6, 0, 0, 0))
                         + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def out(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent='\t') + '\n', encoding='utf-8')


# ---------- кубики ----------
SIDES = ('north', 'south', 'east', 'west', 'up', 'down')


def box(a, b, at, faces=None, rot=None, shade=True, only=None):
    """at - (x, y) участка текстуры в пикселях: каждая грань берёт с него кусок своего размера. faces - свои участки граням"""
    w, h, d = (b[i] - a[i] for i in range(3))
    size = {'north': (w, h), 'south': (w, h), 'east': (d, h), 'west': (d, h), 'up': (w, d), 'down': (w, d)}
    got = {}
    for side in only or SIDES:
        x, y = (faces or {}).get(side, at)
        u, v = x / 2, y / 2
        got[side] = {'uv': [u, v, round(min(16, u + size[side][0]), 3), round(min(16, v + size[side][1]), 3)], 'texture': '#t'}
    element = {'from': a, 'to': b, 'faces': got}
    if rot:
        element['rotation'] = rot
    if not shade:
        element['shade'] = False
    return element


def model(name, texture, elements, extra=None):
    t = 'slaviki_gear:block/' + texture
    out(ASSETS / f'models/block/{name}.json', {'ambientocclusion': False, 'textures': {'t': t, 'particle': t}, **(extra or {}), 'elements': elements})


def item(name, parent, gui, move=(0, 0, 0), scale=.8):
    out(ASSETS / f'models/item/{name}.json', {'parent': 'slaviki_gear:block/' + parent, 'gui_light': 'side', 'display': {
        'gui': {'rotation': gui, 'translation': list(move), 'scale': [scale] * 3},
        'ground': {'translation': [0, 2, 0], 'scale': [.45] * 3},
        'fixed': {'rotation': [0, 180, 0], 'scale': [.7] * 3},
        'thirdperson_righthand': {'rotation': [70, 45, 0], 'translation': [0, 2, 0], 'scale': [.4] * 3},
        'firstperson_righthand': {'rotation': [0, 30, 0], 'translation': [0, 2, 0], 'scale': [.45] * 3}}})


AROUND = {'north': 0, 'east': 90, 'south': 180, 'west': 270}


# ---------- обогреватель ----------
def heater_texture(lit):
    t = Tex()
    t.panel(0, 0, 4, 22, ENAMEL)                      # ребро спереди: выдавленный канал
    t.fill(1, 2, 1, 18, mix(ENAMEL, INK, .28), .05)
    t.fill(2, 2, 1, 18, mix(ENAMEL, BONE, .5), .05)
    t.panel(4, 0, 12, 22, mix(ENAMEL, INK, .08))        # ребро сбоку: три канала
    for x in (7, 10, 13):
        t.fill(x, 2, 1, 18, mix(ENAMEL, INK, .38), .05)
        t.fill(x - 1, 2, 1, 18, mix(ENAMEL, BONE, .35), .05)
    for x, y in ((5, 14), (6, 15), (12, 6), (2, 17)):     # царапины и ржавчина
        t.dot(x, y, (128, 86, 52))
    t.panel(16, 0, 8, 22, COAL)                       # пульт
    for x, y in ((18, 4), (19, 3), (20, 3), (21, 4), (18, 5), (21, 5), (19, 6), (20, 6), (19, 4), (20, 4), (19, 5), (20, 5)):
        t.dot(x, y, STEEL)
    t.dot(19, 3, BONE); t.dot(20, 4, INK)
    for y in (13, 15, 17):
        t.fill(18, y, 4, 1, INK, 0)
    lamp = (255, 146, 40) if lit else (74, 30, 22)
    t.fill(19, 9, 2, 2, lamp, 0)
    t.dot(19, 9, (255, 214, 130) if lit else (120, 56, 42))
    if lit:
        for x, y in ((18, 9), (21, 10), (19, 8), (20, 11)):
            t.dot(x, y, (130, 62, 24))
    t.panel(0, 24, 22, 4, STEEL)                      # трубы
    t.panel(0, 28, 20, 4, COAL)                       # ножки и колёса
    t.panel(24, 24, 8, 8, mix(ENAMEL, INK, .15))        # верх
    return t


def heater():
    for lit in (False, True):
        heater_texture(lit).save('heater_lit' if lit else 'heater')
    parts = []
    for i in range(5):
        x = round(1 + i * 2.15, 2)
        parts.append(box([x, 2, 5], [round(x + 1.6, 2), 13, 11], (0, 0), {'east': (4, 0), 'west': (4, 0), 'up': (24, 24), 'down': (24, 24)}))
    parts += [box([1.5, y, 7], [12, y + 1.4, 9], (0, 24)) for y in (3, 10.8)]
    parts.append(box([11.7, 2, 5], [15, 13, 11], (16, 0), {'up': (24, 24), 'down': (24, 24), 'east': (4, 0), 'south': (4, 0)}))
    for x in (2, 12.5):
        parts.append(box([x, .8, 3.5], [x + 1.5, 2, 12.5], (0, 28)))
        parts += [box([x, 0, z], [x + 1.5, .8, z + 1.5], (8, 28)) for z in (3.5, 11)]
    model('heater', 'heater', parts)
    model('heater_lit', 'heater_lit', parts)
    out(ASSETS / 'blockstates/heater.json', {'variants': {
        f'facing={f},lit={str(lit).lower()}': {'model': 'slaviki_gear:block/heater' + ('_lit' if lit else ''), 'y': y}
        for f, y in AROUND.items() for lit in (False, True)}})
    item('heater', 'heater', [25, 215, 0])


# ---------- метеостанция ----------
def station():
    t = Tex()
    face = (214, 198, 160)
    t.fill(0, 0, 24, 24, face, .04)
    for r in ((0, 0, 24, 1), (0, 0, 1, 24)):
        t.fill(*r, mix(face, INK, .45), .04)
    for r in ((0, 23, 24, 1), (23, 0, 1, 24)):
        t.fill(*r, mix(face, BONE, .5), .04)
    # значки дугой: солнце, снежинка, сугроб снежинок, молния
    icons = [(1, 6, (206, 120, 26), ["o.o.o", ".ooo.", "ooooo", ".ooo.", "o.o.o"]), (6, 3, (62, 104, 140), ["o.o", ".o.", "o.o"]),
             (14, 2, (40, 62, 110), ["o.o....", ".o..o.o", "o.o..o.", "....o.o"]), (19, 7, (150, 44, 30), [".oo", "oo.", ".o.", "o.."])]
    for x, y, color, rows in icons:
        for j, row in enumerate(rows):
            for i, c in enumerate(row):
                if c == 'o':
                    t.dot(x + i, y + j, color)
    for x, y in ((5, 11), (9, 8), (12, 7), (14, 8), (18, 11)):     # риски шкалы
        t.dot(x, y, INK); t.dot(x, y + 1, mix(face, INK, .5))
    for x in range(7, 17, 2):                         # «надпись» под осью
        t.dot(x, 20, mix(face, INK, .6))
    t.dot(3, 20, (170, 140, 100)); t.dot(4, 21, (170, 140, 100))     # пятно сырости
    t.panel(0, 24, 28, 4, WOOD, .16)                    # рама
    for x in range(2, 26, 5):
        t.fill(x, 26, 3, 1, mix(WOOD, INK, .25), .08)
    t.panel(0, 28, 28, 4, BRASS)                        # латунный ободок
    t.panel(24, 0, 4, 12, (150, 34, 24))                  # стрелка
    t.panel(28, 0, 4, 4, BRASS)                         # ось
    t.dot(29, 1, BONE)
    t.panel(24, 12, 8, 8, WOOD, .16)
    t.save('weather_station')

    wood, brass = (0, 24), (0, 28)
    base = [box([1, 1, 14.4], [15, 15, 16], (24, 12))]
    base += [box(a, b, wood) for a, b in (([1, 13.6, 13.6], [15, 15, 14.4]), ([1, 1, 13.6], [15, 2.4, 14.4]),
                                         ([1, 2.4, 13.6], [2.4, 13.6, 14.4]), ([13.6, 2.4, 13.6], [15, 13.6, 14.4]))]
    base.append(box([2, 2, 14.2], [14, 14, 14.4], (0, 0), only=('north',)))
    base += [box(a, b, brass) for a, b in (([2.4, 13, 13.9], [13.6, 13.6, 14.2]), ([2.4, 2.4, 13.9], [13.6, 3, 14.2]),
                                          ([2.4, 3, 13.9], [3, 13, 14.2]), ([13, 3, 13.9], [13.6, 13, 14.2]))]
    base.append(box([7.2, 4.7, 13.4], [8.8, 6.3, 14.2], (28, 0)))
    # угол стрелки: на лицевой стороне «плюс» уводит её вправо от смотрящего
    for sky, angle in enumerate((-45, -22.5, 22.5, 45)):
        needle = box([7.65, 5.5, 13.7], [8.35, 11, 14], (24, 0), rot={'origin': [8, 5.5, 14], 'axis': 'z', 'angle': angle})
        model(f'weather_station_{sky}', 'weather_station', base + [needle])
    out(ASSETS / 'blockstates/weather_station.json', {'variants': {
        f'facing={f},sky={sky}': {'model': f'slaviki_gear:block/weather_station_{sky}', 'y': y} for f, y in AROUND.items() for sky in range(4)}})
    item('weather_station', 'weather_station_0', [0, 180, 0], scale=.9)


# ---------- прожектор ----------
def searchlight():
    t = Tex()
    body = (62, 66, 52)                              # армейская краска
    t.panel(0, 0, 14, 14, body)                        # бока корпуса: рёбра охлаждения и сколы
    for x in (7, 9, 11):
        t.fill(x, 2, 1, 10, mix(body, INK, .55), .05)
    for x, y in ((2, 3), (3, 3), (2, 4), (4, 11), (12, 12)):
        t.dot(x, y, STEEL)
    t.panel(14, 0, 14, 14, COAL)                       # перед: тёмное стекло в ободе
    for j in range(2, 12):
        for i in range(2, 12):
            far = (i - 6.5) ** 2 + (j - 6.5) ** 2
            if far < 27:
                t.dot(14 + i, j, mix(GLASS, INK, .5) if far > 17 else GLASS)
    for x, y in ((18, 4), (19, 4), (18, 5), (17, 6), (23, 9)):     # блик
        t.dot(x, y, (150, 178, 190))
    t.panel(0, 14, 14, 14, mix(body, INK, .2))             # зад: крышка на болтах
    for x, y in ((2, 16), (11, 16), (2, 25), (11, 25)):
        t.dot(x, y, BONE)
    t.fill(5, 19, 4, 4, INK, 0)
    t.panel(14, 14, 16, 4, STEEL)                      # стойка, дуга, обод
    t.panel(14, 18, 16, 4, COAL)
    t.panel(14, 22, 16, 10, mix(COAL, STEEL, .25))         # плита основания
    for x in (16, 27):
        t.dot(x, 24, BONE); t.dot(x, 29, BONE)
    t.save('searchlight')
    glow = Tex()
    for j in range(N):
        for i in range(N):
            far = (i - 4.5) ** 2 + (j - 4.5) ** 2
            glow.dot(i, j, (255, 252, 232) if far < 7 else (255, 232, 170) if far < 17 else (206, 160, 88))
    glow.save('searchlight_lens')

    steel, coal = (14, 14), (14, 18)
    stand = [box([3.5, 0, 3.5], [12.5, 1.2, 12.5], (14, 22))]
    stand += [box([6, 1.2, 6], [10, 3, 10], coal), box([7, 3, 7], [9, 13, 9], steel), box([6.5, 8, 6.5], [9.5, 9.2, 9.5], coal)]
    yoke = [box([2.8, 12.8, 7], [13.2, 14, 9], coal)]
    yoke += [box([x, 14, 7.2], [x + .9, 19, 8.8], coal) for x in (2.8, 12.3)]
    yoke += [box([x, 17.3, 7.3], [x + .8, 18.7, 8.7], steel) for x in (2.2, 13)]
    head = [box([4, 14, 4.5], [12, 22, 11.5], (0, 0), {'north': (14, 0), 'south': (0, 14), 'up': (0, 0), 'down': (0, 0)})]
    head += [box(a, b, steel) for a, b in (([3.8, 21.2, 3.7], [12.2, 22.2, 4.5]), ([3.8, 13.8, 3.7], [12.2, 14.8, 4.5]),
                                         ([3.8, 14.8, 3.7], [4.8, 21.2, 4.5]), ([11.2, 14.8, 3.7], [12.2, 21.2, 4.5]))]
    head += [box([4, 22, 3], [12, 22.6, 6], coal), box([5.5, 15.5, 11.5], [10.5, 20.5, 12.8], coal), box([7, 22, 8], [9, 23, 10], steel)]
    head += [box([x, 17.5, 7.5], [x + .3, 18.5, 8.5], coal) for x in (3.7, 12)]
    lens = [box([5, 15, 4.35], [11, 21, 4.45], (0, 0), shade=False, only=('north',))]
    model('searchlight', 'searchlight', stand)
    model('searchlight_yoke', 'searchlight', yoke)
    model('searchlight_head', 'searchlight', head)
    model('searchlight_lens', 'searchlight_lens', lens)
    model('searchlight_item', 'searchlight', stand + yoke + head)
    out(ASSETS / 'blockstates/searchlight.json', {'variants': {'': {'model': 'slaviki_gear:block/searchlight'}}})
    item('searchlight', 'searchlight_item', [20, 215, 0], (0, -2, 0), .62)


# ---------- лут, рецепты, переводы ----------
def data():
    ing = lambda name: {'item': 'minecraft:' + name}
    recipes = {
        'heater': (['I I', 'ICI', 'IRI'], {'I': ing('iron_ingot'), 'C': ing('copper_ingot'), 'R': ing('redstone')}, 'iron_ingot'),
        'weather_station': (['PGP', 'CRC', 'PPP'], {'P': {'tag': 'minecraft:planks'}, 'G': ing('glass_pane'), 'C': ing('copper_ingot'), 'R': ing('redstone')}, 'copper_ingot'),
        'searchlight': (['III', 'ILG', ' C '], {'I': ing('iron_ingot'), 'L': ing('lantern'), 'G': ing('glass_pane'), 'C': ing('copper_ingot')}, 'lantern')}
    for name, (pattern, key, need) in recipes.items():
        full = 'slaviki_gear:' + name
        out(DATA / f'recipe/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': 'equipment', 'show_notification': False,
                                          'pattern': pattern, 'key': key, 'result': {'id': full, 'count': 1}})
        out(DATA / f'advancement/recipe/{name}.json', {'parent': 'minecraft:recipes/root', 'criteria': {
            'has_part': {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': 'minecraft:' + need}]}},
            'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipe': full}}},
            'requirements': [['has_part', 'has_the_recipe']], 'rewards': {'recipes': [full]}})
        out(DATA / f'loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1,
            'entries': [{'type': 'minecraft:item', 'name': full}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})


def lang():
    words = {
        'block.slaviki_gear.heater': ('Обогреватель', 'Heater', 'Heizkörper'),
        'block.slaviki_gear.weather_station': ('Метеостанция', 'Weather Station', 'Wetterstation'),
        'block.slaviki_gear.searchlight': ('Прожектор', 'Searchlight', 'Suchscheinwerfer'),
        'message.slaviki_gear.heater.on': ('Обогреватель греет', 'The heater is warming up', 'Der Heizkörper wird warm'),
        'message.slaviki_gear.heater.off': ('Обогреватель выключен', 'Heater off', 'Heizkörper aus'),
        'message.slaviki_gear.heater.no_power': ('Нет тока. Можно вставить батарейку', 'No power. A battery will do', 'Kein Strom. Eine Batterie hilft'),
        'message.slaviki_gear.searchlight.on': ('Прожектор горит', 'Searchlight on', 'Scheinwerfer an'),
        'message.slaviki_gear.searchlight.off': ('Прожектор погашен', 'Searchlight off', 'Scheinwerfer aus'),
        'message.slaviki_gear.searchlight.no_power': ('Тумблер включён, но тока нет', 'Switched on, but there is no power', 'Eingeschaltet, aber kein Strom'),
        'message.slaviki_gear.searchlight.pitch': ('Наклон вниз: %s°', 'Tilt down: %s°', 'Neigung nach unten: %s°'),
        'message.slaviki_gear.weather_station.0': ('К вечеру ясно', 'Clear by evening', 'Bis zum Abend klar'),
        'message.slaviki_gear.weather_station.1': ('К вечеру снег', 'Snow by evening', 'Bis zum Abend Schnee'),
        'message.slaviki_gear.weather_station.2': ('К вечеру метель', 'Blizzard by evening', 'Bis zum Abend Schneesturm'),
        'message.slaviki_gear.weather_station.3': ('Буря: снежная гроза к вечеру', 'Storm: thundersnow by evening', 'Unwetter: bis zum Abend Schneegewitter'),
        'message.slaviki_gear.weather_station.4': ('Оттепель, к ночи наст', 'Thaw, crusted snow by night', 'Tauwetter, nachts Harsch')}
    for i, code in enumerate(('ru_ru', 'en_us', 'de_de')):
        path = ASSETS / f'lang/{code}.json'
        text = path.read_text(encoding='utf-8')
        have = json.loads(text)
        add = ''.join(f',\n\t{json.dumps(k)}: {json.dumps(v[i], ensure_ascii=False)}' for k, v in words.items() if k not in have)
        cut = text.rstrip()[:-1].rstrip()
        path.write_text(cut + add + '\n}\n', encoding='utf-8')


heater()
station()
searchlight()
data()
lang()
print('готово')
