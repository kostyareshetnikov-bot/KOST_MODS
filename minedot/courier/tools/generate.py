"""Генератор модели курьера MineDoT: маленький призрак с рюкзаком.

Запуск: python3 tools/generate.py  (из папки minedot/courier)
Пишет модели, текстуры и описания предметов в src/main/resources/assets/minedot_courier.
Модель смотрит лицом на юг (+Z), рюкзак на спине (-Z). Центр модели (8, 8, 8) — точка сущности.
Высота призрака ~9 единиц (чуть больше полублока).
"""
import json
import os
import random

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(os.path.dirname(HERE), "src", "main", "resources", "assets", "minedot_courier")
NS = "minedot_courier"
random.seed(11)


def out(*parts):
    p = os.path.join(ASSETS, *parts)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    return p


def write_json(rel, data):
    with open(out(*rel.split("/")), "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")


# ---------------------------------------------------------------- текстуры

def flat(rgb, spread=4, size=16):
    img = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            d = random.randint(-spread, spread)
            img.putpixel((x, y), tuple(max(0, min(255, c + d)) for c in rgb) + (255,))
    return img


def tex_ghost():
    img = flat((226, 236, 250), 3)
    for x in range(16):
        img.putpixel((x, 15), (198, 212, 236, 255))
    return img


TEXTURES = {
    "ghost": tex_ghost,
    "ghost_shade": lambda: flat((196, 210, 236), 3),
    "eye": lambda: flat((30, 30, 44), 2),
    "cheek": lambda: flat((246, 170, 186), 3),
    "pack": lambda: flat((150, 96, 52), 6),
    "pack_dark": lambda: flat((98, 60, 32), 5),
    "buckle": lambda: flat((228, 186, 70), 6),
    "parcel": lambda: flat((190, 150, 98), 6),
    "string": lambda: flat((236, 226, 200), 3),
}

# ---------------------------------------------------------------- модель


def box(frm, to, tex, rot=None):
    sx, sy, sz = (to[0] - frm[0]), (to[1] - frm[1]), (to[2] - frm[2])

    def uv(a, b):
        return [0, 0, round(min(a, 16), 3), round(min(b, 16), 3)]

    t = "#" + tex
    el = {
        "from": [round(v, 4) for v in frm],
        "to": [round(v, 4) for v in to],
        "faces": {
            "north": {"uv": uv(sx, sy), "texture": t},
            "south": {"uv": uv(sx, sy), "texture": t},
            "east": {"uv": uv(sz, sy), "texture": t},
            "west": {"uv": uv(sz, sy), "texture": t},
            "up": {"uv": uv(sx, sz), "texture": t},
            "down": {"uv": uv(sx, sz), "texture": t},
        },
    }
    if rot:
        el["rotation"] = rot
    return el


def ghost(frame):
    """frame: idle_a, idle_b, panic, carry, dead"""
    E = []
    # тело: «капля» из нескольких брусков
    E.append(box([4.5, 5.5, 5], [11.5, 11.5, 11], "ghost"))
    E.append(box([5, 11.5, 5.5], [11, 12.75, 10.5], "ghost"))
    E.append(box([6, 12.75, 6.5], [10, 13.5, 9.5], "ghost"))
    E.append(box([4, 6.5, 5.5], [4.5, 10.5, 10.5], "ghost"))
    E.append(box([11.5, 6.5, 5.5], [12, 10.5, 10.5], "ghost"))
    # «юбка»-хвостик из трёх зубчиков, качается
    shift = {"idle_a": -0.5, "idle_b": 0.5, "panic": 0.0, "carry": -0.5, "dead": 0.0}[frame]
    for i, x0 in enumerate((4.75, 7.0, 9.25)):
        drop = 1.5 if i == 1 else 1.0
        E.append(box([x0 + shift, 5.5 - drop, 5.5], [x0 + 2.0 + shift, 5.5, 10.5], "ghost_shade"))
    # лицо на юге (+Z)
    z = 11.0
    if frame == "dead":
        # глаза крестиками
        for cx in (6.5, 9.5):
            E.append(box([cx - 0.9, 9.0, z], [cx + 0.9, 9.4, z + 0.2], "eye", {"angle": 45, "axis": "z", "origin": [cx, 9.2, z]}))
            E.append(box([cx - 0.9, 9.0, z], [cx + 0.9, 9.4, z + 0.2], "eye", {"angle": -45, "axis": "z", "origin": [cx, 9.2, z]}))
    elif frame == "panic":
        E.append(box([5.6, 8.3, z], [7.4, 10.3, z + 0.2], "eye"))
        E.append(box([8.6, 8.3, z], [10.4, 10.3, z + 0.2], "eye"))
        E.append(box([7.3, 6.6, z], [8.7, 7.8, z + 0.2], "eye"))  # рот «о»
    else:
        E.append(box([6.0, 8.5, z], [7.0, 10.0, z + 0.2], "eye"))
        E.append(box([9.0, 8.5, z], [10.0, 10.0, z + 0.2], "eye"))
        E.append(box([7.5, 7.4, z], [8.5, 7.9, z + 0.2], "eye"))  # маленький рот
    if frame != "dead":
        E.append(box([5.0, 7.6, z], [5.9, 8.2, z + 0.15], "cheek"))
        E.append(box([10.1, 7.6, z], [11.0, 8.2, z + 0.15], "cheek"))
    # ручки
    if frame in ("panic", "carry"):
        E.append(box([3.0, 9.5, 7.5], [4.0, 12.0, 8.5], "ghost"))
        E.append(box([12.0, 9.5, 7.5], [13.0, 12.0, 8.5], "ghost"))
    else:
        E.append(box([3.2, 7.0, 7.5], [4.0, 9.0, 8.5], "ghost", {"angle": 22.5, "axis": "z", "origin": [3.6, 9.0, 8]}))
        E.append(box([12.0, 7.0, 7.5], [12.8, 9.0, 8.5], "ghost", {"angle": -22.5, "axis": "z", "origin": [12.4, 9.0, 8]}))
    # рюкзак на спине (-Z)
    E.append(box([5.5, 6.0, 3.0], [10.5, 11.0, 5.0], "pack"))
    E.append(box([5.5, 9.5, 2.7], [10.5, 11.2, 3.2], "pack_dark"))       # клапан
    E.append(box([7.5, 9.0, 2.6], [8.5, 9.7, 2.8], "buckle"))            # пряжка
    E.append(box([6.0, 6.5, 2.6], [10.0, 8.0, 3.0], "pack_dark"))        # карман
    for x0 in (6.0, 9.25):                                               # лямки через плечи
        E.append(box([x0, 11.0, 4.6], [x0 + 0.75, 11.8, 10.6], "pack_dark"))
    # посылка над головой
    if frame == "carry":
        E.append(box([5.5, 13.5, 6.0], [10.5, 16.5, 10.0], "parcel"))
        E.append(box([7.6, 13.5, 5.9], [8.4, 16.6, 10.1], "string"))
        E.append(box([5.4, 14.6, 7.6], [10.6, 15.4, 8.4], "string"))
    return E


FRAMES = ["idle_a", "idle_b", "panic", "carry", "dead"]


def main():
    for name, fn in TEXTURES.items():
        fn().save(out("textures", "item", "courier", name + ".png"))
    textures = {k: f"{NS}:item/courier/{k}" for k in TEXTURES}
    textures["particle"] = f"{NS}:item/courier/ghost"
    for frame in FRAMES:
        write_json(f"models/item/courier_{frame}.json", {
            "textures": textures,
            "elements": ghost(frame),
        })
        write_json(f"items/courier_{frame}.json", {
            "model": {"type": "minecraft:model", "model": f"{NS}:item/courier_{frame}"}
        })
    print("frames:", ", ".join(FRAMES))


if __name__ == "__main__":
    main()
