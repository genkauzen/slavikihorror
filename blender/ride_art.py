#!/usr/bin/env python3
"""Техника: геометрия машин (geo/*.txt), развёртки, снег, предметы, колонка и приборы.
Координаты в 1/16 блока: вперёд +Z, вверх +Y, левый борт +X. Всё рисуется из одного источника, поэтому UV совпадают."""
import math, pathlib, random
import numpy as np
from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / 'src/main/resources/assets/slaviki_ride'


class Model:
	def __init__(self):
		self.parts = []
		self.body = self.part('body')

	def part(self, name, at=(0, 0, 0), rx=0.0, radius=0.0):
		p = {'name': name, 'at': at, 'rx': rx, 'radius': radius, 'cubes': []}
		self.parts.append(p)
		return p


def box(part, mat, x0, y0, z0, x1, y1, z1, deco=''):
	"""Куб от угла до угла в координатах части"""
	part['cubes'].append({'mat': mat, 'x': x0, 'y': y0, 'z': z0, 'w': x1 - x0, 'h': y1 - y0, 'd': z1 - z0, 'deco': deco})


def mirror(part, mat, x0, y0, z0, x1, y1, z1, deco=''):
	box(part, mat, x0, y0, z0, x1, y1, z1, deco)
	box(part, mat, -x1, y0, z0, -x0, y1, z1, deco)


# ---------------------------------------------------------------- общие узлы

def wheel(m, name, x, y, z, r, width=8):
	"""Колесо из трёх брусков крест-накрест: с боку почти круг"""
	p = m.part(name, (x, y, z), radius=r)
	h = width / 2
	a, b = round(r * .45), round(r * .78)
	box(p, 'rubber', -h, -r, -a, h, r, a, 'tread')
	box(p, 'rubber', -h + .02, -a, -r, h - .02, a, r, 'tread')
	box(p, 'rubber', -h + .04, -b, -b, h - .04, b, b, 'tread')
	k = max(1, round(r * .5))
	box(p, 'steel', -h - .3, -k, -k, h + .3, k, k, 'hub')
	box(p, 'paint', -h - .5, -.6, -k + .4, h + .5, .6, k - .4)


def tracks(m, xs, width, rear, front, top, r, rollers, xname):
	h = width / 2
	for x, n in zip(xs, xname):
		box(m.body, 'rubber', x - h, .7, rear, x + h, 1.8, front, 'track')
		box(m.body, 'rubber', x - h, top - 1, rear, x + h, top, front, 'track')
		box(m.body, 'rubber', x - h + .1, 2.5, rear - 1, x + h - .1, top - 1.5, rear, 'track')
		box(m.body, 'rubber', x - h + .1, 2.5, front, x + h - .1, top - 1.5, front + 1, 'track')
		for i in range((front - rear) // 4):
			p = m.part(f'shoe{n}_{i}', (x, 0, rear + 4 * i))
			box(p, 'steel', -h - .25, 0, 0, h + .25, .8, 1.5, 'grouser')
		for i in range(rollers):
			z = rear + r + 1 + i * (front - rear - 2 * r - 2) / (rollers - 1)
			wheel(m, f'wheel{n}_{i}', x, top / 2, z, r, width - 1)


def gauges(m, x, y, z):
	"""Щиток: две шкалы смотрят назад, на водителя"""
	box(m.body, 'rubber', x - 4.5, y - 2.5, z, x + 4.5, y + 2.5, z + 2)
	for i in range(2):
		cx = x + i * 4 - 2
		box(m.body, 'dial', cx - 1.8, y - 1.8, z - .35, cx + 1.8, y + 1.8, z, 'dial')
		p = m.part(f'dial{i}', (cx, y, z - .6))
		box(p, 'red', -.25, -.25, 0, .25, 1.6, .2)


def engine(m, places):
	"""Свеча, шланг, ремень: пока детали нет, на капоте пусто"""
	(x, y, z) = places[0]
	p = m.part('part0', (x, y, z))
	box(p, 'chrome', -1, 0, -1, 1, 1, 1)
	box(p, 'white', -.6, 1, -.6, .6, 3, .6, 'rings')
	box(p, 'steel', -.3, 3, -.3, .3, 4, .3)
	(x, y, z) = places[1]
	p = m.part('part1', (x, y, z))
	box(p, 'hose', -2.5, 0, -1, -1, 1.5, 2)
	box(p, 'hose', -2.5, 0, 2, 2.5, 1.5, 3.5)
	box(p, 'hose', 1, 0, -1, 2.5, 1.5, 2)
	box(p, 'chrome', -2.7, -.1, -1.5, -.8, 1.7, -.5)
	box(p, 'chrome', .8, -.1, -1.5, 2.7, 1.7, -.5)
	(x, y, z) = places[2]
	p = m.part('part2', (x, y, z))
	for dz in (-2, 2):
		box(p, 'chrome', -1.4, 0, dz - 1, 1.4, 1.6, dz + 1, 'hub')
	box(p, 'rubber', -1.7, .3, -2, -1.1, 1.3, 2, 'track')
	box(p, 'rubber', 1.1, .3, -2, 1.7, 1.3, 2, 'track')


def lid(m, mat, x0, y0, z0, x1, y1, z1, cab=False):
	"""Крышка капота: у кабины на петлях у стекла, у снегохода - у фары. Под ней моторный отсек"""
	p = m.part('hood', (0, y0, z0 if cab else z1))
	box(p, mat, x0, 0, 0 if cab else z0 - z1, x1, y1 - y0, z1 - z0 if cab else 0, 'hood')
	e = .4
	box(m.body, 'dark', x0 + 1.5, y0, z0 + e, x1 - 1.5, y0 + e, z1 - e, 'ribs')      # видно, только когда поднята


def ski(m, side, x, z):
	p = m.part(f'ski{side}', (side * x, 0, z))
	box(p, 'steel', -.6, 0, -8, .6, .8, 9)
	box(p, 'paint', -1.8, .8, -9, 1.8, 1.8, 9, 'ski')
	box(p, 'paint', -1.8, 1.6, 9, 1.8, 2.8, 11, 'ski')
	box(p, 'paint', -1.6, 2.6, 10.6, 1.6, 4.4, 12, 'ski')
	box(p, 'rubber', -.5, 4.2, 11, .5, 5, 12.4)
	box(p, 'steel', -.9, 1.8, -2.5, .9, 3, 3.5)
	box(p, 'steel', -.6, 3, -.6, .6, 7, .8)


def handlebar(m, y, z, mirrors):
	p = m.part('bar', (0, y, z))
	box(p, 'steel', -6, -.5, -.6, 6, .5, .6)
	box(p, 'steel', -1.5, -1, -.8, 1.5, 1, .8, 'hub')
	for s in (-1, 1):
		box(p, 'rubber', s * 7 - 2, -.9, -1, s * 7 + 2, .9, 1, 'grip')
		box(p, 'chrome', s * 5 - .4, -.3, -1.9, s * 5 + 1.4, .3, -1.1)
		if mirrors:
			box(p, 'steel', s * 8 - .3, .5, -.3, s * 8 + .3, 2, .3)
			box(p, 'rubber', s * 8.5 - 1.4, 1.6, -.4, s * 8.5 + 1.4, 3.6, .6)
			box(p, 'glass', s * 8.5 - 1.1, 1.9, -.65, s * 8.5 + 1.1, 3.3, -.4)


def lamp(m, lights, x, y, z, r):
	"""Фара: корпус с ободом, стекло - в части lights"""
	box(m.body, 'paint', x - r - .8, y - r - .8, z - 3, x + r + .8, y + r + .8, z - 1)
	box(m.body, 'chrome', x - r - .4, y - r - .4, z - 1, x + r + .4, y + r + .4, z)
	box(lights, 'lens', x - r, y - r, z - .2, x + r, y + r, z + .45, 'lens')


# ---------------------------------------------------------------- машины

def buran():
	m = Model(); b = m.body
	# рама, подножки
	box(b, 'dark', -5.5, 5.5, -19, 5.5, 8, 10)
	mirror(b, 'steel', 5.5, 5.5, -14, 9.5, 6.5, 6, 'tread')
	mirror(b, 'steel', 7.5, 6.5, 4.5, 9.5, 9, 6)
	# борта туннеля и сиденье
	mirror(b, 'paint', 5, 7, -19, 6.5, 10, 5, 'louver')
	box(b, 'paint', -5, 8, -19, 5, 9.5, 5)
	box(b, 'seat', -4.5, 9.5, -14, 4.5, 11.8, 4, 'stitch')
	box(b, 'seat', -4.5, 9.5, -17, 4.5, 14, -14, 'stitch')
	# багажник, фонарь, брызговик, выхлоп
	mirror(b, 'steel', 5.5, 10, -22, 6.5, 11, -16)
	box(b, 'steel', -6.5, 10, -22.5, 6.5, 11, -21.5)
	box(b, 'steel', -6.5, 10, -19.5, 6.5, 10.8, -18.7)
	box(b, 'red', -3, 8, -19.7, 3, 9.6, -19, 'lens')
	box(b, 'rubber', -5.5, 1.8, -20.5, 5.5, 8, -19.7, 'flap')
	box(b, 'steel', -7.5, 5, -22, -5.8, 6.8, -10, 'pipe')
	box(b, 'dark', -7.2, 5.3, -22.4, -6.1, 6.5, -22)
	# горловина
	box(b, 'steel', 6.5, 8, -9, 7.5, 11, -6)
	box(b, 'red', 7.5, 8.5, -8.6, 8.4, 10.5, -6.4, 'cap')
	# капот: коробчатый, со скосом
	box(b, 'paint', -7, 8, 5, 7, 13.5, 17, 'hood')
	lid(m, 'paint', -6, 13.5, 6, 6, 15.5, 13)
	box(b, 'paint', -6.5, 8.5, 17, 6.5, 12, 19.5)
	box(b, 'grille', -4.5, 8.5, 19.5, 4.5, 11.5, 20, 'grille')
	mirror(b, 'grille', 7, 9, 8, 7.4, 12, 14, 'grille')
	box(b, 'dark', -6, 6.5, 10, 6, 8, 18.5)
	box(b, 'steel', -8, 6.8, 19.5, 8, 7.8, 20.5)
	box(b, 'white', -2, 12.1, 19.5, 2, 13.1, 19.8, 'plate')
	# стойки лыж
	mirror(b, 'steel', 6.5, 6, 9.4, 7.6, 10, 10.6)
	mirror(b, 'dark', 5, 7, 9.2, 7, 8.4, 10.8)
	for s in (-1, 1):
		ski(m, s, 8, 10)
	lights = m.part('lights')
	lamp(m, lights, 0, 14.5, 18, 2.2)
	box(b, 'steel', -1, 12, 6, 1, 19, 8)
	handlebar(m, 19.4, 8, True)
	gauges(m, 0, 16.5, 5)
	sh = m.part('shield', (0, 15.5, 12.5), rx=-.45)
	box(sh, 'glass', -5, 1.2, 0, 5, 7, .5, 'screen')
	box(sh, 'dark', -6, 0, -.2, 6, 1.4, .8)
	box(sh, 'glass', -6, 1.2, -.1, -5, 5, .4)
	box(sh, 'glass', 5, 1.2, -.1, 6, 5, .4)
	engine(m, [(5, 13.5, 14.5), (-5, 13.5, 13), (0, 15.5, 9)])
	tracks(m, [0], 10, -17, 7, 6.5, 2.3, 4, ['0'])
	return m


def taiga():
	m = Model(); b = m.body
	box(b, 'dark', -5, 5.5, -17, 5, 8, 10)
	mirror(b, 'steel', 5, 5.5, -11, 8.5, 6.4, 6, 'tread')
	mirror(b, 'paint', 4.5, 7, -17, 6, 10, 4, 'stripe')
	box(b, 'paint', -4.5, 8, -17, 4.5, 9.8, 4)
	box(b, 'seat', -3.8, 9.8, -11, 3.8, 11.8, 4, 'stitch')
	box(b, 'paint', -4.5, 9.8, -17, 4.5, 12, -11, 'stripe')
	box(b, 'paint', -3.5, 12, -18, 3.5, 13.5, -14)
	box(b, 'red', -2.5, 11, -18.6, 2.5, 12.4, -18, 'lens')
	box(b, 'rubber', -4.5, 2, -18.5, 4.5, 8, -17.8, 'flap')
	mirror(b, 'steel', 5, 11, -19.5, 6, 12, -13)
	box(b, 'steel', -6, 11, -20, 6, 12, -19)
	box(b, 'steel', -7, 5, -20, -5.4, 6.6, -10, 'pipe')
	box(b, 'steel', 6, 8, -9, 7, 11, -6)
	box(b, 'red', 7, 8.5, -8.6, 7.9, 10.5, -6.4, 'cap')
	# острый нос ступенями
	box(b, 'paint', -7, 7.5, 5, 7, 12.5, 15, 'stripe')
	lid(m, 'paint', -6, 12.5, 6, 6, 14.5, 12)
	box(b, 'paint', -6, 8, 15, 6, 11.8, 18, 'stripe')
	box(b, 'paint', -4.5, 8, 18, 4.5, 10.8, 20.5)
	box(b, 'dark', -3, 8, 20.5, 3, 9.8, 22)
	box(b, 'dark', -6, 6, 9, 6, 7.5, 18)
	mirror(b, 'grille', 7, 8.5, 7, 7.4, 11, 13, 'grille')
	mirror(b, 'dark', 6, 12.5, 7, 7.2, 13.5, 13)
	box(b, 'white', -1.5, 9, 22, 1.5, 9.8, 22.3, 'plate')
	mirror(b, 'dark', 5, 6.5, 10.2, 8, 7.8, 11.8)
	mirror(b, 'steel', 6.8, 6, 10.4, 7.8, 10, 11.6)
	for s in (-1, 1):
		ski(m, s, 8, 11)
	lights = m.part('lights')
	lamp(m, lights, 0, 13.4, 17.5, 1.8)
	box(b, 'steel', -1, 12, 6, 1, 18.5, 8)
	handlebar(m, 18.8, 8, False)
	gauges(m, 0, 15.5, 5)
	sh = m.part('shield', (0, 14.5, 12), rx=-.7)
	box(sh, 'glass', -4, 1, 0, 4, 4.5, .5, 'screen')
	box(sh, 'paint', -5, 0, -.2, 5, 1.2, .8)
	engine(m, [(4.5, 12.5, 13.5), (-4.5, 12.5, 12.5), (0, 14.5, 9)])
	tracks(m, [0], 9, -15, 9, 6.5, 2.3, 4, ['0'])
	return m


def cab(m, driver):
	"""Общая кабина: пол 18, окна 28..41, крыша 41..44"""
	b = m.body
	box(b, 'dark', -15, 16, 0, 15, 18, 22)
	mirror(b, 'paint', 15, 16, 0, 17, 28, 21, 'door')
	box(b, 'paint', -15, 18, 20, 15, 27, 22)
	box(b, 'paint', -15, 18, 0, 15, 28, 1.5)
	# стойки
	for z in (0, 19.5):
		mirror(b, 'paint', 15, 28, z, 17, 41, z + 2)
	box(b, 'dark', -.7, 28, 20, .7, 41, 21.5)
	# крыша
	box(b, 'paint', -17.5, 41, -1, 17.5, 43, 23, 'roof')
	box(b, 'paint', -15, 43, 1, 15, 44, 21, 'roof')
	box(b, 'dark', -17.5, 40, 21.5, 17.5, 41, 24)
	# стёкла
	box(b, 'glass', -15, 28, 20.5, -.7, 41, 20.9, 'screen')
	box(b, 'glass', .7, 28, 20.5, 15, 41, 20.9, 'screen')
	mirror(b, 'glass', 15.8, 28, 2, 16.2, 41, 19.5, 'pane')
	box(b, 'glass', -15, 29, .6, 15, 40, 1, 'pane')
	mirror(b, 'dark', 15.6, 28, 11, 16.6, 41, 11.8)
	# двери: ручки и петли
	mirror(b, 'chrome', 17, 24, 3, 17.8, 25.2, 7)
	mirror(b, 'steel', 17, 19, 18.5, 17.6, 21, 20)
	mirror(b, 'steel', 17, 25, 18.5, 17.6, 27, 20)
	# подножки
	mirror(b, 'steel', 15, 10, 2, 20, 11, 17, 'tread')
	mirror(b, 'dark', 16, 11, 4, 17, 16, 5)
	mirror(b, 'dark', 16, 11, 14, 17, 16, 15)
	# зеркала
	mirror(b, 'steel', 17, 32, 20, 20.5, 33, 21)
	mirror(b, 'rubber', 19.5, 28, 19.5, 22.5, 36, 21.5)
	mirror(b, 'glass', 19.8, 28.5, 19.1, 22.2, 35.5, 19.5)
	# дворники
	for s in (-1, 1):
		p = m.part(f'wiper{s}', (s * 8, 28.5, 21.3))
		box(p, 'dark', -.35, 0, 0, .35, 9, .4)
		box(p, 'rubber', -.7, 3, -.15, .7, 10, .1)
	# приборная доска, колонка, руль
	box(b, 'dark', -15, 24, 18, 15, 28, 20)
	gauges(m, driver, 29, 17)
	box(b, 'dark', driver - 1, 20, 17, driver + 1, 26, 19)
	p = m.part('bar', (driver, 27, 15.5))
	box(p, 'rubber', -3.5, 3, -.6, 3.5, 4.2, .6, 'grip')
	box(p, 'rubber', -3.5, -4.2, -.6, 3.5, -3, .6, 'grip')
	box(p, 'rubber', -5.2, -2.5, -.6, -4, 2.5, .6, 'grip')
	box(p, 'rubber', 4, -2.5, -.6, 5.2, 2.5, .6, 'grip')
	for x in (-4, 2.5):
		for y in (2, -3.3):
			box(p, 'rubber', x, y, -.55, x + 1.5, y + 1.3, .55)
	box(p, 'steel', -4, -.5, -.3, 4, .5, .3)
	box(p, 'steel', -1.5, -1.5, -.4, 1.5, 1.5, .4, 'hub')
	box(b, 'red', -2, 25, 17.6, -1, 26, 18)
	box(b, 'amber', 1, 25, 17.6, 2, 26, 18)


def plow():
	m = Model(); b = m.body
	# рама и мосты
	box(b, 'dark', -10, 9, -28, 10, 15, 27)
	for z in (16, -17):
		box(b, 'steel', -14, 6, z - 1, 14, 8, z + 1)
	box(b, 'paint', -12, 12, -3, 12, 16, 22)
	cab(m, -11)
	# сиденья
	box(b, 'seat', -15, 18, 6, 15, 20, 15, 'stitch')
	box(b, 'seat', -15, 20, 2, 15, 30, 6, 'stitch')
	# капот
	box(b, 'paint', -13, 15, 22, 13, 24, 27, 'hood')
	lid(m, 'paint', -13, 24, 22, 13, 25, 27, cab=True)
	box(b, 'grille', -8, 16, 27, 8, 22, 27.6, 'grille')
	box(b, 'white', -3, 22.6, 27, 3, 24.2, 27.3, 'plate')
	box(b, 'dark', -14, 11, 26, 14, 15, 29, 'hazard')
	# крылья
	for z0, z1 in ((7, 25), (-27, -8)):
		mirror(b, 'dark', 12, 15, z0, 22, 16.5, z1)
		mirror(b, 'dark', 12, 11, z0 - 1.5, 22, 15, z0)
		mirror(b, 'dark', 12, 11, z1, 22, 15, z1 + 1.5)
	lights = m.part('lights')
	for s in (-1, 1):
		lamp(m, lights, s * 11.5, 23, 29.4, 2)
		box(b, 'amber', s * 15.5 - 1, 21, 22, s * 15.5 + 1, 23, 23, 'lens')
		box(b, 'red', s * 12 - 2, 16, -28.6, s * 12 + 2, 18, -28, 'lens')
	# кузов с песком
	box(b, 'dark', -16, 16, -28, 16, 19, -2)
	mirror(b, 'paint', 15, 19, -28, 17, 28, -2, 'ribs')
	box(b, 'paint', -15, 19, -28, 15, 28, -26, 'ribs')
	box(b, 'paint', -15, 19, -4, 15, 31, -2, 'ribs')
	mirror(b, 'dark', 14.8, 28, -28, 17.4, 29.2, -2)
	box(b, 'sand', -15, 19, -26, 15, 24, -4)
	box(b, 'sand', -10, 24, -22, 10, 26.5, -9)
	box(b, 'sand', -5, 26.5, -18, 5, 28, -12)
	# разбрасыватель, выхлопная труба, бак
	box(b, 'steel', -4, 11, -31, 4, 16, -28, 'ribs')
	box(b, 'dark', -6, 9, -32, 6, 11, -28, 'hub')
	box(b, 'steel', -15, 15, -1.6, -12, 46, -.4, 'pipe')
	box(b, 'dark', -15.4, 46, -2, -11.6, 47.5, 0)
	box(b, 'steel', 10, 9, -3, 17, 15, 6, 'ribs')
	box(b, 'red', 17, 11, 0, 18.2, 13.5, 2.5, 'cap')
	engine(m, [(6, 25, 24.5), (0, 25, 23.5), (-6, 25, 24.5)])
	# мигалка
	box(b, 'dark', -3.5, 44, 8, 3.5, 45, 15)
	beacon = m.part('beacon', (0, 45, 11.5))
	box(beacon, 'amber', -2.2, 0, -2.2, 2.2, 3.4, 2.2, 'beacon')
	box(beacon, 'chrome', -2.6, 3.4, -2.6, 2.6, 4, 2.6)
	# отвал: изогнутый из трёх полос
	blade = m.part('blade', (0, 0, 35))
	box(blade, 'steel', -39, 0, .6, 39, 2, 2.6, 'edge')
	box(blade, 'paint', -39, 2, -.6, 39, 7, 1, 'blade')
	box(blade, 'paint', -39, 7, -1.2, 39, 12, .4, 'blade')
	box(blade, 'paint', -39, 12, -.6, 39, 14, 1.4, 'hazard')
	box(blade, 'paint', -39, 14, .6, 39, 15, 3, 'blade')
	for s in (-1, 1):
		box(blade, 'dark', s * 39 - .6, 0, -1.6, s * 39 + .6, 15, 3)
		box(blade, 'steel', s * 9 - 1.2, 5, -13, s * 9 + 1.2, 8, -1)
		box(blade, 'chrome', s * 5 - .6, 8, -12, s * 5 + .6, 9.4, -1)
		box(blade, 'steel', s * 36 - .3, 15, 0, s * 36 + .3, 24, .6)
		box(blade, 'red', s * 36 - 1, 24, -.4, s * 36 + 1, 26, 1)
	for s, n in ((-1, 'R'), (1, 'L')):
		wheel(m, f'wheel{n}F', s * 17, 7, 16, 7)
		wheel(m, f'wheel{n}B', s * 17, 7, -17, 7)
	return m


def rover():
	m = Model(); b = m.body
	box(b, 'dark', -12, 7, -27, 12, 15, 27)
	box(m.part('rod'), 'steel', -14, 6, 23, 14, 8, 25)
	box(b, 'dark', -12, 9, 27, 12, 14, 29)
	mirror(b, 'paint', 11, 13.5, -29, 22, 15, 28, 'tread')
	mirror(b, 'paint', 12, 11.5, 28, 22, 14, 29.5)
	mirror(b, 'rubber', 13, 7, -29.6, 21, 13.5, -29, 'flap')
	cab(m, -8)
	# четыре места
	box(b, 'seat', -15, 17, 6, 15, 19, 15, 'stitch')
	box(b, 'seat', -15, 19, 3, 15, 29, 6, 'stitch')
	box(b, 'seat', -15, 17, -13, 15, 19, -5, 'stitch')
	box(b, 'seat', -15, 19, -16, 15, 27, -13, 'stitch')
	# капот со скосом
	box(b, 'paint', -14, 15, 22, 14, 23, 27, 'hood')
	lid(m, 'paint', -14, 23, 22, 14, 24, 27, cab=True)
	box(b, 'paint', -13, 15, 27, 13, 20, 29)
	box(b, 'grille', -7, 15.5, 29, 7, 19.5, 29.6, 'grille')
	box(b, 'white', -3, 21, 27, 3, 22.6, 27.3, 'plate')
	box(b, 'steel', -15, 12, 29, 15, 14, 31)
	mirror(b, 'chrome', 7, 10, 30, 9, 12, 32, 'hub')
	lights = m.part('lights')
	for s in (-1, 1):
		lamp(m, lights, s * 11.5, 23, 29.4, 2)
		box(b, 'amber', s * 15 - 1, 20, 22, s * 15 + 1, 22, 23, 'lens')
		box(b, 'red', s * 13 - 2, 16, -28.4, s * 13 + 2, 18, -27.8, 'lens')
	# кузов с тентом: борта, окна, ступенчатая крыша
	box(b, 'dark', -16, 15, -27, 16, 18, 0)
	mirror(b, 'paint', 15, 18, -27, 17, 25, -1, 'door')
	mirror(b, 'canvas', 15, 25, -27, 16.6, 30, -1, 'folds')
	mirror(b, 'canvas', 15, 37, -27, 16.6, 40, -1, 'folds')
	for z0, z1 in ((-27, -22), (-14, -11), (-4, -1)):
		mirror(b, 'canvas', 15, 30, z0, 16.6, 37, z1, 'folds')
	mirror(b, 'glass', 15.6, 30, -22, 16, 37, -14, 'pane')
	mirror(b, 'glass', 15.6, 30, -11, 16, 37, -4, 'pane')
	box(b, 'canvas', -16, 40, -28, 16, 41.5, -1, 'folds')
	box(b, 'canvas', -13, 41.5, -28, 13, 43, -1, 'folds')
	box(b, 'canvas', -8, 43, -27.5, 8, 43.8, -1.5, 'folds')
	for z in (-27.5, -18, -9, -2):
		mirror(b, 'dark', 16.6, 25, z, 17, 40, z + .8)
		box(b, 'dark', -16.2, 41.4, z, 16.2, 42, z + .8)
	# задний борт и свёрнутый полог
	box(b, 'paint', -15, 18, -28, 15, 27, -26, 'ribs')
	mirror(b, 'canvas', 11, 27, -27.5, 15, 40, -26.5, 'folds')
	box(b, 'canvas', -11, 36, -28.6, 11, 40, -26.5, 'roll')
	mirror(b, 'dark', 6, 35.6, -29, 7, 40.4, -26.4)
	box(b, 'steel', -6, 11, -30, 6, 12, -27, 'tread')
	# на крыше: запаска, канистры, антенна, искатель
	box(b, 'rubber', -6, 44, 1, 6, 47, 13, 'tread')
	box(b, 'steel', -2.5, 46.8, 4.5, 2.5, 47.4, 9.5, 'hub')
	for x in (-14, -10):
		box(b, 'paint', x, 44, 2, x + 3, 49, 8, 'jerry')
	box(b, 'steel', 15.5, 43, -1, 16, 58, -.5)
	box(b, 'red', 15.2, 58, -1.3, 16.3, 59, -.2)
	box(b, 'dark', 11, 44, 17, 12, 46, 18)
	box(b, 'chrome', 9.5, 46, 15.5, 13.5, 49.5, 18.5)
	box(b, 'lens', 10, 46.5, 18.5, 13, 49, 18.9, 'lens')
	# горловина, инструмент
	box(b, 'steel', 17, 18, -9, 18, 22, -5)
	box(b, 'red', 18, 18.8, -8.4, 19, 21.2, -5.6, 'cap')
	box(b, 'wood', -17.8, 20, -25, -17, 21.2, -6)
	box(b, 'steel', -18.2, 19, -9, -17, 23, -5)
	engine(m, [(6, 24, 24.5), (0, 24, 23.5), (-6, 24, 24.5)])
	tracks(m, [16, -16], 9, -26, 26, 12.5, 5, 5, ['L', 'R'])
	return m


def sled():
	m = Model(); b = m.body
	mirror(b, 'steel', 6.4, 0, -17, 7.8, 1, 17)
	mirror(b, 'wood', 6, .8, -18, 8.2, 1.8, 17, 'grain')
	mirror(b, 'wood', 6, 1.4, 17, 8.2, 3.2, 19.4)
	mirror(b, 'wood', 6, 3, 19, 8.2, 5.6, 20.6)
	box(b, 'steel', -7, 4.4, 19.2, 7, 5.4, 20.2)
	for z in (-14, -3, 8, 15):
		mirror(b, 'dark', 6.4, 1.8, z, 7.8, 4.2, z + 1.4)
		box(b, 'dark', -8, 3.6, z, 8, 4.4, z + 1.4)
	# настил из досок
	for i in range(5):
		x = -9 + i * 3.7
		box(b, 'wood', x, 4.4, -17, x + 3.2, 6, 16, 'grain')
	# бортики
	for z in (-16.5, -9, -1.5):
		mirror(b, 'wood', 7.8, 6, z, 9.8, 12, z + 1.8)
	mirror(b, 'paint', 8.2, 8, -17, 9.2, 9.4, 1)
	mirror(b, 'paint', 8.2, 10.4, -17, 9.2, 11.4, 1)
	box(b, 'paint', -8.2, 6, -17, 8.2, 11, -16, 'door')
	box(b, 'seat', -6, 6, 5, 6, 7, 14.5, 'stitch')
	mirror(b, 'steel', 6.5, 6, 12, 7.5, 10, 13)
	box(b, 'steel', -7.5, 9.5, 14, 7.5, 10.5, 15)
	# дышло
	box(b, 'steel', -1, 3.4, 16, 1, 4.6, 25)
	box(b, 'dark', -2, 3, 24.5, 2, 5, 26.5, 'hub')
	mirror(b, 'dark', 1, 3.6, 18, 3.5, 4.4, 19)
	for i in range(8):
		layer, k = divmod(i, 6)
		x, z = k % 2 * 7.6 - 7, k // 2 * 6.5 - 15
		if layer:
			x, z = (i - 6) * 7.6 - 7, -11.5
		p = m.part(f'load{i}', (x, 6 + layer * 5, z))
		if i % 3 == 0:
			box(p, 'sack', 0, 0, 0, 6.4, 4, 5, 'rope')
			box(p, 'sack', 1.4, 4, 1, 5, 5.4, 4, 'rope')
		elif i % 3 == 1:
			box(p, 'wood', 0, 0, 0, 6.4, 5, 5.6, 'crate')
		else:
			box(p, 'paint', 0, 0, 0, 6, 5, 4.4, 'jerry')
			box(p, 'dark', 1, 5, 1.6, 4, 6, 2.8)
	# ёлка лежит вершиной назад и привязана
	tree = m.part('tree', (0, 6, 2))
	box(tree, 'wood', -1.2, 1, -2, 1.2, 3.4, 7, 'rings')
	for i, (r, h) in enumerate(((9, 9), (8, 8), (6.5, 7), (5, 6), (3.5, 4.5), (2, 3))):
		z = -2 - i * 4.4
		box(tree, 'fir', -r, 0, z - 4.5, r, h * .6, z, 'needles')
		box(tree, 'fir', -r * .6, h * .6, z - 4, r * .6, h, z - .5, 'needles')
	box(tree, 'fir', -1, 0, -34, 1, 2, -28, 'needles')
	for z, r, h in ((-8.6, 9.2, 9.2), (-18, 6.7, 7.2)):
		box(tree, 'rope', -r, h - .4, z, r, h + .2, z + .6)
		mirror(tree, 'rope', r - .6, 0, z, r, h - .4, z + .6)
	return m


MACHINES = {'buran': buran, 'taiga': taiga, 'plow': plow, 'rover': rover, 'sled': sled}
PAINT = {'buran': (142, 54, 45), 'taiga': (52, 86, 128), 'plow': (190, 112, 40), 'rover': (86, 98, 62), 'sled': (128, 62, 48)}
COLORS = {
	'dark': (44, 46, 50), 'rubber': (30, 30, 33), 'hose': (38, 36, 36), 'steel': (112, 116, 120), 'chrome': (164, 170, 174),
	'glass': (150, 184, 198), 'amber': (232, 146, 40), 'red': (160, 38, 34), 'lens': (255, 238, 186), 'dial': (214, 208, 188),
	'seat': (62, 48, 42), 'grille': (36, 38, 42), 'white': (212, 210, 200), 'canvas': (112, 108, 80), 'wood': (128, 94, 62),
	'fir': (40, 72, 48), 'sand': (164, 132, 88), 'sack': (150, 128, 96), 'rope': (178, 158, 112),
}
PAINTED = ('paint', 'white', 'steel')


# ---------------------------------------------------------------- развёртка

def faces(c):
	"""Прямоугольники ванильного куба: имя, левый верх в развёртке, размер"""
	w, h, d = c['w'], c['h'], c['d']
	u, v = c['u'], c['v']
	return (('down', u + d, v, w, d), ('up', u + d + w, v, w, d),
			('west', u, v + d, d, h), ('north', u + d, v + d, w, h),
			('east', u + d + w, v + d, d, h), ('south', u + d + w + d, v + d, w, h))


def point(c, face, s, t):
	"""Точка куба для доли (s, t) прямоугольника - ровно как кладёт текстуру ModelPart"""
	x0, y0, z0, w, h, d = c['x'], c['y'], c['z'], c['w'], c['h'], c['d']
	if face == 'north': return (x0 + s * w, y0 + t * h, z0)
	if face == 'south': return (x0 + w - s * w, y0 + t * h, z0 + d)
	if face == 'west': return (x0, y0 + t * h, z0 + d - s * d)
	if face == 'east': return (x0 + w, y0 + t * h, z0 + s * d)
	if face == 'up': return (x0 + s * w, y0 + h, z0 + d - t * d)
	return (x0 + s * w, y0, z0 + d - t * d)


def pack(m, size):
	"""Одинаковые кубы (материал, размер, высота, отделка) делят место; пустые углы развёртки отдаём мелочи. False - не влезло"""
	groups = {}
	for p in m.parts:
		for c in p['cubes']:
			key = (c['mat'], c['deco'], round(c['w'], 2), round(c['h'], 2), round(c['d'], 2), round(p['at'][1] + c['y']))
			groups.setdefault(key, []).append(c)
	used = np.zeros((size, size), bool)
	for cubes in sorted(groups.values(), key=lambda g: (-faces_area(g[0]), -g[0]['w'])):
		c = cubes[0]
		d, w, h = c['d'], c['w'], c['h']
		W, H = math.ceil(2 * (w + d)), math.ceil(d + h)
		left, right, cut = math.floor(d), math.ceil(d + 2 * w), math.ceil(d)
		mask = np.zeros((H, W), bool)
		mask[:cut, left:right] = True
		mask[math.floor(d):, :] = True
		if W > size or H > size: return False
		spot = None
		for v in range(size - H + 1):
			# быстрый отсев по занятости нижней полосы, потом точная маска
			band = used[v + math.floor(d):v + H].any(axis=0)
			run = np.concatenate(([0], np.cumsum(band)))
			for u in np.nonzero(run[W:] - run[:-W] == 0)[0]:
				if not (used[v:v + H, u:u + W] & mask).any():
					spot = (int(u), v)
					break
			if spot: break
		if not spot: return False
		u, v = spot
		used[v:v + H, u:u + W] |= mask
		for c in cubes:
			c['u'], c['v'] = u, v
	return True


def faces_area(c):
	return 2 * (c['w'] + c['d']) * (c['d'] + c['h'])


def build(name):
	m = MACHINES[name]()
	for size, scale in ((128, 2), (256, 1)):
		if pack(m, size):
			return m, size, scale
	raise SystemExit(f'{name}: развёртка не влезает в 256')


# ---------------------------------------------------------------- краска

def noise(*k):
	n = 0
	for v in k:
		n = (n * 1000003 ^ int(v)) & 0xffffffff
	n = (n ^ (n >> 13)) * 0x5bd1e995 & 0xffffffff
	return ((n ^ (n >> 15)) & 0xffff) / 65536


def shade(c, k):
	return tuple(max(0, min(255, round(v * k))) for v in c)


def mix(a, b, t):
	return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


def texel(name, c, face, i, j, W, H, p, scale, seed):
	"""Цвет одного пикселя грани. i,j - пиксель внутри грани W x H, p - точка в модели"""
	mat, deco = c['mat'], c['deco']
	base = PAINT[name] if mat == 'paint' else COLORS[mat]
	x, y, z = p
	up, side = face == 'up', face in ('north', 'south', 'east', 'west')
	# в боковой грани строка 0 - низ
	top_row = H - 1 - j if side else j
	n = noise(seed, i, j, ord(face[0]), ord(face[-1]))
	n2 = noise(seed, i // (2 * scale), j // (2 * scale), ord(face[0]), 7)
	col = shade(base, .93 + .1 * n + .06 * n2)
	edge = min(i, j, W - 1 - i, H - 1 - j)
	alpha = 255
	if mat == 'glass':
		alpha = 52
		col = (150, 184, 198)
		diag = (i + (H - j)) % max(6, (W + H) // 2)
		if diag < 2 * scale: col, alpha = (214, 232, 238), 82
		rim = edge / max(1, scale)
		if deco in ('screen', 'pane') and (rim < 1 or (rim < 3 and n > .55)):
			col, alpha = (224, 238, 244), 150
		return col + (alpha,)
	if mat == 'lens':
		r = math.hypot((i + .5) / W - .5, (j + .5) / H - .5) * 2
		col = mix((255, 252, 226), (206, 176, 118), min(1, r))
		if r > .35 and (i % (2 * scale)) == 0: col = shade(col, .9)
		return col + (255,)
	if deco == 'lens':                       # рассеиватели фонарей
		col = shade(base, 1.15 if (i // scale) % 2 else .85)
		if edge == 0: col = shade(base, .6)
		elif i == 1 and top_row == 1: col = mix(col, (255, 255, 255), .55)
		return col + (255,)
	if deco == 'dial':
		if face != 'north': return (52, 54, 58, 255)
		cx, cy = (i + .5) / W - .5, (j + .5) / H - .5
		r, a = math.hypot(cx, cy) * 2, math.atan2(cy, cx)
		if r > .92: return (150, 154, 158, 255)
		if r > .62 and int((a + math.pi) * 3.2) % 2 == 0: return (52, 50, 48, 255)
		return shade((218, 212, 192), .96 + .06 * n) + (255,)
	# отделка по материалам
	if mat == 'grille' or deco == 'grille':
		bar = (top_row // scale) % 2 == 0
		col = shade((96, 100, 104) if bar else (24, 25, 28), .9 + .2 * n)
		if edge == 0: col = (130, 134, 138)
		return col + (255,)
	if mat == 'rubber':
		if deco == 'tread' and (int(math.floor(x + z + (y if side else 0))) // 2) % 2 == 0: col = shade(col, .68)
		if deco == 'track' and int(math.floor((z if face in ('up', 'down', 'east', 'west') else y) / 1.5)) % 2 == 0: col = shade(col, 1.5)
		if deco == 'grip' and (i // scale) % 2 == 0: col = shade(col, 1.45)
		if deco == 'flap' and edge == 0: col = shade(col, 1.6)
		if y < 3 and n > .8: col = (196, 206, 214)
		if edge == 0 and deco != 'track': col = shade(col, 1.3)
		return col + (255,)
	if mat == 'fir':
		col = shade(base, .72 + .5 * noise(seed, i // scale, j // scale, 3) + .12 * n)
		if noise(seed, i, j // (2 * scale), 11) > .9: col = shade(col, 1.45)
		if (up and n2 > .62) or (side and top_row < 1 * scale and n > .45): col = (220, 230, 236)
		return col + (255,)
	if mat == 'wood':
		along = (j if up else i) // scale
		across = (i if up else j) // scale
		col = shade(base, .86 + .24 * noise(seed, across, 5) + .08 * n)
		if noise(seed, across, along // 3, 9) > .86: col = shade(col, .72)
		if deco == 'crate':
			a, b = (i + .5) / W, (j + .5) / H
			if edge < scale or abs(a - b) < .1 and side: col = shade(base, 1.2)
			if edge == scale: col = shade(base, .55)
		if edge == 0: col = shade(col, .68)
		if up and noise(seed, i, j, 13) > .93: col = (214, 222, 228)
		return col + (255,)
	if mat in ('canvas', 'sack', 'seat', 'rope'):
		weave = 1.05 if (i + j) % 2 else .95
		col = shade(col, weave)
		if deco == 'folds':
			wave = math.sin((z if face in ('east', 'west', 'up') else x) * .9) * .5 + math.sin(y * .7 + x * .2) * .5
			col = shade(col, 1 + .14 * wave)
			if edge == 0: col = shade(col, .74)
		if deco == 'roll' and (top_row // scale) % 2 == 0: col = shade(col, .8)
		if deco == 'stitch':
			if edge == scale and (i + j) % (2 * scale) < scale: col = shade(base, 1.9)
			if edge == 0: col = shade(col, .7)
			if up and noise(seed, i // 3, j, 17) > .95: col = shade(col, 1.35)
		if deco == 'rope' and side and abs(i - W // 2) < scale: col = (178, 158, 112)
		if up and mat == 'canvas' and n2 > .72: col = mix(col, (210, 218, 224), .65)
		return col + (255,)
	if mat == 'sand':
		col = shade(base, .8 + .4 * n)
		if up and noise(seed, i // 3, j // 3, 19) > .55: col = mix(col, (220, 228, 234), .8)
		return col + (255,)
	# крашеный и голый металл
	if edge == 0:
		col = shade(col, 1.24 if top_row == 0 or up else .7)
	elif side and top_row == H - 1:
		col = shade(col, .78)
	big = W >= 6 * scale and H >= 4 * scale
	if side: col = shade(col, 1.07 - .16 * (top_row / max(1, H - 1)))
	if mat == 'chrome' and (i + j) % (5 * scale) < 2: col = shade(col, 1.25)
	if deco == 'ribs' and (i // scale) % 6 == 3: col = shade(col, .68)
	if deco == 'ribs' and (i // scale) % 6 == 4: col = shade(col, 1.22)
	if deco == 'louver' and (i // scale) % 3 == 0 and 2 * scale < i < W * .5 and scale <= top_row < H - scale: col = shade(col, .5)
	if deco == 'hood' and up and W > 8 * scale:
		if i in (3 * scale, W - 1 - 3 * scale): col = shade(col, .66)
	if deco == 'door' and side and W > 10 * scale:
		if edge == 2 * scale: col = shade(col, .6)
		if edge == 2 * scale + 1: col = shade(col, 1.18)
	if deco == 'stripe' and side and H > 2 * scale:
		if scale * 1 <= top_row < scale * 2: col = shade((214, 216, 208), .9 + .1 * n)
		if scale * 3 <= top_row < scale * 3 + 1: col = (188, 76, 58)
	if deco == 'hazard':
		if int(math.floor((x + y + z) / 3)) % 2 == 0: col = shade((36, 36, 38), .9 + .2 * n)
		else: col = shade((204, 160, 46), .9 + .16 * n)
	if deco == 'blade' and face in ('south', 'north') and int(abs(x)) % 13 == 6: col = shade(col, .72)
	if deco == 'edge': col = shade(COLORS['steel'], 1.15 + .25 * (noise(seed, i // 2, 23) - .5))
	if deco == 'pipe':
		col = shade(col, 1.25 if (top_row // scale) % 3 == 0 else .9)
		if n2 > .6: col = mix(col, (112, 70, 42), .55)
	if deco in ('hub', 'cap'):
		r = math.hypot((i + .5) / W - .5, (j + .5) / H - .5) * 2
		col = shade(col, 1.25 if r < .35 else .72 if .55 < r < .8 else 1)
	if deco == 'rings' and (top_row // scale) % 2: col = shade(col, .72)
	if deco == 'plate':
		col = shade((206, 202, 188), .95 + .08 * n)
		if edge == 0: col = (80, 82, 86)
		elif H // 2 - 1 <= j <= H // 2 and (i // scale) % 2 == 1: col = (60, 60, 66)
		return col + (255,)
	if deco == 'jerry' and side:
		a, b = (i + .5) / W, (j + .5) / H
		if abs(a - b) < .09 or abs(a + b - 1) < .09: col = shade(col, .74)
	# заклёпки по углам и вдоль швов
	step = 5 * scale
	if big and deco not in ('hazard', 'stripe', 'edge'):
		ring = scale
		on_row = j in (ring, H - 1 - ring) and (i - ring) % step == 0 and ring <= i <= W - 1 - ring
		if on_row: col = mix(col, (210, 214, 216), .45)
		under = j - 1 in (ring, H - 1 - ring) and (i - ring) % step == 0 and ring <= i <= W - 1 - ring
		if under: col = shade(col, .62)
	# сколы: грунт и ржавчина, чаще у краёв и внизу
	if mat == 'paint':
		chip = noise(seed, i // scale, j // scale, 31, ord(face[0]))
		near = edge < 2 * scale
		if chip > (.925 if near else .985):
			col = (108, 66, 40) if noise(seed, i, j, 37) > .45 else (142, 138, 128)
		elif side and top_row > H * .6 and noise(seed, i // scale, 41, ord(face[0])) > .78:
			col = mix(col, (112, 68, 40), .35 + .3 * n)
	elif mat == 'steel' and n2 > .84:
		col = mix(col, (116, 72, 44), .5)
	# грязный снег понизу и иней по верху
	if y < 7 and side and n > .86: col = mix(col, (190, 200, 208), .7)
	if up and noise(seed, i // scale, j // scale, 43) > .945: col = mix(col, (214, 228, 238), .6)
	if side and top_row == 1 and n > .72: col = mix(col, (214, 228, 238), .4)
	return col + (255,)


def snow_texel(c, face, i, j, W, H, p, scale, seed):
	if c['mat'] in ('lens', 'dial'): return None
	n = noise(seed, i // scale, j // scale, 53)
	white = shade((224, 233, 240), .94 + .08 * noise(seed, i, j, 59))
	if face == 'up':
		cover = .12 if c['mat'] == 'glass' else .82
		return white + (255,) if n < cover else None
	if face == 'down' or c['mat'] in ('rubber', 'fir'): return None
	top_row = H - 1 - j
	drip = 1 + int(noise(seed, i // scale, 61, ord(face[0])) * 2.4)
	if top_row < drip * scale and c['w'] > 2 and c['d'] > .45:
		return white + (255,)
	if c['mat'] == 'glass' and (j < 2 * scale or n > .88): return white + (170,)
	return None


def paint_atlas(name, m, size, scale, snow=False):
	img = np.zeros((size * scale, size * scale, 4), np.uint8)
	done = set()
	for part in m.parts:
		for c in part['cubes']:
			spot = (c['u'], c['v'], c['w'], c['h'], c['d'])      # мелочь в пустом углу может делить начало с крупным
			if spot in done: continue
			done.add(spot)
			seed = c['u'] * 977 + c['v']
			for face, u, v, fw, fh in faces(c):
				x0, y0 = math.floor(u * scale + 1e-6), math.floor(v * scale + 1e-6)
				x1, y1 = math.ceil((u + fw) * scale - 1e-6), math.ceil((v + fh) * scale - 1e-6)
				W, H = x1 - x0, y1 - y0
				for j in range(H):
					for i in range(W):
						lp = point(c, face, (i + .5) / W, (j + .5) / H)
						p = tuple(a + b for a, b in zip(lp, part['at']))
						col = (snow_texel if snow else lambda *a: texel(name, *a))(c, face, i, j, W, H, p, scale, seed)
						if col: img[y0 + j, x0 + i] = col
	return Image.fromarray(img, 'RGBA')


def moving_parts(m, name):
	if name not in ('rover', 'plow'): return
	glass = m.part('shield')
	rod = m.part('rod') if name == 'plow' else None
	doors = [m.part(f'door{i}', ((-1 if i % 2 == 0 else 1) * 16, 0, 21 if i < 2 else -1))
			for i in range(4 if name == 'rover' else 2)]
	for c in m.body['cubes'][:]:
		x, y, z = c['x'] + c['w'] / 2, c['y'], c['z']
		if c['deco'] == 'screen':
			part = glass
		elif abs(x) >= 15 and abs(x) < 18 and (c['deco'] == 'door'
				or (y, z) in ((28, 2), (28, 11), (24, 3), (19, 18.5), (25, 18.5))
				or name == 'rover' and z < 0 and 25 <= y <= 37 and c['mat'] in ('glass', 'canvas', 'dark')):
			part = doors[(2 if z < 0 else 0) + int(x > 0)]
		elif name == 'plow' and y == 6 and z == 15:
			part = rod
		else:
			continue
		m.body['cubes'].remove(c)
		for k, offset in zip('xyz', part['at']): c[k] -= offset
		part['cubes'].append(c)


def geo(name, m, size):
	moving_parts(m, name)
	out = [f't {size}']
	for p in m.parts:
		out.append('p %s %g %g %g %g %g' % (p['name'], *p['at'], p['rx'], p['radius']))
		for c in p['cubes']:
			out.append('c %d %d %g %g %g %g %g %g' % (c['u'], c['v'], c['x'], c['y'], c['z'],
					round(c['w'], 3), round(c['h'], 3), round(c['d'], 3)))
	return '\n'.join(out) + '\n'


# ---------------------------------------------------------------- предметы, колонка, приборы

def sprite(rows, pal):
	img = Image.new('RGBA', (16, 16))
	assert len(rows) == 16 and all(len(r) == 16 for r in rows), rows
	for y, row in enumerate(rows):
		for x, ch in enumerate(row):
			if ch != '.': img.putpixel((x, y), pal[ch] + (255,))
	return img


def outline(img, col=(30, 28, 32, 255)):
	a = np.array(img)
	solid = a[..., 3] > 0
	near = np.zeros_like(solid)
	near[1:] |= solid[:-1]; near[:-1] |= solid[1:]
	near[:, 1:] |= solid[:, :-1]; near[:, :-1] |= solid[:, 1:]
	a[near & ~solid] = col
	return Image.fromarray(a, 'RGBA')


def items():
	p = {'k': (30, 28, 32), 's': (112, 116, 120), 'S': (176, 182, 186), 'd': (66, 68, 74), 'r': (142, 54, 45), 'R': (186, 82, 64),
		 'y': (214, 166, 64), 'Y': (246, 208, 110), 'w': (216, 214, 204), 'g': (150, 184, 198), 'b': (52, 86, 128), 'B': (86, 128, 172),
		 'o': (190, 112, 40), 'O': (228, 150, 62), 'm': (86, 98, 62), 'M': (122, 136, 88), 'n': (128, 94, 62), 'N': (166, 128, 88), 'c': (126, 120, 90)}
	art = {
		'buran': ['................', '................', '................', '..........g.....', '........kkgg....', '....kkkk.dgg....',
				  '...kkkkkkdrrrr..', '.SSrrrrrrrrrRRyY', '..rRRRRRRrrrrrrr', '..rrrrrrrrrrrrr.', '..dddddddd.s.s..', '.ksdskdsk..s.s..',
				  '.kkkkkkkk.ssssss', '............ssSS', '................', '................'],
		'taiga': ['................', '................', '................', '................', '.........gg.....', '.....kkk.dgg....',
				  '..bbkkkkkdbbb...', '.bBBbbbbbbBBBbY.', '..bwwwwwwwwwwbbb', '..bbbbbbbbbbbbd.', '..ddddddd..s.s..', '.ksdskdsk..s.s..',
				  '.kkkkkkk..ssssss', '............sssS', '................', '................'],
		'plow': ['................', '......yY........', '...ooooooooo....', '...oOOOOOOOo....', '...ogggdgggo....', '...ogggdgggo....',
				 '.ooooooooooooo..', '.oOOOOoOOOOOoooo', '.oOOOOoOOOOOoY..', '.ooooooooooooodd', '..kkk......kkkSS', '.kkskk....kksdSy',
				 '.ksSsk....ksSsSk', '.kkskk....kkskSy', '..kkk......kkkSS', '................'],
		'rover': ['................', '................', '..ccccccc.......', '.cccccccccmmmm..', '.cggcggccmgggm..', '.cggcggccmgggm..',
				  '.cccccccccmmmmm.', '.mmmmmmmmmmMMMMm', '.mMMMMMMMMmMMMMY', '.mmmmmmmmmmmmmmm', 'kkkkkkkkkkkkkkkk', 'ksdksdksdksdksdk',
				  'kddkddkddkddkddk', '.kkkkkkkkkkkkkk.', '................', '................'],
		'sled': ['................', '................', '................', '................', '.n...n...n......', '.nrrrnrrrnrr....',
				 '.n...n...n......', '.nrrrnrrrnrr....', '.NNNNNNNNNNNNNN.', '.nnnnnnnnnnnnnnn', '..s....s....s..s', '..s....s....s..s',
				 '.SSSSSSSSSSSSSS.', '................', '................', '................'],
		'key': ['................', '..........kkk...', '.........rrrrr..', '........rrRRRrr.', '........rR...Rr.', '........rR...Rr.',
				'........rrRRRrr.', '.......SSrrrrr..', '......SSs.rrr...', '.....SSs........', '....SSs.........', '...SSsS.........',
				'..SSs.s.........', '..SsS...........', '...s............', '................'],
		'canister': ['................', '..ddd....ss.....', '..d.d...sSS.....', '..dddddddss.....', '.rRRRRRRRRRr....', '.rRrrrrrrrRr....',
					 '.rrRrrrrrRrr....', '.rrrRrrrRrrr....', '.rrrrRrRrrrr....', '.rrrrrRrrrrr....', '.rrrrRrRrrrr....', '.rrrRrrrRrrr....',
					 '.rrRrrrrrRrr....', '.rRrrrrrrrRr....', '.rrrrrrrrrrr....', '................'],
		'plug': ['................', '...........ss...', '..........sSS...', '.........wwS....', '........wwwd....', '.......dwwd.....',
				 '......wwwd......', '.....dwwd.......', '....SSSd........', '...sSSSS........', '....sSss........', '...dsds.........',
				 '..sdsd..........', '...ds...........', '..s.............', '................'],
		'hose': ['................', '.....kkkkk......', '...kkdddddkk....', '..kdd.....ddk...', '..kd.......dk...', '.kd.........dk..',
				 '.kd.........dk..', '.kd.........dk..', '..kd.......dk...', '..kdd.....ddk...', '...kkddddddk....', '.....kkkkkdd....',
				 '..........SSs...', '..........sSS...', '...........ss...', '................'],
		'belt': ['................', '................', '.........kkkk...', '........kddddk..', '.......kdk..kdk.', '......kdk...kdk.',
				 '.....kdk....kdk.', '....kdk....kdk..', '...kdk....kdk...', '..kdk....kdk....', '.kdk....kdk.....', '.kdk..kkdk......',
				 '.kdkkkddk.......', '..kddddk........', '...kkkk.........', '................'],
	}
	(RES / 'textures/item').mkdir(parents=True, exist_ok=True)
	for name, rows in art.items():
		outline(sprite(rows, p)).save(RES / f'textures/item/{name}.png')


def block_textures():
	(RES / 'textures/block').mkdir(parents=True, exist_ok=True)
	def tile(base, seed, f):
		img = Image.new('RGBA', (16, 16))
		for y in range(16):
			for x in range(16):
				col = shade(base, .9 + .14 * noise(seed, x, y) + .06 * noise(seed, x // 3, y // 3))
				img.putpixel((x, y), f(x, y, col) + (255,))
		return img
	def steel(x, y, c):
		if x in (0, 15) or y in (0, 15): c = shade(c, .72)
		if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)): c = (186, 190, 194)
		if noise(5, x // 2, y // 2) > .86: c = mix(c, (112, 70, 42), .6)
		return c
	def body(x, y, c):
		# колонка: боковины 2..14, высота 2..9 от низа -> строки 7..14
		if x in (2, 13): c = shade(c, .7)
		if y == 7: c = shade(c, 1.25)
		if 8 <= y <= 10 and 5 <= x <= 10: c = (212, 206, 188) if not (y == 9 and x % 2) else (80, 70, 62)
		if y >= 12 and noise(9, x, y) > .72: c = (112, 70, 42)
		if y == 13 and noise(9, x) > .5: c = (214, 224, 232)
		return c
	def meter(x, y, c):
		# окошко счётчика: строки 2..6, текст рисует PumpRenderer
		if y <= 1: c = shade((196, 190, 172), 1 if noise(3, x, y) > .2 else .86)
		if 2 <= y <= 6 and 3 <= x <= 12: c = (24, 26, 28)
		if (2 <= y <= 6 and x in (3, 12)) or (y in (2, 6) and 3 <= x <= 12): c = (150, 154, 158)
		if y >= 7 and x in (1, 14): c = shade(c, .74)
		return c
	tile((112, 116, 120), 1, steel).save(RES / 'textures/block/steel.png')
	tile((142, 54, 45), 2, body).save(RES / 'textures/block/pump.png')
	tile((142, 54, 45), 4, meter).save(RES / 'textures/block/meter.png')


def dashboard():
	(RES / 'textures/gui').mkdir(parents=True, exist_ok=True)
	img = Image.new('RGBA', (128, 128))
	d = ImageDraw.Draw(img)
	# щиток
	d.rounded_rectangle((0, 0, 115, 47), 7, fill=(34, 36, 40, 235), outline=(12, 12, 14, 255))
	d.rounded_rectangle((2, 2, 113, 45), 6, outline=(86, 90, 96, 255))
	for x, y in ((5, 5), (5, 42), (110, 42), (46, 5)):
		img.putpixel((x, y), (170, 176, 180, 255)); img.putpixel((x + 1, y + 1), (14, 14, 16, 255))
	for y in range(3, 45):
		for x in range(3, 113):
			if noise(71, x, y) > .93: img.putpixel((x, y), (52, 55, 60, 235))
	def dial(cx, cy, r, a0, a1, ticks, red):
		d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(208, 201, 180, 255), outline=(150, 154, 158, 255))
		d.ellipse((cx - r - 1, cy - r - 1, cx + r + 1, cy + r + 1), outline=(14, 14, 16, 255))
		for i in range(ticks + 1):
			a = math.radians(a0 + (a1 - a0) * i / ticks - 90)
			col = (170, 52, 40, 255) if i in red else (52, 48, 44, 255)
			inner = r - (4 if i % 2 == 0 else 3)
			d.line((cx + math.cos(a) * inner, cy + math.sin(a) * inner, cx + math.cos(a) * (r - 2), cy + math.sin(a) * (r - 2)), fill=col)
	dial(26, 24, 20, -130, 130, 10, (9, 10))
	dial(69, 28, 15, -61, 61, 4, (0,))
	# канистра под стрелкой бензина
	d.rectangle((66, 33, 72, 40), fill=(96, 50, 40, 255)); d.line((67, 32, 69, 32), fill=(96, 50, 40, 255))
	d.line((67, 34, 71, 39), fill=(208, 201, 180, 255)); d.line((71, 34, 67, 39), fill=(208, 201, 180, 255))
	# гнёзда ламп и замок
	for x, y in ((92, 6), (103, 6), (92, 17), (103, 17)):
		d.rounded_rectangle((x, y, x + 8, y + 8), 3, fill=(20, 20, 22, 255), outline=(70, 72, 78, 255))
	d.ellipse((94, 28, 108, 42), fill=(150, 154, 158, 255), outline=(14, 14, 16, 255))
	d.ellipse((97, 31, 105, 39), fill=(70, 72, 78, 255)); d.line((101, 32, 101, 38), fill=(14, 14, 16, 255))
	# лампы 9x9: масло, холод, отвал, мотор
	icons = (
		((214, 66, 48), ['.........', '.........', 'aa...a...', '.aaaaaaa.', '..aaaaa.a', '..aaaaa..', '........a', '.........', '.........']),
		((92, 158, 232), ['....a....', '..a.a.a..', '...aaa...', '.a..a..a.', '.aaaaaaa.', '.a..a..a.', '...aaa...', '..a.a.a..', '....a....']),
		((232, 166, 48), ['.........', '......aa.', '.....aa..', 'a...aa...', 'aa..aa...', '.a..aa...', '.....aa..', '......aa.', '.........']),
		((116, 206, 104), ['.........', '...aaa...', '....a....', '.aaaaaa..', 'a.aaaaaa.', 'aaaaaaaa.', 'a.aaaaaa.', '..aaaaa..', '.........']),
	)
	for n, (col, rows) in enumerate(icons):
		for y, row in enumerate(rows):
			for x, ch in enumerate(row):
				img.putpixel((n * 10 + x, 52 + y), col + (255,) if ch == 'a' else (col[0] // 3, col[1] // 3, col[2] // 3, 255 if 0 < x < 8 and 0 < y < 8 else 0))
	# ключ 9x18, ось вращения в строке 4
	key = ['..kkkkk..', '.krrrrrk.', 'krrkkkrrk', 'krrk.krrk', 'krrkkkrrk', 'krrrrrrrk', '.krrrrrk.', '..kSSSk..', '...kSk...',
		   '...kSk...', '...kSSk..', '...kSk...', '...kSSk..', '...kSk...', '...kkk...', '.........', '.........', '.........']
	for y, row in enumerate(key):
		for x, ch in enumerate(row):
			if ch != '.': img.putpixel((48 + x, 52 + y), {'k': (20, 18, 20), 'r': (160, 56, 46), 'S': (190, 196, 200)}[ch] + (255,))
	# стрелка: столбик 64..66, ось в строке 68
	for y in range(52, 72):
		img.putpixel((65, y), (188, 46, 34, 255))
		if y > 60: img.putpixel((64, y), (150, 36, 28, 255)); img.putpixel((66, y), (112, 28, 22, 255))
	for x in range(64, 67):
		for y in range(67, 70): img.putpixel((x, y), (40, 40, 44, 255))
	img.save(RES / 'textures/gui/dashboard.png')


def glow():
	img = Image.new('RGBA', (32, 32))
	for y in range(32):
		for x in range(32):
			r = math.hypot(x - 15.5, y - 15.5) / 15.5
			a = max(0, 1 - r) ** 2.2
			img.putpixel((x, y), (255, 255, 255, round(210 * a)))
	img.save(RES / 'textures/entity/glow.png')


def damage(name, m, size, scale):
	img = Image.new('RGBA', (size * scale, size * scale))
	d = ImageDraw.Draw(img)
	for c in m.body['cubes']:
		if c['deco'] not in ('door', 'hood', 'stripe'): continue
		for _, u, v, w, h in faces(c):
			if w * scale < 10 or h * scale < 7: continue
			x, y = int((u + w * .42) * scale), int((v + h * .45) * scale)
			d.polygon([(x-3,y-1),(x+1,y-2),(x+4,y),(x+1,y+2),(x-2,y+1)], (28,24,21,131))
			d.line([(x-4,y-1),(x-1,y-2),(x+1,y-2),(x+3,y-1)], (29,28,28,215))
			d.line([(x-2,y+1),(x+1,y+2),(x+4,y)], (214,196,164,180))
			d.line([(x-1,y),(x+2,y-1)], (117,76,50,245))
	img.save(RES / f'textures/entity/dent_{name}.png')


def main():
	(RES / 'textures/entity').mkdir(parents=True, exist_ok=True)
	(RES / 'geo').mkdir(parents=True, exist_ok=True)
	for name in MACHINES:
		m, size, scale = build(name)
		paint_atlas(name, m, size, scale).save(RES / f'textures/entity/{name}.png')
		paint_atlas(name, m, size, scale, snow=True).save(RES / f'textures/entity/snow_{name}.png')
		if name != 'sled': damage(name, m, size, scale)
		(RES / f'geo/{name}.txt').write_text(geo(name, m, size))
		print(name, 'развёртка', size, 'x', scale, 'кубов', sum(len(p['cubes']) for p in m.parts))
	items()
	block_textures()
	dashboard()
	glow()


if __name__ == '__main__':
	main()
