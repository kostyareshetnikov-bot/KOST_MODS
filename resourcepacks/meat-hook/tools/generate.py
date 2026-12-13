"""Генератор ресурспака Meat Hook: модели, текстуры, иконка, описания мечей.

Запуск: python3 tools/generate.py  (из папки resourcepacks/meat-hook)
Крюк показывается на любом мече, переименованном на наковальне в «Meat Hook».
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NS = "meathook"
SWORDS = ["wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"]
NAME = "Meat Hook"

random.seed(7)


def path(*parts):
    p = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    return p


def write_json(rel, data):
    with open(path(*rel.split("/")), "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")


# ---------------------------------------------------------------- текстуры

def noisy(base, spread, size=16, highlight=None):
    img = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            d = random.randint(-spread, spread)
            c = [max(0, min(255, v + d)) for v in base]
            if highlight and y < 3:
                c = [min(255, v + highlight) for v in c]
            img.putpixel((x, y), (*c, 255))
    return img


def tex_iron():
    return noisy((128, 132, 138), 9, highlight=18)


def tex_iron_dark():
    return noisy((70, 73, 78), 7)


def tex_chain():
    img = noisy((96, 99, 104), 8)
    for y in range(16):
        for x in range(16):
            if (x + y) % 5 == 0:
                img.putpixel((x, y), (58, 60, 64, 255))
    return img


def tex_wood():
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            stripe = 10 if (x % 4 == 0) else 0
            d = random.randint(-6, 6)
            img.putpixel((x, y), (104 - stripe + d, 72 - stripe + d, 42 - stripe // 2 + d, 255))
    return img


def tex_leather():
    img = noisy((62, 38, 24), 6)
    for x in range(16):
        img.putpixel((x, 0), (40, 24, 15, 255))
        img.putpixel((x, 15), (40, 24, 15, 255))
    return img


def tex_stained():
    img = tex_iron()
    for _ in range(46):
        x, y = random.randint(0, 15), random.randint(0, 15)
        img.putpixel((x, y), (110 + random.randint(-12, 12), 22, 22, 255))
    return img


TEXTURES = {
    "iron": tex_iron,
    "iron_dark": tex_iron_dark,
    "chain": tex_chain,
    "wood": tex_wood,
    "leather": tex_leather,
    "stained": tex_stained,
}

# ---------------------------------------------------------------- модель

ELEMENTS = []
SEGMENTS = []  # для превью: (cx, cy, alpha, length, width, z0, z1, tex)


def seg(x, y, alpha, length, width, z0, z1, tex, overlap=0.35):
    """Брусок от точки (x, y) в направлении alpha (градусы от +x, против часовой). Возвращает конец."""
    a = math.radians(alpha)
    dx, dy = math.cos(a), math.sin(a)
    full = length + overlap
    cx = x + dx * (length / 2)
    cy = y + dy * (length / 2)

    norm = ((alpha + 90) % 180) - 90  # (-90, 90]
    if norm == -90:
        norm = 90
    if abs(norm) <= 45:
        frm = [cx - full / 2, cy - width / 2, z0]
        to = [cx + full / 2, cy + width / 2, z1]
        angle = norm
    else:
        frm = [cx - width / 2, cy - full / 2, z0]
        to = [cx + width / 2, cy + full / 2, z1]
        angle = norm - 90 if norm > 0 else norm + 90
    assert angle in (-45, -22.5, 0, 22.5, 45), (alpha, angle)

    sx, sy, sz = to[0] - frm[0], to[1] - frm[1], to[2] - frm[2]

    def uv(a_, b_):
        return [0, 0, round(min(a_, 16), 3), round(min(b_, 16), 3)]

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
    if angle != 0:
        el["rotation"] = {"angle": angle, "axis": "z", "origin": [round(cx, 4), round(cy, 4), round((z0 + z1) / 2, 4)]}
    ELEMENTS.append(el)
    SEGMENTS.append((cx, cy, alpha, full, width, z0, z1, tex))
    return x + dx * length, y + dy * length


def build_model():
    axis = 45
    d = math.radians(axis)
    ux, uy = math.cos(d), math.sin(d)
    px, py = 2.5, 2.5  # конец рукояти (как у ванильного меча — снизу слева)

    def at(s):
        return px + ux * s, py + uy * s

    # Навершие и рукоять
    seg(*at(-0.6), axis, 1.6, 2.4, 6.9, 9.1, "iron_dark", overlap=0)
    seg(*at(0.8), axis, 5.2, 1.5, 7.25, 8.75, "wood")
    seg(*at(2.0), axis, 0.6, 1.75, 7.1, 8.9, "leather", overlap=0)
    seg(*at(4.2), axis, 0.6, 1.75, 7.1, 8.9, "leather", overlap=0)
    # Втулка
    seg(*at(6.0), axis, 1.2, 2.8, 6.8, 9.2, "iron_dark", overlap=0)
    # Цепь: звенья по очереди плашмя и ребром
    s = 7.1
    for i in range(4):
        if i % 2 == 0:
            seg(*at(s), axis, 2.0, 1.7, 7.65, 8.35, "chain", overlap=0)
        else:
            seg(*at(s), axis, 2.0, 0.6, 7.0, 9.0, "chain", overlap=0)
        s += 1.55
    # Стержень по рисунку: круто вверх, небольшой излом влево, дальше почти вертикально
    x, y = at(s - 0.1)
    shank = [(67.5, 2.0, 1.9), (112.5, 1.3, 1.9), (90, 3.8, 2.0), (67.5, 1.2, 2.1)]
    for ang, ln, w in shank:
        x, y = seg(x, y, ang, ln, w, 7.1, 8.9, "iron")
    # Чаша наверху: через верх вправо и вниз, остриё смотрит вниз-влево
    bowl = [(45, 1.5, 2.2), (22.5, 1.8, 2.3), (0, 2.3, 2.3), (-22.5, 1.8, 2.3), (-45, 1.6, 2.3),
            (-67.5, 1.4, 2.2), (-90, 1.3, 2.1), (-112.5, 1.2, 1.9)]
    for i, (ang, ln, w) in enumerate(bowl):
        tex = "stained" if i >= 5 else "iron"
        x, y = seg(x, y, ang, ln, w, 7.0, 9.0, tex)
    # Остриё и зазубрина внутрь чаши
    x2, y2 = seg(x, y, -135, 1.6, 1.4, 7.2, 8.8, "stained")
    tip_x, tip_y = seg(x2, y2, -135, 1.5, 0.7, 7.4, 8.6, "stained")
    seg(x2, y2, 112.5, 1.4, 0.8, 7.4, 8.6, "stained", overlap=0.2)
    return tip_x, tip_y


HANDHELD_DISPLAY = {
    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
}

# ---------------------------------------------------------------- иконка 16x16

ICON = [
    "........HHHH....",
    ".......HiiiiH...",
    "......Hid..diH..",
    "......id....di..",
    "......id....di..",
    ".......d...Rri..",
    ".......di.Rrr...",
    "......di..R.....",
    "......di........",
    ".....kk.........",
    ".....kk.........",
    "....wW..........",
    "...lW...........",
    "..wW............",
    ".kl.............",
    "kk..............",
]

ICON_COLORS = {
    "H": (198, 202, 208, 255),
    "i": (140, 144, 151, 255),
    "d": (88, 91, 97, 255),
    "k": (56, 58, 64, 255),
    "w": (114, 80, 47, 255),
    "W": (76, 52, 31, 255),
    "l": (56, 34, 21, 255),
    "r": (112, 24, 24, 255),
    "R": (156, 38, 38, 255),
}


def icon():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(ICON):
        assert len(row) == 16, (y, row)
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), ICON_COLORS[ch])
    outline = (22, 22, 26, 255)
    out = img.copy()
    for y in range(16):
        for x in range(16):
            if img.getpixel((x, y))[3] == 0:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < 16 and 0 <= ny < 16 and img.getpixel((nx, ny))[3] > 0:
                        out.putpixel((x, y), outline)
                        break
    return out


# ---------------------------------------------------------------- сборка

def main():
    for name, fn in TEXTURES.items():
        fn().save(path("assets", NS, "textures", "item", "meat_hook", name + ".png"))
    ic = icon()
    ic.save(path("assets", NS, "textures", "item", "meat_hook_icon.png"))
    ic.resize((128, 128), Image.NEAREST).save(path("pack.png"))

    build_model()
    textures = {k: f"{NS}:item/meat_hook/{k}" for k in TEXTURES}
    textures["particle"] = f"{NS}:item/meat_hook/iron"
    write_json(f"assets/{NS}/models/item/meat_hook.json", {
        "textures": textures,
        "elements": ELEMENTS,
        "display": HANDHELD_DISPLAY,
    })
    write_json(f"assets/{NS}/models/item/meat_hook_icon.json", {
        "parent": "minecraft:item/handheld",
        "textures": {"layer0": f"{NS}:item/meat_hook_icon"},
    })

    hook = {
        "type": "minecraft:select",
        "property": "minecraft:display_context",
        "cases": [{"when": ["gui", "ground", "fixed"], "model": {"type": "minecraft:model", "model": f"{NS}:item/meat_hook_icon"}}],
        "fallback": {"type": "minecraft:model", "model": f"{NS}:item/meat_hook"},
    }
    for sword in SWORDS:
        write_json(f"assets/minecraft/items/{sword}_sword.json", {
            "model": {
                "type": "minecraft:select",
                "property": "minecraft:component",
                "component": "minecraft:custom_name",
                "cases": [{"when": NAME, "model": hook}],
                "fallback": {"type": "minecraft:model", "model": f"minecraft:item/{sword}_sword"},
            }
        })

    write_json("pack.mcmeta", {
        "pack": {
            "description": "Meat Hook: переименуй меч в «Meat Hook» (MineDoT)",
            "min_format": 97,
            "max_format": 97,
        }
    })
    print("elements:", len(ELEMENTS))


if __name__ == "__main__":
    main()
