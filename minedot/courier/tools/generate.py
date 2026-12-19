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
    # кот-курьер
    "fur": lambda: flat((224, 142, 64), 5),
    "fur_dark": lambda: flat((196, 112, 44), 5),
    "belly": lambda: flat((248, 226, 190), 3),
    "ear_in": lambda: flat((240, 164, 170), 3),
    "nose": lambda: flat((226, 110, 128), 3),
    "shine": lambda: flat((255, 255, 255), 0),
    "wing": lambda: flat((246, 248, 252), 3),
    "wing_shade": lambda: flat((206, 214, 232), 3),
    "bag": lambda: flat((70, 104, 150), 5),
    "bag_dark": lambda: flat((46, 70, 108), 4),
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


def cat(frame):
    """Круглый кот с почтовой сумкой. Лицо на юг (+Z), сумка на спине (-Z).
    Кадры ground_*: наземный режим — лапки, крылья сложены, кот скачет вприпрыжку."""
    ground = frame.startswith("ground")
    pose = frame
    if ground:
        frame = "idle_a"
    E = []
    # круглое тело: центральный брусок и «скругления» по сторонам
    E.append(box([4.5, 5.0, 5.0], [11.5, 11.5, 11.0], "fur"))
    E.append(box([5.0, 11.5, 5.5], [11.0, 12.25, 10.5], "fur"))
    E.append(box([5.0, 4.25, 5.5], [11.0, 5.0, 10.5], "fur"))
    E.append(box([4.0, 6.0, 5.5], [4.5, 10.5, 10.5], "fur"))
    E.append(box([11.5, 6.0, 5.5], [12.0, 10.5, 10.5], "fur"))
    E.append(box([5.0, 5.5, 11.0], [11.0, 11.0, 11.5], "fur"))
    E.append(box([5.0, 5.5, 4.5], [11.0, 11.0, 5.0], "fur"))
    # тёмная «шапочка» на макушке и светлая мордочка
    E.append(box([6.0, 12.25, 6.5], [10.0, 12.5, 9.5], "fur_dark"))
    z = 11.5
    E.append(box([5.75, 5.5, z], [10.25, 8.75, z + 0.1], "belly"))
    # уши: прижаты при панике и «смерти»
    flat_ears = frame in ("panic", "dead")
    for x0, sign in ((5.0, 1), (9.0, -1)):
        if flat_ears:
            rot = {"angle": 45 * -sign, "axis": "z", "origin": [x0 + 1.0, 12.0, 8.0]}
        else:
            rot = {"angle": 22.5 * -sign, "axis": "z", "origin": [x0 + 1.0, 12.0, 8.0]}
        E.append(box([x0, 11.5, 7.0], [x0 + 2.0, 14.0, 9.0], "fur", rot))
        E.append(box([x0 + 0.5, 11.75, 9.0], [x0 + 1.5, 13.5, 9.1], "ear_in", rot))
    # глаза
    if frame == "dead":
        for cx in (6.75, 9.25):
            E.append(box([cx - 0.9, 9.0, z], [cx + 0.9, 9.4, z + 0.2], "eye", {"angle": 45, "axis": "z", "origin": [cx, 9.2, z]}))
            E.append(box([cx - 0.9, 9.0, z], [cx + 0.9, 9.4, z + 0.2], "eye", {"angle": -45, "axis": "z", "origin": [cx, 9.2, z]}))
    elif frame == "panic":
        for x0 in (5.75, 8.75):
            E.append(box([x0, 8.5, z], [x0 + 1.5, 10.5, z + 0.2], "eye"))
            E.append(box([x0 + 0.25, 9.75, z + 0.2], [x0 + 0.75, 10.25, z + 0.25], "shine"))
    else:
        for x0 in (6.0, 9.0):
            E.append(box([x0, 8.75, z], [x0 + 1.0, 10.25, z + 0.2], "eye"))
            E.append(box([x0 + 0.1, 9.75, z + 0.2], [x0 + 0.5, 10.15, z + 0.25], "shine"))
    # нос и рот
    E.append(box([7.5, 8.0, z + 0.1], [8.5, 8.5, z + 0.25], "nose"))
    if frame == "panic":
        E.append(box([7.4, 6.4, z + 0.1], [8.6, 7.6, z + 0.25], "eye"))
    elif frame != "dead":
        E.append(box([7.0, 7.4, z + 0.1], [7.75, 7.7, z + 0.2], "fur_dark"))
        E.append(box([8.25, 7.4, z + 0.1], [9.0, 7.7, z + 0.2], "fur_dark"))
    # усы
    for y in (7.6, 8.2):
        E.append(box([3.0, y, 10.8], [5.0, y + 0.15, 10.95], "belly"))
        E.append(box([11.0, y, 10.8], [13.0, y + 0.15, 10.95], "belly"))
    # крылышки по бокам: машут между кадрами
    if ground:
        # крылья сложены вдоль боков
        E.append(box([3.5, 8.0, 5.75], [4.0, 10.0, 9.25], "wing"))
        E.append(box([12.0, 8.0, 5.75], [12.5, 10.0, 9.25], "wing"))
        E.append(box([3.5, 7.5, 6.25], [4.0, 8.0, 8.75], "wing_shade"))
        E.append(box([12.0, 7.5, 6.25], [12.5, 8.0, 8.75], "wing_shade"))
    else:
        wing_angle = {"idle_a": 22.5, "idle_b": -22.5, "panic": 45, "carry": 22.5, "dead": -45}[frame]
        E.append(box([1.0, 8.5, 6.0], [4.0, 10.0, 9.0], "wing", {"angle": wing_angle, "axis": "z", "origin": [4.0, 9.25, 7.5]}))
        E.append(box([1.5, 7.75, 6.25], [4.0, 8.5, 8.5], "wing_shade", {"angle": wing_angle, "axis": "z", "origin": [4.0, 9.25, 7.5]}))
        E.append(box([12.0, 8.5, 6.0], [15.0, 10.0, 9.0], "wing", {"angle": -wing_angle, "axis": "z", "origin": [12.0, 9.25, 7.5]}))
        E.append(box([12.0, 7.75, 6.25], [14.5, 8.5, 8.5], "wing_shade", {"angle": -wing_angle, "axis": "z", "origin": [12.0, 9.25, 7.5]}))
    if ground:
        # лапки: в прыжке передние вытянуты вперёд, задние назад
        jump = pose == "ground_jump"
        for x0 in (5.5, 9.0):
            for z0, sign in ((9.0, -1), (5.5, 1)):
                rot = {"angle": 45 * sign, "axis": "x", "origin": [x0 + 0.75, 4.75, z0 + 0.75]} if jump else None
                E.append(box([x0, 3.0, z0], [x0 + 1.5, 4.75, z0 + 1.5], "fur", rot))
                E.append(box([x0, 3.0, z0 + 1.5 - 0.1 if z0 > 8 else z0], [x0 + 1.5, 3.6, z0 + 1.5 if z0 > 8 else z0 + 0.1], "belly", rot))
    # хвост сзади снизу, загнут вверх
    tail = {"idle_a": 22.5, "idle_b": -22.5, "panic": 0, "carry": 22.5, "dead": 0}[frame]
    if ground:
        tail = {"ground_a": 22.5, "ground_b": -22.5, "ground_jump": 0}[pose]
    E.append(box([7.25, 5.0, 2.0], [8.75, 6.5, 4.5], "fur", {"angle": tail, "axis": "z", "origin": [8.0, 5.75, 4.5]}))
    E.append(box([7.25, 6.5, 1.75], [8.75, 8.5, 3.25], "fur_dark", {"angle": tail, "axis": "z", "origin": [8.0, 5.75, 4.5]}))
    # почтовая сумка на спине и ремень через плечо
    E.append(box([5.5, 6.5, 3.5], [10.5, 10.5, 4.5], "bag"))
    E.append(box([5.5, 9.0, 3.25], [10.5, 10.75, 3.5], "bag_dark"))
    E.append(box([7.5, 8.5, 3.1], [8.5, 9.25, 3.25], "buckle"))
    E.append(box([9.25, 11.5, 4.25], [10.0, 12.3, 10.75], "bag_dark"))
    # посылка над головой в лапках
    if frame == "carry":
        E.append(box([5.5, 14.0, 6.0], [10.5, 17.0, 10.0], "parcel"))
        E.append(box([7.6, 14.0, 5.9], [8.4, 17.1, 10.1], "string"))
        E.append(box([5.4, 15.1, 7.6], [10.6, 15.9, 8.4], "string"))
        E.append(box([5.0, 12.25, 9.5], [6.0, 14.25, 10.5], "fur"))
        E.append(box([10.0, 12.25, 9.5], [11.0, 14.25, 10.5], "fur"))
    return E


SKINS = {"courier": ghost, "cat": cat}
FRAMES = ["idle_a", "idle_b", "panic", "carry", "dead"]
# дополнительные кадры наземного режима: у призрака их нет, он просто парит низко
EXTRA_FRAMES = {"cat": ["ground_a", "ground_b", "ground_jump"]}


def main():
    for name, fn in TEXTURES.items():
        fn().save(out("textures", "item", "courier", name + ".png"))
    textures = {k: f"{NS}:item/courier/{k}" for k in TEXTURES}
    textures["particle"] = f"{NS}:item/courier/ghost"
    for prefix, build in SKINS.items():
        tex = dict(textures)
        if prefix == "cat":
            tex["particle"] = f"{NS}:item/courier/fur"
        for frame in FRAMES + EXTRA_FRAMES.get(prefix, []):
            write_json(f"models/item/{prefix}_{frame}.json", {
                "textures": tex,
                "elements": build(frame),
            })
            write_json(f"items/{prefix}_{frame}.json", {
                "model": {"type": "minecraft:model", "model": f"{NS}:item/{prefix}_{frame}"}
            })
    print("frames:", ", ".join(FRAMES))


if __name__ == "__main__":
    main()
