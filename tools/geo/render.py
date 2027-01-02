#!/usr/bin/env python3
"""Снимок geo-модели (вагон, машина, сооружение) без игры и без Blender: только numpy и Pillow.
python3 tools/geo/render.py куда.png geo.txt текстура.png [-v угол,наклон]... [-r часть=градусы[x|y|z]] [-m часть=x,y,z] [-x часть] [-man x,z] [-night] [-s 900x600]
По умолчанию два вида: спереди-слева и сзади-справа. Единица модели - 1/16 блока, фигурка человека ставится для масштаба."""
import math, sys
import numpy as np
from PIL import Image, ImageDraw

FACES = ('down', 'up', 'west', 'north', 'east', 'south')
LIGHT = {'down': .5, 'up': 1.0, 'north': .78, 'south': .78, 'west': .62, 'east': .62}


def load(path):
	size, parts = 256, []
	for line in open(path, encoding='utf-8'):
		a = line.split()
		if not a: continue
		if a[0] == 't': size = int(a[1])
		elif a[0] == 'p': parts.append({'name': a[1], 'at': np.array([float(v) for v in a[2:5]]), 'rx': float(a[5]) if len(a) > 5 else 0., 'ry': float(a[7]) if len(a) > 7 else 0., 'rz': float(a[8]) if len(a) > 8 else 0., 'cubes': []})
		elif a[0] == 'c': parts[-1]['cubes'].append([float(v) for v in a[1:]])
	return size, parts


def quads(c):
	"""Шесть граней ванильного куба: имя, четыре угла и их место в развёртке"""
	u, v, x, y, z, w, h, d = c[:8]
	rects = {'down': (u + d, v, w, d), 'up': (u + d + w, v, w, d), 'west': (u, v + d, d, h),
			'north': (u + d, v + d, w, h), 'east': (u + d + w, v + d, d, h), 'south': (u + d + w + d, v + d, w, h)}
	def at(face, s, t):
		if face == 'north': return x + s * w, y + t * h, z
		if face == 'south': return x + w - s * w, y + t * h, z + d
		if face == 'west': return x, y + t * h, z + d - s * d
		if face == 'east': return x + w, y + t * h, z + s * d
		if face == 'up': return x + s * w, y + h, z + d - t * d
		return x + s * w, y, z + d - t * d
	for face in FACES:
		fu, fv, fw, fh = rects[face]
		if fw * fh == 0: continue
		st = ((0, 0), (1, 0), (1, 1), (0, 1))
		yield face, np.array([at(face, *p) for p in st]), np.array([(fu + s * fw, fv + t * fh) for s, t in st])


def turn(axis, deg):
	a = math.radians(deg); c, s = math.cos(a), math.sin(a)
	return np.array({'x': [[1, 0, 0], [0, c, -s], [0, s, c]], 'y': [[c, 0, s], [0, 1, 0], [-s, 0, c]], 'z': [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis])


def scene(parts, rots, moves, hidden):
	out = []
	for p in parts:
		if p['name'] in hidden: continue
		m = turn('z', math.degrees(p['rz'])) @ turn('y', math.degrees(p['ry'])) @ turn('x', math.degrees(p['rx']))
		for axis, deg in rots.get(p['name'], ()): m = turn(axis, deg) @ m
		at = p['at'] + np.array(moves.get(p['name'], (0, 0, 0)))
		for c in p['cubes']:
			for face, q, uv in quads(c):
				w = q @ m.T + at
				n = np.cross(w[1] - w[0], w[3] - w[0]); n = n / (np.linalg.norm(n) or 1)
				out.append((w, uv, n, p['name']))
	return out


def shot(faces, tex, size, yaw, tilt, W, H, night=False, glow=(), man=None, focus=None, zoom=1.0):
	img = np.zeros((H, W, 3)); img[:] = (14, 17, 24) if night else (186, 198, 210)
	deep = np.full((H, W), 1e9)
	pts = np.concatenate([f[0] for f in faces])
	lo, hi = pts.min(0), pts.max(0)
	mid = (lo + hi) / 2 if focus is None else np.array(focus, float)
	R = turn('x', tilt) @ turn('y', yaw)
	fov = .62
	# отойти так, чтобы влезло всё
	box = np.array([[x, y, z] for x in (lo[0], hi[0]) for y in (min(0, lo[1]), hi[1]) for z in (lo[2], hi[2])]) - mid
	b = box @ R.T
	far = max((np.abs(b[:, 0]) / (fov * W / H)).max(), (np.abs(b[:, 1]) / fov).max()) * 1.04 / zoom + (b[:, 2].max() if zoom == 1 else 0)
	def project(w):
		c = (w - mid) @ R.T
		dz = far - c[:, 2]
		k = H / 2 / fov
		return np.stack([W / 2 + c[:, 0] / dz * k, H / 2 - c[:, 1] / dz * k, dz], 1)
	def fill(w, uv, shade, color=None, full=False):
		p = project(w)
		if (p[:, 2] < 1).any(): return
		for tri in ((0, 1, 2), (0, 2, 3)):
			a, b_, c = p[list(tri)]
			x0, x1 = max(0, int(min(a[0], b_[0], c[0]))), min(W - 1, int(max(a[0], b_[0], c[0])) + 1)
			y0, y1 = max(0, int(min(a[1], b_[1], c[1]))), min(H - 1, int(max(a[1], b_[1], c[1])) + 1)
			if x0 > x1 or y0 > y1: continue
			den = (b_[1] - c[1]) * (a[0] - c[0]) + (c[0] - b_[0]) * (a[1] - c[1])
			if abs(den) < 1e-9: continue
			X, Y = np.meshgrid(np.arange(x0, x1 + 1) + .5, np.arange(y0, y1 + 1) + .5)
			l0 = ((b_[1] - c[1]) * (X - c[0]) + (c[0] - b_[0]) * (Y - c[1])) / den
			l1 = ((c[1] - a[1]) * (X - c[0]) + (a[0] - c[0]) * (Y - c[1])) / den
			l2 = 1 - l0 - l1
			ok = (l0 >= -1e-6) & (l1 >= -1e-6) & (l2 >= -1e-6)
			iz = l0 / a[2] + l1 / b_[2] + l2 / c[2]
			z = 1 / np.where(iz > 0, iz, 1e-9)
			part = deep[y0:y1 + 1, x0:x1 + 1]
			ok &= z < part - 1e-4
			if not ok.any(): continue
			if color is None:
				t = uv[list(tri)]
				s = tex.shape[1] / size
				U = (l0 * t[0][0] / a[2] + l1 * t[1][0] / b_[2] + l2 * t[2][0] / c[2]) * z * s
				V = (l0 * t[0][1] / a[2] + l1 * t[1][1] / b_[2] + l2 * t[2][1] / c[2]) * z * s
				col = tex[np.clip(V.astype(int), 0, tex.shape[0] - 1), np.clip(U.astype(int), 0, tex.shape[1] - 1)]
				ok &= col[..., 3] > 12
				alpha = col[..., 3:4] / 255
				rgb = col[..., :3]
			else:
				alpha = np.full(X.shape + (1,), color[3] / 255); rgb = np.broadcast_to(np.array(color[:3], float), X.shape + (3,))
			k = 1.0 if full else shade
			area = img[y0:y1 + 1, x0:x1 + 1]
			area[ok] = (rgb * k * alpha + area * (1 - alpha))[ok]
			solid = ok & (alpha[..., 0] > .6)
			part[solid] = z[solid]
	# снег под ногами шашкой по блокам
	ground = (30, 34, 44) if night else (226, 232, 238)
	gx0, gx1, gz0, gz1 = math.floor(lo[0] / 16) - 2, math.ceil(hi[0] / 16) + 2, math.floor(lo[2] / 16) - 2, math.ceil(hi[2] / 16) + 2
	for gx in range(gx0, gx1):
		for gz in range(gz0, gz1):
			k = .97 if (gx + gz) % 2 else 1.0
			y = min(0, 0) - .05
			fill(np.array([[gx * 16, y, gz * 16], [gx * 16 + 16, y, gz * 16], [gx * 16 + 16, y, gz * 16 + 16], [gx * 16, y, gz * 16 + 16]], float), None, k, ground + (255,))
	sun = np.array([.35, .8, .48]); sun /= np.linalg.norm(sun)
	def lit(n):
		k = .58 + .42 * max(0, float(abs(n @ sun)) if n[1] >= 0 else .15)
		return k * (.36 if night else 1)
	opaque = sorted(faces, key=lambda f: f[3] in glow)
	def alpha_of(f):
		u = f[1].mean(0) * tex.shape[1] / size
		return tex[min(tex.shape[0] - 1, int(u[1])), min(tex.shape[1] - 1, int(u[0])), 3]
	glassy = [f for f in opaque if alpha_of(f) < 200]
	for f in opaque:
		if alpha_of(f) >= 200: fill(f[0], f[1], lit(f[2]), full=f[3] in glow)
	if man is not None:
		mx, mz = man
		for bx in ((-4, 0, -2, 4, 12, 2, (52, 58, 92)), (-4, 12, -2, 4, 24, 2, (96, 70, 52)), (-8, 12, -2, -4, 24, 2, (80, 58, 44)), (4, 12, -2, 8, 24, 2, (80, 58, 44)), (-4, 24, -4, 4, 32, 4, (196, 152, 122))):
			c = [0, 0, mx + bx[0], bx[1], mz + bx[2], bx[3] - bx[0], bx[4] - bx[1], bx[5] - bx[2]]
			for face, q, uv in quads(c): fill(q, None, LIGHT[face] * (.4 if night else 1), bx[6] + (255,))
	for f in sorted(glassy, key=lambda f: -project(f[0])[:, 2].mean()): fill(f[0], f[1], lit(f[2]), full=f[3] in glow)
	return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))


def main(a):
	out, geo, png = a[:3]; a = a[3:]
	views, rots, moves, hidden, glow, man, night, W, H, focus, zoom = [], {}, {}, set(), set(), None, False, 900, 620, None, 1.0
	while a:
		k = a.pop(0)
		if k == '-v': views.append(tuple(float(v) for v in a.pop(0).split(',')))
		elif k == '-r':
			n, v = a.pop(0).split('='); axis = v[-1] if v[-1] in 'xyz' else 'x'
			rots.setdefault(n, []).append((axis, float(v.rstrip('xyz'))))
		elif k == '-m': n, v = a.pop(0).split('='); moves[n] = tuple(float(x) for x in v.split(','))
		elif k == '-x': hidden.update(a.pop(0).split(','))
		elif k == '-g': glow.update(a.pop(0).split(','))
		elif k == '-man': man = tuple(float(v) for v in a.pop(0).split(','))
		elif k == '-night': night = True
		elif k == '-s': W, H = (int(v) for v in a.pop(0).split('x'))
		elif k == '-f': focus = tuple(float(v) for v in a.pop(0).split(','))
		elif k == '-zoom': zoom = float(a.pop(0))
		else: raise SystemExit('не понял ' + k)
	size, parts = load(geo)
	tex = np.asarray(Image.open(png).convert('RGBA')).astype(float)
	faces = scene(parts, rots, moves, hidden)
	views = views or [(35, 18), (215, 18)]
	sheet = Image.new('RGB', (W * len(views), H))
	S = 2
	for i, (yaw, tilt) in enumerate(views):
		sheet.paste(shot(faces, tex, size, yaw, tilt, W * S, H * S, night, glow, man, focus, zoom).resize((W, H), Image.LANCZOS), (W * i, 0))
	sheet.save(out)


if __name__ == '__main__':
	main(sys.argv[1:])
