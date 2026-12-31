#!/usr/bin/env python3
"""Моды сборки с Modrinth: сверить версии и лицензии, скачать отдельно от игры.
tools/packmods.py check [slug ...]   таблица: версия, лицензия, где нужен, чего требует
tools/packmods.py get slug ...       скачать в build/pack-new/ с проверкой sha512"""
import hashlib, json, pathlib, sys, urllib.parse, urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
LIST, OUT = ROOT / "pack/mods.tsv", ROOT / "build/pack-new"
API, GAME = "https://api.modrinth.com/v2/", "1.21.1"


def load(path):
    ask = urllib.request.Request(API + path, headers={"User-Agent": "packmods/1.0"})
    with urllib.request.urlopen(ask, timeout=30) as answer:
        return json.load(answer)


def listed():
    rows = [line.split("\t") for line in LIST.read_text().splitlines() if line.strip() and not line.startswith("#")]
    return {row[0]: row[1] for row in rows}


def latest(slug, kind):
    query = {"game_versions": json.dumps([GAME])}
    if kind == "mod":
        query["loaders"] = json.dumps(["fabric"])
    found = load(f"project/{slug}/version?" + urllib.parse.urlencode(query))
    return next((v for v in found if v["version_type"] == "release"), found[0] if found else None)


def check(slugs):
    kinds = listed()
    slugs = slugs or list(kinds)
    about = {p["slug"]: p for p in load("projects?" + urllib.parse.urlencode({"ids": json.dumps(slugs)}))}
    for slug in slugs:
        p = about.get(slug)
        if not p:
            print(slug, "НЕТ НА MODRINTH", sep="\t")
            continue
        v = latest(slug, kinds.get(slug, "mod"))
        needs = [d["project_id"] for d in v["dependencies"] if d["dependency_type"] == "required" and d["project_id"]] if v else []
        names = [x["slug"] for x in load("projects?" + urllib.parse.urlencode({"ids": json.dumps(needs)}))] if needs else []
        print(slug, v["version_number"] if v else "НЕТ ДЛЯ " + GAME, (v or {}).get("date_published", "")[:10], p["license"]["id"],
              f"клиент {p['client_side']}, сервер {p['server_side']}", ",".join(names), sep="\t")


def get(slugs):
    OUT.mkdir(parents=True, exist_ok=True)
    kinds = listed()
    for slug in slugs:
        v = latest(slug, kinds.get(slug, "mod"))
        if not v:
            sys.exit(f"{slug}: нет версии для {GAME}")
        f = next((x for x in v["files"] if x["primary"]), v["files"][0])
        name = pathlib.PurePosixPath(f["filename"]).name
        ask = urllib.request.Request(f["url"], headers={"User-Agent": "packmods/1.0"})
        with urllib.request.urlopen(ask, timeout=120) as answer:
            data = answer.read()
        if hashlib.sha512(data).hexdigest() != f["hashes"]["sha512"]:
            sys.exit(f"{slug}: файл повреждён")
        (OUT / name).write_bytes(data)
        print(slug, v["version_number"], name, len(data) // 1024, "КБ")


if __name__ == "__main__":
    what = sys.argv[1] if len(sys.argv) > 1 else ""
    {"check": check, "get": get}.get(what, lambda _: print(__doc__))(sys.argv[2:])
