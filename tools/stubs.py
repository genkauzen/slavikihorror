"""Пустые заглушки чужих классов (игра, Fabric, библиотеки) для tools/static.sh: только имена, без методов.
Берёт import'ы из всех деревьев, что ему дали: tools/stubs.py куда дерево [дерево...]"""
import collections, os, re, sys

out, trees = sys.argv[1], sys.argv[2:]
OWN = ('java.', 'javax.', 'ru.', 'org.joml', 'org.lwjgl.stb', 'sereneseasons', 'de.maxhenkel')
types, nested, faces, notes, throwable = set(), collections.defaultdict(set), set(), set(), set()
sources = []
for tree in trees:
    for root in ('src', 'drist-cam', 'drist-cam-api'):
        for folder, _, files in os.walk(os.path.join(tree, root)):
            sources += [open(os.path.join(folder, f), encoding='utf-8').read() for f in files if f.endswith('.java')]
members = collections.defaultdict(set)
for s in sources:
    for static, name in re.findall(r'^import (static )?([\w.]+);', s, re.M):
        if name.startswith(OWN): continue
        parts = name.split('.')
        k = next((i for i, p in enumerate(parts) if p[0].isupper()), None)
        if k is None: continue
        top = '.'.join(parts[:k + 1]); types.add(top)
        for i in range(k + 1, len(parts)):
            if parts[i][0].isupper() and not parts[i].isupper(): nested['.'.join(parts[:i])].add(parts[i])
    # полные имена прямо в коде
    for name in re.findall(r'\b(?:net\.minecraft|net\.fabricmc|com\.mojang|com\.google|it\.unimi)(?:\.[a-z_0-9]+)+\.[A-Z]\w*', s): types.add(name)
short = collections.defaultdict(set)
for t in types: short[t.split('.')[-1]].add(t)
for s in sources:
    here = {n.split('.')[-1]: n for n in re.findall(r'^import ([\w.]+);', s, re.M)}
    body = re.sub(r'"(?:\\.|[^"\\])*"', '""', re.sub(r'^(import|package).*$', '', s, flags=re.M))
    for a, b in re.findall(r'\b([A-Z]\w*)\.([A-Z][a-z]\w*)\b', body):
        if a in here: nested[here[a]].add(b)
        elif len(short.get(a, ())) == 1: nested[next(iter(short[a]))].add(b)
    for group in re.findall(r'\bimplements ([\w.,<> ?]+)\{', body) + re.findall(r'\binterface \w+(?:<[^>]*>)? extends ([\w.,<> ]+)\{', body):
        for n in re.findall(r'[A-Z][\w.]*', re.sub(r'<.*?>', '', group)): faces.add(here.get(n.split('.')[0], n.split('.')[0]) + n[len(n.split('.')[0]):])
    for n in re.findall(r'@([A-Z][\w]*)', body):
        if n in here: notes.add(here[n])
    for n in re.findall(r'(?:catch \(|throws |throw new )([A-Z]\w*)', body):
        if n in here: throwable.add(here[n])
arity = collections.Counter()
hand = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'stubs.txt'), encoding='utf-8').read()
for s in sources + [hand]:
    here = {n.split('.')[-1]: n for n in re.findall(r'^import ([\w.]+);', s, re.M)} if s is not hand else {k: min(v) for k, v in short.items() if min(v).startswith('net.')}
    if s is hand:
        for a, b in re.findall(r'\b([A-Z]\w*)\.([A-Z][a-z]\w*)\b', s):
            if a in here: nested[here[a]].add(b)
    for n, args in re.findall(r'\b([A-Z][\w.]*)<((?:[^<>;(){}]|<(?:[^<>;(){}]|<[^<>;(){}]*>)*>)*)>', s):
        depth = 0; count = 1
        for c in args:
            depth += (c == '<') - (c == '>'); count += c == ',' and depth == 0
        first = n.split('.')[0]; full = here.get(first, first) + n[len(first):]
        if args.strip(): arity[full] = max(arity[full], count)
        

known = {}
for line in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'stubs.txt'), encoding='utf-8'):
    if '|' in line and not line.startswith('#'):
        row = [x.strip() for x in line.split('|')]; known[row[0]] = row[1:] + [''] * (4 - len(row))


def by_hand(key, name, static, inner):
    """Класс с методами из stubs.txt"""
    kin, rows, news = (known[key] + ['', ''])[:3]
    kind, _, up = kin.partition(' ') if kin[:2] in ('a', 'a ', 'i', 'i ', 'e ') else ('', '', kin)
    if kind == 'i':
        rows = ' '.join('public ' + r + ';' for r in map(str.strip, rows.split(';')) if r)
        return f'public {static}interface {name}{" extends " + up if up else ""} {{ {rows} {inner} }}'
    out = []
    for r in filter(None, map(str.strip, rows.split(';'))):
        if '(' in r: out.append(('public static native ' + r[7:] if r.startswith('static ') else 'public native ' + r) + ';')
        else:
            t = r.replace('final ', '').replace('static ', '').split(' ')[0]
            zero = {'boolean': 'net.minecraft.extra.V0.z()', 'float': 'net.minecraft.extra.V0.f()', 'double': 'net.minecraft.extra.V0.d()', 'int': 'net.minecraft.extra.V0.i()', 'long': 'net.minecraft.extra.V0.l()'}.get(t, 'net.minecraft.extra.V0.o()')
            out.append(f'public {r}{" = " + zero if "final" in r else ""};')
    rows = ' '.join(out)
    if kind == 'e': return f'public {static}enum {name} {{ {", ".join(up.split())}; {rows} {inner} }}'
    up = up if up.startswith('implements') else ('extends ' + up if up else '')
    made = f'protected {name}() {{}} ' * (news != '' and '()' not in news) + ' '.join(f'public {name}{n} {{}}' for n in map(str.strip, news.split(';')) if n) or f'public {name}(Object... a) {{}}'
    return f'public {static}{"abstract " if kind == "a" else ""}class {name} {up} {{ {made} {rows} {inner} }}'


def body(full, name, static):
    if full.startswith('net.minecraft.extra.'): arity[full] = arity[name]
    if full in notes: return f'public {static}@interface {name} {{ String[] value() default {{}}; String[] method() default {{}}; At[] at() default {{}}; boolean cancellable() default false; }}'.replace(' At[] at() default {};', '')
    par = f'<{", ".join("ABCDEFG"[i] + "0" for i in range(arity[full]))}>' if arity[full] else ''
    inner = ' '.join(body(full + '.' + n, n, 'static ') for n in sorted(nested.get(full, ())) if n != name)
    key = re.sub(r'^([a-z_0-9]+\.)+', '', full)
    if key in known and full.startswith('net.minecraft'): return by_hand(key, name, static, inner)
    if full in faces: return f'public {static}interface {name}{par} {{ {inner} }}'
    if name.endswith('Block') and name != 'Block' and full.startswith('net.minecraft'): return f'public {static}class {name} extends Block {{ public {name}(Object... a) {{}} {inner} }}'
    return f'public {static}class {name}{par}{" extends RuntimeException" if full in throwable else ""} {{ public {name}(Object... a) {{}} {inner} }}'


want = {w for row in known.values() for w in re.findall(r'(?<![\w.])[A-Z]\w+', ' '.join(row[:2] + row[2:3]))} - {'ZERO', 'OVERWORLD', 'List', 'Set', 'Optional', 'Path', 'Iterable', 'String', 'Integer', 'Object', 'Class', 'Runnable'}
have = {t.split('.')[-1] for t in types if not t.startswith('org.')}
for w in sorted((want | set(k for k in known if '.' not in k)) - have):
    if not w.isupper(): types.add('net.minecraft.extra.' + w)
for t in list(types): short[t.split('.')[-1]].add(t)
handy = '\n'.join(f'import {min(short[w], key=lambda n: (not n.startswith("net.minecraft"), n))};' for w in sorted(want) if short.get(w)) + '\nimport java.util.*;\nimport java.nio.file.Path;\nimport static net.minecraft.extra.V0.*;'
os.makedirs(os.path.join(out, 'net/minecraft/extra'), exist_ok=True)
open(os.path.join(out, 'net/minecraft/extra/V0.java'), 'w').write('package net.minecraft.extra;\npublic class V0 { public static native boolean z(); public static native float f(); public static native double d(); public static native int i(); public static native long l(); public static native <T> T o(); }\n')
for t in sorted(types):
    if any(t.startswith(o + '.') for o in types): continue
    pack, name = t.rsplit('.', 1)
    os.makedirs(os.path.join(out, *pack.split('.')), exist_ok=True)
    open(os.path.join(out, *pack.split('.'), name + '.java'), 'w', encoding='utf-8').write(f'package {pack};\n{handy if (name in known or name.endswith("Block")) and t.startswith("net.minecraft") else ""}\n{body(t, name, "")}\n')
print('заглушек:', len(types))
