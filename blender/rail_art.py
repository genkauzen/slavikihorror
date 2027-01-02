#!/usr/bin/env python3
"""Поезд: геометрия вагонов (geo/*.txt), пиксельные текстуры до 512x512, силуэты GhostTrain, иконки и изометрический просмотр.
Координаты в 1/16 блока: вперёд +Z, вверх +Y, левый борт +X (как в ride_art.py). Рельсы на Y = 0..1, пол на Y = 30, потолок на Y = 66."""
import math
import pathlib
import struct
import sys
import zlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / 'src/main/resources/assets/slaviki_rail'


def write_png(path, w, h, rgba_bytes):
	"""Запись RGBA PNG средствами стандартной библиотеки (без PIL/numpy)."""
	def chunk(kind, data):
		return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data) & 0xffffffff)
	stride = w * 4
	raw = bytearray((stride + 1) * h)
	for y in range(h):
		dst = y * (stride + 1)
		src = y * stride
		raw[dst] = 0
		raw[dst + 1:dst + 1 + stride] = rgba_bytes[src:src + stride]
	ihdr = struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)
	png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr) + chunk(b'IDAT', zlib.compress(bytes(raw), 6)) + chunk(b'IEND', b'')
	pathlib.Path(path).parent.mkdir(parents=True, exist_ok=True)
	pathlib.Path(path).write_bytes(png)


def read_png(path):
	"""Чтение RGBA PNG (non-interlaced 8-bit RGBA), записанного write_png."""
	d = pathlib.Path(path).read_bytes()
	i, body, w, h = 8, bytearray(), 0, 0
	while i + 12 <= len(d):
		n, = struct.unpack('>I', d[i:i + 4])
		kind, part = d[i + 4:i + 8], d[i + 8:i + 8 + n]
		if kind == b'IHDR':
			w, h = struct.unpack('>II', part[:8])
		elif kind == b'IDAT':
			body.extend(part)
		i += 12 + n
	raw = zlib.decompress(bytes(body))
	stride = w * 4
	out = bytearray(w * h * 4)
	for y in range(h):
		src = y * (stride + 1) + 1
		out[y * stride:(y + 1) * stride] = raw[src:src + stride]
	return w, h, out


class Model:
	def __init__(self):
		self.parts = []
		self.body = self.part('body')

	def part(self, name, at=(0, 0, 0), rx=0.0, radius=0.0):
		p = {'name': name, 'at': at, 'rx': rx, 'radius': radius, 'cubes': []}
		self.parts.append(p)
		return p


def box(part, mat, x0, y0, z0, x1, y1, z1, deco=''):
	if x1 <= x0 or y1 <= y0 or z1 <= z0:
		return
	part['cubes'].append({
		'mat': mat, 'x': round(x0, 2), 'y': round(y0, 2), 'z': round(z0, 2),
		'w': round(x1 - x0, 2), 'h': round(y1 - y0, 2), 'd': round(z1 - z0, 2), 'deco': deco,
	})


def mirror(part, mat, x0, y0, z0, x1, y1, z1, deco=''):
	box(part, mat, x0, y0, z0, x1, y1, z1, deco)
	box(part, mat, -x1, y0, z0, -x0, y1, z1, deco)


def seg_z(part, mat, x0, y0, z0, x1, y1, z1, step=32, deco=''):
	"""Режет длинный куб вдоль Z на куски <= step, чтобы развёртка легко влезала в 512x512 и делила UV."""
	z = z0
	while z < z1 - 1e-4:
		zn = min(z1, z + step)
		box(part, mat, x0, y0, z, x1, y1, zn, deco)
		z = zn


def mirror_seg_z(part, mat, x0, y0, z0, x1, y1, z1, step=32, deco=''):
	seg_z(part, mat, x0, y0, z0, x1, y1, z1, step, deco)
	seg_z(part, mat, -x1, y0, z0, -x0, y1, z1, step, deco)


# ---------------------------------------------------------------- общие ж/д узлы

def wheelset(b, z, r=6.0):
	"""Колёсная пара с ребордами и осью: рельсы на y = 1, центр оси на y = 1 + r"""
	cy = 1.0 + r
	box(b, 'steel', -13.5, cy - 1.3, z - 1.3, 13.5, cy + 1.3, z + 1.3, 'axle')
	a, c = round(r * 0.44, 1), round(r * 0.78, 1)
	for s in (-1, 1):
		x0, x1 = (10.5, 13.5) if s > 0 else (-13.5, -10.5)
		box(b, 'wheel', x0, cy - r, z - a, x1, cy + r, z + a, 'wheel')
		box(b, 'wheel', x0 + .05, cy - a, z - r, x1 - .05, cy + a, z + r, 'wheel')
		box(b, 'wheel', x0 + .1, cy - c, z - c, x1 - .1, cy + c, z + c, 'wheel')
		# реборда внутри колеи
		fx0, fx1 = (9.8, 10.6) if s > 0 else (-10.6, -9.8)
		box(b, 'steel', fx0, cy - r - .8, z - a, fx1, cy + r + .8, z + a)
		# букса снаружи
		bx0, bx1 = (13.5, 16.5) if s > 0 else (-16.5, -13.5)
		box(b, 'dark', bx0, cy - 2.4, z - 2.4, bx1, cy + 2.4, z + 2.4, 'hub')


def bogie(b, zc, span=14.0, r=6.0):
	"""Двухосная тележка с рамой, пружинами, листовой рессорой и тормозными колодками"""
	wheelset(b, zc - span, r)
	wheelset(b, zc + span, r)
	cy = 1.0 + r
	# боковины рамы
	mirror(b, 'dark', 13.5, cy + 1.2, zc - span - 5, 17.5, cy + 5.2, zc + span + 5, 'frame')
	mirror(b, 'dark', 13.8, cy - 2.2, zc - span + 3, 17.2, cy + 1.4, zc + span - 3, 'frame')
	# центральная балка и шкворень
	box(b, 'dark', -15, cy + 2.5, zc - 4.5, 15, cy + 7.5, zc + 4.5, 'frame')
	box(b, 'steel', -6, cy + 7.5, zc - 4, 6, 20.5, zc + 4)
	# винтовые пружины и рессорный комплект по центру боковин
	for dz in (-3.2, 3.2):
		mirror(b, 'rust', 14.2, cy - 1.8, zc + dz - 1.6, 17.6, cy + 3.4, zc + dz + 1.6, 'spring')
	mirror(b, 'steel', 14.0, cy - 2.6, zc - 6.5, 17.8, cy - 1.4, zc + 6.5, 'leaf')
	# тормозные колодки у колёс
	for dz in (-span + r + .3, span - r - 2.3):
		mirror(b, 'rust', 10.6, cy - 3.5, zc + dz, 13.4, cy + 2.5, zc + dz + 2.0)


def end_gear(b, z_end, sign, has_buffers=True, hazard=False):
	"""Буферный брус, автосцепка, буфера и тормозные шланги на торце (sign = +1 нос, -1 хвост)"""
	z0 = z_end - 4 if sign > 0 else z_end
	z1 = z_end if sign > 0 else z_end + 4
	box(b, 'hazard' if hazard else 'dark', -23, 15, z0, 23, 21.5, z1, 'hazard' if hazard else 'frame')
	# автосцепка по центру
	cz0, cz1 = (z_end - 1, z_end + 2.6) if sign > 0 else (z_end - 2.6, z_end + 1)
	box(b, 'dark', -3.2, 14.5, cz0, 3.2, 19.5, cz1, 'frame')
	hz0, hz1 = (z_end + 1.8, z_end + 4.4) if sign > 0 else (z_end - 4.4, z_end - 1.8)
	box(b, 'steel', -4.2, 14.0, hz0, 4.2, 20.0, hz1, 'hub')
	# тормозные шланги (свисают дугой)
	for s in (-1, 1):
		hx = s * 7.2
		sz0, sz1 = (z_end - .5, z_end + 2.0) if sign > 0 else (z_end - 2.0, z_end + .5)
		box(b, 'hose', hx - .9, 10.0, sz0, hx + .9, 15.5, sz1)
		box(b, 'hose', hx - .9, 8.2, sz0 + sign * .8, hx + .9, 10.5, sz1 + sign * .8)
		box(b, 'steel', hx - 1.1, 7.6, sz0 + sign * 1.1, hx + 1.1, 9.0, sz1 + sign * 1.1)
	if has_buffers:
		for s in (-1, 1):
			bx = s * 15.5
			bz0, bz1 = (z_end, z_end + 3.2) if sign > 0 else (z_end - 3.2, z_end)
			box(b, 'dark', bx - 2.0, 15.5, bz0, bx + 2.0, 19.5, bz1)
			pz0, pz1 = (z_end + 2.6, z_end + 3.6) if sign > 0 else (z_end - 3.6, z_end - 2.6)
			box(b, 'steel', bx - 3.0, 14.8, pz0, bx + 3.0, 20.2, pz1, 'hub')


def underframe(b, half_z, bogie_z):
	"""Рама, подвагонные ящики, тормозной цилиндр и две тележки"""
	seg_z(b, 'dark', -22, 20, -half_z + 4, 22, 26, half_z - 4, 32, 'frame')
	seg_z(b, 'dark', -10, 16, -half_z + 4, 10, 20, half_z - 4, 32, 'frame')
	bogie(b, -bogie_z)
	bogie(b, bogie_z)
	# аккумуляторный ящик и воздушные резервуары между тележками
	box(b, 'dark', 7, 11, -24, 20, 20, 4, 'ribs')
	box(b, 'dark', -19, 12, -16, -8, 20, 18, 'frame')
	box(b, 'steel', -18, 12.5, 22, -9, 18.5, 36, 'pipe')
	box(b, 'steel', 8, 13, 12, 18, 18.5, 28, 'pipe')
	end_gear(b, half_z - 4, 1)
	end_gear(b, -half_z + 4, -1)


def roof_with_snow(b, z0, z1, y_base=66.0, mat='roof'):
	"""Сводчатая крыша с вентиляторами и сугробом снега сверху"""
	seg_z(b, mat, -24.5, y_base, z0, 24.5, y_base + 3.0, z1, 32, 'roof')
	seg_z(b, mat, -21.0, y_base + 3.0, z0 + 1, 21.0, y_base + 5.8, z1 - 1, 32, 'roof')
	seg_z(b, mat, -14.0, y_base + 5.8, z0 + 2, 14.0, y_base + 7.6, z1 - 2, 32, 'roof')
	# дефлекторы вентиляции вдоль крыши
	z = z0 + 22
	while z < z1 - 18:
		box(b, 'dark', -3.0, y_base + 7.6, z - 3.0, 3.0, y_base + 10.2, z + 3.0, 'cap')
		box(b, 'snow', -2.6, y_base + 10.2, z - 2.6, 2.6, y_base + 11.4, z + 2.6, 'snow')
		z += 36
	# снежная шапка по крыше (куски со сдвигом для живого края)
	seg_z(b, 'snow', -22.5, y_base + 3.0, z0 + 2, -14.0, y_base + 6.2, z1 - 2, 32, 'snow')
	seg_z(b, 'snow', 14.0, y_base + 3.0, z0 + 2, 22.5, y_base + 6.2, z1 - 2, 32, 'snow')
	seg_z(b, 'snow', -15.0, y_base + 7.4, z0 + 3, 15.0, y_base + 10.2, z1 - 3, 32, 'snow')


def footboards_and_rails(b, z_door, side_sign):
	"""Подножки и вертикальные поручни у тамбурной двери"""
	sx = side_sign * 24.0
	x0, x1 = (23.5, 25.8) if side_sign > 0 else (-25.8, -23.5)
	box(b, 'steel', x0, 9.0, z_door + 1, x1, 10.4, z_door + 15, 'tread')
	box(b, 'steel', x0, 17.5, z_door + 1, x1, 18.9, z_door + 15, 'tread')
	for dz in (1.5, 14.5):
		box(b, 'dark', x0, 9.0, z_door + dz - .6, x1, 26.0, z_door + dz + .6)
		# поручни у двери
		rx0, rx1 = (24.0, 25.3) if side_sign > 0 else (-25.3, -24.0)
		box(b, 'steel', rx0, 26.0, z_door + dz - .5, rx1, 56.0, z_door + dz + .5)
		box(b, 'steel', min(sx, rx0), 26.0, z_door + dz - .5, max(sx, rx1), 27.0, z_door + dz + .5)
		box(b, 'steel', min(sx, rx0), 55.0, z_door + dz - .5, max(sx, rx1), 56.0, z_door + dz + .5)


def vestibule_door(m, name, z0, side_sign):
	"""Распашная тамбурная дверь шириной 14, высотой 34, открывается внутрь тамбура"""
	# петля у края z0 + 1, x = side_sign * 22.2
	hx = side_sign * 22.2
	p = m.part(name, (hx, 30.0, z0 + 1.0))
	box(p, 'paint', -1.2, 0.0, 0.0, 1.2, 16.0, 14.0, 'door')
	box(p, 'paint', -1.2, 16.0, 0.0, 1.2, 34.0, 2.5, 'door')
	box(p, 'paint', -1.2, 16.0, 11.5, 1.2, 34.0, 14.0, 'door')
	box(p, 'paint', -1.2, 30.0, 2.5, 1.2, 34.0, 11.5, 'door')
	box(p, 'glass', -.4, 16.0, 2.5, .4, 30.0, 11.5, 'pane')
	# ручка
	box(p, 'chrome', -1.8, 15.0, 11.0, 1.8, 16.2, 13.0)
	return p


def end_door(m, name, z_wall, sign):
	"""Торцевая переходная дверь по центру (x = -7..+7, y = 30..64)"""
	# петля слева (-7), распахивается внутрь
	p = m.part(name, (-7.0, 30.0, z_wall))
	box(p, 'dark', 0.0, 0.0, -1.1, 14.0, 16.0, 1.1, 'door')
	box(p, 'dark', 0.0, 16.0, -1.1, 3.0, 34.0, 1.1, 'door')
	box(p, 'dark', 11.0, 16.0, -1.1, 14.0, 34.0, 1.1, 'door')
	box(p, 'dark', 3.0, 29.0, -1.1, 11.0, 34.0, 1.1, 'door')
	box(p, 'glass', 3.0, 16.0, -.4, 11.0, 29.0, .4, 'pane')
	box(p, 'chrome', 11.2, 15.0, -1.7, 13.2, 16.2, 1.7)
	return p


def end_wall_with_gangway(b, z_end, sign):
	"""Торцевая стенка вагона с переходной гармошкой и проёмом x = -7..+7"""
	z0 = z_end - 3.0 if sign > 0 else z_end
	z1 = z_end if sign > 0 else z_end + 3.0
	mirror(b, 'paint', 7.0, 26.0, z0, 24.0, 66.0, z1, 'wall')
	box(b, 'paint', -7.0, 63.5, z0, 7.0, 66.0, z1, 'wall')
	# резиновая гармошка (переходная площадка)
	gz0, gz1 = (z_end, z_end + 4.0) if sign > 0 else (z_end - 4.0, z_end)
	mirror(b, 'rubber', 8.0, 28.0, gz0, 11.5, 65.0, gz1, 'bellows')
	box(b, 'rubber', -11.5, 62.5, gz0, 11.5, 65.5, gz1, 'bellows')
	box(b, 'steel', -9.0, 28.0, gz0, 9.0, 30.0, gz1, 'tread')
	# красные хвостовые фонари на углах
	mirror(b, 'red', 16.0, 56.0, z1 if sign > 0 else z0 - 1.2, 20.0, 60.0, z1 + 1.2 if sign > 0 else z0, 'lens')


def passenger_shell(m, half_z, windows):
	"""Общий кузов пассажирского вагона: пол, стены, окна, тамбуры, крыша со снегом."""
	b = m.body
	underframe(b, half_z, half_z - 44)
	# пол внутри (y = 26..30)
	seg_z(b, 'floor', -21.0, 26.0, -half_z + 4, 21.0, 30.0, half_z - 4, 32, 'floor')
	# нижний пояс бортов (под окнами) между тамбурными дверями
	# двери тамбуров занимают [half_z - 32, half_z - 16] и [-half_z + 16, -half_z + 32]
	door_f0, door_f1 = half_z - 32, half_z - 16
	door_b0, door_b1 = -half_z + 16, -half_z + 32
	for s in (-1, 1):
		x0, x1 = (21.0, 24.0) if s > 0 else (-24.0, -21.0)
		# боковины крайних тамбурных углов (за дверью до торца)
		box(b, 'paint', x0, 26.0, door_f1, x1, 66.0, half_z - 4, 'wall')
		box(b, 'paint', x0, 26.0, -half_z + 4, x1, 66.0, door_b0, 'wall')
		# перемычка над тамбурными дверями
		box(b, 'paint', x0, 64.0, door_f0, x1, 66.0, door_f1, 'wall')
		box(b, 'paint', x0, 64.0, door_b0, x1, 66.0, door_b1, 'wall')
		# основной салон: нижний борт y = 26..44 и верхний пояс y = 60..66
		seg_z(b, 'paint', x0, 26.0, door_b1, x1, 44.0, door_f0, 32, 'wall')
		seg_z(b, 'paint', x0, 60.0, door_b1, x1, 66.0, door_f0, 32, 'wall')
		# оконный ряд y = 44..60: стойки и рамы со стёклами
		cur = door_b1
		for wz0, wz1 in windows:
			if wz0 > cur:
				box(b, 'paint', x0, 44.0, cur, x1, 60.0, wz0, 'wall')
			# оконная рама и стекло
			box(b, 'dark', x0 + .3, 44.0, wz0, x1 - .3, 45.2, wz1)
			box(b, 'dark', x0 + .3, 58.8, wz0, x1 - .3, 60.0, wz1)
			box(b, 'dark', x0 + .3, 45.2, wz0, x1 - .3, 58.8, wz0 + 1.0)
			box(b, 'dark', x0 + .3, 45.2, wz1 - 1.0, x1 - .3, 58.8, wz1)
			# форточка сверху
			box(b, 'dark', x0 + .4, 54.0, wz0 + 1.0, x1 - .4, 55.0, wz1 - 1.0)
			gx = 22.3 if s > 0 else -22.7
			box(b, 'glass', gx, 45.2, wz0 + 1.0, gx + .4, 58.8, wz1 - 1.0, 'pane')
			cur = wz1
		if cur < door_f0:
			box(b, 'paint', x0, 44.0, cur, x1, 60.0, door_f0, 'wall')
		# подножки и поручни у обеих дверей
		footboards_and_rails(b, door_f0, s)
		footboards_and_rails(b, door_b0, s)
	# тамбурные перегородки (с проходом по центру x = -8..+8)
	for tz in (door_b1, door_f0 - 2.0):
		mirror(b, 'wood', 8.0, 30.0, tz, 21.0, 66.0, tz + 2.0, 'wood')
		box(b, 'wood', -8.0, 62.0, tz, 8.0, 66.0, tz + 2.0, 'wood')
	# торцевые стенки и гармошки
	end_wall_with_gangway(b, half_z - 4, 1)
	end_wall_with_gangway(b, -half_z + 4, -1)
	roof_with_snow(b, -half_z + 4, half_z - 4)
	# 6 анимированных дверей (4 тамбурных + 2 торцевых)
	vestibule_door(m, 'door_fl', door_f0, 1)
	vestibule_door(m, 'door_fr', door_f0, -1)
	vestibule_door(m, 'door_bl', door_b0, 1)
	vestibule_door(m, 'door_br', door_b0, -1)
	end_door(m, 'door_ef', half_z - 5.5, 1)
	end_door(m, 'door_eb', -half_z + 5.5, -1)


def curtain_window(b, side_sign, wz0, wz1):
	"""Шторки по краям окна внутри вагона"""
	cx0, cx1 = (19.6, 20.9) if side_sign > 0 else (-20.9, -19.6)
	box(b, 'curtain', cx0, 46.0, wz0 + 1.0, cx1, 58.6, wz0 + 4.2, 'folds')
	box(b, 'curtain', cx0, 46.0, wz1 - 4.2, cx1, 58.6, wz1 - 1.0, 'folds')
	box(b, 'steel', cx0, 58.6, wz0 + .8, cx1, 59.3, wz1 - .8)


# ---------------------------------------------------------------- 1. ТЕПЛОВОЗ (loco, 12 блоков)

def loco():
	"""Маневровый тепловоз 12x3x4.5: полосатый нос, капот с решётками, кабина с окнами и пультом"""
	m = Model()
	b = m.body
	half = 96.0
	# рама, тележки, сцепка, буфера, полосатый буферный брус
	seg_z(b, 'dark', -23, 18, -half + 4, 23, 27, half - 4, 32, 'frame')
	seg_z(b, 'dark', -12, 13, -half + 4, 12, 18, half - 4, 32, 'frame')
	# топливный бак между тележками
	box(b, 'dark', -17, 7.5, -24, 17, 18, 22, 'ribs')
	bogie(b, -54, span=14.0, r=6.2)
	bogie(b, 50, span=14.0, r=6.2)
	end_gear(b, half - 4, 1, has_buffers=True, hazard=True)
	end_gear(b, -half + 4, -1, has_buffers=True, hazard=True)
	# боковые площадки вдоль капота и настил кабины
	seg_z(b, 'steel', -23.5, 27.0, -half + 4, 23.5, 30.0, half - 4, 32, 'tread')
	# боковые поручни вдоль капота и на носу (по левому и правому борту)
	for s in (-1, 1):
		rx0, rx1 = (22.4, 23.6) if s > 0 else (-23.6, -22.4)
		seg_z(b, 'hazard', rx0, 44.5, -16, rx1, 46.0, 91, 32, 'stripe')
		seg_z(b, 'steel', rx0, 36.5, -16, rx1, 37.6, 91, 32)
		for z in (-14, 4, 22, 40, 58, 76, 90):
			box(b, 'steel', rx0, 30.0, z - .6, rx1, 45.5, z + .6)
		# передние и задние ступеньки на площадку
		sx0, sx1 = (20.0, 24.0) if s > 0 else (-24.0, -20.0)
		for z_step in (82.0, -90.0):
			box(b, 'steel', sx0, 10.0, z_step, sx1, 11.4, z_step + 8.0, 'tread')
			box(b, 'steel', sx0, 18.5, z_step, sx1, 19.9, z_step + 8.0, 'tread')
	# поперечный поручень на носу
	box(b, 'hazard', -23.0, 44.5, 90.0, 23.0, 46.0, 91.2, 'hazard')
	box(b, 'steel', -23.0, 36.5, 90.0, 23.0, 37.6, 91.0)

	# --- КАПОТ С РЕШЁТКАМИ (z = -16 .. +86, ширина x = -14..+14) ---
	seg_z(b, 'paint', -14.0, 30.0, -16.0, 14.0, 58.0, 82.0, 32, 'hood')
	# скошенный верх капота + снег
	seg_z(b, 'paint', -12.0, 58.0, -16.0, 12.0, 61.5, 81.0, 32, 'roof')
	seg_z(b, 'snow', -11.5, 61.5, -10.0, 11.5, 63.8, 78.0, 32, 'snow')
	# полосатый нос капота
	box(b, 'hazard', -14.2, 30.0, 82.0, 14.2, 46.0, 87.5, 'hazard')
	box(b, 'paint', -14.0, 46.0, 82.0, 14.0, 58.5, 87.0, 'wall')
	box(b, 'grille', -9.5, 47.0, 87.0, 9.5, 56.5, 88.0, 'grille')
	# боковые решётки охлаждения и сервисные дверцы капота
	for z0, z1 in ((56, 76), (26, 48), (-6, 18)):
		mirror(b, 'grille', 14.0, 42.0, z0, 14.8, 55.5, z1, 'grille')
		mirror(b, 'paint', 14.0, 31.0, z0, 14.6, 41.5, z1, 'door')
	# выхлопная труба и воздушный фильтр на крыше капота
	box(b, 'dark', -4.5, 61.0, 16.0, 4.5, 68.5, 28.0, 'pipe')
	box(b, 'steel', -3.2, 68.5, 18.0, 3.2, 71.0, 26.0, 'pipe')
	box(b, 'dark', -6.0, 61.0, 44.0, 6.0, 65.0, 56.0, 'cap')
	# кожух передней фары
	box(b, 'dark', -4.2, 57.5, 83.0, 4.2, 65.5, 87.5, 'frame')
	box(b, 'chrome', -3.5, 58.2, 87.2, 3.5, 64.8, 88.2)
	# буферные фонари спереди
	mirror(b, 'dark', 15.0, 29.5, 86.0, 20.5, 35.0, 89.0)

	# --- КАБИНА (z = -92 .. -16, ширина x = -24..+24) ---
	# боковые стены кабины (дверной проём z = -80..-64, окно z = -58..-22)
	for s in (-1, 1):
		x0, x1 = (21.0, 24.0) if s > 0 else (-24.0, -21.0)
		box(b, 'paint', x0, 30.0, -92.0, x1, 68.0, -80.0, 'wall')
		box(b, 'paint', x0, 64.0, -80.0, x1, 68.0, -64.0, 'wall')
		box(b, 'paint', x0, 30.0, -64.0, x1, 47.0, -16.0, 'wall')
		box(b, 'paint', x0, 62.0, -64.0, x1, 68.0, -16.0, 'wall')
		box(b, 'paint', x0, 47.0, -64.0, x1, 62.0, -58.0, 'wall')
		box(b, 'paint', x0, 47.0, -22.0, x1, 62.0, -16.0, 'wall')
		box(b, 'dark', x0 + .3, 47.0, -58.0, x1 - .3, 48.0, -22.0)
		box(b, 'dark', x0 + .3, 61.0, -58.0, x1 - .3, 62.0, -22.0)
		box(b, 'dark', x0 + .4, 48.0, -40.5, x1 - .4, 61.0, -39.5)
		gx = 22.3 if s > 0 else -22.7
		box(b, 'glass', gx, 48.0, -58.0, gx + .4, 61.0, -22.0, 'pane')
		footboards_and_rails(b, -80.0, s)
	# передняя стенка кабины (над капотом два лобовых окна)
	box(b, 'paint', -21.0, 30.0, -19.0, 21.0, 48.0, -16.0, 'wall')
	box(b, 'paint', -21.0, 62.0, -19.0, 21.0, 68.0, -16.0, 'wall')
	box(b, 'paint', -2.0, 48.0, -19.0, 2.0, 62.0, -16.0, 'wall')
	mirror(b, 'paint', 18.0, 48.0, -19.0, 21.0, 62.0, -16.0, 'wall')
	mirror(b, 'glass', 2.0, 48.0, -17.7, 18.0, 62.0, -17.3, 'pane')
	# задняя стенка кабины с двумя окнами
	box(b, 'paint', -21.0, 30.0, -92.0, 21.0, 48.0, -89.0, 'wall')
	box(b, 'paint', -21.0, 62.0, -92.0, 21.0, 68.0, -89.0, 'wall')
	box(b, 'paint', -2.0, 48.0, -92.0, 2.0, 62.0, -89.0, 'wall')
	mirror(b, 'paint', 18.0, 48.0, -92.0, 21.0, 62.0, -89.0, 'wall')
	mirror(b, 'glass', 2.0, 48.0, -90.7, 18.0, 62.0, -90.3, 'pane')
	# крыша кабины (чуть выше, козырёк, снег и тифон-гудок)
	roof_with_snow(b, -94.0, -14.0, y_base=68.0)
	box(b, 'steel', -2.0, 75.5, -24.0, 2.0, 78.5, -16.0, 'pipe')

	# --- ИНТЕРЬЕР КАБИНЫ: ПУЛЬТ, ПРИБОРЫ, КРЕСЛА ---
	box(b, 'dark', -20.0, 30.0, -30.0, 20.0, 43.0, -19.0, 'ribs')
	box(b, 'steel', -19.5, 43.0, -29.0, 19.5, 44.5, -19.5, 'panel')
	# манометры на пульте
	for gx in (-12.0, -6.0, 6.0, 12.0):
		box(b, 'dial', gx - 2.0, 44.5, -22.0, gx + 2.0, 48.0, -20.0, 'dial')
	# тумблер фары слева (+X), клапан гудка справа (-X)
	box(b, 'amber', 13.0, 44.5, -26.5, 16.5, 46.5, -23.5, 'lens')
	box(b, 'red', -16.5, 44.5, -26.5, -13.0, 46.5, -23.5, 'lens')
	# кресла машиниста и помощника (z = -46..-34)
	for sx in (-13.0, 13.0):
		box(b, 'dark', sx - 3.0, 30.0, -44.0, sx + 3.0, 37.0, -38.0)
		box(b, 'seat', sx - 5.0, 37.0, -46.0, sx + 5.0, 40.0, -36.0, 'stitch')
		box(b, 'seat', sx - 5.0, 40.0, -47.5, sx + 5.0, 50.0, -44.5, 'stitch')

	# --- АНИМИРОВАННЫЕ УЗЛЫ ТЕПЛОВОЗА ---
	# двери кабины (z = -80..-64)
	vestibule_door(m, 'door_cab_l', -80.0, 1)
	vestibule_door(m, 'door_cab_r', -80.0, -1)
	# рычаги на пульте (поворачиваются по X)
	lt = m.part('lever_throttle', (2.5, 44.5, -25.0))
	box(lt, 'chrome', -.6, 0.0, -.6, .6, 7.5, .6)
	box(lt, 'red', -1.4, 7.0, -1.2, 1.4, 9.0, 1.2)
	lb = m.part('lever_brake', (-2.5, 44.5, -25.0))
	box(lb, 'chrome', -.6, 0.0, -.6, .6, 6.5, .6)
	box(lb, 'amber', -1.2, 6.0, -1.2, 1.2, 8.0, 1.2)
	lh = m.part('lever_horn', (-14.8, 44.5, -25.0))
	box(lh, 'steel', -.5, 0.0, -.5, .5, 6.0, .5)
	box(lh, 'dark', -1.0, 5.5, -1.0, 1.0, 7.2, 1.0)
	# фары (рендерятся emissive когда фара включена)
	lights = m.part('lights')
	box(lights, 'lens', -3.0, 58.8, 87.9, 3.0, 64.2, 88.6, 'lens')
	mirror(lights, 'lens', 15.8, 30.3, 88.7, 19.7, 34.2, 89.3, 'lens')
	box(lights, 'lens', -2.5, 69.0, -92.6, 2.5, 73.0, -91.8, 'lens')
	return m


# ---------------------------------------------------------------- 2. ПЛАЦКАРТ (coach, 16 блоков)

def coach():
	"""Плацкартный вагон 16 блоков: тамбуры, проход, полки в 2 яруса, столики, шторки, титан"""
	m = Model()
	b = m.body
	half = 128.0
	windows = [(-88, -68), (-56, -36), (-24, -4), (8, 28), (40, 60), (72, 90)]
	passenger_shell(m, half, windows)
	# шторки на всех окнах
	for wz0, wz1 in windows:
		curtain_window(b, -1, wz0, wz1)
		curtain_window(b, 1, wz0, wz1)
	# титан (кипятильник) в начале салона (along = +5, z = 80..94, right side x = -20..-10)
	box(b, 'steel', -20.0, 30.0, 82.0, -11.0, 42.0, 91.0, 'ribs')
	box(b, 'chrome', -19.0, 42.0, 83.0, -12.0, 58.0, 90.0, 'pipe')
	box(b, 'dark', -17.0, 58.0, 85.0, -14.0, 66.0, 88.0, 'pipe')
	box(b, 'amber', -11.5, 43.0, 85.5, -9.5, 45.0, 87.5, 'cap')
	# 3 плацкартных отсека по правому борту (-X): z in [16..80], [-32..+16], [-80..-32]
	# блоки вдоль: +4(64..80), +3(48..64 стол), +2(32..48), +1(16..32), 0(0..16 стол), -1(-16..0),
	#             -2(-32..-16), -3(-48..-32 стол), -4(-64..-48), -5(-80..-64), -6(-96..-80)
	for bz in (64, 32, 16, -16, -32, -64, -80):
		# нижняя полка (y = 30..38, матрас + основание)
		box(b, 'wood', -20.8, 30.0, bz + 1, -8.5, 35.5, bz + 15, 'wood')
		box(b, 'seat', -20.8, 35.5, bz + 1, -8.2, 38.2, bz + 15, 'stitch')
		# верхняя полка (y = 53..56)
		box(b, 'wood', -20.8, 52.5, bz + 1, -8.5, 54.0, bz + 15, 'wood')
		box(b, 'seat', -20.8, 54.0, bz + 1, -8.2, 56.2, bz + 15, 'stitch')
		# багажная третья полка под потолком (y = 63..64.5)
		box(b, 'steel', -20.8, 63.0, bz + 1, -10.0, 64.2, bz + 15)
	# перегородки между плацкартными отсеками (по правому борту, не закрывают проход!)
	for pz in (80, 32, -16, -64):
		box(b, 'wood', -20.8, 30.0, pz - 1.0, -8.2, 65.5, pz + 1.0, 'wood')
	# столики у окна между противоположными полками
	for tz in (48, 0, -48):
		box(b, 'wood', -20.8, 41.5, tz + 2, -11.5, 43.2, tz + 14, 'wood')
		box(b, 'steel', -17.0, 30.0, tz + 7, -15.0, 41.5, tz + 9)
		# стакан в подстаканнике
		box(b, 'chrome', -15.5, 43.2, tz + 5.5, -13.5, 45.2, tz + 7.5)
	# боковушки по левому борту (+X, узкие, оставляют проход свободным)
	for bz in (64, 32, 16, -16, -32, -64, -80):
		box(b, 'wood', 13.0, 30.0, bz + 1, 20.8, 35.5, bz + 15, 'wood')
		box(b, 'seat', 12.6, 35.5, bz + 1, 20.8, 38.2, bz + 15, 'stitch')
		box(b, 'wood', 13.0, 52.5, bz + 1, 20.8, 54.0, bz + 15, 'wood')
		box(b, 'seat', 12.6, 54.0, bz + 1, 20.8, 56.2, bz + 15, 'stitch')
	for tz in (48, 0, -48):
		box(b, 'wood', 13.5, 41.5, tz + 2, 20.8, 43.2, tz + 14, 'wood')
		box(b, 'steel', 16.5, 30.0, tz + 7, 18.5, 41.5, tz + 9)
	# коврик в проходе
	seg_z(b, 'carpet', -6.0, 30.0, -94.0, 6.0, 30.4, 94.0, 32, 'carpet')
	return m


# ---------------------------------------------------------------- 3. КУПЕЙНЫЙ (compartment, 16 блоков)

def compartment():
	"""Купейный вагон 16 блоков: коридор по +X, 4 купе с раздвижными дверями door_c0..c3"""
	m = Model()
	b = m.body
	half = 128.0
	windows = [(-90, -70), (-58, -38), (-26, -6), (6, 26), (38, 58), (70, 90)]
	passenger_shell(m, half, windows)
	for wz0, wz1 in windows:
		curtain_window(b, -1, wz0, wz1)
		# латунный поручень вдоль окон коридора (+X)
		box(b, 'amber', 19.8, 49.0, wz0 + 1, 20.6, 50.0, wz1 - 1)
	# коридорная дорожка (+X, x = +9..+19)
	seg_z(b, 'carpet', 9.5, 30.0, -94.0, 19.5, 30.4, 94.0, 32, 'carpet')
	# 4 купе: блоки along = [3..5] (48..96), [0..2] (0..48), [-3..-1] (-48..0), [-6..-4] (-96..-48)
	# в каждом купе: центр along = start + 1 (дверь купе + столик у окна), края start и start+2 (полки в 2 яруса)
	starts = (48, 0, -48, -96)
	for idx, z0 in enumerate(starts):
		z_mid = z0 + 16
		z_end = z0 + 48
		# поперечные стены купе (на z0 и на z_end)
		box(b, 'wood', -20.8, 30.0, z0, 7.2, 65.8, z0 + 1.8, 'wood')
		if idx == 0:
			box(b, 'wood', -20.8, 30.0, z_end - 1.8, 7.2, 65.8, z_end, 'wood')
		# продольная стена между купе и коридором (x = 5.4..7.4): глухая у полок, проём у двери z_mid..z_mid+16
		box(b, 'wood', 5.4, 30.0, z0, 7.4, 65.8, z_mid + 1.0, 'wood')
		box(b, 'wood', 5.4, 30.0, z_mid + 15.0, 7.4, 65.8, z_end, 'wood')
		box(b, 'wood', 5.4, 62.5, z_mid + 1.0, 7.4, 65.8, z_mid + 15.0, 'wood')
		# верхняя направляющая сдвижной двери
		box(b, 'steel', 5.0, 62.0, z0 + 2, 7.8, 63.2, z_end - 2)
		# полки у обеих стенок купе (along = start и start+2)
		for bz in (z0 + 2, z0 + 32):
			box(b, 'wood', -20.8, 30.0, bz, -4.0, 35.5, bz + 14, 'wood')
			box(b, 'seat', -20.8, 35.5, bz, -3.5, 38.2, bz + 14, 'stitch')
			box(b, 'wood', -20.8, 52.5, bz, -4.0, 54.0, bz + 14, 'wood')
			box(b, 'seat', -20.8, 54.0, bz, -3.5, 56.2, bz + 14, 'stitch')
		# столик у окна в центре купе
		box(b, 'wood', -20.8, 41.5, z_mid + 2, -9.5, 43.2, z_mid + 14, 'wood')
		box(b, 'steel', -16.5, 30.0, z_mid + 7, -14.5, 41.5, z_mid + 9)
		# сдвижная дверь купе (сдвигается вдоль +Z на 14 единиц при открытии)
		d = m.part(f'door_c{idx}', (6.4, 30.0, z_mid + 1.0))
		box(d, 'wood', -.9, 0.0, 0.0, .9, 32.5, 14.0, 'door')
		box(d, 'glass', -.4, 15.0, 3.0, .4, 28.0, 11.0, 'pane')
		box(d, 'chrome', -1.5, 14.5, 1.4, 1.5, 17.5, 2.4)
	return m


# ---------------------------------------------------------------- 4. БАГАЖНЫЙ (luggage, 14 блоков)

def luggage():
	"""Багажный вагон 14 блоков: сдвижные грузовые двери по обоим бортам, стеллажи внутри"""
	m = Model()
	b = m.body
	half = 112.0
	underframe(b, half, half - 40)
	seg_z(b, 'wood', -21.0, 26.0, -half + 4, 21.0, 30.0, half - 4, 32, 'floor')
	# проём сдвижной двери по центру: z = -16 .. +16 (2 блока шириной!), высота y = 30..62
	for s in (-1, 1):
		x0, x1 = (21.0, 24.0) if s > 0 else (-24.0, -21.0)
		seg_z(b, 'paint', x0, 26.0, -half + 4, x1, 66.0, -16.0, 32, 'ribs')
		seg_z(b, 'paint', x0, 26.0, 16.0, x1, 66.0, half - 4, 32, 'ribs')
		box(b, 'paint', x0, 62.0, -16.0, x1, 66.0, 16.0, 'ribs')
		box(b, 'paint', x0, 26.0, -16.0, x1, 30.0, 16.0, 'frame')
		# наружная направляющая рельса сдвижной двери (дверь уходит в +Z)
		rx0, rx1 = (24.0, 25.5) if s > 0 else (-25.5, -24.0)
		box(b, 'steel', rx0, 62.0, -18.0, rx1, 63.6, 52.0)
		box(b, 'steel', rx0, 28.4, -18.0, rx1, 29.8, 52.0)
		# подножка под грузовым проёмом
		box(b, 'steel', rx0, 14.0, -14.0, rx1 + s * 1.2, 15.5, 14.0, 'tread')
		# маленькие зарешеченные окна под крышей в передней и задней секциях
		for wz0, wz1 in ((-76, -58), (58, 76)):
			gx = 24.0 if s > 0 else -24.4
			box(b, 'dark', x0 - .2, 51.0, wz0 - 1, x1 + .2, 60.0, wz1 + 1)
			box(b, 'glass', gx, 52.0, wz0, gx + .4, 59.0, wz1, 'pane')
			for bz in (wz0 + 4, wz0 + 9, wz0 + 14):
				box(b, 'steel', gx - .2, 52.0, bz - .4, gx + .6, 59.0, bz + .4)
	end_wall_with_gangway(b, half - 4, 1)
	end_wall_with_gangway(b, -half + 4, -1)
	roof_with_snow(b, -half + 4, half - 4)
	# стеллажи вдоль стен в передней (z = +32..+96) и задней (z = -96..-32) частях
	for z0, z1 in ((-94, -34), (34, 94)):
		for s in (-1, 1):
			sx0, sx1 = (9.0, 20.6) if s > 0 else (-20.6, -9.0)
			# стойки
			for sz in (z0, (z0 + z1) / 2, z1 - 1.5):
				box(b, 'steel', sx0, 30.0, sz, sx0 + 1.4, 62.0, sz + 1.4)
				box(b, 'steel', sx1 - 1.4, 30.0, sz, sx1, 62.0, sz + 1.4)
			# три яруса полок
			for sy in (31.0, 44.0, 56.0):
				seg_z(b, 'wood', sx0, sy, z0, sx1, sy + 1.4, z1, 32, 'wood')
			# ящики и мешки на стеллажах
			box(b, 'crate', sx0 + 1.0, 32.4, z0 + 4, sx1 - 1.0, 42.5, z0 + 18, 'crate')
			box(b, 'sack', sx0 + 1.5, 32.4, z0 + 24, sx1 - 1.5, 41.0, z0 + 38, 'rope')
			box(b, 'crate', sx0 + 1.0, 45.4, z0 + 10, sx1 - 1.0, 54.5, z0 + 26, 'crate')
			box(b, 'crate', sx0 + 1.0, 45.4, z0 + 34, sx1 - 1.0, 54.0, z0 + 48, 'crate')
	# 2 широкие сдвижные грузовые двери + 2 торцевые
	for name, s in (('door_sl', 1), ('door_sr', -1)):
		dx = s * 23.6
		d = m.part(name, (dx, 30.0, -16.0))
		box(d, 'paint', -1.2, 0.0, 0.0, 1.2, 32.0, 32.0, 'ribs')
		box(d, 'dark', -1.4, 0.0, 0.0, 1.4, 2.0, 32.0)
		box(d, 'dark', -1.4, 30.0, 0.0, 1.4, 32.0, 32.0)
		box(d, 'chrome', -1.9, 13.0, 3.0, 1.9, 19.0, 4.5)
	end_door(m, 'door_ef', half - 5.5, 1)
	end_door(m, 'door_eb', -half + 5.5, -1)
	return m


# ---------------------------------------------------------------- 5. ЦИСТЕРНА (tank, 12 блоков)

def tank():
	"""Железнодорожная цистерна 12 блоков с лестницей и открывающимся люком"""
	m = Model()
	b = m.body
	half = 96.0
	# рама и две грузовые тележки
	seg_z(b, 'dark', -22, 18, -half + 4, 22, 24, half - 4, 32, 'frame')
	seg_z(b, 'dark', -10, 14, -half + 4, 10, 18, half - 4, 32, 'frame')
	bogie(b, -54, span=14.0, r=6.0)
	bogie(b, 50, span=14.0, r=6.0)
	end_gear(b, half - 4, 1)
	end_gear(b, -half + 4, -1)
	# торцевые площадки и ограждения
	for z0, z1 in ((-half + 4, -76), (76, half - 4)):
		box(b, 'steel', -21, 24, z0, 21, 26, z1, 'tread')
		edge = z0 + 1 if z0 < 0 else z1 - 2
		box(b, 'steel', -21, 40, edge, 21, 41.2, edge + 1.2)
		box(b, 'steel', -21, 33, edge, 21, 34.0, edge + 1.0)
		for rx in (-20.5, -7.0, 7.0, 20.5):
			box(b, 'steel', rx - .6, 26, edge, rx + .6, 41.0, edge + 1.2)
	# седловые опоры котла
	for z in (-64, -28, 28, 64):
		box(b, 'dark', -18, 24, z - 4, 18, 34, z + 4, 'frame')
	# восьмигранный цилиндр котла (z = -78..+78, центр y = 46, радиус ~21)
	# три перекрывающихся прямоугольных призмы образуют аккуратный цилиндр
	seg_z(b, 'tank', -21.5, 36.0, -76.0, 21.5, 56.0, 76.0, 32, 'tank')
	seg_z(b, 'tank', -16.5, 29.0, -76.0, 16.5, 63.0, 76.0, 32, 'tank')
	seg_z(b, 'tank', -10.5, 25.5, -76.0, 10.5, 66.5, 76.0, 32, 'tank')
	# выпуклые днища котла
	for s in (-1, 1):
		z0, z1 = (76.0, 81.0) if s > 0 else (-81.0, -76.0)
		box(b, 'tank', -17.0, 33.0, z0, 17.0, 59.0, z1, 'tank')
		z2, z3 = (81.0, 84.0) if s > 0 else (-84.0, -81.0)
		box(b, 'tank', -12.0, 37.5, z2, 12.0, 54.5, z3, 'tank')
	# хомуты стяжки вокруг котла
	for z in (-54, -24, 24, 54):
		box(b, 'dark', -22.2, 35.5, z - 1.2, 22.2, 56.5, z + 1.2)
		box(b, 'dark', -17.2, 28.5, z - 1.2, 17.2, 63.5, z + 1.2)
		box(b, 'dark', -11.2, 25.0, z - 1.2, 11.2, 67.0, z + 1.2)
	# снег вдоль верха котла (выше y = 66.5, без наложения)
	seg_z(b, 'snow', -12.0, 66.6, -72.0, 12.0, 69.4, -12.0, 32, 'snow')
	seg_z(b, 'snow', -12.0, 66.6, 14.0, 12.0, 69.4, 72.0, 32, 'snow')
	seg_z(b, 'snow', -17.0, 63.1, -70.0, -11.5, 65.4, 70.0, 32, 'snow')
	seg_z(b, 'snow', 11.5, 63.1, -70.0, 17.0, 65.4, 70.0, 32, 'snow')
	# верхняя горловина (колпак люка) в центре z = 0..16 (along = 0!)
	box(b, 'dark', -8.0, 66.0, 0.0, 8.0, 73.5, 16.0, 'ribs')
	# верхняя площадка у люка с поручнем
	box(b, 'steel', 8.0, 66.5, -2.0, 18.0, 67.8, 18.0, 'tread')
	box(b, 'steel', 17.0, 67.8, -2.0, 18.0, 78.0, -.8)
	box(b, 'steel', 17.0, 67.8, 16.8, 18.0, 78.0, 18.0)
	box(b, 'steel', 17.0, 77.0, -2.0, 18.0, 78.2, 18.0)
	# боковая лестница по левому борту (+X) на along = 0 (z = 2..14)
	for lz in (2.5, 13.5):
		box(b, 'steel', 21.8, 12.0, lz - .7, 23.2, 68.0, lz + .7)
	for ly in range(14, 67, 6):
		box(b, 'steel', 22.0, ly, 3.0, 23.2, ly + 1.1, 13.0)
	# сливной клапан снизу
	box(b, 'dark', -3.0, 14.0, 4.0, 3.0, 25.5, 12.0, 'cap')
	# анимированная крышка люка (откидывается по X вокруг петли на z = 0)
	hatch = m.part('door_hatch', (0.0, 73.5, 0.5))
	box(hatch, 'steel', -8.6, 0.0, -.5, 8.6, 2.2, 15.5, 'cap')
	box(hatch, 'dark', -2.0, 2.2, 6.0, 2.0, 3.6, 9.0)
	return m


CARS = {'loco': loco, 'coach': coach, 'compartment': compartment, 'luggage': luggage, 'tank': tank}

PAINT = {
	'loco': (52, 82, 68),
	'coach': (46, 74, 54),
	'compartment': (40, 68, 62),
	'luggage': (62, 68, 52),
	'tank': (66, 68, 70),
}

COLORS = {
	'dark': (40, 43, 48),
	'wheel': (34, 35, 39),
	'rubber': (28, 29, 32),
	'hose': (34, 33, 35),
	'steel': (106, 112, 118),
	'chrome': (162, 168, 174),
	'rust': (112, 66, 42),
	'roof': (76, 80, 84),
	'tank': (66, 69, 72),
	'snow': (218, 228, 236),
	'glass': (146, 178, 194),
	'amber': (218, 148, 48),
	'red': (158, 42, 38),
	'lens': (255, 240, 192),
	'dial': (212, 206, 186),
	'seat': (96, 54, 46),
	'grille': (34, 36, 40),
	'wood': (122, 84, 54),
	'floor': (82, 68, 58),
	'carpet': (116, 48, 46),
	'curtain': (184, 170, 142),
	'crate': (136, 102, 66),
	'sack': (148, 128, 98),
	'hazard': (196, 152, 46),
}


# ---------------------------------------------------------------- развёртка (формат ride_art.py)

def faces(c):
	w, h, d = c['w'], c['h'], c['d']
	u, v = c['u'], c['v']
	return (
		('down', u + d, v, w, d),
		('up', u + d + w, v, w, d),
		('west', u, v + d, d, h),
		('north', u + d, v + d, w, h),
		('east', u + d + w, v + d, d, h),
		('south', u + d + w + d, v + d, w, h),
	)


def point(c, face, s, t):
	x0, y0, z0, w, h, d = c['x'], c['y'], c['z'], c['w'], c['h'], c['d']
	if face == 'north': return (x0 + s * w, y0 + t * h, z0)
	if face == 'south': return (x0 + w - s * w, y0 + t * h, z0 + d)
	if face == 'west': return (x0, y0 + t * h, z0 + d - s * d)
	if face == 'east': return (x0 + w, y0 + t * h, z0 + s * d)
	if face == 'up': return (x0 + s * w, y0 + h, z0 + d - t * d)
	return (x0 + s * w, y0, z0 + d - t * d)


def faces_area(c):
	return 2 * (c['w'] + c['d']) * (c['d'] + c['h'])


def pack(m, size):
	"""Одинаковые кубы делят развёртку; проверка занятости битовыми масками строк."""
	groups = {}
	for p in m.parts:
		for c in p['cubes']:
			key = (c['mat'], c['deco'], round(c['w'], 1), round(c['h'], 1), round(c['d'], 1), round(p['at'][1] + c['y']) // 6)
			groups.setdefault(key, []).append(c)
	rows = [0] * size
	for cubes in sorted(groups.values(), key=lambda g: (-faces_area(g[0]), -g[0]['w'])):
		c = cubes[0]
		d, w, h = c['d'], c['w'], c['h']
		W, H = math.ceil(2 * (w + d)), math.ceil(d + h)
		if W > size or H > size:
			return False
		left, right = math.floor(d), math.ceil(d + 2 * w)
		cut = math.ceil(d)
		bot = math.floor(d)
		top_bits = ((1 << max(0, right - left)) - 1) << left
		full_bits = (1 << W) - 1
		row_masks = [0] * H
		for r in range(H):
			m_bits = 0
			if r < cut:
				m_bits |= top_bits
			if r >= bot:
				m_bits |= full_bits
			row_masks[r] = m_bits
		spot = None
		for v in range(size - H + 1):
			band = 0
			for r in range(bot, H):
				band |= rows[v + r]
			u = 0
			limit = size - W
			while u <= limit:
				shifted = band >> u
				if (shifted & full_bits) == 0:
					ok = True
					for r in range(cut):
						if (rows[v + r] >> u) & row_masks[r]:
							ok = False
							break
					if ok:
						spot = (u, v)
						break
					u += 1
				else:
					busy = shifted & full_bits
					u += busy.bit_length()
			if spot:
				break
		if not spot:
			return False
		u, v = spot
		for r in range(H):
			rows[v + r] |= row_masks[r] << u
		for c in cubes:
			c['u'], c['v'] = u, v
	return True


def build(name):
	m = CARS[name]()
	for size, scale in ((256, 2), (512, 1)):
		if pack(m, size):
			return m, size, scale
	raise SystemExit(f'{name}: развёртка не влезает в 512')


# ---------------------------------------------------------------- пиксельная покраска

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


def texel(name, c, face, i, j, W, H, p, scale, seed, ghost=False):
	mat, deco = c['mat'], c['deco']
	x, y, z = p
	up, side = face == 'up', face in ('north', 'south', 'east', 'west')
	top_row = H - 1 - j if side else j
	n = noise(seed, i, j, ord(face[0]), ord(face[-1]))
	n2 = noise(seed, i // max(1, 2 * scale), j // max(1, 2 * scale), ord(face[0]), 7)

	if ghost:
		if mat == 'glass':
			# тёплое тусклое свечение окон поезда-призрака
			glow = mix((236, 194, 114), (255, 228, 162), .4 + .4 * n2)
			edge = min(i, j, W - 1 - i, H - 1 - j)
			if edge == 0:
				glow = shade(glow, .62)
			return glow + (255,)
		if mat == 'lens':
			return (255, 242, 198, 255)
		# глухой чёрный силуэт с едва заметной гранью
		edge = min(i, j, W - 1 - i, H - 1 - j)
		v = 24 if edge == 0 and (up or top_row == 0) else 12 + int(4 * n)
		return (v, v + 1, v + 3, 255)

	base = PAINT[name] if mat == 'paint' else COLORS[mat]
	col = shade(base, .92 + .1 * n + .06 * n2)
	edge = min(i, j, W - 1 - i, H - 1 - j)

	if mat == 'glass':
		alpha = 64
		col = (144, 178, 194)
		diag = (i + (H - j)) % max(6, (W + H) // 2)
		if diag < 2 * scale:
			col, alpha = (210, 228, 236), 92
		rim = edge / max(1, scale)
		if rim < 1.2 or (rim < 3 and n > .5):
			col, alpha = (220, 234, 242), 165
		return col + (alpha,)

	if mat == 'lens':
		r = math.hypot((i + .5) / W - .5, (j + .5) / H - .5) * 2
		col = mix((255, 252, 226), (204, 174, 116), min(1, r))
		return col + (255,)

	if mat == 'snow':
		col = shade((220, 230, 238), .93 + .09 * n + .05 * n2)
		if side and top_row > H * .65:
			col = mix(col, (164, 178, 190), .38)
		if edge == 0 and up:
			col = shade(col, 1.04)
		return col + (255,)

	if deco == 'dial':
		if face != 'north' and face != 'south':
			return (46, 48, 52, 255)
		cx, cy = (i + .5) / W - .5, (j + .5) / H - .5
		r = math.hypot(cx, cy) * 2
		if r > .9:
			return (144, 148, 152, 255)
		if r > .6 and abs(cx) < .15:
			return (46, 44, 42, 255)
		return shade((216, 210, 190), .96 + .06 * n) + (255,)

	if mat == 'grille' or deco == 'grille':
		bar = (top_row // scale) % 2 == 0
		col = shade((92, 96, 100) if bar else (24, 26, 29), .9 + .18 * n)
		if edge == 0:
			col = (126, 130, 134)
		return col + (255,)

	if mat == 'hazard' or deco == 'hazard':
		# диагональные жёлто-чёрные полосы на носу и буферном брусе
		stripe = int(math.floor((x + y + z) / 3.2)) % 2 == 0
		col = shade((36, 36, 38) if stripe else (206, 158, 44), .9 + .18 * n)
		if edge == 0:
			col = shade(col, .78)
		if n2 > .88:
			col = mix(col, (112, 66, 40), .45)
		return col + (255,)

	if deco == 'spring':
		coil = (top_row // scale) % 2 == 0
		col = shade((112, 74, 48) if coil else (34, 34, 38), .9 + .2 * n)
		return col + (255,)

	if deco == 'wheel':
		col = shade((44, 46, 52), .88 + .2 * n)
		if edge == 0:
			col = (138, 142, 148)
		elif n2 > .72:
			col = mix(col, (108, 64, 40), .45)
		return col + (255,)

	if mat == 'rubber' or deco == 'bellows':
		if (i // scale) % 2 == 0:
			col = shade(col, 1.24)
		return col + (255,)

	if mat in ('wood', 'crate', 'floor'):
		along = (j if up else i) // scale
		across = (i if up else j) // scale
		col = shade(base, .88 + .22 * noise(seed, across, 5) + .08 * n)
		if noise(seed, across, along // 3, 9) > .86:
			col = shade(col, .74)
		if deco == 'crate' and side:
			a, b_coord = (i + .5) / W, (j + .5) / H
			if edge < scale or abs(a - b_coord) < .1:
				col = shade(base, 1.18)
		if edge == 0:
			col = shade(col, .72)
		return col + (255,)

	if mat in ('seat', 'curtain', 'carpet', 'sack'):
		weave = 1.05 if (i + j) % 2 else .95
		col = shade(col, weave)
		if deco == 'folds':
			col = shade(col, 1.0 + .16 * math.sin(i * 1.1))
		if deco == 'stitch' and edge == scale and (i + j) % (2 * scale) < scale:
			col = shade(base, 1.5)
		if deco == 'carpet' and (i < 2 * scale or i >= W - 2 * scale):
			col = (190, 166, 98)
		return col + (255,)

	# крашеный металл кузова, цистерна, рама, крыша
	if edge == 0:
		col = shade(col, 1.18 if top_row == 0 or up else .74)
	if side:
		col = shade(col, 1.06 - .16 * (top_row / max(1, H - 1)))
	# подоконная светлая полоса на пассажирских вагонах и тепловозе (без номеров и гербов!)
	if mat == 'paint' and side and name in ('coach', 'compartment', 'loco'):
		if 41.5 <= y <= 43.5:
			col = shade((196, 188, 162), .92 + .1 * n)
		elif name == 'loco' and 35.0 <= y <= 37.0:
			col = shade((196, 188, 162), .92 + .1 * n)
	# гофры на кузове и багажном
	if deco == 'ribs' or (mat == 'paint' and side and name in ('coach', 'compartment') and 28 <= y <= 40):
		row = int(y) % 3
		if row == 0:
			col = shade(col, .82)
		elif row == 1:
			col = shade(col, 1.12)
	if deco == 'door' and side and W >= 8 * scale:
		if edge == 2 * scale:
			col = shade(col, .65)
		elif edge == 2 * scale + 1:
			col = shade(col, 1.15)
	if deco == 'tread' and up and (i + j) % (2 * scale) == 0:
		col = shade(col, 1.2)
	if deco == 'tank' and side:
		# масляные подтёки сверху от люка и ржавые потёки
		streak = noise(seed, int(z // 2), ord(face[0]), 71)
		if streak > .74 and top_row < H * (.45 + .45 * streak):
			col = mix(col, (26, 24, 24) if abs(z) < 28 else (106, 62, 38), .55)
	# потёки грязи и ржавчины по бортам всех вагонов
	if mat in ('paint', 'roof', 'steel', 'tank') and side:
		col_drip = noise(seed, int((x + z) // 2), ord(face[0]), 41)
		if col_drip > .82 and top_row < H * .55:
			col = mix(col, (108, 66, 40), .35 + .25 * n)
		# ржавые сколы ближе к низу и углам
		chip = noise(seed, i // scale, j // scale, 31, ord(face[0]))
		near = edge < 2 * scale or y < 33
		if chip > (.91 if near else .982):
			col = (108, 66, 40) if noise(seed, i, j, 37) > .4 else (138, 134, 124)
		# грязный иней и снежная пыль понизу
		if y < 29 and n > .82:
			col = mix(col, (192, 202, 210), .62)
		if top_row < 2 * scale and y > 60 and n > .65:
			col = mix(col, (216, 228, 236), .5)
	return col + (255,)


def paint_atlas(name, m, size, scale, ghost=False):
	dim = size * scale
	buf = bytearray(dim * dim * 4)
	done = set()
	for part in m.parts:
		px, py, pz = part['at']
		for c in part['cubes']:
			spot = (c['u'], c['v'], c['w'], c['h'], c['d'])
			if spot in done:
				continue
			done.add(spot)
			seed = c['u'] * 977 + c['v']
			for face, u, v, fw, fh in faces(c):
				x0, y0 = math.floor(u * scale + 1e-6), math.floor(v * scale + 1e-6)
				x1, y1 = math.ceil((u + fw) * scale - 1e-6), math.ceil((v + fh) * scale - 1e-6)
				W, H = x1 - x0, y1 - y0
				for j in range(H):
					row_off = (y0 + j) * dim
					t = (j + .5) / H
					for i in range(W):
						lx, ly, lz = point(c, face, (i + .5) / W, t)
						r, g, b, a = texel(name, c, face, i, j, W, H, (lx + px, ly + py, lz + pz), scale, seed, ghost=ghost)
						idx = (row_off + x0 + i) * 4
						buf[idx] = r; buf[idx + 1] = g; buf[idx + 2] = b; buf[idx + 3] = a
	return dim, buf


def geo(m, size):
	out = [f't {size}']
	for p in m.parts:
		out.append('p %s %g %g %g %g %g' % (p['name'], *p['at'], p['rx'], p['radius']))
		for c in p['cubes']:
			out.append('c %d %d %g %g %g %g %g %g' % (
				c['u'], c['v'], c['x'], c['y'], c['z'],
				round(c['w'], 2), round(c['h'], 2), round(c['d'], 2),
			))
	return '\n'.join(out) + '\n'


# ---------------------------------------------------------------- иконки 16x16

def sprite(rows, pal):
	grid = [[None] * 16 for _ in range(16)]
	for y, row in enumerate(rows):
		for x, ch in enumerate(row):
			if ch != '.':
				grid[y][x] = pal[ch] + (255,)
	buf = bytearray(16 * 16 * 4)
	for y in range(16):
		for x in range(16):
			col = grid[y][x]
			if col is None:
				for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
					nx, ny = x + dx, y + dy
					if 0 <= nx < 16 and 0 <= ny < 16 and grid[ny][nx] is not None:
						col = (28, 28, 32, 255)
						break
			if col is not None:
				idx = (y * 16 + x) * 4
				buf[idx:idx + 4] = bytes(col)
	return buf


def write_items():
	pal = {
		'g': (50, 82, 62), 'G': (78, 114, 88), 't': (42, 74, 68), 'T': (70, 106, 98),
		'o': (68, 76, 56), 'O': (98, 106, 80), 'c': (70, 74, 78), 'C': (106, 110, 114),
		'w': (218, 228, 236), 'y': (206, 162, 54), 'k': (36, 38, 42), 's': (122, 128, 134),
		'b': (146, 184, 200), 'r': (160, 50, 42), 'n': (196, 188, 162),
	}
	art = {
		'loco': [
			'................', '................', '.........wwww...', '.........ggggg..',
			'........gbbggb..', '....k...gbbggb..', '..wwwwwwgggggg..', '..yggggggggggg..',
			'..yggggkggkggg..', '..ygnnnnnnnnng..', '..kygggggggggg..', '..kkkkkkkkkkkk..',
			'..ksksk..ksksk..', '...sss....sss...', '................', '................',
		],
		'coach': [
			'................', '................', '................', '..wwwwwwwwwwww..',
			'.gggggggggggggg.', '.gbbgbbgbbgbbgg.', '.gbbgbbgbbgbbgg.', '.gnnnnnnnnnnnng.',
			'.gggggggggggggg.', '.gggggggggggggg.', '.kkkkkkkkkkkkkk.', '..ksksk..ksksk..',
			'...sss....sss...', '................', '................', '................',
		],
		'compartment': [
			'................', '................', '................', '..wwwwwwwwwwww..',
			'.tttttttttttttt.', '.tbbtbbtbbtbbtt.', '.tbbtbbtbbtbbtt.', '.tnnnnnnnnnnnnt.',
			'.tttttttttttttt.', '.tttttttttttttt.', '.kkkkkkkkkkkkkk.', '..ksksk..ksksk..',
			'...sss....sss...', '................', '................', '................',
		],
		'luggage': [
			'................', '................', '................', '..wwwwwwwwwwww..',
			'.oooooooooooooo.', '.obooOOOOOOoobo.', '.ooooOOOOOOoooo.', '.ooooOOOOOOoooo.',
			'.ooooOOOOOOoooo.', '.oooooooooooooo.', '.kkkkkkkkkkkkkk.', '..ksksk..ksksk..',
			'...sss....sss...', '................', '................', '................',
		],
		'tank': [
			'................', '................', '......kkkk......', '...wwwkkkkwww...',
			'..cccccccccccc..', '.cCCCCCCCCCCCCc.', '.cCCCCCCCCCCCCc.', '.cccccccccccccc.',
			'..cccccccccccc..', '.kkkkkkkkkkkkkk.', '..ksksk..ksksk..', '...sss....sss...',
			'................', '................', '................', '................',
		],
	}
	out = RES / 'textures/item'
	out.mkdir(parents=True, exist_ok=True)
	for name, rows in art.items():
		write_png(out / f'{name}.png', 16, 16, sprite(rows, pal))


# ---------------------------------------------------------------- изометрический рендер geo в PNG

def _fill_poly_z(buf, zbuf, W, H, poly, col):
	"""Заливка выпуклого 4-угольника с попиксельным Z-буфером (poly: [(sx, sy, depth), ...])."""
	r, g, b, a = col
	if a == 0:
		return
	ys = [p[1] for p in poly]
	y0 = max(0, int(math.floor(min(ys))))
	y1 = min(H - 1, int(math.ceil(max(ys))))
	n = len(poly)
	for y in range(y0, y1 + 1):
		sy = y + 0.5
		hits = []
		for i in range(n):
			xa, ya, za = poly[i]
			xb, yb, zb = poly[(i + 1) % n]
			if (ya <= sy < yb) or (yb <= sy < ya):
				t = (sy - ya) / (yb - ya)
				hits.append((xa + t * (xb - xa), za + t * (zb - za)))
		if len(hits) < 2:
			continue
		hits.sort(key=lambda h: h[0])
		row = y * W
		for k in range(0, len(hits) - 1, 2):
			x_l, z_l = hits[k]
			x_r, z_r = hits[k + 1]
			dx = max(1e-6, x_r - x_l)
			x_start = max(0, int(math.ceil(x_l - 0.5)))
			x_end = min(W - 1, int(math.floor(x_r - 0.5)))
			if a == 255:
				for x in range(x_start, x_end + 1):
					zz = z_l + (x + 0.5 - x_l) / dx * (z_r - z_l)
					cell = row + x
					if zz >= zbuf[cell]:
						zbuf[cell] = zz
						idx = cell * 4
						buf[idx] = r; buf[idx + 1] = g; buf[idx + 2] = b; buf[idx + 3] = 255
			else:
				ia = 255 - a
				for x in range(x_start, x_end + 1):
					zz = z_l + (x + 0.5 - x_l) / dx * (z_r - z_l)
					cell = row + x
					if zz >= zbuf[cell]:
						idx = cell * 4
						buf[idx] = (r * a + buf[idx] * ia) // 255
						buf[idx + 1] = (g * a + buf[idx + 1] * ia) // 255
						buf[idx + 2] = (b * a + buf[idx + 2] * ia) // 255
						buf[idx + 3] = 255


def _draw_line(buf, W, H, p0, p1, col):
	x0, y0 = int(round(p0[0])), int(round(p0[1]))
	x1, y1 = int(round(p1[0])), int(round(p1[1]))
	dx, dy = abs(x1 - x0), abs(y1 - y0)
	sx = 1 if x0 < x1 else -1
	sy = 1 if y0 < y1 else -1
	err = dx - dy
	r, g, b, a = col
	ia = 255 - a
	while True:
		if 0 <= x0 < W and 0 <= y0 < H:
			idx = (y0 * W + x0) * 4
			buf[idx] = (r * a + buf[idx] * ia) // 255
			buf[idx + 1] = (g * a + buf[idx + 1] * ia) // 255
			buf[idx + 2] = (b * a + buf[idx + 2] * ia) // 255
			buf[idx + 3] = 255
		if x0 == x1 and y0 == y1:
			break
		e2 = err * 2
		if e2 > -dy:
			err -= dy; x0 += sx
		if e2 < dx:
			err += dx; y0 += sy


def render_iso(geo_path, tex_path, out_path, yaw_deg=35.0, pitch_deg=24.0, img_size=(840, 480)):
	"""Простой рисовальщик geo/*.txt в PNG (изометрия, сортировка граней по глубине, цвета из текстуры)."""
	tw, th, tex = read_png(tex_path)
	tex_units = 256
	parts = []
	cur = None
	for raw in pathlib.Path(geo_path).read_text(encoding='utf-8').splitlines():
		a = raw.split()
		if not a:
			continue
		if a[0] == 't':
			tex_units = int(a[1])
		elif a[0] == 'p':
			cur = {'name': a[1], 'at': (float(a[2]), float(a[3]), float(a[4])), 'cubes': []}
			parts.append(cur)
		elif a[0] == 'c' and cur is not None:
			cur['cubes'].append((int(a[1]), int(a[2]), float(a[3]), float(a[4]), float(a[5]), float(a[6]), float(a[7]), float(a[8])))
	scale_uv = tw / tex_units
	cy, sy = math.cos(math.radians(yaw_deg)), math.sin(math.radians(yaw_deg))
	cp, sp = math.cos(math.radians(pitch_deg)), math.sin(math.radians(pitch_deg))

	def proj(x, y, z):
		rx = x * cy - z * sy
		rz = x * sy + z * cy
		ry = y * cp - rz * sp
		depth = y * sp + rz * cp
		return rx, ry, depth

	def face_color(u, v, fw, fh, shade_k):
		x0 = max(0, min(tw - 1, int(u * scale_uv)))
		y0 = max(0, min(th - 1, int(v * scale_uv)))
		x1 = max(x0 + 1, min(tw, int((u + fw) * scale_uv)))
		y1 = max(y0 + 1, min(th, int((v + fh) * scale_uv)))
		sr = sg = sb = sa = cnt = 0
		step_y = max(1, (y1 - y0) // 6)
		step_x = max(1, (x1 - x0) // 6)
		for yy in range(y0, y1, step_y):
			row = yy * tw
			for xx in range(x0, x1, step_x):
				idx = (row + xx) * 4
				sr += tex[idx]; sg += tex[idx + 1]; sb += tex[idx + 2]; sa += tex[idx + 3]
				cnt += 1
		if cnt == 0:
			return (120, 120, 120, 255)
		return (
			min(255, int(sr / cnt * shade_k)),
			min(255, int(sg / cnt * shade_k)),
			min(255, int(sb / cnt * shade_k)),
			int(sa / cnt),
		)

	quads = []
	xs, ys = [], []
	for p in parts:
		px, py, pz = p['at']
		for u, v, x, y, z, w, h, d in p['cubes']:
			x0, y0, z0 = px + x, py + y, pz + z
			x1, y1, z1 = x0 + w, y0 + h, z0 + d
			vtx = [
				(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
				(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1),
			]
			pv = [proj(*pt) for pt in vtx]
			for rx, ry, _ in pv:
				xs.append(rx); ys.append(ry)
			face_defs = [
				((0, 3, 2, 1), (0, 0, -1), u + d, v + d, w, h, 0.84),
				((4, 5, 6, 7), (0, 0, 1), u + d + w + d, v + d, w, h, 0.96),
				((0, 4, 7, 3), (-1, 0, 0), u, v + d, d, h, 0.78),
				((1, 2, 6, 5), (1, 0, 0), u + d + w, v + d, d, h, 0.92),
				((3, 7, 6, 2), (0, 1, 0), u + d + w, v, w, d, 1.06),
				((0, 1, 5, 4), (0, -1, 0), u + d, v, w, d, 0.60),
			]
			for idxs, (nx, ny, nz), fu, fv, fw, fh, sk in face_defs:
				_, _, nd = proj(nx, ny, nz)
				if nd <= -0.05:
					continue
				pts = [pv[k] for k in idxs]
				depth = sum(pt[2] for pt in pts) / 4.0
				col = face_color(fu, fv, fw, fh, sk)
				quads.append((depth, pts, col))

	W, H = img_size
	buf = bytearray(bytes((28, 34, 44, 255)) * (W * H))
	zbuf = [-1e9] * (W * H)
	min_x, max_x = min(xs), max(xs)
	min_y, max_y = min(ys), max(ys)
	s = min((W - 60) / max(1.0, max_x - min_x), (H - 60) / max(1.0, max_y - min_y))
	cx = (min_x + max_x) / 2.0
	cy_mid = (min_y + max_y) / 2.0

	# сначала непрозрачные грани (с Z-буфером), потом полупрозрачные стёкла
	opaque = [q for q in quads if q[2][3] >= 250]
	trans = [q for q in quads if q[2][3] < 250]
	trans.sort(key=lambda q: q[0])
	for _, pts, col in opaque + trans:
		poly = [(W / 2 + (rx - cx) * s, H / 2 - (ry - cy_mid) * s, dd) for rx, ry, dd in pts]
		_fill_poly_z(buf, zbuf, W, H, poly, col)
	write_png(out_path, W, H, buf)


def main():
	(RES / 'geo').mkdir(parents=True, exist_ok=True)
	(RES / 'textures/rail').mkdir(parents=True, exist_ok=True)
	preview_dir = None
	if '--preview' in sys.argv:
		preview_dir = pathlib.Path(sys.argv[sys.argv.index('--preview') + 1])
		preview_dir.mkdir(parents=True, exist_ok=True)

	for name in CARS:
		m, size, scale = build(name)
		geo_path = RES / 'geo' / f'{name}.txt'
		tex_path = RES / 'textures/rail' / f'{name}.png'
		geo_path.write_text(geo(m, size), encoding='utf-8')
		dim, buf = paint_atlas(name, m, size, scale, ghost=False)
		write_png(tex_path, dim, dim, buf)
		if name != 'tank':
			gdim, gbuf = paint_atlas(name, m, size, scale, ghost=True)
			write_png(RES / 'textures/rail' / f'ghost_{name}.png', gdim, gdim, gbuf)
		print(f'{name}: {size}x{size} (png {dim}x{dim}), parts={len(m.parts)}, cubes={sum(len(p["cubes"]) for p in m.parts)}')
		if preview_dir:
			render_iso(geo_path, tex_path, preview_dir / f'{name}_front_left.png', yaw_deg=38, pitch_deg=22)
			render_iso(geo_path, tex_path, preview_dir / f'{name}_rear_right.png', yaw_deg=-142, pitch_deg=22)
	write_items()


if __name__ == '__main__':
	main()
