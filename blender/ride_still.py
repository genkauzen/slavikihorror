"""Аппарат, канистра под краном и запасные части."""
import json
import random
from pathlib import Path
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1] / 'src/main/resources'
assets = root / 'assets/slaviki_ride'
data = root / 'data/slaviki_ride'
rng = random.Random(41)


def save(path, obj):
	path.parent.mkdir(exist_ok=True, parents=True)
	path.write_text(json.dumps(obj, ensure_ascii=False, indent='\t') + '\n')


def sprite(name, lines):
	im = Image.new('RGBA', (16, 16))
	draw = ImageDraw.Draw(im)
	for op, coords, color in lines:
		getattr(draw, op)(coords, '#' + color)
	im.save(assets / f'textures/item/{name}.png')
	save(assets / f'models/item/{name}.json', dict(parent='minecraft:item/generated', textures=dict(layer0='slaviki_ride:item/' + name)))


def rect(a, c): return 'rectangle', a, c
def oval(a, c): return 'ellipse', a, c
def line(a, c): return 'line', a, c
def poly(a, c): return 'polygon', a, c


dark, steel, pale, rust, copper, gold = '25262b', '636e76', 'adbabe', '793e2b', 'bd7047', 'e6b577'
sprite('lamp', [rect((5, 12, 9, 14), dark), oval((1, 2, 13, 13), dark), oval((2, 3, 12, 12), steel),
	oval((5, 2, 14, 13), dark), oval((6, 3, 13, 12), pale), oval((7, 4, 12, 11), gold),
	oval((8, 5, 11, 9), 'fff1bd'), line((3, 5, 5, 4), pale), line((9, 5, 9, 10), 'fffbe9')])
sprite('glass', [poly((0, 4, 13, 1, 15, 11, 3, 14), dark), poly((1, 5, 12, 2, 14, 10, 4, 13), '70939e'),
	poly((2, 5, 12, 3, 13, 8, 4, 11), '96b5bf'), line((4, 9, 7, 4), 'def1ef'), line((6, 9, 9, 4), 'def1ef'),
	line((5, 13, 14, 11), steel)])
sprite('ski', [poly((0, 12, 10, 4, 11, 1, 14, 1, 15, 5, 14, 8, 4, 15, 1, 15), dark),
	line((2, 12, 11, 5, 12, 2, 13, 2), pale), line((2, 13, 12, 6, 13, 4), steel),
	rect((5, 6, 9, 10), dark), rect((6, 5, 8, 9), rust), rect((6, 5, 8, 6), copper), line((6, 8, 7, 8), pale)])
wire = []
for x in range(1, 7, 2):
	wire += [oval((x, 2, x+8, 13), dark), oval((x+1, 3, x+7, 12), steel), oval((x+2, 4, x+6, 11), pale), oval((x+2, 5, x+5, 10), dark)]
sprite('wire', wire + [line((3, 4, 8, 4), gold), line((10, 11, 12, 14, 15, 13), pale)])
sprite('still', [rect((1, 13, 14, 14), dark), rect((3, 1, 5, 4), steel), rect((0, 4, 8, 12), dark),
	rect((1, 5, 7, 11), steel), rect((2, 6, 3, 10), pale), rect((1, 5, 7, 5), copper),
	rect((1, 10, 7, 10), copper), rect((3, 11, 5, 12), rust), line((4, 12, 4, 11), gold),
	line((6, 4, 6, 2, 12, 2, 12, 10), rust), rect((10, 5, 14, 9), dark),
	*[line((10, i, 14, i-1), copper) for i in (5, 7, 9)], rect((11, 11, 13, 12), steel), oval((4, 4, 6, 6), 'e8ddbc')])

colors = dict(iron=(85, 97, 98), coal=(43, 44, 48), copper=(174, 96, 56), rim=(143, 151, 147),
	valve=(155, 51, 36), dial=(51, 55, 53), grate=(42, 38, 37), fire=(51, 36, 28), can=(88, 98, 64))
textures = {k:'slaviki_ride:block/still_' + k for k in colors}
textures['particle'] = textures['iron']
for name, col in colors.items():
	im = Image.new('RGB', (16, 16))
	for x in range(16):
		for y in range(16):
			n = rng.randint(-8, 8) + (19 if x in (2, 3) else -17 if x in (13, 14) else 0)
			im.putpixel((x, y), tuple(c+n for c in col))
	d = ImageDraw.Draw(im)
	if name == 'dial':
		d.ellipse((1, 1, 14, 14), '#ded5af')
		for x, y in [(3,8), (4,5), (7,3), (10,4), (12,7)]: d.rectangle((x,y,x+1,y+1), '#333433')
		d.line((7,10,10,5), '#a03424', 2)
	if name in ('grate', 'fire'):
		for x in (2, 6, 10, 14):
			d.rectangle((x-1, 4, x, 12), '#cd6935' if name == 'fire' else '#16191b')
			if name == 'fire': d.line((x, 7, x, 10), '#ffcb6e')
	if name == 'can':
		d.line((2,3,13,12), '#3b422f', 2)
		d.line((13,3,2,12), '#3b422f', 2)
	im.save(assets / f'textures/block/still_{name}.png')


def box(tex, *xyz, front=None):
	faces = {k:dict(texture='#' + (front if k == 'south' and front else tex), uv=[0,0,16,16])
		for k in ('north', 'east', 'south', 'west', 'up', 'down')}
	return {'from':xyz[:3], 'to':xyz[3:], 'faces':faces}


parts = [
	[box('coal', 0,0,1,16,2,15), box('iron', 1,2,2,15,16,14), box('copper', 0,4,1,16,6,15),
	 box('rim', 0,14,1,16,16,15), box('coal', 3,6,14,13,13,15,front='grate'), box('rim', 12,9,15,14,10,16)],
	[box('coal', 0,0,1,16,2,15), box('iron', 2,2,2,14,11,7), box('rim', 1,10,1,15,12,8),
	 box('iron', 6,12,4,9,16,7), box('copper', 6,13,7,9,15,13), box('copper', 6,11,11,9,13,13)],
	[box('iron', 1,0,2,15,6,14), box('copper', 1,6,2,15,7,14), box('rim', 3,7,3,13,9,13),
	 box('coal', 5,9,6,10,16,11), box('rim', 4,14,5,11,15,12), box('dial', 5,0,14,11,6,16),
	 box('copper', 12,7,6,14,12,8), box('copper', 14,10,6,16,12,8)],
	[box('copper', 0,10,6,9,12,8), box('copper', 7,8,6,9,10,8), box('iron', 5,0,5,11,9,11),
	 *[box('copper', 2,y,3,14,y+1.5,13) for y in (0, 3, 6)],
	 box('copper', 2,1.5,10,4,3,13), box('copper', 12,4.5,10,14,6,13)],
	[box('can', 4,2,8,11,9,14), box('coal', 5,9,10,7,10,13), box('can', 8,9,10,10,10,12)]
]
parts.append(json.loads(json.dumps(parts[0]).replace('#grate', '#fire')))
# вентиль крана: вдоль носика - открыт, поперёк - закрыт
parts.append([box('rim', 7,15,9.5,8,15.5,10.5), box('valve', 7,15.5,6.5,8,16.3,13.5)])
parts.append([box('rim', 7,15,9.5,8,15.5,10.5), box('valve', 3.5,15.5,9.5,11.5,16.3,10.5)])
for i, elements in enumerate(parts):
	save(assets / f'models/block/still_{i}.json', dict(textures=textures, elements=elements))
multipart = []
for y, face in enumerate(('south','west','north','east')):
	for i in range(8):
		when = dict(facing=face, part=str(i if i < 4 else 5-i if i < 6 else 1))
		if i > 5: when['shut'] = str(i == 7).lower()
		if i == 4: when['can'] = 'true'
		if i in (0, 5): when['lit'] = str(i == 5).lower()
		multipart.append(dict(when=when, apply=dict(model=f'slaviki_ride:block/still_{i}', y=y*90)))
save(assets / 'blockstates/still.json', dict(multipart=multipart))
