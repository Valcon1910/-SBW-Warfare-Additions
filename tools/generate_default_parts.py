#!/usr/bin/env python3
"""
Generates the default part definitions for the base Superb Warfare vehicles.

Input: an extracted SBW 0.8.9-final sources/jar directory (NOT committed: SBW is proprietary), e.g.
    python3 tools/generate_default_parts.py /path/to/extracted/superbwarfare-0.8.9-final
Output: core/src/main/resources/data/sbw_warfare_additions/vehicle_parts/superbwarfare/*.json

Geometry comes from SBW's own vehicle JSON (OBB entries tagged WheelLeft/WheelRight/MainEngine/SubEngine/Turret
and weapon ShootPos), so parts line up with SBW's hitboxes. Parts SBW does not tag (rotors, propellers, control
surfaces, fuel tanks, ammo racks, pickup engines) are placed from the model/hitbox dimensions measured in the
analysis. Coordinates use SBW's transform spaces ("Default" hull, "Turret", "Barrel"); sizes are FULL edge
lengths (SBW OBB "Size" values are half-extents, so they are doubled here).
"""
import json
import os
import sys

# Part max health as a fraction of the vehicle's MaxHealth. Kept low: parts are meant to break well before the hull,
# and big hitboxes (a track runs the whole length of the hull) catch most hits from their side
HP = {
    "TRACK": 0.12, "ENGINE": 0.2, "TURRET_RING": 0.2, "MAIN_GUN": 0.12, "WHEEL": 0.08,
    "MAIN_ROTOR": 0.18, "TAIL_ROTOR": 0.1, "PROPELLER": 0.1, "CONTROL_SURFACE": 0.12,
    "FUEL_TANK": 0.12, "AMMO_RACK": 0.15,
    # The body catches every hit that misses the other parts; the vehicle is destroyed when it is
    "BODY": 0.5,
}

# Main-gun weapon (vehicle JSON "Weapons" key) per vehicle; other weapons keep working when it is destroyed
MAIN_WEAPONS = {
    "m_1a_2": ["Cannon"], "t_90a": ["Cannon"], "ztz_99a": ["Cannon"], "yx_100": ["Cannon"],
    "plz_05": ["Main"], "prism_tank": ["Laser"], "bmp_2": ["Cannon"], "bradley": ["Cannon"],
    "lav_150": ["Cannon"], "lav_25": ["Cannon"], "lav_ad": ["Cannon"], "mi_28": ["Cannon"],
    "a_10a": ["Cannon"], "speedboat": ["MachineGun"], "sodayo_pick_up_hmg": ["MachineGun"],
    "sodayo_pick_up_tow": ["Missile"], "sodayo_pick_up_rocket": ["@Rocket", "Main", "AP", "HE", "CM"],
    "annihilator": ["Main"], "bl_132": ["Main"], "hpj_11": ["Main"], "laser_tower": ["Main"],
    "mk_42": ["Main"], "mle_1934": ["Main"], "tow": ["Missile"], "waveforce_tower": ["Main"],
    "type_63": ["Main", "AP", "HE", "CM"],
}

SKIPPED = {"drone", "wheel_chair", "vehicle_assembling_table", "mortar"}


def r(v):
    return round(v, 3)


def vec(*v):
    return [r(x) for x in v]


def part(pid, ptype, center, size, attached="hull", hp_base=100.0, hp_key=None, armor=0, **extra):
    p = {"id": pid, "type": ptype, "center": vec(*center), "size": vec(*size)}
    if attached != "hull":
        p["attached_to"] = attached
    p["max_health"] = int(round(hp_base * HP[hp_key or ptype]))
    if armor:
        p["armor"] = armor
    p.update(extra)
    return p


def obbs(data, tag):
    return [o for o in data.get("OBB", []) if o.get("Part", "Body") == tag]


def body(name, data):
    """Body part: the bounds of SBW's own Body hitboxes (hull space), else a box from the vehicle size."""
    boxes = [o for o in obbs(data, "Body") if (o.get("Transform") or "Default") in ("Default", "Vehicle")]
    if boxes:
        lo = [min(o["Position"][k] - o["Size"][k] for o in boxes) for k in range(3)]
        hi = [max(o["Position"][k] + o["Size"][k] for o in boxes) for k in range(3)]
        center = tuple((lo[k] + hi[k]) / 2 for k in range(3))
        size = tuple(hi[k] - lo[k] for k in range(3))
    else:
        w, h = SIZES.get(name, (2.0, 2.0))
        center, size = (0, h / 2, 0), (w, h, w)
    return part("body", "BODY", center, size, "hull", data["MaxHealth"])


def shoot_pos(data, weapon):
    w = (data.get("Weapons") or {}).get(weapon)
    if not isinstance(w, dict):
        return None, None
    sp = w.get("ShootPos")
    if not isinstance(sp, dict) or not sp.get("Positions"):
        return None, None
    return sp.get("Transform") or "Default", sp["Positions"][0]


def wheel_bones(sbw, name):
    """Wheel bone name → (x, z) in SBW coordinates (bedrock model z is mirrored)."""
    path = os.path.join(sbw, "assets", "superbwarfare", "geo", name + ".geo.json")
    if not os.path.exists(path):
        return {}
    geo = json.load(open(path))["minecraft:geometry"][0]
    out = {}
    for b in geo["bones"]:
        n = b["name"]
        if n.lower().startswith("wheel") and len(n) <= 12 and (n[-1].isdigit() or n.endswith("Turn")):
            p = b.get("pivot", [0, 0, 0])
            out[n] = (p[0] / 16.0, -p[2] / 16.0)
    return out


def main_gun(name, data, hp, turret_attached=True, default_len=1.5, width=0.35):
    weapons = MAIN_WEAPONS.get(name)
    if not weapons:
        return None
    transform, pos = shoot_pos(data, weapons[0])
    if pos is None:
        pos = [0, 0, default_len]
        transform = "Barrel" if turret_attached else "Default"
    length = max(abs(pos[2]), 1.0)
    attached = {"Barrel": "gun", "Turret": "turret"}.get(transform, "hull")
    p = part("main_gun", "MAIN_GUN", (pos[0], pos[1], pos[2] * 0.55), (width, width, length * 0.8),
             attached, hp, weapons=weapons)
    if attached == "hull" and transform not in ("Default", "Vehicle"):
        p["transform"] = transform
    return p


def tracked(name, data, sbw):
    hp = data["MaxHealth"]
    parts = []
    for tag, pid, ptype, bone in (("WheelLeft", "track_left", "TRACK_LEFT", "TrackL"),
                                  ("WheelRight", "track_right", "TRACK_RIGHT", "TrackR")):
        o = obbs(data, tag)[0]
        s, c = o["Size"], o["Position"]
        # "TrackL" is the track group bone (GeckoLib, SBW 0.8.9-final); SimpleBedrockModel (0.8.9.2) bakes group
        # bones away, so the individual links are matched by prefix as well
        parts.append(part(pid, ptype, c, (s[0] * 2, s[1] * 2, s[2] * 2), "hull", hp, "TRACK",
                          hide_bones=[bone, "trackMov" + bone[-1] + "*"]))
    eng = obbs(data, "MainEngine")[0]
    es, ec = eng["Size"], eng["Position"]
    parts.append(part("engine", "ENGINE", ec, (es[0] * 2, es[1] * 2, es[2] * 2), "hull", hp, armor=5 if hp >= 400 else 0))
    tur = obbs(data, "Turret")
    if tur:
        ts, tc = tur[0]["Size"], tur[0]["Position"]
        parts.append(part("turret_ring", "TURRET_RING", tc, (ts[0] * 2, ts[1] * 2, ts[2] * 2), "turret", hp,
                          armor=10 if hp >= 400 else 0))
        gun = main_gun(name, data, hp)
        if gun:
            parts.append(gun)
        # Ammo rack in the turret bustle (disabled by default in the config)
        parts.append(part("ammo_rack", "AMMO_RACK", (tc[0], tc[1], tc[2] - ts[2] * 0.6),
                          (ts[0] * 1.2, ts[1] * 1.2, ts[2] * 0.6), "turret", hp))
    # Fuel tank just ahead of the engine (disabled by default in the config)
    parts.append(part("fuel_tank", "FUEL_TANK", (ec[0], ec[1] - es[1] * 0.4, ec[2] + es[2] * 2.2),
                      (es[0] * 1.6, es[1] * 1.2, es[2] * 1.2), "hull", hp))
    return parts


def wheeled(name, data, sbw, chassis=None):
    hp = data["MaxHealth"]
    src = chassis or data
    bones = wheel_bones(sbw, name if wheel_bones(sbw, name) else (chassis_name(name) or name))
    parts = []
    for tag, side in (("WheelLeft", "left"), ("WheelRight", "right")):
        wheels = sorted(obbs(src, tag), key=lambda o: -o["Position"][2])  # front (+z) first
        for i, o in enumerate(wheels):
            s, c = o["Size"], o["Position"]
            p = part("wheel_%s_%d" % (side, i), "WHEEL", c, (s[0] * 2, s[1] * 2, s[2] * 2), "hull", hp,
                     side=side, axle=i)
            # Every same-side wheel bone inside this hitbox's length (one SBW box can cover a double axle)
            hidden = sorted(bn for bn, (bx, bz) in bones.items()
                            if bn.lower().startswith("wheel" + side[0]) and (bx > 0) == (c[0] > 0)
                            and abs(bz - c[2]) <= s[2] + 0.3)
            if hidden:
                p["hide_bones"] = hidden
            parts.append(p)
    eng = obbs(src, "MainEngine")
    if eng:
        es, ec = eng[0]["Size"], eng[0]["Position"]
        parts.append(part("engine", "ENGINE", ec, (es[0] * 2, es[1] * 2, es[2] * 2), "hull", hp))
    else:
        # Pickups and trucks: engine under the hood, in front of the cab
        body = obbs(src, "Body")[0]
        bs, bc = body["Size"], body["Position"]
        front = bc[2] + bs[2]
        parts.append(part("engine", "ENGINE", (0, bc[1] + 0.1, front - 0.8), (bs[0] * 1.4, 0.8, 1.2), "hull", hp))
    tur = obbs(data, "Turret")
    if tur:
        ts, tc = tur[0]["Size"], tur[0]["Position"]
        parts.append(part("turret_ring", "TURRET_RING", tc, (ts[0] * 2, ts[1] * 2, ts[2] * 2), "turret", hp))
    elif data.get("TurretPos"):
        parts.append(part("turret_ring", "TURRET_RING", (0, 0.3, 0), (0.8, 0.6, 0.8), "turret", hp))
    gun = main_gun(name, data, hp)
    if gun:
        parts.append(gun)
    parts.append(part("fuel_tank", "FUEL_TANK", (0.6, 0.9, -1.0), (0.7, 0.5, 1.0), "hull", hp))
    return parts


def chassis_name(name):
    return "sodayo_pick_up" if name.startswith("sodayo_pick_up") else None


def emplacement(name, data, width, height):
    hp = data["MaxHealth"]
    parts = []
    tur = obbs(data, "Turret") + [o for o in data.get("OBB", []) if o.get("Transform") == "Turret"]
    if tur:
        ts, tc = tur[0]["Size"], tur[0]["Position"]
        parts.append(part("turret_ring", "TURRET_RING", (tc[0], tc[1] * 0.5, tc[2]),
                          (ts[0] * 1.2, max(0.4, ts[1]), ts[2] * 1.2), "turret", hp))
    else:
        parts.append(part("turret_ring", "TURRET_RING", (0, height * 0.25, 0),
                          (width * 0.6, max(0.4, height * 0.4), width * 0.6), "turret", hp))
    gun = main_gun(name, data, hp, default_len=1.0, width=0.45 if width > 2 else 0.3)
    if gun:
        if name == "annihilator":
            gun["size"][0] = 6.4  # three barrels side by side
            gun["size"][1] = 0.9
        parts.append(gun)
    return parts


# Entity sizes from ModEntities (width, height), used where SBW defines no OBB
SIZES = {
    "type_63": (1.0, 1.5), "mk_42": (3.4, 3.5), "hpj_11": (2.8, 2.4), "mle_1934": (4.5, 2.8),
    "bl_132": (7.0, 4.4375), "annihilator": (13.0, 4.2), "laser_tower": (0.9, 1.65),
    "waveforce_tower": (1.75, 3.3), "tow": (0.5, 1.35),
}


def helicopter(name, data):
    hp = data["MaxHealth"]
    parts = []
    eng = obbs(data, "MainEngine")[0]
    es, ec = eng["Size"], eng["Position"]
    parts.append(part("engine", "ENGINE", ec, (es[0] * 2, es[1] * 2, es[2] * 2), "hull", hp))
    rotor = {"ah_6": ((0, 2.85, 0.2), (5.0, 0.25, 5.0)), "mi_28": ((0, 3.95, 0.2), (8.0, 0.3, 8.0))}[name]
    parts.append(part("main_rotor", "MAIN_ROTOR", rotor[0], rotor[1], "hull", hp, hide_bones=["propeller", "move_propeller"]))
    tail = obbs(data, "SubEngine")[0]
    ts, tc = tail["Size"], tail["Position"]
    parts.append(part("tail_rotor", "TAIL_ROTOR", tc, (max(0.4, ts[0] * 2), ts[1] * 2.6, ts[2] * 2.6), "hull", hp,
                      hide_bones=["tailPropeller", "move_tailPropeller"]))
    gun = main_gun(name, data, hp)
    if gun and name == "mi_28":
        parts.append(gun)
    parts.append(part("fuel_tank", "FUEL_TANK", (0, ec[1] - 1.0, ec[2] - 0.6), (0.9, 0.5, 1.0), "hull", hp))
    return parts


def airplane(name, data):
    hp = data["MaxHealth"]
    parts = []
    if name == "a_10a":
        for tag, pid in (("MainEngine", "engine_right"), ("SubEngine", "engine_left")):
            o = obbs(data, tag)[0]
            s, c = o["Size"], o["Position"]
            parts.append(part(pid, "ENGINE", c, (s[0] * 2, s[1] * 2, s[2] * 2), "hull", hp))
        parts.append(part("control_surfaces", "CONTROL_SURFACE", (0, 2.2, -5.04), (4.8, 1.8, 1.5), "hull", hp))
        gun = main_gun(name, data, hp, turret_attached=False)
        gun["center"] = [0.1, 1.36, 5.3]
        gun["size"] = [0.35, 0.35, 1.4]
        parts.append(gun)
        parts.append(part("fuel_tank", "FUEL_TANK", (0, 1.8, 0.2), (0.9, 0.6, 1.6), "hull", hp))
    elif name == "ju_87":
        parts.append(part("engine", "ENGINE", (0, 1.65, 3.6), (1.0, 1.1, 1.6), "hull", hp))
        parts.append(part("propeller", "PROPELLER", (0, 1.63, 4.85), (3.2, 3.2, 0.4), "hull", hp,
                              hide_bones=["propeller", "move_propeller"]))
        parts.append(part("control_surfaces", "CONTROL_SURFACE", (0, 2.3, -4.4), (4.6, 2.0, 1.4), "hull", hp))
        parts.append(part("fuel_tank", "FUEL_TANK", (0, 1.4, 1.2), (1.6, 0.4, 1.4), "hull", hp))
    elif name == "kv_16":
        parts.append(part("engine", "ENGINE", (0, 0.75, 0.3), (0.6, 0.5, 0.5), "hull", hp))
        parts.append(part("propeller", "PROPELLER", (0, 0.82, 0.72), (1.0, 1.0, 0.2), "hull", hp,
                              hide_bones=["propeller", "move_propeller"]))
        parts.append(part("control_surfaces", "CONTROL_SURFACE", (0, 0.8, -0.85), (1.4, 0.7, 0.4), "hull", hp))
    return parts


def boat(name, data):
    hp = data["MaxHealth"]
    parts = []
    if name == "speedboat":
        parts.append(part("engine", "ENGINE", (0, 1.0, -3.0), (1.4, 0.8, 1.4), "hull", hp))
        parts.append(part("propeller", "PROPELLER", (0, 0.25, -3.2), (1.6, 0.6, 0.6), "hull", hp))
        tur = obbs(data, "Turret")[0]
        ts, tc = tur["Size"], tur["Position"]
        parts.append(part("turret_ring", "TURRET_RING", tc, (ts[0] * 2, ts[1] * 2, ts[2] * 2), "turret", hp))
        parts.append(main_gun(name, data, hp))
        parts.append(part("fuel_tank", "FUEL_TANK", (0, 0.7, -1.6), (1.2, 0.5, 1.0), "hull", hp))
    else:
        parts.append(part("engine", "ENGINE", (0, 0.45, -1.15), (0.5, 0.5, 0.4), "hull", hp))
        parts.append(part("propeller", "PROPELLER", (0, 0.05, -1.4), (0.4, 0.4, 0.3), "hull", hp))
    return parts


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    sbw = sys.argv[1]
    vdir = os.path.join(sbw, "data", "superbwarfare", "sbw", "vehicles")
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "core", "src", "main", "resources",
                       "data", "sbw_warfare_additions", "vehicle_parts", "superbwarfare")
    os.makedirs(out, exist_ok=True)
    chassis = json.load(open(os.path.join(vdir, "sodayo_pick_up.json")))
    written = []
    for f in sorted(os.listdir(vdir)):
        if not f.endswith(".json"):
            continue
        name = f[:-5]
        if name in SKIPPED:
            continue
        data = json.load(open(os.path.join(vdir, f)))
        engine = data.get("EngineType")
        if engine == "Track":
            parts = tracked(name, data, sbw)
        elif engine == "Wheel":
            parts = wheeled(name, data, sbw, chassis if not data.get("OBB") else None)
        elif engine == "Helicopter":
            parts = helicopter(name, data)
        elif engine in ("Aircraft", "Tom6"):
            parts = airplane(name, data)
        elif engine == "Ship":
            parts = boat(name, data)
        else:
            w, h = SIZES.get(name, (2.0, 2.0))
            parts = emplacement(name, data, w, h)
        parts = [body(name, data)] + [p for p in parts if p]
        doc = {
            "_comment": "Default component definition for superbwarfare:%s. Coordinates are in SBW transform space "
                        "(hull = \"Default\", turret = \"Turret\", gun = \"Barrel\"); size is full edge length." % name,
            "vehicle": "superbwarfare:" + name,
            "parts": parts,
        }
        with open(os.path.join(out, name + ".json"), "w") as fh:
            json.dump(doc, fh, indent=2)
            fh.write("\n")
        written.append((name, len(parts)))
    for n, c in written:
        print("%-24s %d parts" % (n, c))
    print("%d definitions written to %s" % (len(written), os.path.normpath(out)))


if __name__ == "__main__":
    main()
