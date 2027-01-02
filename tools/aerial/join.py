"""Склеить девять квадратов съёмки в aerial.bin и aerial.txt"""
import array, struct
D = 'build/work/map/'
names, tiles = {}, []
for p in range(9):
    data = open(f'{D}aerial{p}.bin', 'rb').read()
    n, _ = struct.unpack('>ii', data[:8])
    a = array.array('h', data[8:]); a.byteswap()
    remap = []
    for line in open(f'{D}aerial{p}.txt', encoding='utf-8'):
        name, color = line.split()
        remap.append(names.setdefault(name, (len(names), color))[0])
    high, top, side = a[:n * n], a[n * n:2 * n * n], a[2 * n * n:]
    tiles.append((high, array.array('h', map(remap.__getitem__, top)), array.array('h', map(remap.__getitem__, side))))
with open(D + 'aerial.bin', 'wb') as out:
    out.write(struct.pack('>ii', n * 3, -n * 3 // 2))
    for layer in range(3):
        for row in range(3):
            for z in range(n):
                for col in range(3):
                    line = tiles[row * 3 + col][layer][z * n:(z + 1) * n]; line.byteswap()
                    out.write(line.tobytes())
with open(D + 'aerial.txt', 'w', encoding='utf-8') as out:
    for name, (_, color) in names.items():
        out.write(f'{name} {color}\n')
print('склеено', n * 3, 'блоков,', len(names), 'видов')
