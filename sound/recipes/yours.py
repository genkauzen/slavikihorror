"""Звуки, которые нашёл сам человек (sound/raw/от-тебя). Только обрезка, громкость и затухание.
Точки обрезки: послушала GPT-6.3 Astra, сверено по громкости. Клип 5 (fsdsdfhh) не взят: сплошной перегруз."""
import sys
sys.path.insert(0, 'sound')
from kit import *


def cut(name, clip, start, end, out, loud, peak=-2):
    x = load(f'sound/raw/от-тебя/{clip}.mp3')[secs(start):secs(end)]
    save(level(fade(x, .003, out), loud, peak), name)


cut('grab', 'gdfgdgf', .41, 1.95, .75, -13)       # схватил: крик и хрип, лицо на экране первые 0,9 с
cut('lunge', 'vyvyfvfy', .26, 2.3, .6, -14.5)      # бросок после тишины: крик, эхо из записи
cut('seen', 'jg-032316-sfx-horror-style-impact-3', .23, 4.2, 1.2, -17)      # вдруг увидел его
cut('slam', '6e3256af01c7e3d', 0, 2.6, .8, -13)     # спрыгнул с высоты

# стук в окно: пять ударов из одной записи, каждый отдельно, чтобы попадал под взмах руки
for n, (a, b) in enumerate(((.038, .226), (.227, .396), (.397, .585), (.586, .796), (.797, .975)), 1):
    cut(f'knock_glass{n}', 'knock-on-the-wooden-door', a, b, .045, -13)
