import json, math, sys
out = sys.argv[1]
moves = []
def k(t, easing="EASEINOUTQUAD", **parts):
    m = {"tick": t, "easing": easing, "turn": 0}
    m.update(parts)
    moves.append(m)

# 0-6: замах, сгорбился над «механизмом»
k(0, head={"pitch":0}, torso={"pitch":0,"yaw":0}, rightArm={"pitch":0,"roll":0,"bend":0}, leftArm={"pitch":0,"roll":0,"bend":0})
k(6, "EASEOUTBACK", head={"pitch":25}, torso={"pitch":12,"bend":10},
  rightArm={"pitch":-95,"roll":-8,"bend":50}, leftArm={"pitch":-95,"roll":8,"bend":50})

# три серии, каждая быстрее (как 3 уровня Rearm)
t = 6
for period, dur, amp, sway in [(4, 14, 30, 5), (3, 12, 35, 8), (2, 10, 40, 11)]:
    end = t + dur
    i = 0
    while t + period <= end:
        t += period
        up = i % 2 == 0
        k(t, "EASEINOUTSINE",
          head={"pitch":25, "yaw": (4 if up else -4)},
          torso={"pitch":12, "yaw": (sway if up else -sway), "bend":10},
          rightArm={"pitch": -95 - (amp if up else -amp/2), "roll": -8, "bend": 30 if up else 70},
          leftArm={"pitch": -95 - (-amp/2 if up else amp), "roll": 8, "bend": 70 if up else 30})
        i += 1
    # короткая пауза между сериями
    t += 2
    k(t, "EASEOUTQUAD", head={"pitch":30,"yaw":0}, torso={"pitch":16,"yaw":0,"bend":14},
      rightArm={"pitch":-80,"roll":-15,"bend":80}, leftArm={"pitch":-80,"roll":15,"bend":80})

# сжался перед «дзынь»
t += 3
k(t, "EASEINQUAD", head={"pitch":35}, torso={"pitch":22,"bend":18},
  rightArm={"pitch":-40,"roll":-20,"bend":90}, leftArm={"pitch":-40,"roll":20,"bend":90})
# дзынь: руки вверх, всё перезаряжено
t += 4
k(t, "EASEOUTBACK", head={"pitch":-20,"yaw":0}, torso={"pitch":-6,"yaw":0,"bend":-4},
  rightArm={"pitch":-170,"roll":25,"bend":0}, leftArm={"pitch":-170,"roll":-25,"bend":0})
t += 12
k(t, "EASEINOUTQUAD", head={"pitch":-15}, torso={"pitch":-4,"bend":-2},
  rightArm={"pitch":-160,"roll":20,"bend":10}, leftArm={"pitch":-160,"roll":-20,"bend":10})

emote = {
  "name": "Rearm",
  "author": "KOST",
  "description": "Перезарядка всего, как у механика из Dota 2",
  "emote": {"beginTick": 0, "endTick": t, "stopTick": t + 8, "isLoop": "false",
            "returnTick": 0, "degrees": True, "moves": moves}
}
json.dump(emote, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("ticks", t, "moves", len(moves))
