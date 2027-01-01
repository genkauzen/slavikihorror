#!/usr/bin/env python3
"""Рисунки к запискам, нарисованные GPT (codex, image_generation). Нужны только ffmpeg и codex.
  tools/notes/gpt.py gen [номера]   - нарисовать (каждый номер это одна генерация), исходники в build/work/notes/<номер>.png
  tools/notes/gpt.py pack [номера]  - фон в прозрачность, 450x570, в textures/gui/draw/<номер>.png
  tools/notes/gpt.py sheet          - общий лист всех рисунков на бумаге: build/work/notes/sheet.jpg
Рисунки из draw.py (0, 4, 13...) здесь не трогаются."""
import glob, os, re, shutil, struct, subprocess, sys, zlib
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '../..'))
SRC = os.path.join(ROOT, 'build/work/notes')
OUT = os.path.join(ROOT, 'src/main/resources/assets/slaviki_story/textures/gui/draw')
W, H = 450, 570

STYLE = """One quick sketch scribbled on a notebook page by the person who wrote a note - an amateur, NOT an illustrator. Portrait page, aspect 450:570.
Loose, shaky, uneven lines; flat simple hatching; a little naive proportions; a couple of half-erased smudges and redrawn strokes. Few details, lots of empty white. Bold enough strokes to stay readable when shrunk to a thumbnail.
Background: perfectly plain flat white and nothing else - no paper texture, page edges, ruled lines, shadow of the page, frame, vignette, hands holding pencils.
Strict: absolutely no letters, words, numbers or writing of any kind. No photorealism, no 3D, no painterly colour, no poster or book-illustration finish. No gore, no real people.
ONE clear central image. If a creature appears, only hint at it: a too tall thin silhouette in a long coat with long fingers, face not shown; an original character, unlike any known one."""

RANGER = "Author: a forest ranger, careful and sober. Graphite pencil, at most a few touches of red pencil."
LOGGER = "Author: a lumberjack writing home. Graphite pencil only, crude heavy clumsy strokes, very simple shapes."
SHIFT = "Author: a tired fire-lookout crew member, quick confident field sketch. Graphite pencil, one or two touches of red or blue pencil."
SAILOR = "Author: an old ship captain in his logbook, precise thin pencil lines like a navigator, a few touches of blue pencil."
CHILD = "Author: a seven year old child. Waxy crayons, childish stick figures, wobbly shapes, coloured red, blue, brown and black."
PLAIN = "Author: a plain villager. Graphite pencil, stiff simple drawing, unsure of perspective."

PICTURES = {
    1: (LOGGER, "a fresh grave mound with a crooked cross behind a tent; in the foreground a plank table where the man who was buried there sits eating soup, wet hair, water dripping from his sleeves, calm smile; a salt cellar pushed far away from him"),
    2: (RANGER, "a narrow cabin door; an ordinary man sits on a low stool beside it holding a tin mug full to the very brim, polite small smile, not drinking; frost on the tea; his shadow on the wall is far too tall and wears a long coat"),
    7: (PLAIN + " This one is a doctor: dry, neat, clinical.", "a bare-chested man from the front sitting on an examination stool, arms down; a small appendix scar circled in red pencil on the wrong side; his body faces the viewer but his head and eyes are turned aside towards a closed door"),
    8: (RANGER, "split scene: below, a ravine with roots where a pair of old boots overgrown with moss sticks out from under a fallen trunk; above on the ridge a lit cabin window in which the same man, wearing the same boots, sits on a stool and waits"),
    9: (RANGER, "four people in a row, seen from behind, each closing an identical wooden door, all in exactly the same pose with the same hand on the handle; behind the last one, a fifth, too tall thin figure in a long coat shows them how"),
    10: (LOGGER, "a freshly dug long rectangular pit in snow seen from above; a man lies on his back inside trying it for size, eyes open, arms along his body; the pit is clearly much longer than he is, a long empty space beyond his feet; shovel stuck in the earth"),
    15: (RANGER, "a small brass hand bell hanging by a tall boarding-house front door, and a narrow stair going down to a windowless cellar room with only a long box of earth as a bed; morning light stops at the top step"),
    17: (RANGER, "a thick old register book lying open on a table, its rows filled with illegible tiny wavy scribbles that are not letters, the last row empty except a fresh glistening wet ink blot; long thin fingers come in from the edge of the page towards that row"),
    20: (SAILOR, "view from the stern of a sailing ship: on deck a dry sailor stands watch with a smile, and far behind in the wake the head and raised hand of the very same sailor, still swimming after the ship"),
    21: (SAILOR, "a closed ship cabin door seen from inside, bolted; under the door gap the feet of many men standing in line; on the table a coil of rope and nine perfectly identical knots in a row"),
    22: (PLAIN + " This one is an elderly widow who runs a boarding house, on a bill form.", "a tall front door with a small hanging bell that is swinging and ringing; the doorstep is empty, no footprints; beside the door a tray with an untouched breakfast"),
    26: (PLAIN, "a kitchen table at night laid with plates and spoons around a family, one extra plate at the end, wiped spotless and shining; behind that empty chair the mother is placing the spoon with closed eyes, and long thin fingers rest on the chair back"),
    36: (RANGER, "view through the crack of a wardrobe door from inside: a dim room, completely still, and a pair of very long legs in a long coat standing motionless right next to the wardrobe, turned towards it; long fingers hanging by the knees"),
    37: ("Author: someone drawing with a piece of charcoal on a torn piece of sack. Thick rough black charcoal strokes only.", "deep at the bottom of a steep stair, a long heavy stone slab with candles standing around it; on it side by side a closed book, a small hand bell and a little heap of soil"),
    40: (SHIFT, "a wooden trail map board with little drawn fire lookout towers joined by paths; beside it in the distance one more fire tower that is not on the board, with a single lit window (the window accented) and a dark tall figure in it"),
    41: (SHIFT, "a perfectly square ice hole in a frozen pond seen at an angle, with a lit lantern deep down inside and a wooden ladder leading up out of it; a fisherman's stool and barrel stand with their back to the hole; snow around untouched"),
    44: (SHIFT, "a table with a lamp and mugs in front of a black night window; a friendly man sits on a chair at the table; in the window reflection on the same chair sits a different figure, too tall, thin, without a face"),
    50: (SAILOR, "side view of a beach: four sailors walk in single file from left to right, just out of the surf on the left. The three in front are soaked dark to the waist. The fourth, LAST in line, the one nearest to the water on the far left, is completely dry, white trousers, and leaves no footprints: exactly three trails of footprints lie in the sand, and the sand behind the fourth man's own feet is smooth"),
    53: (SHIFT, "looking straight down into a round stone well with a lantern on a chain; two heads lean over the rim, but the black water reflects three heads"),
    58: ("Author: a village census clerk. Graphite pencil, tidy, dry.", "five small houses in a row cut open so that each shows its table: every table has one more plate than people sleeping; in the foreground a sack heavy with the collected extra plates, and one plate already back on a table"),
    63: (RANGER, "a stone cellar with water running down the walls; a stone slab on one dry patch of earth; a middle-aged ranger in an ordinary padded winter jacket and knitted cap crouches and scoops a handful of that earth (no weapons, no cloak, not a fantasy hero, plain clumsy amateur drawing); at the top of the stairs two candles whose flames are being covered by a huge long-fingered hand"),
    65: (SHIFT, "a forest cutting in snow, four friends walking, but counted from behind there are five identical figures in identical hats, all turning their heads to look at one another"),
    69: ("Author: a lookout crew woman keeping a skate rental log. Graphite and blue pencil.", "four pairs of ice skates lined up on a wooden counter; three are dry, the fourth pair stands in a puddle, laces untied, faint steam rising from inside, wet footprints leading away"),
    72: (CHILD, "a child's letter drawing: a winter house, mum and a little girl, and daddy's boots standing by the door with their toes to the wall; daddy is drawn only as a half: one side of him, the other side left blank"),
}


def recover(i, report):
    """Картинка нарисована, а скопировать её из своей песочницы GPT не смог: берём из папки той же сессии codex"""
    log = re.search(r'ответ в (.+\.md)\]', report)
    session = log and re.search(r'session id: ([0-9a-f-]+)', open(log.group(1) + '.log', errors='replace').read())
    made = session and glob.glob(os.path.expanduser(f'~/.codex/generated_images/{session.group(1)}/*.png'))
    if made:
        shutil.copyfile(max(made, key=os.path.getmtime), f'{SRC}/{i}.png')


def gen(ids):
    os.makedirs(SRC, exist_ok=True)
    def one(i):
        author, subject = PICTURES[i]
        ask = (f"Use your image generation tool exactly once, then copy the resulting PNG file into the current directory as {i}.png (overwrite). "
               f"Reply only 'ok' or the exact error. Do not edit the picture with code.\n\n{STYLE}\n{author}\nSubject: {subject}.")
        r = subprocess.run([os.path.join(ROOT, 'tools/gpt.sh'), 'luna', ask], capture_output=True, text=True,
                           env=os.environ | {'DIR': 'build/work/notes', 'EFFORT': 'low'})
        if not os.path.exists(f'{SRC}/{i}.png'):
            recover(i, r.stdout)
        print(i, 'есть' if os.path.exists(f'{SRC}/{i}.png') else 'НЕТ', r.stdout.strip(), flush=True)
    with ThreadPoolExecutor(3) as pool:
        list(pool.map(one, ids))


# Цвета карандашей как в draw.py: серый графит сводится к одному тону, цветное - к ближайшему мелку
INKS = [(58, 50, 44), (150, 44, 34), (52, 74, 122), (104, 68, 38), (62, 92, 52), (28, 24, 24), (176, 104, 34)]
STEPS = 16


def raw(path, w, h, vf):
    data = subprocess.run(['ffmpeg', '-loglevel', 'error', '-i', path, '-vf', vf, '-frames:v', '1', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-'],
                          capture_output=True, check=True).stdout
    assert len(data) == w * h * 3
    return data


def hue_ink(r, g, b):
    top, low = max(r, g, b), min(r, g, b)
    if top - low < 38:
        return 0
    if r == top:
        hue = 60 * (g - b) / (top - low)
    elif g == top:
        hue = 120 + 60 * (b - r) / (top - low)
    else:
        hue = 240 + 60 * (r - g) / (top - low)
    hue %= 360
    if hue < 16 or hue > 300:
        return 1
    if hue < 48:
        return 3 if top < 190 else 6
    if hue < 180:
        return 4 if hue > 65 else 6
    return 2


def png(path, pixels, palette, alphas):
    def part(kind, body):
        return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    rows = b''.join(b'\0' + bytes(pixels[y * W:(y + 1) * W]) for y in range(H))
    open(path, 'wb').write(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', W, H, 8, 3, 0, 0, 0))
                           + part(b'PLTE', palette) + part(b'tRNS', alphas) + part(b'IDAT', zlib.compress(rows, 9)) + part(b'IEND', b''))


def pack(ids):
    # прозрачность с номером 0, дальше по STEPS-1 ступеней нажима на каждый цвет
    palette, alphas = bytearray((0, 0, 0)), bytearray((0,))
    for ink in INKS:
        for k in range(1, STEPS):
            palette += bytes(ink)
            alphas.append(round(k / (STEPS - 1) * 245))
    for i in ids:
        src = f'{SRC}/{i}.png'
        w, h = struct.unpack('>II', open(src, 'rb').read(24)[16:24])
        full = raw(src, w, h, 'null')
        # обрезать пустые поля: на маленьком экране рисунок должен занимать весь лист
        rows = [y for y in range(h) if sum(v < 200 for v in full[y * w * 3:(y + 1) * w * 3:3]) > 2]
        cols = [x for x in range(w) if sum(v < 200 for v in full[x * 3::w * 3]) > 2]
        x0, x1, y0, y1 = max(0, cols[0] - 8), min(w, cols[-1] + 9), max(0, rows[0] - 8), min(h, rows[-1] + 9)
        k = min((W - 12) / (x1 - x0), (H - 12) / (y1 - y0))
        sw, sh = round((x1 - x0) * k), round((y1 - y0) * k)
        data = raw(src, W, H, f'crop={x1 - x0}:{y1 - y0}:{x0}:{y0},scale={sw}:{sh}:flags=area,pad={W}:{H}:{(W - sw) // 2}:{(H - sh) // 2}:white')
        pixels = bytearray(W * H)
        for p in range(W * H):
            r, g, b = data[p * 3:p * 3 + 3]
            ink = hue_ink(r, g, b)
            lum = (r * 3 + g * 6 + b) / 10 if ink == 0 else min(r, g, b)
            base = sum(INKS[ink]) / 3 if ink == 0 else min(INKS[ink])
            a = (244 - lum) / (244 - base) * 1.3      # плотнее: на бумаге записки и в уменьшении бледный штрих пропадает
            level = round(min(1.0, max(0.0, a)) * (STEPS - 1))
            if level > 1:
                pixels[p] = 1 + ink * (STEPS - 1) + level - 1
        png(f'{OUT}/{i}.png', pixels, bytes(palette), bytes(alphas))
        print(i, os.path.getsize(f'{OUT}/{i}.png') // 1024, 'КБ')


def sheet():
    ids = sorted(int(n[:-4]) for n in os.listdir(OUT) if n.endswith('.png'))
    cols, cw, ch = 7, 300, 380
    args, graph = [], [f'color=c=0xd9ceb0:s={cols * cw}x{-(-len(ids) // cols) * ch}[b0]']
    for n, i in enumerate(ids):
        args += ['-i', f'{OUT}/{i}.png']
        graph.append(f'[{n}:v]format=rgba,scale={cw}:{ch}[p{n}]')
        graph.append(f'[b{n}][p{n}]overlay={n % cols * cw}:{n // cols * ch}[b{n + 1}]')
    os.makedirs(SRC, exist_ok=True)
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', *args, '-filter_complex', ';'.join(graph), '-map', f'[b{len(ids)}]', '-frames:v', '1', '-q:v', '3', f'{SRC}/sheet.jpg'], check=True)
    print('по порядку:', *ids)


if __name__ == '__main__':
    what = sys.argv[1] if len(sys.argv) > 1 else ''
    ids = [int(a) for a in sys.argv[2:]] or list(PICTURES)
    if what == 'gen':
        gen(ids)
    elif what == 'pack':
        pack(ids)
    elif what == 'sheet':
        sheet()
    else:
        sys.exit(__doc__)
