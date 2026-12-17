"""Verify live window semantics without allowing translated labels in an inactive view."""
import re
import sys
import xml.etree.ElementTree as ET

mode, path, *args = sys.argv[1:]
root = ET.parse(path).getroot()
parents = {child: parent for parent in root.iter() for child in list(parent)}
GERMAN = ("Medien", "Dateien", "Links", "Sprachnachrichten", "Musik")
RUSSIAN = ("Медиа", "Файлы", "Ссылки", "Голосовые", "Музыка")
PACKAGE = "com.beykus.beygram.dev"

def labels(node):
    return node.get("text", ""), node.get("content-desc", "")

def bbox(node):
    bounds = tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))
    if len(bounds) != 4:
        return None
    l, t, r, b = bounds
    return bounds if 0 <= l < r <= 640 and 0 <= t < b <= 1136 else None

def matching(name):
    for node in root.iter("node"):
        if node.get("package") != PACKAGE or name not in labels(node) or bbox(node) is None:
            continue
        row = node
        while row is not None and row.get("clickable") != "true":
            row = parents.get(row)
        if row is not None and row.get("enabled") == "true" and bbox(row):
            yield bbox(row)

def point(name):
    rows = set(matching(name))
    assert len(rows) == 1, (name, rows)
    l, t, r, b = rows.pop()
    return ((l + r) // 2, (t + b) // 2)

if mode == "point":
    print(*point(args[0]))
elif mode == "menu":
    assert not any(name in labels(n) for n in root.iter("node") for name in RUSSIAN), "mixed Russian popup"
    found = {name: point(name) for name in GERMAN}
    assert len(set(found.values())) == 5, found
    for name, (x, y) in found.items():
        print(f"{name}\t{x}\t{y}")
elif mode == "selected":
    point("Medien")
    assert not any(name in labels(n) for n in root.iter("node") for name in GERMAN[1:]), "popup remains expanded"
else:
    raise SystemExit("unrecognized mode")
