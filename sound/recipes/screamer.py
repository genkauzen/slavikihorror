"""Скримеры от человека (24.12.2026): крик только в уши пойманному. Сам звук не тронут: моно и громкость оригинала.
Оригиналы сведены выше потолка, и любой плеер срезает им верхушки. Здесь срезано так же, поэтому звучит как в плеере человека."""
import sys
sys.path.insert(0, 'sound')
from kit import *

for n, clip, start, end, out in ((1, 'skrimer-frogo', 0, 3.6, 1.2), (2, 'skrimer-smile', .17, 2.04, .1)):
    x = load(f'sound/raw/от-тебя/{clip}.mp3')[secs(start):secs(end)]
    save(fade(np.clip(x, -1, 1) * .77, .001, out), f'screamer{n}')
