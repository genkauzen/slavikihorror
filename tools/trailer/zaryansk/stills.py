"""Экраны мода между чёрными полосами: build/venv/bin/python tools/trailer/zaryansk/stills.py. Берёт showcase/photo/u_*.png (сцена u_stills), пишет build/stills2"""
import pathlib
from PIL import Image, ImageFilter, ImageEnhance
OUT = pathlib.Path('build/stills2'); OUT.mkdir(exist_ok=True)
BOX = {'u_live': (.2255, .088, .7745, .909), 'u_cases': (.177, .068, .8235, .938), 'u_map': (.177, .068, .8235, .938), 'u_people': (.177, .068, .8235, .938)}
for name, (a, b, c, d) in BOX.items():
    im = Image.open(f'showcase/photo/{name}.png').convert('RGB'); w, h = im.size
    page = im.crop((int(a * w), int(b * h), int(c * w), int(d * h)))
    k = 1500 / page.height; page = page.resize((int(page.width * k), 1500), Image.LANCZOS)
    back = im.crop((0, 0, int(w * .17), h)).resize((3840, 2160)).filter(ImageFilter.GaussianBlur(90))
    back = ImageEnhance.Brightness(back).enhance(.55)
    shade = Image.new('L', back.size, 0); x, y = (3840 - page.width) // 2, 330
    shade.paste(150, (x - 10, y + 20, x + page.width + 30, y + 1540)); shade = shade.filter(ImageFilter.GaussianBlur(45))
    back.paste((0, 0, 0), (0, 0), shade); back.paste(page, (x, y)); back.save(OUT / f'{name}.png')
