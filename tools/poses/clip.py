"""Ни одна часть тела не должна заходить в стену, ствол, потолок и пол глубже одного пикселя (1/16 блока). python3 tools/poses/clip.py"""
import json, sys
P = json.load(open('build/poses/poses.json')); V, o = {}, None
for l in open('src/main/resources/assets/slavikihorror/models/obj/intruder.obj'):
    s = l.split()
    if s[:1] == ['o']: o = s[1]; V[o] = set()
    if s[:1] == ['v']: V[o].add(tuple(map(float, s[1:4])))
V = {k: sorted(v)[::max(1, len(v) // 160)] for k, v in V.items()}
bad = {}
def note(clip, part, what, deep, f):
    k = (clip, part, what)
    if deep > .0625 and deep > bad.get(k, (0,))[0]: bad[k] = (deep, f / 30)
for clip, frames in P.items():
    for f, parts in enumerate(frames):
        for part, m in parts.items():
            if part not in V: continue
            for x, y, z in V[part]:
                X, Y, Z = (m[i] * x + m[i + 4] * y + m[i + 8] * z + m[i + 12] for i in range(3))
                note(clip, part, 'пол', -Y - .05, f)
                if clip in ('knock', 'window') and not (clip == 'window' and abs(X) < .5 and 1 < Y < 2): note(clip, part, 'стена', Z - 1.5, f)
                if clip.startswith('peek') and abs(X) < .5 and 1 < Z < 2: note(clip, part, 'ствол', min(.5 - abs(X), Z - 1), f)
                # из-за ствола в спрятанной позе не видно ничего: глаза игрока в 12 блоках
                if clip == 'peek_player' and .8 < f / 30 < 1 : note(clip, part, 'торчит', abs(X) - .5 * (13.5 - Z) / 11.5, f)
                if clip == 'door' and 1.2 < f / 30 < 2.1 and part[:4] in ('hand', 'fore', 'arm_'): note(clip, part, 'косяк', abs(X) - .5, f)
                if clip == 'slab' or clip == 'fold' and f > 60: note(clip, part, 'потолок', Y - 1.97, f)
# запястье: угол между предплечьем и кистью относительно спокойной руки
import math
def ang(m, n):
    r = lambda m: [[m[i + 4 * j] for j in range(3)] for i in range(3)]
    A, B = r(m), r(n); t = sum(A[i][j] * B[i][j] for i in range(3) for j in range(3))
    return math.degrees(math.acos(max(-1, min(1, (t - 1) / 2))))
for clip, frames in P.items():
    w = max((ang(f['forearm_' + s], f['hand_' + s]), n / 30, s) for n, f in enumerate(frames) for s in 'lr')
    print(f'{clip:12} кисть к предплечью до {w[0]:.0f}° ({w[2]}, {w[1]:.1f} с)')
for (c, p, w), (d, t) in sorted(bad.items()): print(f'{c:12} {p:10} {w:8} {d:.2f} блока на {t:.1f} с')
print('проблем:', len(bad)); sys.exit(bool(bad))
