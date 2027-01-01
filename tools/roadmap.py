#!/usr/bin/env python3
"""Схема карта/roadmap.canvas из ROADMAP.md: столбец на версию, карточка на пункт"""
import json, math, pathlib, re
ROOT = pathlib.Path(__file__).resolve().parent.parent
WIDE, GAP, COLORS = 420, 60, ["4", "5", "6", "1", "3"]
nodes, edges, before = [], [], None
text = (ROOT / "ROADMAP.md").read_text()
nodes.append({"id": "head", "type": "text", "x": 0, "y": -220, "width": 900, "height": 150,
              "text": "# Roadmap Slaviki Horror\nЧто есть сейчас: [[моды.canvas]] и [[сюжет.canvas]]. Порядок работ: слева направо."})
for column, part in enumerate(re.split(r"^## ", text, flags=re.M)[1:]):
    title, _, body = part.partition("\n")
    x, y = column * (WIDE + 60 + GAP), 30
    cards = re.findall(r"^- \*\*(.+?)\.\*\* (.+)$", body, flags=re.M)
    for row, (name, about) in enumerate(cards):
        high = 70 + 26 * math.ceil(len(about) / 46)
        nodes.append({"id": f"c{column}_{row}", "type": "text", "x": x + 30, "y": y, "width": WIDE, "height": high, "text": f"**{name}**\n{about}", "color": COLORS[column % 5]})
        y += high + 20
    nodes.insert(1, {"id": f"g{column}", "type": "group", "x": x, "y": 0, "width": WIDE + 60, "height": y + 10, "label": title.strip(), "color": COLORS[column % 5]})
    if before is not None and "всегда" not in title:
        edges.append({"id": f"e{column}", "fromNode": before, "fromSide": "right", "toNode": f"g{column}", "toSide": "left"})
    before = f"g{column}"
(ROOT / "карта/roadmap.canvas").write_text(json.dumps({"nodes": nodes, "edges": edges}, ensure_ascii=False, indent="\t") + "\n")
print(f"карточек {len(nodes)}, стрелок {len(edges)}")
