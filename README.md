# [SBW] Component Damage

A component-based damage model for [Superb Warfare](https://modrinth.com/mod/superb-warfare) vehicles. Tracks, wheels,
engines, rotors, propellers, turret rings and guns get their own hitboxes and their own health. Shooting a tank's track
breaks the track, not just the tank's health bar.

| Jar | Minecraft | Loader | Java |
|---|---|---|---|
| `sbw_component_damage-forge-1.20.1-<version>.jar` | 1.20.1 | Forge 47.4.x | 17 |
| `sbw_component_damage-neoforge-1.21.1-<version>.jar` | 1.21.1 | NeoForge 21.1.x | 21 |

**Requires** Superb Warfare **0.8.9-final or 0.8.9.2** (declared as `[0.8.9,)`, loads after SBW), plus whatever SBW
itself needs (Kotlin for Forge; on 0.8.9-final also Curios and GeckoLib). The mod is required on both the server and the
client.

Vehicles without a part definition are left alone and behave exactly like vanilla SBW.

---

## Features

### Parts and states

Every part has a hitbox (an oriented box attached to the hull, the turret or the gun, so it follows turret traverse
and gun elevation) and its own health. Its state follows its health fraction:

| State | Health | |
|---|---|---|
| HEALTHY | > 60 % | full function |
| DAMAGED | ≤ 60 % | reduced function, light smoke |
| CRITICAL | ≤ 25 % | badly reduced function, heavy smoke |
| DESTROYED | 0 | function lost, debris; engines, fuel tanks and ammo racks catch fire |

The thresholds can be changed in the server config.

| Part type | Damaged / critical | Destroyed |
|---|---|---|
| `BODY` | — | **the vehicle is destroyed**. The body takes every hit that misses the other parts |
| `ENGINE` | power loss, sputtering (sound, slight camera shake for occupants) | power decays to zero (the vehicle coasts to a stop, aircraft lose thrust), **fire** |
| `TRACK_LEFT` / `TRACK_RIGHT` | speed cap, pull toward the damaged side | slow crawl that veers toward the broken side; **both tracks destroyed: immobilized** (no driving, no pivoting). The track is hidden on the model |
| `WHEEL` | speed loss, steering pull | more speed loss; all wheels on one side destroyed: immobilized. Wheel bones can be hidden |
| `MAIN_ROTOR` | lift loss | rotor spin-down, the helicopter descends with a capped sink speed (a hard but survivable crash) |
| `TAIL_ROTOR` | yaw drift | uncontrollable spin |
| `PROPELLER` | thrust loss; with a `side`, uneven thrust turns the vehicle toward the weaker side | no thrust; the propeller stops turning |
| `TURRET_RING` | slower traverse (×0.6 / ×0.35) | **turret jammed**: no traverse, no elevation, gunner gun mounts frozen too |
| `MAIN_GUN` | spread | **the listed weapons can't fire**; every other weapon (coax MG, missiles, …) keeps working |
| `CONTROL_SURFACE` | pitch/roll authority loss (airships: turning too) | very little authority |
| `GAS_CELL` | airship climbs slower and slowly sinks | every cell gone: the airship sinks with a capped speed (a hard but survivable landing) |
| `LIFT_FAN` | airship climb rate loss | no lift from this fan |
| `FUEL_TANK` *(off by default)* | — | fire |
| `AMMO_RACK` *(off by default)* | — | fire; optional detonation chance |

### Damage routing

- **Direct hits** (shells, bullets, missiles, any projectile entity): the projectile's path through the vehicle is
  traced, and the closest part along it takes the hit. The path continues `penetration_depth` blocks past the hull, so
  internal parts such as the engine can be reached. A hit that misses every part lands on the body.
- **Explosions**: every part inside the blast radius takes damage with linear falloff. Parts behind the hull, as seen
  from the explosion centre, are shielded (×0.5 by default).
- **Melee, fire and generic damage** go to the body (unless `melee_damages_parts = true` traces melee to a part).
- Each part has a flat `armor` value subtracted from every hit.

### Vehicle health

The vehicle's health **is** its parts' health: total health of the essential parts (body, engine, tracks, wheels,
turret ring, main gun, rotors, propellers) over their total max health. Shooting out parts drains the vehicle's
health bar, and **destroying the body destroys the vehicle**. Fuel tanks, ammo racks and control surfaces don't count.
A definition without a `BODY` part keeps SBW's normal hull health instead.

SBW's own vehicle damage display (the vehicle outline in its HUD) shows our parts: turret = turret ring, left/right =
tracks or wheels on that side, engine = engine/rotor/propeller.

For vehicles with a definition, SBW's own built-in five-part health system is switched off, so damage is never counted
twice and parts don't silently regenerate. Vehicles without a definition keep SBW's system.

### Fire

Fire comes from destroyed engines (and fuel tanks or ammo racks when enabled). It damages the body by 1 HP per second
per burning part and sets entities touching the burning part alight. It lasts until the part is repaired or the vehicle
is in water. Rain can also put it out (`rain_extinguishes`).

### Airship crash (SBW 0.8.9.2)

An airship (Kirov, Happiest Ghast) destroyed in the air doesn't just sink. A chain of blasts runs along its hull, it
shudders, then pitches nose down and dives with a fire and smoke trail. On impact, SBW's own death explosion goes off
along with a few fireballs, and the airship is removed and drops its wreckage loot. The wreck takes no damage while it
falls, so the dive always plays out. Airships destroyed on the ground explode the normal SBW way. The Air Sheep, which
SBW removes on death, gets a small puff. Tuned in the `airship_crash` config section.

### Effects (client side)

| Effect | When |
|---|---|
| Sparks + metallic clank | a part is hit |
| Light / heavy smoke | the part is DAMAGED / CRITICAL (never on tracks) |
| SBW fire + crackle | the part is burning |
| Small explosion (SBW's own particles, sound and shake; no damage) | the part is destroyed: mini for guns, turret rings, rotors and propellers, small for engines and fuel tanks, medium for ammo racks, one size up for large parts; none for tracks, wheels, gas cells, control surfaces or the body |
| Debris burst + break sound | the part is destroyed (track snap, rotor spin-down, …) |
| SBW wreck fire + smoke | while any part except a track is destroyed (the fire SBW shows on a dying vehicle) |
| Track / wheel removed from the model | while the part is destroyed (`hide_bones`) |
| Tiny sparks under the bare road wheels | a track is destroyed and the vehicle moves on the ground |
| SBW fire on every hitbox | the vehicle is a wreck: fire and smoke all over each of its hitboxes |

Every fire is SBW's own fire cloud, one fixed size on every part: a bigger hitbox does not make bigger flames.

Effects are driven by the synced part state, so every player in range sees them. They are distance-culled
(`effect_render_distance`), scaled by the vanilla *Particles* setting and `effect_intensity`, and limited to
`max_particles_per_vehicle_tick` per vehicle.

### HUD

**Damage display.** Every vehicle is drawn from straight above in thin green lines: its outline is traced from all of
its hitboxes, so it has the vehicle's shape, and every part is outlined inside it. The hull always points up and the
zoom is fixed per vehicle, so the picture stays steady while you turn; only the turret turns. Healthy parts are only
outlined; a damaged part is filled yellow, then orange and red as it loses health, black when destroyed and blinking
orange while burning.
The display is shown in the part panel, and in SBW's land vehicle gunner view it replaces SBW's generic tank icon (same
place, turret direction up). Vehicles without a part definition get one too, tinted by SBW's built-in part health.

While driving or gunning, a compact panel lists every part with a health bar coloured by state. Destroyed parts are
greyed out; burning parts blink orange and are marked `!`. It is anchored to the top-right corner by default, clear of SBW's own HUD. Corner and
offset can be changed in the client config.

### Debug view

The keybind **Toggle part hitbox debug view** (category *[SBW] Component Damage*, **unbound by default**) or the
client config option `debug_render` draws every part's hitbox in the world, coloured by state
(green → yellow → orange → red, black when destroyed).

### Repair

- **SBW Repair Tool**: each hit repairs a part, 5 % of its max health per hit. It picks the part under your
  crosshair, otherwise the most urgent one (destroyed parts first).
- **SBW Track** (SBW's own item): a destroyed track can only be fixed by fitting a new one. Stand next to the vehicle
  (don't get in), look at the broken track and hold right-click with a Track for 5 seconds; it comes back at full
  health and one Track is used up. Damaged (not destroyed) tracks are repaired with the SBW Repair Tool or the kit.
- **Field Repair Kit** (new item): hold right-click on a vehicle for 3 seconds. Every damaged part gets 50 % of its max
  health back. Recipe (makes 2):

  ```
   I       I = iron ingot
  I C I    C = copper ingot
  L R L    L = leather, R = redstone
  ```
- A repaired destroyed part comes back with at least 30 % health. Its fire goes out and its effects stop.
- Field repair of destroyed parts can be turned off (`field_repair_destroyed = false`), so only `/componentdamage
  repair` can fix them.

### Commands

All commands need permission level 2 (operators). `<vehicle>` is an entity selector. Without it, the vehicle you ride
or look at is used.

| Command | |
|---|---|
| `/componentdamage parts [<vehicle>]` | lists every part with health, state and fire |
| `/componentdamage damage <vehicle> <part> <amount>` | damages one part |
| `/componentdamage repair [<vehicle>] [<part>]` | fully repairs one part or all parts |
| `/componentdamage dump [<vehicle>]` | writes a starter definition for that vehicle to `<game dir>/sbw_component_damage/dumps/<ns>_<path>.json` (click the chat message to copy it) |

### Persistence and networking

Part health and fire are saved in the vehicle's NBT (`ForgeData` / `NeoForgeData` → `sbw_component_damage`). They
survive saving, restarting and chunk unload/reload. State is sent to clients only when it changes (coalesced to at most
one packet per vehicle per tick) and when a player starts tracking the vehicle. There are no per-tick packets.

---

## Configuration

### Server: `<world>/serverconfig/sbw_component_damage-server.toml`

Synced to clients, so both sides simulate movement with the same values.

| Key | Default | |
|---|---|---|
| `parts.enable_<type>` | `true`; `false` for `fuel_tank`, `ammo_rack` | disabled types take no damage and have no effect |
| `health.global_health_multiplier` | 1.0 | multiplier on every part's max health |
| `health.<type>_health_multiplier` | 1.0 | per type |
| `health.damaged_threshold` / `critical_threshold` | 0.6 / 0.25 | state thresholds (health fraction) |
| `damage.part_damage_multiplier` | 1.0 | fraction of a direct hit (after SBW armor) dealt to the part |
| `damage.hull_damage_multiplier_on_part_hit` | 1.0 | 1.0 = vanilla SBW hull damage |
| `damage.penetration_depth` | 1.5 | blocks a projectile path is followed past the hull |
| `damage.melee_damages_parts` | false | |
| `damage.explosion_radius_factor` | 1.0 | part-damage radius = explosion radius × this |
| `damage.explosion_part_damage_multiplier` | 0.75 | at the centre, linear falloff |
| `damage.explosion_shielding` | 0.5 | multiplier for parts behind the hull |
| `damage.single_track_immobilizes` | false | true: one destroyed track already immobilizes |
| `fire.fire_enabled` | true | |
| `fire.fire_hull_damage_per_second` | 1.0 | per burning part |
| `fire.fire_entity_ignite_seconds` | 3 | 0 = off |
| `fire.rain_extinguishes` | false | water always does |
| `fire.ammo_rack_detonation_chance` | 0.0 | |
| `fire.ammo_rack_detonation_hull_fraction` | 0.35 | |
| `repair.repair_kit_enabled` | true | |
| `repair.repair_kit_use_ticks` | 60 | |
| `repair.repair_kit_restore_fraction` | 0.5 | |
| `repair.field_repair_destroyed` | true | |
| `repair.repair_tool_part_fraction` | 0.05 | per SBW Repair Tool hit |
| `repair.repaired_destroyed_min_fraction` | 0.3 | |
| `airship_crash.airship_crash_enabled` | true | crash sequence for airships destroyed in the air |
| `airship_crash.airship_crash_blasts` | 4 | mid-air blasts along the hull |
| `airship_crash.airship_crash_blast_radius` / `airship_crash_blast_damage` | 6.0 / 30.0 | each mid-air blast and impact fireball; never breaks blocks |
| `airship_crash.airship_crash_dive_angle` | 40 | nose-down angle of the dive (degrees) |
| `airship_crash.airship_crash_remove_on_impact` | true | false: leave SBW's wreck after the impact |

### Client: `config/sbw_component_damage-client.toml`

On NeoForge this can also be edited in-game via *Mods → [SBW] Component Damage → Config*.

| Key | Default | |
|---|---|---|
| `effects.effect_intensity` | 1.0 | 0 turns part particles off |
| `effects.effect_render_distance` | 96 | blocks |
| `effects.max_particles_per_vehicle_tick` | 12 | |
| `effects.camera_shake` | true | |
| `hud.hud_enabled` | true | |
| `hud.hud_anchor` | `TOP_RIGHT` | `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT` |
| `hud.hud_offset_x` / `hud_offset_y` | 6 / 80 | pixels from the anchor corner |
| `hud.damage_display_size` | 144 | height of the damage display in the panel, in pixels; 0 hides it |
| `hud.gunner_damage_display_size` | 64 | size of the damage display in SBW's gunner view; 0 hides it |
| `debug.debug_render` | false | also toggled by the keybind |

---

## Part definitions

Definitions are datapack JSON files at

```
data/sbw_component_damage/vehicle_parts/<vehicle namespace>/<vehicle path>.json
```

For example, `superbwarfare:m_1a_2` uses `data/sbw_component_damage/vehicle_parts/superbwarfare/m_1a_2.json`. The mod
ships defaults for every base SBW vehicle in `core/src/main/resources/data/...`, including the SBW 0.8.9.2 additions
(Kirov, AC-130H, J-16, FH-77BW, Happiest Ghast, Air Sheep; on 0.8.9-final their files are skipped with a warning). A datapack (or another mod) can override
one by providing a file at the same path, or add one for a vehicle from another addon. `/reload` re-reads them, rebinds
live vehicles and syncs the new definitions to every client. Damage already done is kept per part id.

### Adding a vehicle

1. Spawn the vehicle and run `/componentdamage dump` while looking at it. This writes a starter file built from SBW's
   own hitboxes.
2. Copy it into a datapack: `<world>/datapacks/<pack>/data/sbw_component_damage/vehicle_parts/<ns>/<path>.json`
   (add a `pack.mcmeta`).
3. `/reload`, turn on the debug view, and adjust `center` / `size` until the boxes sit on the model.
4. `/componentdamage damage @e[type=<id>,limit=1,sort=nearest] <part> 999` checks each part's function.

### Format

```json
{
  "vehicle": "superbwarfare:m_1a_2",
  "replace_builtin_parts": true,
  "health_multiplier": 1.0,
  "parts": [
    {
      "id": "track_left",
      "type": "TRACK_LEFT",
      "center": [1.844, 0.812, -0.375],
      "size": [0.936, 1.626, 8.25],
      "max_health": 200,
      "armor": 0,
      "hide_bones": ["TrackL", "trackMovL*"]
    },
    {
      "id": "main_gun",
      "type": "MAIN_GUN",
      "attached_to": "gun",
      "center": [0, 0, 3.0],
      "size": [0.5, 0.5, 6.0],
      "max_health": 120,
      "weapons": ["Cannon"]
    }
  ]
}
```

| Field | | |
|---|---|---|
| `vehicle` | optional | entity id; defaults to the file path |
| `replace_builtin_parts` | optional, `true` | turn off SBW's own part health for this vehicle |
| `health_multiplier` | optional, 1.0 | multiplier on all parts of this vehicle |
| `parts[].id` | required | unique within the vehicle; used for NBT, commands and the HUD |
| `parts[].type` | required | one of the types above. Aliases: `TURRET` (turret ring), `GUN`/`CANNON` (main gun), `ROTOR` (main rotor), `FUEL`, `AMMO`, `WHEEL_LEFT`/`WHEEL_RIGHT` |
| `parts[].center` | required | box centre in the local space of `attached_to`, in blocks |
| `parts[].size` | required | **full** edge lengths x, y, z in blocks. SBW's own OBB `Size` values are *half*-extents, so double them when copying |
| `parts[].rotation` | optional | extra rotation in degrees (x = pitch, y = yaw, z = roll) |
| `parts[].attached_to` | optional, `hull` | `hull`, `turret` or `gun`; the box follows SBW's `Default`, `Turret` or `Barrel` transform |
| `parts[].transform` | optional | use any other SBW transform name directly |
| `parts[].max_health` | optional, 100 | before config multipliers |
| `parts[].armor` | optional, 0 | flat reduction per hit |
| `parts[].side`, `axle` | wheels | `left`/`right`; axle 0 = front (HUD order) |
| `parts[].weapons` | main gun, turret ring | SBW weapon names (keys of the vehicle's `Weapons` in SBW's vehicle data) disabled when this part is destroyed |
| `parts[].hide_bones` | optional | model bones hidden while the part is destroyed. A trailing `*` matches a prefix, so `trackMovL*` hides `trackMovL0`, `trackMovL1`, … |
| `parts[].counts_for_vehicle_health` | optional | whether this part's health is part of the vehicle's health. Defaults to true, except fuel tanks, ammo racks, control surfaces, wheels and tracks. The speedboat's turret sets it to false so the body is 100% of its health |
| `parts[].effects` | optional | `{"smoke": bool, "fire": bool, "debris": bool, "intensity": 1.0}` |

Coordinates use the vehicle's model space: +x is the vehicle's left, +y is up and +z is forward, as in SBW's own
vehicle JSON. Unknown vehicle ids, bad parts and duplicate ids are logged and skipped. A broken file never stops the
other definitions from loading.

The defaults were generated from SBW 0.8.9-final's models and data by `tools/generate_default_parts.py`. Part health
scales with each vehicle's max health.

---

## Building from source

See [SETUP.md](SETUP.md). In short:

```
./gradlew build
```

builds both jars: `forge/build/libs/` and `neoforge/build/libs/`. `./gradlew :neoforge:runGameTestServer` runs the
in-engine tests against real SBW vehicles.

## License

MIT, see [LICENSE](LICENSE). Superb Warfare is not included and is not affiliated with this project.

## Developer API

Other mods can use component damage through `com.componentdamage.neoforge.api.ComponentDamageAPI`
(or `com.componentdamage.forge.api.ComponentDamageAPI` on Forge). All methods take an SBW `VehicleEntity`.

| Method | What it does |
| --- | --- |
| `hasParts(vehicle)` | true if the vehicle has component damage |
| `getParts(vehicle)` / `getPart(vehicle, id)` | read-only `PartInfo` snapshots (id, type, health, max, state, burning) |
| `damagePart`, `repairPart`, `setPartHealth`, `repairAll` | change parts (server only, synced to clients automatically) |
| `registerListener(listener)` | get told on the server when any part changes state |

```java
ComponentDamageAPI.registerListener((vehicle, part, before, after) -> {
    if (after == PartState.DESTROYED) System.out.println(part.id() + " destroyed");
});
```
`ComponentDamageAPI.API_VERSION` is bumped if the API ever changes in a breaking way.
