"""Окна: своё стекло, пыль и настоящий иней. Рисуется с нуля, ванильный рисунок не нужен.
python3 blender/glass_art.py (нужны numpy и pillow)"""
import os, numpy as np
from PIL import Image
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK = os.path.join(ROOT, "src/main/resources/resourcepacks/forest/assets/minecraft/textures/block")
OWN = os.path.join(ROOT, "src/main/resources/assets/slavikihorror/textures/block")
g = np.random.default_rng(24)


def write(path, a):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    Image.fromarray((np.clip(a, 0, 1) * 255 + .5).astype(np.uint8), "RGBA").save(path)


# стекло 16x16: тонкая тёмная рама, середина пустая. Без белых бликов
frame = np.zeros((16, 16, 4))
edge = np.zeros((16, 16), bool); edge[0] = edge[-1] = edge[:, 0] = edge[:, -1] = True
tone = np.array((.150, .125, .100)) * (.82 + .30 * g.random((16, 16, 1)))
tone[0] *= 1.25; tone[:, 0] *= 1.12; tone[-1] *= .72          # сверху и слева чуть светлее: рама объёмная
frame[..., :3] = tone; frame[..., 3] = edge
write(f"{PACK}/glass.png", frame)
top = np.zeros((16, 16, 4)); strip = np.array((.130, .108, .088)) * (.85 + .25 * g.random((16, 2, 1)))
top[:, 7:9, :3] = strip; top[:, 7:9, 3] = 1
write(f"{PACK}/glass_pane_top.png", top)

# пыль 32x32: грязь копится по углам и внизу, сверху пара потёков
n = 32; yy, xx = np.mgrid[:n, :n]
def soft(a, k):
    for _ in range(k): a = (a + np.roll(a, 1, 0) + np.roll(a, -1, 0) + np.roll(a, 1, 1) + np.roll(a, -1, 1)) / 5
    return a
blot = soft(g.random((n, n)), 3); blot = (blot - blot.min()) / np.ptp(blot)
side = np.minimum(xx, n - 1 - xx); near = np.exp(-side / 4) * .5 + np.exp(-(n - 1 - yy) / 5) + np.exp(-yy / 3) * .35
dust = near * (.35 + .65 * blot) * .20 + .022
for x, long in ((6, 19), (21, 12), (25, 24)):
    dust[2:long, x] += np.linspace(.09, .02, long - 2)
write(f"{OWN}/glass_dust.png", np.dstack([np.full((n, n), .55), np.full((n, n), .53), np.full((n, n), .48), np.round(np.clip(dust, 0, .3) * 24) / 24]))

# матовая середина инея: ровная, почти без рисунка, сквозь неё видно только пятна
calm = soft(g.random((n, n)), 4); calm = (calm - calm.min()) / np.ptp(calm)
level = np.round(calm * 3) / 3
write(f"{OWN}/frost.png", np.dstack([.60 + .06 * level, .68 + .06 * level, .77 + .05 * level, .80 + .07 * level]))

# узор от нижнего края вверх: еловые перья по пикселям, стебель и ветки под 45 градусов. Мельче на 32 точках уже шум
tone = np.zeros((n, n))
def dot(x, y, v):
    if 0 <= y < n: tone[int(y), int(x) % n] = max(tone[int(y), int(x) % n], v)
def fern(x, long, lean=0, wide=.55):
    for k in range(long):
        cx, cy = x + int(k * lean), n - 1 - k
        dot(cx, cy, 1 if k < long * .7 else .75)
        if k % 5 == 2:
            reach = int((long - k) * wide) + (k // 5) % 2
            for side in (-1, 1):
                for j in range(1, reach + 1): dot(cx + side * j, cy - j, .8 if j < reach * .6 else .5)
def halo(a):      # вокруг пера изморозь потоньше
    b = np.maximum.reduce([a, np.roll(a, 1, 1) * .5, np.roll(a, -1, 1) * .5, np.roll(a, 1, 0) * .4, np.roll(a, -1, 0) * .4]); return b
fern(6, 17, .14); fern(16, 9, -.2); fern(26, 20, -.12)
rim = np.clip(1 - (n - 1 - yy - soft(g.random((n, n)), 2) * 6) / 5, 0, 1)
shape = np.round(np.maximum(halo(tone), rim * .8) * 6) / 6
write(f"{OWN}/frost_edge.png", np.dstack([.78 + .16 * shape, .85 + .12 * shape, .92 + .07 * shape, shape * .90]))
print("готово")
