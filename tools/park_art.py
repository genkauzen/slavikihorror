"""Модели, текстуры и имена блоков дороги: build/venv/bin/python tools/park_art.py (из корня проекта)"""
import json, pathlib, random
from PIL import Image
R = pathlib.Path('src/main/resources/assets/slaviki_park'); rnd = random.Random(7)


def w(p, d): p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(d, indent='\t', ensure_ascii=False) + '\n')


def el(a, b, t, uv=None, faces='nsewud', shade=True):
    F = dict(n='north', s='south', e='east', w='west', u='up', d='down')
    e = {"from": a, "to": b, "faces": {F[f]: dict({"texture": t}, **({"uv": uv} if uv else {})) for f in faces}}
    return e if shade else e | {"shade": False}


B = 'slaviki_park:block/'; M = R / 'models/block'; metal = {"particle": B + 'metal', "metal": B + 'metal'}
w(M / 'road_post.json', {"parent": "block/block", "textures": {"particle": B + 'metal', "post": B + 'road_post', "red": B + 'reflector'}, "elements": [
    el([6.5, 0, 7], [9.5, 14, 9], "#post", [0, 2, 3, 16]), el([6.5, 14, 7], [9.5, 27, 9], "#post", [0, 0, 3, 13]), el([7, 22.5, 6.9], [9, 24.5, 7], "#red", [0, 0, 2, 2], 'n', False), el([7, 22.5, 9], [9, 24.5, 9.1], "#red", [0, 0, 2, 2], 's', False)]})
for n in ('lamp_pole', 'road_sign'): w(M / f'{n}.json', {"parent": "block/block", "textures": metal, "elements": [el([6.8, 0, 6.8], [9.2, 16, 9.2], "#metal")]})
for n, g in (('street_lamp', 'lamp_off'), ('street_lamp_lit', 'lamp_on')):
    w(M / f'{n}.json', {"parent": "block/block", "textures": metal | {"glass": B + g}, "elements": [el([6.8, 0, 6.8], [9.2, 7, 9.2], "#metal"), el([7.3, 7, -10], [8.7, 8.4, 9.2], "#metal"),
        el([5.5, 6, -16], [10.5, 8.6, -7], "#metal"), el([6, 5.2, -15.5], [10, 6, -7.5], "#glass", [3, 3, 13, 13], 'nsewd', g != 'lamp_on')]})
for n in ('road_post', 'lamp_pole', 'road_sign'): w(R / f'blockstates/{n}.json', {"variants": {"": {"model": B + n}}})
w(R / 'blockstates/street_lamp.json', {"variants": {f"facing={f},lit={str(l).lower()}": dict({"model": B + 'street_lamp' + ('_lit' if l else '')}, **({"y": y} if y else {}))
    for f, y in dict(north=0, east=90, south=180, west=270).items() for l in (False, True)}})
for n in ('road_post', 'lamp_pole', 'street_lamp', 'road_sign'): w(R / f'models/item/{n}.json', {"parent": B + n})
P = R / 'textures/block'; P.mkdir(parents=True, exist_ok=True)


def img(name, f):
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16): im.putpixel((x, y), f(x, y))
    im.save(P / f'{name}.png')


def n(c, a=8): d = rnd.randint(-a, a); return tuple(max(0, min(255, v + d)) for v in c) + (255,)


img('metal', lambda x, y: n((104, 110, 112), 9) if rnd.random() > .07 else n((126, 96, 74)))
img('road_post', lambda x, y: n((38, 40, 44), 5) if 4 <= y <= 6 else n((206, 208, 206)) if y < 13 else n((170, 172, 172), 14))
img('reflector', lambda x, y: n((214, 52, 38), 14) if (x + y) % 2 else n((240, 96, 70), 10))
img('lamp_on', lambda x, y: n((255, 222, 150), 6) if 2 < x < 13 and 2 < y < 13 else n((236, 176, 92)))
img('lamp_off', lambda x, y: n((120, 128, 134), 7))
blocks = dict(ru_ru=('Дорожный столбик', 'Столб фонаря', 'Уличный фонарь', 'Указатель'), en_us=('Road Post', 'Lamp Pole', 'Street Lamp', 'Road Sign'), de_de=('Leitpfosten', 'Laternenmast', 'Straßenlaterne', 'Wegweiser'))
ids = 'kedrovka autobase yolochka snezhinka vershina lesopilka zaozerye radar stanciya nizhnie karier zaryansk rezidenciya konvoy most hutor_bor hutor_klyuch hutor_dalniy hutor_log hutor_gar hutor_tihiy'.split()
places = dict(
    ru_ru='Кедровка|Автобаза|Лагерь «Ёлочка»|База «Снежинка»|Метеостанция|Лесопилка|Заозёрье|Радиополе|Станция Седая|Нижние Ели|Карьер|Зарянск-6|Резиденция|Колонна|Мост|Хутор Бор|Хутор Ключ|Хутор Дальний|Хутор Лог|Хутор Гарь|Хутор Тихий',
    en_us='Kedrovka|Motor Depot|Camp Yolochka|Snezhinka Lodge|Weather Station|Sawmill|Zaozerye|Radio Field|Sedaya Station|Nizhnie Yeli|Quarry|Zaryansk-6|Residence|Convoy|Bridge|Bor Farm|Klyuch Farm|Dalniy Farm|Log Farm|Gar Farm|Tikhiy Farm',
    de_de='Kedrowka|Fuhrpark|Lager Jolotschka|Skihütte Sneschinka|Wetterstation|Sägewerk|Saosjorje|Funkfeld|Bahnhof Sedaja|Nischnije Jeli|Steinbruch|Sarjansk-6|Residenz|Kolonne|Brücke|Hof Bor|Hof Kljutsch|Hof Dalnij|Hof Log|Hof Gar|Hof Tichij')
TEXT = dict(ru_ru=('В этом мире нет карты второй главы', 'Такого места нет'), en_us=('This world has no chapter two map', 'No such place'), de_de=('Diese Welt hat keine Karte des zweiten Kapitels', 'Diesen Ort gibt es nicht'))
keys = ('road_post', 'lamp_pole', 'street_lamp', 'road_sign')
for l in blocks:
    w(R / f'lang/{l}.json', {f'block.slaviki_park.{k}': v for k, v in zip(keys, blocks[l])} | {f'place.slaviki_park.{k}': v for k, v in zip(ids, places[l].split('|'))} | {'sign.slaviki_park.far': '%s м' if l == 'ru_ru' else '%s m'} | dict(zip(('park.slaviki_park.off', 'park.slaviki_park.unknown'), TEXT[l])))
for b in keys: w(pathlib.Path(f'src/main/resources/data/slaviki_park/loot_table/blocks/{b}.json'), {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"slaviki_park:{b}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
