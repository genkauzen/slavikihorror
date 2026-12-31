"""Периодический шум для порогового dissolve в рендере Intruder."""

import math
import random
import struct
import zlib
from pathlib import Path

SIZE = 128
OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/slavikihorror/textures/entity/dissolve.png"


def noise(x, y, grid, values):
	fx, fy = x * grid / SIZE, y * grid / SIZE
	x0, y0 = int(fx), int(fy)
	tx, ty = fx - x0, fy - y0
	tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
	a = values[(y0 % grid) * grid + x0 % grid]
	b = values[(y0 % grid) * grid + (x0 + 1) % grid]
	c = values[((y0 + 1) % grid) * grid + x0 % grid]
	d = values[((y0 + 1) % grid) * grid + (x0 + 1) % grid]
	return (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty


def chunk(tag, data):
	return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)


def main():
	rng = random.Random(0xD15501)
	layers = [(grid, [rng.random() for _ in range(grid * grid)]) for grid in (4, 8, 16, 32)]
	field = [sum(noise(x, y, grid, values) * weight for (grid, values), weight in zip(layers, (0.48, 0.27, 0.16, 0.09))) for y in range(SIZE) for x in range(SIZE)]
	order = sorted(range(SIZE * SIZE), key=field.__getitem__)
	alpha = [0] * (SIZE * SIZE)
	for rank, index in enumerate(order):
		alpha[index] = rank * 255 // (SIZE * SIZE - 1)
	rows = b"".join(b"\0" + b"\xff\xff\xff" + bytes((alpha[y * SIZE + x],)) for y in range(SIZE) for x in range(SIZE))
	png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", SIZE, SIZE, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")
	OUT.parent.mkdir(parents=True, exist_ok=True)
	OUT.write_bytes(png)


if __name__ == "__main__":
	main()
