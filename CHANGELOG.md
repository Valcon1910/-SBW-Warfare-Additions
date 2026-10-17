# Changelog

## Unreleased

### Added
- Parts for the vehicles new in Superb Warfare 0.8.9.2: Kirov airship, AC-130H, J-16, FH-77BW, Happiest Ghast and
  Air Sheep.
- Airship damage: new `GAS_CELL` (lost cells make the airship sink) and `LIFT_FAN` (climb rate) part types. Sided
  propellers turn the vehicle when one side is weaker, and control surfaces on airships also limit turning.
- Damage display: every vehicle seen from straight above in thin green lines, its outline traced from all its
  hitboxes so it follows the vehicle's shape, hull forward up, with every part outlined and damaged parts filled
  yellow, orange or red (black when destroyed, blinking orange while burning). It replaces SBW's generic tank icon.
  Its zoom is fixed per vehicle, so it stays steady while the vehicle or turret turns. Size set by
  `hud.damage_display_size` and `hud.gunner_damage_display_size`.
- Airship crash sequence (SBW 0.8.9.2): an airship destroyed in the air blows up, dives nose first trailing fire and
  smoke, explodes on impact and is removed. Configurable in the new `airship_crash` server config section.
- Destroyed tracks are fitted with SBW's own Track item: stand next to the vehicle and hold right-click on the broken
  track for 5 s. Destroyed tracks can no longer be fixed by the Repair Tool or the Field Repair Kit.
- Destroyed parts go off in a small explosion (SBW's own), sized by part type and size. Tracks, wheels, gas cells,
  control surfaces and the body don't explode.
- Bare road wheels throw tiny sparks while a vehicle with a destroyed track moves.
- Wrecks burn on every hitbox, with fire and smoke all over each box.

### Changed
- Vehicle health is now made of its parts. A new `BODY` part catches every hit that misses the other parts, and
  destroying it destroys the vehicle.
- Part health lowered a lot; tracks, for example, go from 0.40 to 0.12 of the vehicle's max health.
- SBW's own vehicle damage display shows our part health.
- Every destroyed part except tracks burns with the fire and smoke SBW shows on a dying vehicle. Tracks never smoke
  at any damage level; destroyed tracks just disappear.
- All fire is SBW's own fire, sized and timed to the part that burns (also the airship crash trail).
- Main guns of tanks, IFVs and the speedboat are one hitbox covering the top of SBW's turret box and the whole
  barrel (the barrel alone was outside SBW's hitboxes and could not be hit); the turret ring is the turret's base.
- Kirov propellers and lift fans cover their engine pods and have 300 HP each.
- Destroyed propellers and main rotors stop turning.
- A destroyed turret ring also freezes gunner gun mounts.
- The Tom-6 no longer has engine or propeller parts.
- The SBW Repair Tool repairs 5 % of a part per hit (was 2 %).
- Dev runs use Superb Warfare 0.8.9.2 by default.

## 1.0.0

First release, for Forge 1.20.1 (47.4.x) and NeoForge 1.21.1 (21.1.x), with Superb Warfare 0.8.9-final and 0.8.9.2.

### Added
- Component damage model: part hitboxes (oriented boxes on the hull, turret or gun) with their own health and the states
  HEALTHY → DAMAGED (≤ 60 %) → CRITICAL (≤ 25 %) → DESTROYED.
- Part types and functions:
  - engine: power loss and sputter, then dead and burning
  - tracks: speed cap and pull; one track left means a slow, veering crawl, both destroyed means immobilized
  - wheels
  - main rotor: lift loss, then a spin-down crash with capped sink speed
  - tail rotor: yaw drift, then spin
  - propeller
  - turret ring: slow traverse, then jammed
  - main gun: spread, then its listed weapons can't fire while other weapons keep working
  - control surfaces
  - fuel tank and ammo rack (off by default)
- Direct-hit routing along the real projectile path with penetration, and explosion damage with falloff and hull
  shielding. Hull damage stays exactly vanilla.
- Fire on destroyed engines, fuel tanks and ammo racks. It damages the hull, ignites touching entities and is put out by
  water (optionally by rain) or repair.
- Client effects driven by synced state:
  - hit sparks and a clank
  - light and heavy smoke
  - fire with embers and crackle
  - destruction debris and sounds
  - destroyed tracks removed from the model (SBW 0.8.9-final GeckoLib models and 0.8.9.2 bedrock models)
  - an engine-sputter camera shake for occupants

  Effects are distance-culled, follow the Particles setting and have a per-vehicle particle budget.
- Part status HUD while driving or gunning (top-right by default, configurable).
- Debug hitbox view, toggled by an unbound-by-default keybind or the client config.
- Commands `/warfareadditions parts | damage | repair | dump` (op level 2). `dump` writes a starter definition from
  SBW's own hitboxes.
- Repair: the SBW Repair Tool repairs parts too. New Field Repair Kit item (hold right-click, 3 s).
- Datapack part definitions at `data/sbw_warfare_additions/vehicle_parts/<ns>/<path>.json`, reloadable with
  `/reload`. Includes defaults for 33 base SBW vehicles.
- Server config (synced) and client config. On NeoForge the client config can be edited in-game.
- NBT persistence. Clients are synced on change and when they start tracking a vehicle, never every tick.
- NeoForge GameTests (dev only) that drive real SBW vehicles to check the function-disabling hooks.
