import json, base64, uuid, os, sys
A = sys.argv[1]; out = sys.argv[2]
os.makedirs(out, exist_ok=True)
for fr in ["idle_a","idle_b","panic","carry","dead"]:
    m = json.load(open(f"{A}/models/item/cat_{fr}.json"))
    tex_keys = [k for k in m["textures"] if k != "particle"]
    used = []
    for e in m["elements"]:
        k = e["faces"]["north"]["texture"][1:]
        if k not in used: used.append(k)
    idx = {k: i for i, k in enumerate(used)}
    textures = []
    for k in used:
        path = m["textures"][k].split(":")[1]
        png = f"{A}/textures/{path}.png"
        b64 = base64.b64encode(open(png, "rb").read()).decode()
        textures.append({"name": k + ".png", "id": str(idx[k]), "uuid": str(uuid.uuid4()),
                         "path": "", "relative_path": f"../textures/{path}.png",
                         "folder": os.path.dirname(path), "namespace": "minedot_courier",
                         "width": 16, "height": 16, "uv_width": 16, "uv_height": 16,
                         "particle": k == "fur", "render_mode": "default", "render_sides": "auto",
                         "mode": "bitmap", "saved": True, "visible": True, "internal": True,
                         "source": "data:image/png;base64," + b64})
    elements, count = [], {}
    for e in m["elements"]:
        k = e["faces"]["north"]["texture"][1:]
        count[k] = count.get(k, 0) + 1
        el = {"name": f"{k}_{count[k]}", "type": "cube", "uuid": str(uuid.uuid4()),
              "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
              "allow_mirror_modeling": True, "autouv": 0, "color": 0,
              "from": e["from"], "to": e["to"], "origin": [8, 8, 8], "rotation": [0, 0, 0],
              "faces": {f: {"uv": v["uv"], "texture": idx[k]} for f, v in e["faces"].items()}}
        if "rotation" in e:
            r = e["rotation"]; el["origin"] = r["origin"]
            el["rotation"] = [r["angle"] if r["axis"] == a else 0 for a in "xyz"]
        elements.append(el)
    bb = {"meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
          "name": f"cat_{fr}", "model_identifier": "", "parent": "",
          "ambientocclusion": True, "front_gui_light": False, "visible_box": [1, 1, 0],
          "resolution": {"width": 16, "height": 16},
          "elements": elements, "outliner": [el["uuid"] for el in elements],
          "textures": textures, "display": m.get("display", {})}
    json.dump(bb, open(f"{out}/cat_{fr}.bbmodel", "w"), indent=1)
    print(fr, len(elements), "кубов,", len(textures), "текстур")
