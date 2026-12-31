"""Дождь в оттепель: тонкие серые нити вместо синих полос. python3 blender/rain_art.py"""
import pathlib, random
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/resourcepacks/forest/assets/minecraft/textures/environment/rain.png"
random.seed(31)
im = Image.new("RGBA", (64, 256))
for _ in range(150):
    x, y, long = random.randrange(64), random.randrange(256), random.randint(7, 17)
    tone, most = random.randint(150, 190), random.randint(55, 120)
    for i in range(long):
        a = int(most * min(1, (i + 1) / 4) * min(1, (long - i) / 3))
        im.putpixel((x, (y + i) % 256), (tone - 6, tone, tone + 8, a))
im.save(OUT, optimize=True)
print(OUT.name, OUT.stat().st_size)
