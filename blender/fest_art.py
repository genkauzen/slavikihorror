"""Текстуры 16x16, модели, blockstates, рецепты, добыча и переводы украшений: python3 blender/fest_art.py"""
import json, math, pathlib, random
from PIL import Image

RES = pathlib.Path(__file__).resolve().parent.parent / 'src/main/resources'
NS = 'slaviki_fest'
A, D = RES / 'assets' / NS, RES / 'data' / NS
rnd = random.Random(1986)
STRINGS = ['red', 'green', 'blue', 'yellow', 'warm']
BAUBLES = ['red', 'gold', 'blue', 'silver', 'green', 'purple', 'white', 'pink']
RGB = dict(red=(196, 58, 52), green=(70, 138, 84), blue=(72, 112, 190), yellow=(232, 190, 70), warm=(255, 224, 170),
           gold=(214, 166, 66), silver=(184, 196, 208), purple=(132, 86, 168), white=(232, 238, 244), pink=(214, 128, 158))


def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent='\t') + '\n', encoding='utf-8')


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3])


def save(name, img, kind='block'):
    p = A / 'textures' / kind / (name + '.png')
    p.parent.mkdir(parents=True, exist_ok=True)
    img.save(p, optimize=True)


def flat(name, color, grain=.08, alpha=255):
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), shade(color, 1 + rnd.uniform(-grain, grain)) + (alpha,))
    save(name, img)


# ---------- блочные плитки ----------
flat('glow_white', (236, 244, 255), .03)
flat('glow_gold', (255, 206, 110), .05)
flat('glow_blue', (150, 200, 255), .05)
flat('glow_red', (255, 108, 92), .05)
flat('snow', (226, 234, 244), .05)
flat('wire', (38, 48, 40), .1)
flat('cloth_red', (170, 48, 46), .08)
flat('coal', (34, 34, 40), .1)
flat('carrot', (222, 122, 44), .08)
flat('wax', (232, 220, 190), .05)
flat('brass', (170, 128, 62), .12)
flat('wood', (104, 74, 50), .14)
flat('needle', (42, 86, 62), .28)
flat('needle_snow', (178, 200, 205), .12)
flat('tinsel_silver', (190, 204, 220), .3)
flat('tinsel_gold', (220, 176, 70), .3)
flat('tinsel_red', (190, 54, 60), .3)
flat('wreath_green', (48, 94, 58), .3)
glass = Image.new('RGBA', (16, 16), (200, 225, 245, 46))
for i in range(16):
    for xy in ((i, 0), (i, 15), (0, i), (15, i)):
        glass.putpixel(xy, (214, 234, 250, 150))
for i in range(3, 7):
    glass.putpixel((i, 10 - i), (255, 255, 255, 170))
save('globe_glass', glass)


def sprite(name, rows, colors, kind):
    img = Image.new('RGBA', (len(rows[0]), len(rows)))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in colors:
                img.putpixel((x, y), colors[ch] + (255,))
    save(name, img, kind)


BALL = ['................', '.......mm.......', '......m..m......', '......mmmm......', '.....oooooo.....', '....ohhbbbbo....',
        '...ohhbbbbbbo...', '...ohbbbbbbbo...', '...obbbbbbbdo...', '...obbbbbbbdo...', '...obbbbbbddo...', '....obbbbddo....',
        '.....obdddo.....', '......oooo......', '................', '................']
for name in BAUBLES:
    c = RGB[name]
    sprite('bauble_' + name, BALL, dict(m=(206, 180, 110), o=shade(c, .45), b=shade(c, 1), h=shade(c, 1.45), d=shade(c, .72)), 'item')
COIL = ['................', '................', '...wwww.........', '..w....w....ab..', '..w.....w...bb..', '...w.....wwww...',
        '...ab.....w.....', '...bb....w......', '.....wwww.......', '....w.....ab....', '....w.....bb....', '....w....w......',
        '.....wwww.......', '..ab..w.........', '..bb............', '................']
for name in STRINGS:
    c = RGB[name]
    sprite('light_string_' + name, COIL, dict(w=(52, 66, 56), a=shade(c, 1.3), b=c), 'item')
sprite('fir_sapling', ['................', '.......yy.......', '.......yy.......', '......gggg......', '.....ggrggg.....', '......gggg......',
                       '.....gggggg.....', '....ggggggbg....', '...gggyggggggg..', '.....gggggg.....', '....gbggggrg....', '..gggggggggggg..',
                       '.......tt.......', '....pppppppp....', '.....pppppp.....', '.....pppppp.....'],
       dict(g=(46, 100, 70), y=(240, 200, 80), r=(200, 60, 54), b=(90, 140, 210), t=(96, 68, 46), p=(150, 74, 54)), 'item')

# птицы: два кадра (сидит, машет)
BIRD = [['........', '........', '..kk....', '.kkgg...', '.krrggg.', '..rrgggk', '...rr.kk', '...k.k..'],
        ['....gg..', '...ggg..', '..kkgg..', '.kkggg..', '.krrgggk', '..rrrg.k', '...rr...', '........']]
for kind, cols in (('bullfinch', dict(k=(30, 30, 38), g=(112, 122, 140), r=(205, 62, 56))),
                   ('tit', dict(k=(30, 30, 38), g=(104, 132, 96), r=(232, 204, 74)))):
    for i, rows in enumerate(BIRD):
        sprite(f'{kind}_{i}', rows, cols, 'particle')
    put(A / 'particles' / (kind + '.json'), {'textures': [f'{NS}:{kind}_0', f'{NS}:{kind}_1']})
sprite('breath', ['........', '..www...', '.wwwww..', '.wwwwww.', 'wwwwwww.', '.wwwww..', '..www...', '........'], dict(w=(226, 236, 246)), 'particle')
put(A / 'particles/breath.json', {'textures': [f'{NS}:breath']})


# ---------- модели ----------
def box(f, t, tex, glow=False, faces=('north', 'south', 'east', 'west', 'up', 'down')):
    face = {'texture': '#' + tex}
    if glow:
        face['tintindex'] = 7
    el = {'from': [round(v, 2) for v in f], 'to': [round(v, 2) for v in t], 'faces': {k: dict(face) for k in faces}}
    if glow:
        el['shade'] = False
    return el


def mask(rows, ox, oy, z0, z1, keys, glow=True, px=1):
    """Плоская фигура из пиксельной маски: по бруску на каждый отрезок одного цвета"""
    out = []
    for j, row in enumerate(rows):
        x = 0
        while x < len(row):
            ch, n = row[x], 1
            while x + n < len(row) and row[x + n] == ch:
                n += 1
            if ch in keys:
                y = oy + (len(rows) - 1 - j) * px
                out.append(box((ox + x * px, y, z0), (ox + (x + n) * px, y + px, z1), keys[ch], glow))
            x += n
    return out


DISPLAY = {'gui': {'rotation': [20, 20, 0], 'scale': [.62, .62, .62]}, 'ground': {'scale': [.35, .35, .35]},
           'fixed': {'scale': [.6, .6, .6]}, 'thirdperson_righthand': {'rotation': [70, 45, 0], 'scale': [.35, .35, .35]},
           'firstperson_righthand': {'rotation': [0, 45, 0], 'scale': [.4, .4, .4]}}


def model(name, textures, elements, item=True, display=None, flat_icon=None, facing=True, render=None):
    textures = {k: f'{NS}:block/{v}' for k, v in textures.items()}
    textures['particle'] = next(iter(textures.values()))
    m = {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': textures, 'elements': elements}
    if display:
        m['display'] = display
    put(A / 'models/block' / (name + '.json'), m)
    ref = {'model': f'{NS}:block/{name}'}
    if facing:
        variants = {f'facing={d}': dict(ref, y=y) if y else ref for d, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}
    else:
        variants = {'': ref}
    put(A / 'blockstates' / (name + '.json'), {'variants': variants})
    if item:
        put(A / 'models/item' / (name + '.json'), {'parent': f'{NS}:block/{name}', 'display': display or DISPLAY})


DEER = ['..............g.g.g.....', '...............ggg......', '..............g.g.g.....', '...............ggg......', '................g.......',
        '...............www......', '...............wwwr.....', '..............www.......', '..............ww........', '.............ww.........',
        '..wwwwwwwwwwwww.........', '.w............w.........', '.w............w.........', '..w..........w..........', '..wwwwwwwwwwww..........',
        '..ww.w.....w.ww.........', '..w..w.....w..w.........', '.w...w.....w...w........', '.w...w.....w...w........', 'w...w.......w...w.......', 'w...w.......w...w.......']
model('deer_figure', dict(w='glow_white', g='glow_gold', r='glow_red', s='wire'),
      mask(DEER, -4, 1, 7, 9, dict(w='w', g='g', r='r')) + [box((-4, 0, 5), (18, 1, 11), 's')],
      display=dict(DISPLAY, gui={'rotation': [10, 10, 0], 'translation': [0, -2, 0], 'scale': [.5, .5, .5]}))
STAR = ['.......g.......', '.......g.......', '......g.g......', '......g.g......', 'ggggggg.ggggggg', '.gg.........gg.', '...gg.....gg...',
        '....g..w..g....', '....g.....g....', '...g...g...g...', '...g.gg.gg.g...', '..ggg.....ggg..', '..g.........g..']
model('star_figure', dict(g='glow_gold', w='glow_white', s='wire'),
      mask(STAR, .5, 2, 7, 9, dict(g='g', w='w')) + [box((7, 0, 7), (9, 2, 9), 's'), box((4, 0, 5), (12, 1, 11), 's')])


def flake_rows(size):
    c, rows = size // 2, [['.'] * size for _ in range(size)]
    for i in range(size):
        rows[c][i] = rows[i][c] = rows[i][i] = rows[i][size - 1 - i] = 'b'
    for d, e in ((c - 2, 2),):
        for s in (-1, 1):
            for t in (-1, 1):
                rows[c + s * d][c + t * e] = rows[c + s * e][c + t * d] = 'w'
                rows[c + s * d][c + t] = rows[c + s][c + t * d] = 'w'
    rows[c][c] = 'w'
    return [''.join(r) for r in rows]


model('flake_figure', dict(b='glow_blue', w='glow_white', s='wire'),
      mask(flake_rows(13), 1.5, 2, 7, 9, dict(b='b', w='w')) + [box((7, 0, 7), (9, 2, 9), 's'), box((4, 0, 5), (12, 1, 11), 's')])
model('flake_lamp', dict(b='glow_blue', w='glow_white', s='wire'),
      mask(flake_rows(11), 2.5, 3, 13, 14.5, dict(b='b', w='w')) + [box((7, 7.5, 14.5), (9, 9.5, 16), 's')],
      display={'gui': {'scale': [.9, .9, .9]}, 'ground': {'scale': [.4, .4, .4]}, 'fixed': {'scale': [.8, .8, .8]}})
WREATH = ['...gggggg...', '..gggggrgg..', '.ggy....ggg.', 'ggg......ggg', 'gr........gg', 'gg........rg', 'gg........gg', 'ggg......ygg', '.ggg....ggg.', '..ggrggggg..', '...ggRRgg...', '....RRRR....', '...RR..RR...']
model('wreath', dict(g='wreath_green', r='cloth_red', y='glow_gold', R='cloth_red'),
      mask(WREATH, 2, 2, 14, 16, dict(g='g', r='r', R='R'), glow=False) + mask(WREATH, 2, 2, 14, 16, dict(y='y')),
      display={'gui': {'scale': [.95, .95, .95]}, 'ground': {'scale': [.4, .4, .4]}, 'fixed': {'scale': [.8, .8, .8]}})
for color in ('silver', 'gold', 'red'):
    els = []
    for x in range(16):
        # провисающая волна из мохнатых комков
        y = 13 - round(3.2 * math.sin(math.pi * (x % 16 + .5) / 16))
        h = 2 + (x * 7 % 3 == 0)
        els.append(box((x, y - h / 2, 14 + (x % 2) * .5), (x + 1, y + h / 2, 16), 't'))
        if x % 3 == 1:
            els.append(box((x + .2, y - h / 2 - 1.2, 15), (x + .8, y - h / 2, 15.6), 't'))
    model('tinsel_' + color, dict(t='tinsel_' + color), els,
          display={'gui': {'translation': [0, -3, 0]}, 'ground': {'scale': [.4, .4, .4]}, 'fixed': {}})
model('window_candle', dict(b='brass', w='wax', c='coal', f='glow_gold'),
      [box((5, 0, 5), (11, 1, 11), 'b'), box((10.5, 0, 7), (12, 3, 9), 'b'), box((6.5, 1, 6.5), (9.5, 2, 9.5), 'b'), box((7, 2, 7), (9, 9, 9), 'w'),
       box((7, 8, 6.8), (8, 9.2, 7.2), 'w'), box((7.75, 9, 7.75), (8.25, 10, 8.25), 'c'), box((7.4, 10, 7.4), (8.6, 12.2, 8.6), 'f', True)],
      facing=False, display=DISPLAY)
# вышка внутри шара: четыре ноги, будка с окном, крыша
tower = [box((x, 4, z), (x + .5, 8.5, z + .5), 'd') for x in (6.4, 9.1) for z in (6.4, 9.1)]
tower += [box((6, 8.5, 6), (10, 9, 10), 'd'), box((6.5, 9, 6.5), (9.5, 10.8, 9.5), 'd'), box((7.4, 9.5, 6.4), (8.6, 10.4, 6.6), 'y', True),
          box((6, 10.8, 6), (10, 11.3, 10), 's'), box((7, 11.3, 7), (9, 11.8, 9), 's'), box((4.5, 4, 4.5), (11.5, 4.6, 11.5), 's'),
          box((4.8, 4.6, 5), (5.8, 6.4, 6), 'g'), box((10, 4.6, 10), (11, 7, 11), 'g')]
model('snow_globe', dict(d='wood', s='snow', g='needle', y='glow_gold', o='cloth_red', b='brass', a='globe_glass'),
      [box((3, 0, 3), (13, 3, 13), 'o'), box((3.5, 3, 3.5), (12.5, 4, 12.5), 'b')] + tower
      + [box((3.5, 4, 3.5), (12.5, 13, 12.5), 'a', faces=('north', 'south', 'east', 'west', 'up'))], facing=False, display=DISPLAY)
snowman = [box((1.5, 0, 2), (14.5, 10, 14), 's', True), box((0.5, 1.5, 3.5), (15.5, 8.5, 12.5), 's', True),
           box((3.5, 10, 3.5), (12.5, 18, 12.5), 's', True), box((4.5, 18, 4.5), (11.5, 24, 11.5), 's', True),
           box((3, 17.2, 3), (13, 19, 13), 'r'), box((10, 12, 2.4), (12.4, 18, 3.5), 'r'),
           box((5.8, 21.5, 4.2), (7, 22.7, 4.6), 'c'), box((9, 21.5, 4.2), (10.2, 22.7, 4.6), 'c'), box((7.4, 20, 2), (8.6, 21.2, 4.5), 'o'),
           box((7.4, 15, 3.2), (8.6, 16.2, 3.6), 'c'), box((7.4, 12.5, 3.2), (8.6, 13.7, 3.6), 'c'),
           box((3.5, 23.5, 3.5), (12.5, 24.5, 12.5), 'r'), box((5, 24.5, 5), (11, 28, 11), 'r'), box((7, 28, 7), (9, 30, 9), 's'),
           box((-3, 14, 7.5), (3.5, 15, 8.5), 'd'), box((12.5, 14, 7.5), (19, 15, 8.5), 'd')]
model('blowup_snowman', dict(s='snow', r='cloth_red', c='coal', o='carrot', d='wood'), snowman,
      display=dict(DISPLAY, gui={'rotation': [10, 20, 0], 'translation': [0, -2.5, 0], 'scale': [.5, .5, .5]}))

# крючок и ёлка рисуются клиентом: моделям нужны только частицы
for name, tex in (('light_hook', 'wire'), ('fir', 'needle')):
    put(A / 'models/block' / (name + '.json'), {'textures': {'particle': f'{NS}:block/{tex}'}})
    put(A / 'blockstates' / (name + '.json'), {'variants': {'': {'model': f'{NS}:block/{name}'}}})
for name in ['fir_sapling'] + ['bauble_' + c for c in BAUBLES] + ['light_string_' + c for c in STRINGS]:
    put(A / 'models/item' / (name + '.json'), {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{name}'}})


# ---------- рецепты и добыча ----------
def shaped(name, pattern, key, count=1):
    key = {k: ({'tag': v[1:]} if v.startswith('#') else {'item': v if ':' in v else 'minecraft:' + v}) for k, v in key.items()}
    put(D / 'recipe' / (name + '.json'), {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': pattern, 'key': key,
                                          'result': {'id': f'{NS}:{name}', 'count': count}})


def shapeless(name, items, count=1):
    put(D / 'recipe' / (name + '.json'), {'type': 'minecraft:crafting_shapeless', 'category': 'misc',
                                          'ingredients': [{'item': 'minecraft:' + i} for i in items],
                                          'result': {'id': f'{NS}:{name}', 'count': count}})


DYE = dict(red='red_dye', green='green_dye', blue='blue_dye', yellow='yellow_dye', warm='orange_dye', gold='yellow_dye', silver='light_gray_dye',
           purple='purple_dye', white='white_dye', pink='pink_dye')
for c in STRINGS:
    shaped('light_string_' + c, ['SDS', ' G '], dict(S='string', D=DYE[c], G='glowstone_dust'), 2)
for c in BAUBLES:
    shapeless('bauble_' + c, ['glass_pane', 'iron_nugget', DYE[c]], 4)
shaped('fir_sapling', ['S', 'P'], dict(S='spruce_sapling', P='flower_pot'))
shaped('deer_figure', [' G ', 'III', 'I I'], dict(G='glowstone_dust', I='iron_nugget'))
shaped('star_figure', [' N ', 'NGN', 'N N'], dict(G='glowstone_dust', N='gold_nugget'))
shaped('flake_figure', [' N ', 'NGN', ' N '], dict(G='glowstone_dust', N='iron_nugget'))
shaped('flake_lamp', ['NG'], dict(G='glowstone_dust', N='iron_ingot'))
shaped('wreath', [' L ', 'LRL', ' L '], dict(L='spruce_leaves', R='red_dye'))
for c, dye in (('silver', 'light_gray_dye'), ('gold', 'yellow_dye'), ('red', 'red_dye')):
    shaped('tinsel_' + c, ['SDS'], dict(S='string', D=dye), 4)
shaped('window_candle', ['T', 'N'], dict(T='torch', N='gold_nugget'), 2)
shaped('snow_globe', ['GGG', 'GSG', 'PPP'], dict(G='glass', S='snowball', P='#minecraft:planks'))
shaped('blowup_snowman', [' W ', 'WLW', ' W '], dict(W='white_wool', L='lantern'))
for name in ['deer_figure', 'star_figure', 'flake_figure', 'flake_lamp', 'wreath', 'tinsel_silver', 'tinsel_gold', 'tinsel_red', 'window_candle',
             'snow_globe', 'blowup_snowman']:
    put(D / 'loot_table/blocks' / (name + '.json'), {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [
        {'type': 'minecraft:item', 'name': f'{NS}:{name}'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
print('ok')
