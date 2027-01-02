"""Свести кадры в один лист: build/venv/bin/python tools/grid.py лист.jpg столбцов кадр.png ..."""
import sys
from PIL import Image
out, n, fs = sys.argv[1], int(sys.argv[2]), sys.argv[3:]
w = 1900 // n; ims = [Image.open(f).convert('RGB') for f in fs]; ims = [i.resize((w, i.height * w // i.width)) for i in ims]
h = max(i.height for i in ims); s = Image.new('RGB', (w * n, h * -(-len(ims) // n)))
for k, i in enumerate(ims): s.paste(i, (k % n * w, k // n * h))
s.save(out, quality=88)
