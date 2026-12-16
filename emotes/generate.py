"""Генератор эмоций Emotecraft (формат version 3: torso = корпус, body = всё тело).
Углы в градусах. Руки: pitch<0 вперёд/вверх, roll>0 у правой руки и roll<0 у левой = в сторону.
body.y в блоках, вращение body вокруг пояса."""
import json, os
HERE = os.path.dirname(os.path.abspath(__file__))

def emote(name, desc, end, stop, moves):
    return {"version": 3, "name": name, "author": "KOST", "description": desc,
            "emote": {"beginTick": 0, "endTick": end, "stopTick": stop, "isLoop": "false",
                      "returnTick": 0, "degrees": True, "moves": moves}}

def mv(moves, t, easing="INOUTQUAD", turn=0, **parts):
    m = {"tick": t, "easing": easing, "turn": turn}
    m.update(parts)
    moves.append(m)

def arms(rp, rr, lp, lr, rb=0, lb=0):
    return {"rightArm": {"pitch": rp, "roll": rr, "yaw": 0, "bend": rb},
            "leftArm": {"pitch": lp, "roll": lr, "yaw": 0, "bend": lb}}

# ---------- Rearm: рука по большой дуге через голову и поперёк корпуса, корпус скручивается ----------
r = []
zero = dict(head={"pitch": 0, "yaw": 0}, torso={"bend": 0}, body={"yaw": 0, "y": 0}, **arms(0, 0, 0, 0))
mv(r, 0, **zero)
mv(r, 4, "OUTQUAD", head={"pitch": 10, "yaw": 0}, torso={"bend": 10}, body={"yaw": 0, "y": -0.05}, **arms(-20, 35, -20, -35))
mv(r, 8, "OUTCUBIC", head={"pitch": -25, "yaw": -5}, torso={"bend": -6}, body={"yaw": -12, "y": 0}, **arms(-175, 20, -10, -70, 15))
mv(r, 12, "INOUTSINE", head={"pitch": -12, "yaw": 0}, torso={"bend": 0}, body={"yaw": 0, "y": 0}, **arms(-160, -35, -10, -70, 10))
mv(r, 16, "INOUTSINE", head={"pitch": 10, "yaw": 12}, torso={"bend": 12}, body={"yaw": 25, "y": -0.05}, **arms(-95, -45, 10, -60, 25))
mv(r, 20, "OUTQUAD", head={"pitch": 12, "yaw": 15}, torso={"bend": 15}, body={"yaw": 35, "y": -0.08}, **arms(-40, -30, 10, -55, 30))
mv(r, 25, "OUTBACK", head={"pitch": 0, "yaw": 0}, torso={"bend": 0}, body={"yaw": 0, "y": 0}, **arms(-10, 75, -10, -75))
mv(r, 30, "INOUTQUAD", head={"pitch": 0, "yaw": 0}, torso={"bend": 0}, body={"yaw": 0, "y": 0}, **arms(-5, 45, -5, -45))
rearm = emote("Rearm", "Перезарядка механика из Dota 2: рука по дуге через голову и поперёк корпуса", 30, 38, r)

# ---------- Насмешка: присел, прыжок с сальто, приземление «та-да» ----------
t = []
legs0 = {"rightLeg": {"pitch": 0}, "leftLeg": {"pitch": 0}}
mv(t, 0, head={"pitch": 0}, torso={"bend": 0}, body={"y": 0, "pitch": 0}, **arms(0, 0, 0, 0), **legs0)
mv(t, 5, "OUTQUAD", head={"pitch": 5}, torso={"bend": 20}, body={"y": -0.25, "pitch": 0},
   **arms(40, 25, 40, -25), rightLeg={"pitch": -15}, leftLeg={"pitch": -15})
mv(t, 9, "OUTQUAD", head={"pitch": -15}, torso={"bend": -5}, body={"y": 1.1, "pitch": -80},
   **arms(-170, 15, -170, -15), **legs0)
mv(t, 14, "LINEAR", head={"pitch": 0}, torso={"bend": 10}, body={"y": 1.8, "pitch": -190},
   **arms(-20, 90, -20, -90), rightLeg={"pitch": -60}, leftLeg={"pitch": -60})
mv(t, 19, "INQUAD", head={"pitch": 0}, torso={"bend": 5}, body={"y": 1.3, "pitch": -290},
   **arms(-20, 90, -20, -90), rightLeg={"pitch": -30}, leftLeg={"pitch": -30})
# приземление: -360 и сразу 0 в тот же тик (turn), чтобы тело не крутилось назад
mv(t, 23, "OUTQUAD", turn=-1, head={"pitch": 10}, torso={"bend": 18}, body={"y": -0.2, "pitch": 0},
   **arms(-120, 50, -120, -50), rightLeg={"pitch": -10}, leftLeg={"pitch": -10})
mv(t, 29, "OUTBACK", head={"pitch": -15}, torso={"bend": -6}, body={"y": 0, "pitch": 0},
   **arms(-155, 40, -155, -40), **legs0)
mv(t, 42, "INOUTQUAD", head={"pitch": -10}, torso={"bend": -3}, body={"y": 0, "pitch": 0},
   **arms(-145, 35, -145, -35), **legs0)
taunt = emote("Насмешка механика", "Насмешка механика из Dota 2: прыжок с сальто и «та-да» при приземлении", 42, 50, t)

for folder, fname, data in [("rearm", "Rearm.json", rearm), ("taunt", "Tinker_Taunt.json", taunt)]:
    with open(os.path.join(HERE, folder, fname), "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
    print(fname, len(data["emote"]["moves"]), "кадров")
