#!/usr/bin/env python3
"""Ресурсы мода: JSON читается, модели и текстуры на месте, переводы парные, имена допустимы для игры."""
import json, pathlib, re, struct, sys, zlib

RES = pathlib.Path(__file__).resolve().parent.parent / 'src/main/resources'
bad, data = [], {}


def png(d):
    """Почему игра не прочитает картинку: смотрит на длину кусков, их суммы и число байтов в строках. None - всё хорошо."""
    if d[:8] != b'\x89PNG\r\n\x1a\n': return 'внутри не PNG'
    i, body, head, end = 8, b'', None, False
    while i + 12 <= len(d):
        n, = struct.unpack('>I', d[i:i + 4]); kind, part = d[i + 4:i + 8], d[i + 8:i + 8 + n]
        if zlib.crc32(kind + part) != int.from_bytes(d[i + 8 + n:i + 12 + n], 'big'): return f'испорчен кусок {kind.decode("ascii", "replace")}'
        if kind == b'IHDR': head = struct.unpack('>IIBBBBB', part)
        body += part if kind == b'IDAT' else b''
        end |= kind == b'IEND'
        i += 12 + n
    if not head or not end: return 'обрезан'
    w, h, depth, color, _, _, lace = head
    try: size = len(zlib.decompress(body))
    except zlib.error as e: return str(e)
    if not lace and size != h * (1 + (w * depth * {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[color] + 7) // 8): return 'строки не той длины'


for f in sorted(RES.rglob('*')):
    rel = f.relative_to(RES)
    if f.is_dir() or f.name == '.DS_Store': continue
    if rel.parts[0] in ('assets', 'data') and not re.fullmatch(r'[a-z0-9_./-]+', str(rel)):
        bad.append(f'{rel}: игра не примет такое имя')
    if f.suffix in ('.json', '.mcmeta'):
        try: data[str(rel)] = json.loads(f.read_text(encoding='utf-8'))
        except ValueError as e: bad.append(f'{rel}: {e}')
    if f.suffix == '.png' and (why := png(f.read_bytes())): bad.append(f'{rel}: {why}')

spaces = {p.name for p in (RES / 'assets').iterdir() if p.is_dir()} - {'minecraft'}


def need(ref, kind, ext, who):
    ns, _, path = ref.rpartition(':')
    if ns in spaces and not (RES / f'assets/{ns}/{kind}/{path}{ext}').exists():
        bad.append(f'{who}: нет {kind}/{path}{ext}')


def refs(v, key=None):
    if isinstance(v, dict):
        for k, x in v.items(): yield from refs(x, k)
    elif isinstance(v, list):
        for x in v: yield from refs(x, key)
    elif isinstance(v, str): yield key, v


for name, d in data.items():
    m = re.match(r'assets/([^/]+)/(models|blockstates|lang)/', name)
    if not m: continue
    if m[2] == 'models':
        for t in (d.get('textures') or {}).values():
            if isinstance(t, str) and not t.startswith('#'): need(t, 'textures', '.png', name)
        if 'parent' in d: need(d['parent'], 'models', '.json', name)
    if m[2] == 'blockstates':
        for k, v in refs(d):
            if k == 'model': need(v, 'models', '.json', name)
    if m[2] == 'lang' and name.endswith('en_us.json'):
        other = data.get(name.replace('en_us', 'ru_ru'), {})
        bad += [f'{name}: нет пары в ru_ru: {k}' for k in d if k not in other]
        bad += [f'{name}: нет пары в en_us: {k}' for k in other if k not in d]
    if m[2] == 'lang' and name.endswith('ru_ru.json'):      # немецкий держим полным: по-русски в чужом языке не показать
        other = data.get(name.replace('ru_ru', 'de_de'), {})
        bad += [f'{name}: нет пары в de_de: {k}' for k in d if k not in other]
        bad += [f'{name}: в de_de другие подстановки: {k}' for k in d if k in other and d[k].count('%') != other[k].count('%')]
print(*('БРАК ' + b for b in bad), f'JSON: {len(data)}, проблем: {len(bad)}', sep='\n')
sys.exit(bool(bad))
