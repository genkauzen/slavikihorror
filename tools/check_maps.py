#!/usr/bin/env python3
"""Сверяет навигацию в карте с исходниками. --jars читает также готовую сборку без запуска игры."""
import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAPS = ROOT / "карта"
RES = ROOT / "src/main/resources"
PACK = json.loads((RES / "slaviki_pack.json").read_text())
errors = []


def check(ok, label):
    if not ok:
        errors.append(label)


def canvas(name):
    data = json.loads((MAPS / (name + ".canvas")).read_text())
    cards = data["nodes"]
    edges = data["edges"]
    ids = {c["id"] for c in cards}
    check(len({c["id"] for c in cards + edges}) == len(cards) + len(edges), name + " · повтор ID")
    for edge in edges:
        check({edge["fromNode"], edge["toNode"]} <= ids, name + " · оборванная связь " + edge["id"])
    texts = [c for c in cards if c["type"] == "text"]
    for i, a in enumerate(texts):
        for b in texts[:i]:
            if all(a[x] < b[x] + b[w] and b[x] < a[x] + a[w] for x, w in (("x", "width"), ("y", "height"))):
                errors.append(f'{name} · наложение {a["id"]} и {b["id"]}')
    content = "\n".join(n["text"] for n in texts)
    for target in re.findall(r"\[\[([^\]|#]+)", content):
        check((MAPS / target).exists(), name + " · нет " + target)
    print(f'{name} · {len(cards)} карточек и групп, {len(edges)} связей')
    return content


def dependencies(entries):
    for item in entries:
        path = ROOT / "build/pack" / item["path"]
        if not path.is_file():
            errors.append("Нет " + item["path"])
            continue
        check(hashlib.sha256(path.read_bytes()).hexdigest() == item["sha256"], "Другая версия " + path.name)
        with zipfile.ZipFile(path) as jar:
            info = json.loads(jar.read("fabric.mod.json"))
        check(item["mod"] == info["id"], "ID в манифесте для " + path.name)
        yield info


def mods():
    table = (MAPS / "состав.md").read_text()
    rows = re.findall(r"^\| `([\w-]+)` \| [^|]+ \| ([^|]+) \|$", table, re.M)
    index = {key: set(values.split(", ")) - {"·"} for key, values in rows}
    check(len(index) == len(rows), "Состав · повтор ID")
    own = [json.loads((ROOT / base / "src/main/resources/fabric.mod.json").read_text())
           for base in ("", "drist-cam", "drist-cam-api")]
    external = [f for f in PACK["files"] if f["path"].startswith("mods/")]
    ids = {j["id"] for j in own} | {f["mod"] for f in external}
    check(ids == set(index), f"Расхождение состава и манифеста · {ids.symmetric_difference(index)}")
    for key, deps in index.items():
        check(deps <= ids, f"{key} · неизвестные зависимости {deps - ids}")
    if "--jars" in sys.argv:
        own.extend(dependencies(external))
    aliases = {alias: j["id"] for j in own for alias in j.get("provides", [])}
    for info in own:
        key = info["id"]
        required = {aliases.get(d, d) for d in info.get("depends", {})} & ids
        if key not in ("slavikihorror", "drist-cam", "drist-cam-api"):
            required.discard("fabric-api")
        check(required == index.get(key), f"{key} · в depends {sorted(required)}")
    print(f"Модов · {len(index)}, из них {len(external)} сторонних")
    return len(external)


story = canvas("сюжет")
mechanics = canvas("моды")
canvas("roadmap")
version = re.search(r"^version=(.+)$", (ROOT / "gradle.properties").read_text(), re.M)[1]
for text in (story, mechanics):
    check(version in text, "Обнови номер версии в заголовке карты · " + version)
check(PACK["version"] == version, "Устарел slaviki_pack.json")
check(f"{mods()} сторонних" in mechanics, "Уточни число модов на карте")
for page in ("состав", "анимации", "разработка"):
    source = (MAPS / (page + ".md")).read_text()
    for link in re.findall(r"\]\(([^)]+)\)", source):
        check((MAPS / link).exists(), page + " · нет " + link)

tasks = (ROOT / "src/main/java/ru/slaviki/horror/story/Task.java").read_text()
ru = json.loads((RES / "assets/slaviki_story/lang/ru_ru.json").read_text())
for task, required in re.findall(r"([A-Z_]+)\(\d+, \d+, (true|false)\)", tasks):
    title = ru["task.slaviki_story." + task.lower()]
    if required == "true":
        check(title + "\n`" + task + "`" in story, "Проверь дело " + task)
clips = re.findall(r'clips.put\("(\w+)"', (ROOT / "tools/poses/PoseDump.java").read_text())
animation = (MAPS / "анимации.md").read_text()
for name in clips:
    check("`" + name + "`" in animation, "Нет описания сцены " + name)
print(f"Сцены Intruder · {len(clips)}")
if errors:
    sys.exit("\n".join(errors))
