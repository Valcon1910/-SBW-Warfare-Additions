# Changelog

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
