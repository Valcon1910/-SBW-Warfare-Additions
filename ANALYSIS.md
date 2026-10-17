# ANALYSIS — [SBW] Warfare Additions

This is the pre-implementation analysis. It covers the reference addon jar, the Superb Warfare (SBW) jars, and the design
that follows from them. Every SBW class and member named here was checked in the official SBW sources jars (see 2.1).

---

## 1. Reference jar: `warfare_vehicles-1.1.0-forge-mc1.20.1.jar`

Decompiled with Vineflower 1.11.1.

| Topic | Finding |
|---|---|
| Loader | `modLoader="javafml"`, `loaderVersion="[47,)"`, `license="MIT"` |
| Mod id / name | `warfare_vehicles` / `[SBW] Warfare Vehicles`, author `Valcon1910` |
| SBW dependency | `modId="superbwarfare"`, `mandatory=true`, `versionRange="[0.8.9.2,)"`, `ordering="AFTER"`, `side="BOTH"` |
| Other deps | `forge [47,)` NONE/BOTH, `minecraft [1.20.1,1.21)` NONE/BOTH |
| Entrypoint | `@Mod("warfare_vehicles") class WarfareVehicles`, uses `FMLJavaModLoadingContext.get().getModEventBus()`. Registers `DeferredRegister`s for entities, items, creative tabs and menus. Listens to SBW's `RegisterContainersEvent`. Registers the network in `FMLCommonSetupEvent.enqueueWork`. `MinecraftForge.EVENT_BUS.register(this)` |
| Client code | Separate `@EventBusSubscriber(modid=..., bus=MOD, value=Dist.CLIENT)` static class for overlays/renderers; client classes are only reachable from there |
| Mixin config | `warfare_vehicles.mixins.json`: `required: true`, `minVersion: "0.8"`, `package: com.warfarevehicles.mixin`, `compatibilityLevel: JAVA_17`, `injectors.defaultRequire: 1`, split into `mixins` (common) and `client`. Declared via `MixinConfigs` in `MANIFEST.MF` |
| Refmap | **None.** Every mixin that targets SBW uses `remap = false` and only names SBW-defined methods (`processInput`, `transformCustomModelPart`, `renderEmissive`, `canOpen`, ...). The one vanilla mixin (`Level`) adds a method by its SRG name (`m_183134_`) instead of injecting |
| `@Pseudo` | Used for optional SBW targets (`ContainerBlock...Mixin`) so a missing class does not crash |
| Compilation | Compiled directly against SBW (no reflection for SBW types), reobfuscated for production (SRG names in bytecode) |
| Networking | `SimpleChannel` (`NetworkRegistry.newSimpleChannel`, protocol `"1"`) with `consumerMainThread` handlers |
| Server safety | Client-only types (`@OnlyIn(Dist.CLIENT)` methods, overlay/renderer classes) are referenced only from the `Dist.CLIENT` subscriber |

**Replicated in this project:** the same `mods.toml` dependency block (SBW `mandatory/required`, `AFTER`, `BOTH`), mixin
config layout with `defaultRequire: 1` and a common/client split, `remap = false` mixins that target SBW-named methods
only (so **no refmap is needed** on either loader), and client code reachable only from `Dist.CLIENT` subscribers.

---

## 2. Superb Warfare

### 2.1 Versions found and verified

Source: the Modrinth API (project `Cd3DYqzn`, slug `superb-warfare`). SHA-512 of every file matched the hash Modrinth publishes.

| Loader | Version | Modrinth version id | File | `mods.toml` id / version |
|---|---|---|---|---|
| Forge 1.20.1 | 0.8.9-final | `LAITrju0` | `superbwarfare-0.8.9-final-mc1.20.1-6effe4385-all.jar` | `superbwarfare` / `0.8.9` |
| NeoForge 1.21.1 | 0.8.9-final | `Qdwf6rIX` | `superbwarfare-0.8.9-final-mc1.21.1-9b5284f4.jar` | `superbwarfare` / `0.8.9` |
| Forge 1.20.1 | **0.8.9.2** (newer, 2026-09-30) | `81Iyv9ao` | `superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar` | `superbwarfare` / `0.8.9.2` |
| NeoForge 1.21.1 | **0.8.9.2** (newer, 2026-09-30) | `bl7W8fjU` | `superbwarfare-0.8.9.2-mc1.21.1-c22d98c2.jar` | `superbwarfare` / `0.8.9.2` |

> **There is a newer release than 0.8.9-final: 0.8.9.2** (plus 0.8.9.1 and its hotfix). The reference addon already
> requires `[0.8.9.2,)`. Decision (confirmed by the owner): **one jar supports both 0.8.9-final and 0.8.9.2**. It compiles
> against 0.8.9-final and declares `[0.8.9,)`. Every hook is checked against both versions (section 4), and a Gradle
> property switches the dev runtime between them.

SBW is written mostly in **Kotlin** (≈820 `.kt` vs ≈245 `.java` in 0.8.9-final). It loads through **Kotlin for Forge**
(`modLoader = "kotlinforforge"`).

**Runtime dependencies** (from the Modrinth dependency list and `mods.toml`):

| SBW | Required | Bundled (jar-in-jar) |
|---|---|---|
| 0.8.9-final | Kotlin for Forge, Curios API, GeckoLib | SimpleBedrockModel 2.3.3 |
| 0.8.9.2 | Kotlin for Forge | SimpleBedrockModel 2.5.1, GeckoLib, Curios, Cloth Config, Flywheel, Ponder, Rhino |

All of them are resolved from **Modrinth Maven** (`https://api.modrinth.com/maven`, `maven.modrinth:<slug>:<version-id>`),
pinned by version id. Version numbers like `0.8.9-final` are shared by the Forge and NeoForge builds, so only the id is
unambiguous. No SBW jar or asset is committed.

### 2.2 Vehicle class hierarchy

```
net.minecraft.world.entity.Entity
└── com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity      (abstract in 0.8.9-final, open in 0.8.9.2)
      implements OBBEntity, VehiclePropertyModifier, HasCustomInventoryScreen
    ├── GeoVehicleEntity (GeckoLib animatable)  → M1A2Entity, T90aEntity, Ztz99aEntity, Bmp2Entity, BradleyEntity,
    │       Yx100Entity, PrismTankEntity, Plz05Entity, Lav150/Lav25/LavAdEntity, TruckEntity, SodayoPickUp*Entity,
    │       SpeedboatEntity, TinySpeedboatEntity, Ah6Entity, Mi28Entity, A10Entity, Ju87Entity, Kv16Entity, Tom6Entity, ...
    ├── ArtilleryEntity / AutoAimableEntity → Mk42, Mle1934, Bl132, Annihilator, Hpj11, LaserTower, WaveforceTower, Tow ...
    └── (0.8.9.2 adds AirShip, J16, Ac130h, Kirov, ... and BasicGeoVehicleEntity)
```

There is **no separate land/heli/plane class tree**. Since 0.8.8 every vehicle is **data-driven**:
`data/<ns>/sbw/vehicles/<name>.json` (`VehicleData`/`DefaultVehicleData`) sets `Type` (`Tank`, `APC`, `Car`,
`Helicopter`, `Airplane`, `Boat`, `Artillery`, `Defense`), `EngineType` (`Track`, `Wheel`, `Helicopter`, `Aircraft`,
`Ship`, `Tom6`, `WheelChair`, `Fixed`), seats, weapons, turret/barrel positions and the `OBB` hit boxes.

### 2.3 Damage path

1. **Projectile → vehicle resolution.**
   - SBW bullets (`entity.projectile.ProjectileEntity`) run their own ray: `tick()` → `findEntitiesOnPath(start, end)` →
     `getHitResult(entity, start, end)`. For an `OBBEntity` with OBBs it calls `OBB.clip(start, end)` on every vehicle
     OBB (first hit wins, not closest), plays `ModSounds.HIT` and spawns `FIRE_STAR`/`SMOKE` particles. Then
     `OBBHitter.sbw$setCurrentHitPart(obb.part)` is stored on the projectile and `onHitEntity` → `entity.hurt(...)` runs.
     At `hurt()` time the projectile is still at the start of its tick segment; `setPos(+delta)` happens after the hits.
   - Shells, rockets and missiles (`FastThrowableProjectile` subclasses) go through the vanilla
     `ProjectileUtil.getEntityHitResult(...)`, which SBW's `ProjectileUtilMixin` replaces with the same OBB clip logic.
   - Vehicles without `OBB` entries use their AABB.
2. **`VehicleEntity.hurt(source, amount)`** (vanilla override): it applies friendly-fire and immunity checks, then
   `computedAmount = getDamageModifier().compute(source, amount)` (armor, per-source multipliers, the angle-based
   `getSourceAngle` for tanks). Next comes **SBW's own built-in part damage**: if the projectile's `sbw$getCurrentHitPart()`
   is `TURRET/WHEEL_LEFT/WHEEL_RIGHT/MAIN_ENGINE/SUB_ENGINE`, that part's health (`turretHealth`, ... entity data) is reduced.
   Then `lastDamageSource = source` and **`onHurt(computedAmount, source.entity, send = true)`**.
3. **`VehicleEntity.onHurt(F, Entity, Z)`** is SBW-named and identical in 0.8.9-final and 0.8.9.2. It plays the hit
   indicator and does `health -= min(amount, maxHealth + 1)`. It is also called with `send = false` for SBW's low-health
   self damage.
4. **Explosions**: `tools.CustomExplosion.explode()` collects entities, fires the loader's `ExplosionEvent.Detonate`
   (`EventHooks.onExplosionDetonate`), and calls `DamageHandler.doDamage(entity, damageSource, falloffDamage)` → `hurt`.
   Damage types `superbwarfare:projectile_explosion` and `superbwarfare:custom_explosion` are in `#minecraft:is_explosion`.
5. **Health** lives in entity data `VehicleEntity.HEALTH` (`health` property, clamped to `[-max-10, max]`).

**SBW already has a small built-in part system.** It has 5 fixed parts with fixed max health (`getTurretMaxHealth()` /
`getWheelMaxHealth()` / `getEngineMaxHealth()`, 50 by default). Their health **regenerates 0.25 %/tick**.
`handlePartHealth()` (run every tick only for OBB vehicles) sets the `*_DAMAGED` flags, and the existing effects are mild:
track/wheel damaged gives `power *= 0.975` plus a 3°/tick pull, engine damaged `power *= 0.96`, heli `SUB_ENGINE` adds a
yaw spin, `TURRET_DAMAGED` gives turret speed × 0.2.

### 2.4 Movement

`VehicleEntity.baseTick()` → … → **`travel()`** (SBW-named, no vanilla equivalent) → `engineInfo.work(this)` dispatches to
`entity.vehicle.utils.VehicleEngineUtils`: `trackEngine`, `wheelEngine`, `shipEngine`, `helicopterEngine`,
`aircraftEngine`, `tomEngine`, `wheelChairEngine` (`airShipEngine` in 0.8.9.2). These are Kotlin extension functions on
`VehicleEntity`. Later in the same `baseTick()`: `deltaMovement += gravity; move(MoverType.SELF, deltaMovement)`.

- Throttle is the synced `power` (`POWER` entity data, ≈0..1.25 ground, ≤0.12 helicopter, ≤3 aircraft).
- Steering: `deltaRot` (synced) is integrated into `yRot`. Tracks: per-side `leftTrack/rightTrack` animation values.
- Helicopter lift: `deltaMovement += up * synchedPropellerRot * lift * 0.66`, with `synchedPropellerRot` lerping toward `power`.
- Aircraft thrust `0.047 * power * speedRate`; control surfaces are only animated values (`flap*Rot`) derived from mouse input.
- `travel()` runs on **both** sides. The driving client is authoritative for position (`isControlledByLocalInstance`), so
  movement modifiers must apply identically on client and server. This needs synced part state and deterministic
  effects (no server-only randomness).

### 2.5 Turrets and weapons

- `turretYRot / turretXRot / turretYRotLock` are plain `open var`s (JVM getters/setters, not entity data). Every tick both
  sides write them from `VehicleWeaponUtils.adjustTurretAngle` → `turretAutoAimFromVector(vehicle, vec)` (player) or
  `turretAutoAimFromUuid` (AI).
- Weapons: `gunDataMap: Map<String, GunData>` keyed by the `Weapons` names in the vehicle JSON. Seats list weapon names.
  `getGunName(seatIndex)` gives the selected one.
- Firing: client `VehicleFireMessage` → server `vehicleShoot(LivingEntity, UUID, Vec3)` (0.8.9-final also has
  `(LivingEntity, String)`, 0.8.9.2 has `(LivingEntity, String, Vec3)` and `(LivingEntity, String, UUID, Vec3)`).
  `canShoot(LivingEntity)` gates the HUD and AI. Some subclasses (M1A2, T90a, Ztz99a, ...) override `vehicleShoot` and
  call `super` after spawning muzzle particles. Shot direction is `getShootVec(Entity, Float)`.

### 2.6 Sync and NBT

Most vehicle state is `EntityDataAccessor`s defined in `VehicleEntity.defineSynchedData` (`HEALTH`, `POWER`, `DELTA_ROT`,
`*_HEALTH`, `*_DAMAGED`, `IS_WRECK`, …). NBT goes through vanilla `readAdditionalSaveData/addAdditionalSaveData`.
**Design choice:** our state is stored in the loader-provided `Entity#getPersistentData()` tag, which Forge/NeoForge
save and load automatically. That avoids remapped vanilla mixin targets. We sync our own compact packet; adding new
`EntityDataAccessor`s to someone else's entity class is fragile.

### 2.7 Wreck system (0.8.9)

When `health <= 0` on the server: `isWreck = true` and `destroy()` (explosion, passenger damage, optional turret
`TurretWreckEntity` on sympathetic detonation, `noWreck` → discard). Wrecks persist, render darkened, and are discarded
at `health <= -maxHealth` (wreckage loot). Repair tools damage wrecks. **Integration:** once `isWreck()` is true our part
system freezes and spawns nothing (SBW's wreck smoke/fire take over); when the hull dies we do nothing extra.

**Airships (0.8.9.2, `Type: AirShip`, `EngineType: AirShip`: Kirov, Happiest Ghast, Air Sheep).** `destroy()` skips the
explosion for airplanes, helicopters and airships. A wrecked airship keeps running `airShipEngine`: with health ≤ 0 its
`liftSpeed` falls by 0.01/tick to -3 and vertical speed is damped by 0.9, so it sinks level at about 0.5 blocks/tick
(`Gravity` is 0). In `baseTick()`, once `onGround() || isInFluidType()` and not yet `sympatheticDetonated`, SBW crashes
or explodes the passengers, fires `vehicleExplosion(DestroyInfo)` (queued one tick) and ejects them; the wreck then
stays until `health <= -maxHealth`. **Integration:** `AirshipCrashHandler` runs from `travel()` RETURN for wrecks.
It adds mid-air blasts and a deterministic nose-down dive (both sides), fires SBW's death explosion itself for wall hits,
cancels `onHurt` while the sequence runs, and removes the wreck after the impact (`generateWreckageLoot()` + `discard()`).
`VehicleType.AIRSHIP` is matched by name since we compile against 0.8.9-final.

### 2.8 Effects and repair

- Particles: `superbwarfare:fire_star` (sparks), `superbwarfare:white_star`, `superbwarfare:rising_smoke`, plus the
  `CustomCloudOption` type. Vanilla `LARGE_SMOKE`, `CAMPFIRE_COSY_SMOKE` and `FLAME` are heavily used. We look up SBW
  particles **by registry id** (version-safe) and fall back to vanilla.
- Sounds: `superbwarfare:hit`, `superbwarfare:turret_burn`, `superbwarfare:repairing`, … We register our own sound events
  (`part_hit`, `track_snap`, `engine_sputter`, `rotor_spin_down`, `fire_loop`) that point at vanilla sound files, so
  resource packs can override them.
- Repair: SBW has the **Repair Tool** (`item.gun.special.RepairToolItem`). Its `onRayHitEntity(...)` heals a non-hostile
  vehicle by `0.5 + 0.25 % max` per hit (and hurts wrecks/enemies). We **extend it**: a mixin on `onRayHitEntity` also
  repairs parts (destroyed first, then the most damaged) at the hit position. In addition, a simple
  `Field Repair Kit` item (configurable, channelled) is provided as an extra.

### 2.9 Rendering and bone hiding

- **0.8.9-final:** every vehicle renderer extends `client.renderer.entity.VehicleRenderer<T> : GeoEntityRenderer<T>`
  (GeckoLib) and overrides `renderRecursively(PoseStack, T, GeoBone, ...)`. Cancelling that call for a bone skips the
  bone and its children → **tracks can be hidden** (`TrackL`/`TrackR` bones exist in every tracked model; wheels are
  `wheelL0Turn`, `wheelR1`, …).
- **0.8.9.2:** renderers extend `GeoVehicleRenderer<T>` using SimpleBedrockModel (`VehicleModelInstance`/`BoneState`).
  The reference addon already hides bones at `TAIL` of `transformCustomModelPart(...)` via `BoneState.visible = false`.
  We do the same (separate `sbw0892` source set compiled against 0.8.9.2).
- The SBW `OBBRenderer` debug view exists. Ours is separate and draws our part boxes colored by state.

---

## 3. Design decisions

### 3.1 Hitboxes: virtual OBBs, no part entities

Part entities are **not** needed. SBW resolves the hit against the whole vehicle and then calls `hurt()`/`onHurt()` with the
projectile as `directEntity`. At that moment the projectile's position and velocity define its path segment
(section 2.3). We raycast that segment, extended by a configurable penetration depth (default 1.5 blocks), against our
own **virtual OBBs**, transformed by SBW's own transform chain: `getTransformFromString("Default" | "Turret" | "Barrel" | ...)`.
That transform is the one SBW uses for its own OBBs, seats and muzzles, so hull yaw/pitch/roll, turret yaw and gun
pitch are all covered and authors can reuse SBW coordinates. The closest intersected part takes the hit. The OBB math is
pure Java in `core`, with reusable buffers and no allocations in the hit test.

### 3.2 Hooks: one jar for both SBW versions, all `remap = false`

| Purpose | Target (both 0.8.9-final and 0.8.9.2) | Injector |
|---|---|---|
| Route hits to parts, hull split | `VehicleEntity.onHurt(FLnet/minecraft/world/entity/Entity;Z)V` | `@ModifyVariable` HEAD (amount), uses `getLastDamageSource()` |
| Disable SBW's built-in 5-part system for defined vehicles | `VehicleEntity.handlePartHealth()V` | `@Inject` HEAD, cancellable |
| Movement effects (engine, tracks, wheels, rotors, propellers, control surfaces) | `VehicleEntity.travel()V` | `@Inject` HEAD (snapshot) + RETURN (apply) |
| Turret ring | `VehicleEntity.setTurretYRot(F)V`, `setTurretXRot(F)V`, `setTurretYRotLock(F)V` | `@ModifyVariable` HEAD (scale / freeze the delta) |
| Main gun can't fire | `VehicleEntity.canShoot(LivingEntity)Z`; `vehicleShoot(...)` overloads | `@Inject` HEAD cancellable; overloads grouped with `@Group(min = 1)`, per-version descriptors `require = 0` |
| Gun accuracy when damaged | `VehicleEntity.getShootVec(Entity;F)Vec3` | `@Inject` RETURN (server only) |
| Repair tool repairs parts | `RepairToolItem.onRayHitEntity(...)` | `@Inject` HEAD |
| Hide destroyed track/wheel bones | 0.8.9-final `VehicleRenderer.renderRecursively(...)`; 0.8.9.2 `GeoVehicleRenderer.transformCustomModelPart(...)` | client mixins, `@Pseudo`, `require = 0` (cosmetic, fail-soft) |

Explosion centre and radius come from the loader `ExplosionEvent.Detonate` event, which SBW's `CustomExplosion` and
vanilla both fire right before applying damage. It is cached for the current tick, and `onHurt` falls back to
`DamageSource#getSourcePosition()` with a radius estimate. All vanilla interaction goes through loader events
(start tracking, reload listeners, explosions, commands, ticks) or public API, so neither loader needs a refmap.

### 3.3 Function disabling (state → effect)

Applied around `travel()` on both sides from synced state. SBW raises the throttle and integrates steering inside the
same `travel()` call, so the throttle is clamped at HEAD and again at RETURN, and the tick's yaw change is scaled at
RETURN against a HEAD snapshot:

- **Engine**: per-tick power damping (0.985 damaged / 0.96 critical) with a deterministic sputter. Destroyed: power
  decays to 0, so ground vehicles coast to a stop and aircraft lose thrust. It catches fire.
- **Track**: damaged side caps power and adds a yaw pull. One track destroyed: power capped at 15 %, strong pull toward
  the broken side, weak pivot only. Both destroyed: immobilized (power 0, no pivot, ground velocity damped).
- **Wheels**: speed loss per destroyed wheel; all wheels on one side destroyed → immobilized; steering pull toward the
  more damaged side.
- **Main rotor**: lift loss (power cap + vertical damping). Destroyed: spin-down plus a terminal-velocity limited
  "controlled crash". **Tail rotor**: yaw drift / uncontrollable spin scaled by rotor speed.
- **Propeller**: thrust reduction / none. **Control surfaces** (optional): pitch/roll rate scaled down.
- **Turret ring**: traverse speed × 0.6 / 0.35, jammed when destroyed. **Main gun**: spread when damaged, can't fire
  when destroyed (only the weapons listed in the part's `weapons`; other weapons keep working).
- **Fuel tank / ammo rack** (off by default): fire, ammo rack has an optional detonation chance.

### 3.4 Interaction with SBW's built-in part system

For vehicles **with** one of our definitions, SBW's 5 built-in part healths are pinned at max and their `*_DAMAGED` flags
stay false (`handlePartHealth` is cancelled). Our system is then the single authority, with no double penalties and no
silent regeneration. Vehicles **without** a definition are untouched and behave exactly like vanilla SBW.

---

## 4. Feasibility notes and deviations

| Request | Status |
|---|---|
| Separate hitbox + health per part, OBBs transformed by hull/turret/gun | ✅ via SBW transforms (3.1) |
| Direct-hit raycast at SBW's hit resolution point | ✅ at `onHurt`. SBW's own resolver is first-hit, so we re-resolve **closest part** along the real projectile path. Hitscan weapons without a projectile entity fall back to the hull |
| Explosions with falloff and shielding | ✅ falloff from the `Detonate` event's centre and radius. Shielding: a part counts as shielded if the line from the explosion centre to it passes through one of SBW's own `Body` OBBs |
| Track visually removed | ✅ both SBW versions (2.9). Wheels can be hidden the same way via `hide_bones` |
| Gun barrel droop | ⚠️ **Not implemented.** Barrel pitch is rendered from `turretXRot`. Freezing it is covered by "turret jammed", but drooping would fight SBW's camera/aim code, so destroyed main guns just lock and smoke |
| Sputter sound / camera shake | ✅ client side, sound plus a small camera shake only for occupants of the affected vehicle |
| Repair via SBW tool | ✅ mixin into `RepairToolItem.onRayHitEntity`; the Field Repair Kit is an extra |
| Data-driven parts, `/reload` | ✅ `data/sbw_warfare_additions/vehicle_parts/<namespace>/<path>.json`, synced to clients |
| Default definitions for every base SBW vehicle | ✅ for all *driveable* vehicles (tanks, APCs, cars, boats, helicopters, planes). Fixed emplacements (Mk42, Mle1934, Bl132, Annihilator, Hpj11, laser/waveforce tower, TOW, Type 63) get turret ring + main gun only. Mortar, drone, wheel chair and assembling table are skipped (no meaningful parts) |
| Data components (1.21) vs NBT | NBT via `getPersistentData()` on both versions, same format, so saves are stable |
