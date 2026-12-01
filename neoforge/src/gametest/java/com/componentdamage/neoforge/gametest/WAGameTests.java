package com.componentdamage.neoforge.gametest;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartDamageHandler;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.PartRuntime;
import com.componentdamage.neoforge.part.WeaponHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In-engine checks of the function-disabling hooks against real SBW vehicles: a NoAI zombie drives, input flags are
 * set the way SBW's input packet sets them, and SBW's own engine code moves the vehicle.
 * Run with {@code ./gradlew :neoforge:runGameTestServer}. Dev only: not part of the release jar.
 */
@GameTestHolder(WAConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WAGameTests {
    private static final String ARENA = "arena"; // resolved in the holder namespace: sbw_component_damage:arena
    private static final BlockPos START = new BlockPos(8, 2, 8);

    private WAGameTests() {
    }

    // ---------------------------------------------------------------------------------------------------------------
    // helpers
    // ---------------------------------------------------------------------------------------------------------------

    private static VehicleEntity spawnVehicle(GameTestHelper helper, String id, BlockPos pos) {
        EntityType<?> type = EntityType.byString(id).orElseThrow(() -> new IllegalStateException("missing " + id));
        Entity e = helper.spawn(type, pos);
        if (!(e instanceof VehicleEntity vehicle)) throw new IllegalStateException(id + " is not a VehicleEntity");
        vehicle.setYRot(0f);
        vehicle.setEnergy(vehicle.getMaxEnergy());
        return vehicle;
    }

    private static Zombie seatDriver(GameTestHelper helper, VehicleEntity vehicle) {
        Zombie driver = helper.spawn(EntityType.ZOMBIE, START.above(3));
        driver.setNoAi(true);
        driver.setInvulnerable(true);
        driver.startRiding(vehicle, true);
        return driver;
    }

    private static VehicleParts parts(GameTestHelper helper, VehicleEntity vehicle) {
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null) helper.fail("no part definition for " + PartManager.vehicleId(vehicle));
        return parts;
    }

    private static void destroy(VehicleEntity vehicle, VehicleParts parts, String partId) {
        int i = parts.definition().indexOf(partId);
        if (i < 0) throw new IllegalStateException("no part " + partId);
        parts.damage(i, 1.0e6f);
        PartManager.commit(vehicle, parts);
    }

    /** Holds the throttle (and optionally steering) for {@code ticks}, then checks the result. */
    private static void drive(GameTestHelper helper, VehicleEntity vehicle, int ticks, boolean left, Runnable check) {
        for (int t = 0; t < ticks; t++) {
            helper.runAfterDelay(t, () -> {
                vehicle.setForwardInputDown(true);
                vehicle.setLeftInputDown(left);
            });
        }
        helper.runAfterDelay(ticks, check);
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // tracks and engine
    // ---------------------------------------------------------------------------------------------------------------

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void healthyTankDrives(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        seatDriver(helper, tank);
        Vec3 start = tank.position();
        drive(helper, tank, 100, false, () -> {
            double moved = horizontal(start, tank.position());
            if (moved < 2.0) helper.fail("healthy tank only moved " + moved);
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void bothTracksDestroyedImmobilizes(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        seatDriver(helper, tank);
        VehicleParts parts = parts(helper, tank);
        destroy(tank, parts, "track_left");
        destroy(tank, parts, "track_right");
        Vec3 start = tank.position();
        float yaw = tank.getYRot();
        drive(helper, tank, 100, true, () -> {
            double moved = horizontal(start, tank.position());
            float turned = Math.abs(tank.getYRot() - yaw);
            if (moved > 0.3) helper.fail("immobilized tank moved " + moved);
            if (turned > 1f) helper.fail("immobilized tank turned " + turned);
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void oneTrackDestroyedPullsAndSlows(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        seatDriver(helper, tank);
        VehicleParts parts = parts(helper, tank);
        destroy(tank, parts, "track_left");
        Vec3 start = tank.position();
        float yaw = tank.getYRot();
        drive(helper, tank, 100, false, () -> {
            // A healthy M1A2 covers ~36 blocks in this window; one track left means a slow crawl that veers off
            double moved = horizontal(start, tank.position());
            float pulled = Math.abs(net.minecraft.util.Mth.wrapDegrees(tank.getYRot() - yaw));
            if (moved > 14.0) helper.fail("tank with a broken track still moved " + moved);
            if (pulled < 20f) helper.fail("broken track did not pull the tank off course: " + pulled);
            if (parts.state(parts.definition().indexOf("track_left")) != PartState.DESTROYED) helper.fail("track not destroyed");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 260)
    public static void engineDestroyedCoastsToStop(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        seatDriver(helper, tank);
        VehicleParts parts = parts(helper, tank);
        // Build up speed, kill the engine while the throttle stays pressed, and the tank must stop
        drive(helper, tank, 60, false, () -> destroy(tank, parts, "engine"));
        for (int t = 60; t < 200; t++) {
            helper.runAfterDelay(t, () -> tank.setForwardInputDown(true));
        }
        helper.runAfterDelay(200, () -> {
            double speed = tank.getDeltaMovement().horizontalDistance();
            if (Math.abs(tank.getPower()) > 0.01f) helper.fail("engine dead but power " + tank.getPower());
            if (speed > 0.02) helper.fail("engine dead but still moving at " + speed);
            if (!parts.burning(parts.definition().indexOf("engine"))) helper.fail("destroyed engine is not burning");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 60)
    public static void vehicleHealthFollowsParts(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        destroy(tank, parts, "track_left");
        helper.runAfterDelay(1, () -> {
            // Wheels and tracks don't count toward the vehicle's health
            if (tank.getHealth() < tank.getMaxHealth() - 0.5f) helper.fail("destroyed track lowered vehicle health to " + tank.getHealth());
            destroy(tank, parts, "engine");
        });
        helper.runAfterDelay(3, () -> {
            float expected = tank.getMaxHealth() * com.componentdamage.core.damage.DamageModel.vehicleHealthFraction(parts);
            if (tank.getHealth() >= tank.getMaxHealth() - 1f) helper.fail("destroyed engine did not lower vehicle health");
            if (Math.abs(tank.getHealth() - expected) > 0.5f) helper.fail("health " + tank.getHealth() + " != " + expected);
            // An unrouted hit lands on the body (lava: the M1A2 is immune to melee; SBW ignores attacker-less damage)
            int body = parts.definition().indexOf("body");
            float before = parts.health(body);
            Zombie attacker = helper.spawn(EntityType.ZOMBIE, START.above(4));
            tank.hurt(tank.damageSources().source(net.minecraft.world.damagesource.DamageTypes.LAVA, attacker), 40f);
            if (parts.health(body) >= before) helper.fail("generic damage did not reach the body");
            destroy(tank, parts, "body");
        });
        helper.runAfterDelay(7, () -> {
            if (!tank.isWreck()) helper.fail("vehicle survived a destroyed body (health " + tank.getHealth() + ")");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 40)
    public static void destroyedTrackNeedsSbwTrack(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        int track = parts.definition().indexOf("track_left");
        int engine = parts.definition().indexOf("engine");
        destroy(tank, parts, "track_left");
        parts.damage(engine, parts.maxHealth(engine) * 0.5f);
        PartManager.commit(tank, parts);
        com.componentdamage.neoforge.part.RepairHandler.repairKit(tank);
        if (parts.health(track) > 0) helper.fail("field repair kit revived a destroyed track");
        if (parts.health(engine) <= parts.maxHealth(engine) * 0.5f) helper.fail("kit did not repair the engine");
        // SBW Track item, looking at the tank from its left side: picks the left track, then fits it
        Vec3 eye = tank.position().add(6, 1.5, 0);
        int target = com.componentdamage.neoforge.part.RepairHandler.destroyedTrack(tank, eye, tank.position().subtract(eye).normalize());
        if (target != track) helper.fail("looking at the left side did not pick the destroyed left track");
        com.componentdamage.neoforge.part.RepairHandler.fitTrack(tank, target);
        if (parts.health(track) < parts.maxHealth(track)) helper.fail("SBW track did not replace the destroyed track");
        helper.succeed();
    }

    @GameTest(template = ARENA, timeoutTicks = 60)
    public static void sbwDamageDisplayMirrorsParts(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        int track = parts.definition().indexOf("track_left");
        parts.damage(track, parts.maxHealth(track) * 0.5f);
        PartManager.commit(tank, parts);
        destroy(tank, parts, "engine");
        helper.runAfterDelay(3, () -> {
            // SBW's land vehicle HUD draws these values; its *_DAMAGED flags (movement penalties) must stay off
            float left = tank.getLeftWheelHealth() / tank.getWheelMaxHealth();
            if (Math.abs(left - 0.5f) > 0.02f) helper.fail("left track display shows " + left + ", expected 0.5");
            if (tank.getRightWheelHealth() < tank.getWheelMaxHealth() * 0.99f) helper.fail("right track display not full");
            if (tank.getMainEngineHealth() > 0.01f) helper.fail("destroyed engine displays " + tank.getMainEngineHealth());
            if (tank.getLeftWheelDamaged() || tank.getMainEngineDamaged()) helper.fail("SBW damage flags were set");
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------------------------------------------------------
    // turret ring and main gun
    // ---------------------------------------------------------------------------------------------------------------

    private static void traverseTurret(GameTestHelper helper, VehicleEntity tank, Runnable check) {
        for (int t = 0; t < 30; t++) {
            // Aim 90 degrees to the right through SBW's own aiming code (VehicleWeaponUtils.turretAutoAimFromVector)
            helper.runAfterDelay(t, () -> tank.turretAutoAimFromVector(new Vec3(-1, 0, 0)));
        }
        helper.runAfterDelay(30, check);
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void healthyTurretTraverses(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        traverseTurret(helper, tank, () -> {
            if (Math.abs(tank.getTurretYRot()) < 5f) helper.fail("healthy turret did not traverse: " + tank.getTurretYRot());
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void destroyedTurretRingJams(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        destroy(tank, parts, "turret_ring");
        float before = tank.getTurretYRot();
        traverseTurret(helper, tank, () -> {
            if (Math.abs(tank.getTurretYRot() - before) > 0.01f) helper.fail("jammed turret moved to " + tank.getTurretYRot());
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void thrownOffTurretIsSbwWreck(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        PartDamageHandler.damagePart(tank, parts, parts.definition().indexOf("turret_ring"), 1.0e6f);
        PartDamageHandler.damagePart(tank, parts, parts.definition().indexOf("turret_ring"), 1.0e6f);
        helper.runAfterDelay(5, () -> {
            var wrecks = helper.getLevel().getEntitiesOfClass(com.atsuishio.superbwarfare.entity.vehicle.TurretWreckEntity.class,
                    tank.getBoundingBox().inflate(6)).stream().filter(w -> "superbwarfare:m_1a_2".equals(w.getVehicleName())).toList();
            if (wrecks.size() != 1) helper.fail("SBW turret wrecks: " + wrecks.size());
            if (!tank.getSympatheticDetonated()) helper.fail("the hull still shows its turret");
            if (!com.componentdamage.neoforge.part.SbwTurretWreck.alreadyThrown(tank)) helper.fail("a dying hull would throw a second turret");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void deadHullKeepsTurret(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        destroy(tank, parts(helper, tank), "body");
        helper.runAfterDelay(20, () -> {
            var wrecks = helper.getLevel().getEntitiesOfClass(com.atsuishio.superbwarfare.entity.vehicle.TurretWreckEntity.class,
                    tank.getBoundingBox().inflate(6)).stream().filter(w -> "superbwarfare:m_1a_2".equals(w.getVehicleName())).toList();
            if (!wrecks.isEmpty()) helper.fail("a dead hull threw its turret");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void deadHullThrowsWeakTurret(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        for (String id : new String[]{"turret_ring", "main_gun"}) {
            int i = parts.definition().indexOf(id);
            PartDamageHandler.damagePart(tank, parts, i, parts.maxHealth(i) * 0.8f);
        }
        helper.runAfterDelay(10, () -> destroy(tank, parts, "body"));
        helper.runAfterDelay(40, () -> {
            var wrecks = helper.getLevel().getEntitiesOfClass(com.atsuishio.superbwarfare.entity.vehicle.TurretWreckEntity.class,
                    tank.getBoundingBox().inflate(12)).stream().filter(w -> "superbwarfare:m_1a_2".equals(w.getVehicleName())).toList();
            if (wrecks.size() != 1) helper.fail("SBW turret wrecks: " + wrecks.size());
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void lethalHitKeepsTurret(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        // One hit takes the ring and the body together: the dying hull keeps its turret (main gun is still healthy)
        for (String id : new String[]{"turret_ring", "body"}) {
            int i = parts.definition().indexOf(id);
            PartDamageHandler.onChange(tank, parts, parts.damage(i, 1.0e6f));
        }
        com.componentdamage.neoforge.part.PartManager.commit(tank, parts);
        helper.runAfterDelay(20, () -> {
            var wrecks = helper.getLevel().getEntitiesOfClass(com.atsuishio.superbwarfare.entity.vehicle.TurretWreckEntity.class,
                    tank.getBoundingBox().inflate(6)).stream().filter(w -> "superbwarfare:m_1a_2".equals(w.getVehicleName())).toList();
            if (!wrecks.isEmpty()) helper.fail("a lethal hit threw the turret");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void thrownTurretLandsUpright(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        VehicleParts parts = parts(helper, tank);
        PartDamageHandler.damagePart(tank, parts, parts.definition().indexOf("turret_ring"), 1.0e6f);
        helper.runAfterDelay(100, () -> {
            var wrecks = helper.getLevel().getEntitiesOfClass(com.atsuishio.superbwarfare.entity.vehicle.TurretWreckEntity.class,
                    tank.getBoundingBox().inflate(12)).stream().filter(w -> "superbwarfare:m_1a_2".equals(w.getVehicleName())).toList();
            if (wrecks.size() != 1) helper.fail("SBW turret wrecks: " + wrecks.size());
            if (wrecks.get(0).getUpVec(1f).y < 0.5) helper.fail("turret landed on its back: up " + wrecks.get(0).getUpVec(1f));
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 60)
    public static void speedboatTurretStaysOn(GameTestHelper helper) {
        VehicleEntity boat = spawnVehicle(helper, "superbwarfare:speedboat", START);
        VehicleParts parts = parts(helper, boat);
        destroy(boat, parts, "turret");
        helper.runAfterDelay(2, () -> {
            if (parts.turretOff()) helper.fail("speedboat turret was thrown off");
            if (!WeaponHandler.disabled(boat, "MachineGun")) helper.fail("machine gun of the broken turret still fires");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 60)
    public static void brokenWeaponLeavesLoadout(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        Zombie gunner = seatDriver(helper, tank);
        VehicleParts parts = parts(helper, tank);
        helper.runAfterDelay(1, () -> {
            if (!"Cannon".equals(WeaponHandler.weaponOf(tank, gunner))) helper.fail("gunner did not start on the cannon");
            destroy(tank, parts, "main_gun");
        });
        helper.runAfterDelay(4, () -> {
            String now = WeaponHandler.weaponOf(tank, gunner);
            if (now == null || "Cannon".equals(now)) helper.fail("broken cannon still selected: " + now);
            int seat = tank.getSeatIndex(gunner);
            tank.changeWeapon(seat, 1, true);
            if ("Cannon".equals(WeaponHandler.weaponOf(tank, gunner))) helper.fail("weapon switching selected the broken cannon");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 60)
    public static void destroyedMainGunDisablesOnlyItsWeapon(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        Zombie gunner = seatDriver(helper, tank);
        VehicleParts parts = parts(helper, tank);
        destroy(tank, parts, "main_gun");
        helper.runAfterDelay(2, () -> {
            if (!WeaponHandler.disabled(tank, "Cannon")) helper.fail("cannon still enabled");
            if (WeaponHandler.disabled(tank, "MachineGun")) helper.fail("coaxial machine gun was disabled too");
            String selected = WeaponHandler.weaponOf(tank, gunner);
            if ("Cannon".equals(selected) && tank.canShoot(gunner)) helper.fail("canShoot true with the main gun destroyed");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 60)
    public static void destroyedWeaponLeavesLoadoutUntilRepaired(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        Zombie gunner = seatDriver(helper, tank);
        int seat = tank.getSeatIndex(gunner);
        VehicleParts parts = parts(helper, tank);
        java.util.List<String> all = new java.util.ArrayList<>();
        for (int i = 0; tank.getGunName(seat, i) != null && i < 64; i++) all.add(tank.getGunName(seat, i));
        int cannon = all.indexOf("Cannon");
        if (cannon < 0 || all.size() < 2) throw new IllegalStateException("tank loadout changed: " + all);
        tank.setWeaponIndex(seat, cannon);
        destroy(tank, parts, "main_gun");
        helper.runAfterDelay(2, () -> {
            java.util.List<String> shown = WeaponHandler.visibleWeapons(tank, all);
            if (shown.contains("Cannon") || shown.size() != all.size() - 1) helper.fail("cannon still listed: " + shown);
            if ("Cannon".equals(tank.getGunName(seat))) helper.fail("destroyed cannon still selected");
            int sel = WeaponHandler.visibleIndex(tank, seat, tank.getWeaponIndex(seat));
            if (WeaponHandler.realIndex(tank, seat, sel) != tank.getWeaponIndex(seat)) helper.fail("HUD slot mapping is off");
            int i = parts.definition().indexOf("main_gun");
            parts.setHealth(i, parts.maxHealth(i));
            PartManager.commit(tank, parts);
            helper.runAfterDelay(2, () -> {
                if (!WeaponHandler.visibleWeapons(tank, all).contains("Cannon")) helper.fail("repaired cannon not back");
                helper.succeed();
            });
        });
    }

    // ---------------------------------------------------------------------------------------------------------------
    // helicopter
    // ---------------------------------------------------------------------------------------------------------------

    private static VehicleEntity hoveringHeli(GameTestHelper helper) {
        VehicleEntity heli = spawnVehicle(helper, "superbwarfare:ah_6", START.above(5));
        seatDriver(helper, heli);
        heli.setPower(0.1f);
        heli.setSynchedPropellerRot(0.1f);
        heli.setEngineStart(true);
        heli.setEngineStartOver(true);
        heli.setNoGravity(false);
        return heli;
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void destroyedRotorStopsTurning(GameTestHelper helper) {
        VehicleEntity heli = hoveringHeli(helper);
        VehicleParts parts = parts(helper, heli);
        helper.runAfterDelay(5, () -> destroy(heli, parts, "main_rotor"));
        float[] frozen = new float[1];
        helper.runAfterDelay(7, () -> frozen[0] = heli.getPropellerRot());
        for (int t = 7; t < 30; t++) {
            // Keep the throttle up: the rotor must stay still anyway
            helper.runAfterDelay(t, () -> heli.setForwardInputDown(true));
        }
        helper.runAfterDelay(30, () -> {
            if (heli.getPropellerRot() != frozen[0]) helper.fail("destroyed rotor still turning: " + frozen[0] + " -> " + heli.getPropellerRot());
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void tailRotorDestroyedSpiralsDown(GameTestHelper helper) {
        VehicleEntity heli = hoveringHeli(helper);
        VehicleParts parts = parts(helper, heli);
        destroy(heli, parts, "tail_rotor");
        float yaw = heli.getYRot();
        double y = heli.getY();
        helper.runAfterDelay(30, () -> {
            float turned = Math.abs(net.minecraft.util.Mth.wrapDegrees(heli.getYRot() - yaw));
            if (turned < 5f || turned > 150f) helper.fail("tail rotor spin-out should build slowly, turned " + turned);
        });
        helper.runAfterDelay(80, () -> {
            if (heli.getY() > y - 0.5) helper.fail("helicopter without tail rotor did not sink: " + (heli.getY() - y));
            helper.succeed();
        });
    }

    @GameTest(template = ARENA)
    public static void propellerItemsFitMatchingRotor(GameTestHelper helper) {
        VehicleEntity heli = spawnVehicle(helper, "superbwarfare:ah_6", START);
        VehicleParts parts = parts(helper, heli);
        destroy(heli, parts, "tail_rotor");
        destroy(heli, parts, "main_rotor");
        var small = com.componentdamage.neoforge.part.TrackFittingHandler.fits(item("propeller"));
        var large = com.componentdamage.neoforge.part.TrackFittingHandler.fits(item("large_propeller"));
        if (small == null || large == null) helper.fail("propeller items not recognised");
        Vec3 eye = heli.position().add(0, 10, 0), down = new Vec3(0, -1, 0);
        int s = com.componentdamage.neoforge.part.RepairHandler.destroyedPart(heli, eye, down, small);
        int l = com.componentdamage.neoforge.part.RepairHandler.destroyedPart(heli, eye, down, large);
        if (s != parts.definition().indexOf("tail_rotor")) helper.fail("Propeller should fit the tail rotor, got " + s);
        if (l != parts.definition().indexOf("main_rotor")) helper.fail("Large Propeller should fit the main rotor, got " + l);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void motorItemsFitMatchingEngine(GameTestHelper helper) {
        VehicleEntity heli = spawnVehicle(helper, "superbwarfare:ah_6", START);
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:t_90a", START);
        VehicleParts hp = parts(helper, heli), tp = parts(helper, tank);
        destroy(heli, hp, "engine");
        destroy(tank, tp, "engine");
        var motor = com.componentdamage.neoforge.part.TrackFittingHandler.fits(item("motor"));
        var large = com.componentdamage.neoforge.part.TrackFittingHandler.fits(item("large_motor"));
        if (motor == null || large == null) helper.fail("motor items not recognised");
        if (!motor.test(hp.part(hp.definition().indexOf("engine")))) helper.fail("Motor should fit the AH-6 engine");
        if (large.test(hp.part(hp.definition().indexOf("engine")))) helper.fail("Large Motor should not fit the AH-6 engine");
        if (!large.test(tp.part(tp.definition().indexOf("engine")))) helper.fail("Large Motor should fit the T-90A engine");
        if (motor.test(tp.part(tp.definition().indexOf("engine")))) helper.fail("Motor should not fit the T-90A engine");
        helper.succeed();
    }

    private static net.minecraft.world.item.ItemStack item(String sbwId) {
        return new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, sbwId)));
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void mainRotorDestroyedLosesLift(GameTestHelper helper) {
        VehicleEntity heli = hoveringHeli(helper);
        VehicleParts parts = parts(helper, heli);
        destroy(heli, parts, "main_rotor");
        double y = heli.getY();
        helper.runAfterDelay(20, () -> {
            if (heli.getY() > y - 0.5) helper.fail("helicopter without main rotor did not descend: " + (heli.getY() - y));
            if (heli.getDeltaMovement().y < -0.6) helper.fail("descent not limited: " + heli.getDeltaMovement().y);
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------------------------------------------------------
    // airship (SBW 0.8.9.2+; skipped on older SBW, which has no airships)
    // ---------------------------------------------------------------------------------------------------------------

    private static VehicleEntity mannedAirSheep(GameTestHelper helper) {
        if (EntityType.byString("superbwarfare:air_sheep").isEmpty()) return null;
        VehicleEntity sheep = spawnVehicle(helper, "superbwarfare:air_sheep", START.above(8));
        // A pilot switches off SBW's unmanned auto-landing, so the airship just holds its height
        seatDriver(helper, sheep);
        return sheep;
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void healthyAirshipHoldsHeight(GameTestHelper helper) {
        VehicleEntity sheep = mannedAirSheep(helper);
        if (sheep == null) {
            helper.succeed();
            return;
        }
        parts(helper, sheep);
        double[] y = new double[1];
        helper.runAfterDelay(10, () -> y[0] = sheep.getY());
        helper.runAfterDelay(40, () -> {
            if (Math.abs(sheep.getY() - y[0]) > 0.5) helper.fail("healthy airship drifted " + (sheep.getY() - y[0]));
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void balloonDestroyedDropsBasketThatBlowsUp(GameTestHelper helper) {
        VehicleEntity sheep = mannedAirSheep(helper);
        if (sheep == null) {
            helper.succeed();
            return;
        }
        VehicleParts parts = parts(helper, sheep);
        double[] y = new double[1];
        double[] minDy = new double[1];
        helper.runAfterDelay(10, () -> {
            y[0] = sheep.getY();
            destroy(sheep, parts, "balloon");
        });
        helper.onEachTick(() -> {
            if (!sheep.isRemoved()) minDy[0] = Math.min(minDy[0], sheep.getDeltaMovement().y);
        });
        helper.succeedWhen(() -> {
            if (!sheep.isRemoved()) helper.fail("basket without balloon still there");
            if (minDy[0] > -0.4) helper.fail("basket did not fall: fastest " + minDy[0]);
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void basketDestroyedFreesBalloonThatRises(GameTestHelper helper) {
        VehicleEntity sheep = mannedAirSheep(helper);
        if (sheep == null) {
            helper.succeed();
            return;
        }
        VehicleParts parts = parts(helper, sheep);
        double[] y = new double[1];
        double[] maxY = {-1e9};
        helper.runAfterDelay(10, () -> {
            y[0] = sheep.getY();
            destroy(sheep, parts, "body");
        });
        helper.onEachTick(() -> {
            if (!sheep.isRemoved()) maxY[0] = Math.max(maxY[0], sheep.getY());
        });
        helper.runAfterDelay(30, () -> {
            if (sheep.isRemoved() && maxY[0] < y[0] + 1.0) helper.fail("balloon was destroyed instead of rising");
            if (maxY[0] < y[0] + 3.0) helper.fail("freed balloon did not rise: " + (maxY[0] - y[0]));
            if (!sheep.getPassengers().isEmpty()) helper.fail("pilot still on the freed balloon");
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------------------------------------------------------
    // airship crash (SBW 0.8.9.2 only; its own batch because the death explosions are big)
    // ---------------------------------------------------------------------------------------------------------------

    @GameTest(template = ARENA, timeoutTicks = 600, batch = "airship_crash")
    public static void airshipDestroyedInAirDivesAndIsRemoved(GameTestHelper helper) {
        if (EntityType.byString("superbwarfare:happiest_ghast").isEmpty()) {
            helper.succeed(); // SBW 0.8.9-final has no airships
            return;
        }
        VehicleEntity ship = spawnVehicle(helper, "superbwarfare:happiest_ghast", START.above(30));
        float[] maxPitch = new float[1];
        boolean[] started = new boolean[1];
        helper.runAfterDelay(2, () -> ship.setHealth(0f));
        helper.onEachTick(() -> {
            if (ship.isRemoved()) return;
            PartRuntime rt = PartManager.runtime(ship);
            if (rt.crashTick >= 0) started[0] = true;
            if (rt.impactTick < 0) maxPitch[0] = Math.max(maxPitch[0], ship.getXRot());
        });
        helper.succeedWhen(() -> {
            if (!ship.isRemoved()) helper.fail("airship wreck still there");
            if (!started[0]) helper.fail("crash sequence never started");
            if (maxPitch[0] < 10f) helper.fail("airship did not dive nose first: max pitch " + maxPitch[0]);
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void allWheelsDestroyedImmobilizes(GameTestHelper helper) {
        VehicleEntity lav = spawnVehicle(helper, "superbwarfare:lav_150", START);
        seatDriver(helper, lav);
        VehicleParts parts = parts(helper, lav);
        for (int i = 0; i < parts.size(); i++) {
            if (parts.part(i).type() == com.componentdamage.core.part.PartType.WHEEL) destroy(lav, parts, parts.part(i).id());
        }
        Vec3 start = lav.position();
        float yaw = lav.getYRot();
        drive(helper, lav, 100, true, () -> {
            double moved = horizontal(start, lav.position());
            float turned = Math.abs(net.minecraft.util.Mth.wrapDegrees(lav.getYRot() - yaw));
            System.out.println("WA-DIAG wheelless moved=" + moved + " turned=" + turned);
            if (moved > 0.3) helper.fail("wheelless vehicle moved " + moved);
            if (turned > 1f) helper.fail("wheelless vehicle turned " + turned);
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void wheellessVehicleRestsOnHull(GameTestHelper helper) {
        VehicleEntity lav = spawnVehicle(helper, "superbwarfare:lav_150", START);
        double[] startY = new double[1];
        helper.runAfterDelay(40, () -> {
            startY[0] = lav.getY();
            VehicleParts parts = parts(helper, lav);
            for (int i = 0; i < parts.size(); i++) {
                if (parts.part(i).type() == com.componentdamage.core.part.PartType.WHEEL) destroy(lav, parts, parts.part(i).id());
            }
        });
        helper.runAfterDelay(150, () -> {
            double drop = startY[0] - lav.getY();
            // The LAV-150's hull underside sits 0.625 above the ground on its wheels
            if (drop < 0.5) helper.fail("hull did not settle: dropped " + drop);
            if (lav.getBoundingBox().minY < startY[0] - 0.2) helper.fail("collision box sank into the ground: " + lav.getBoundingBox());
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 260)
    public static void wheellessHullTipsOffEdge(GameTestHelper helper) {
        VehicleEntity lav = spawnVehicle(helper, "superbwarfare:lav_150", START);
        double[] start = new double[2];
        helper.runAfterDelay(40, () -> {
            VehicleParts parts = parts(helper, lav);
            for (int i = 0; i < parts.size(); i++) {
                if (parts.part(i).type() == com.componentdamage.core.part.PartType.WHEEL) destroy(lav, parts, parts.part(i).id());
            }
        });
        helper.runAfterDelay(100, () -> {
            start[0] = lav.getX();
            start[1] = lav.getY();
            // Take the floor away under the vehicle's +x half (the floor is the layer under START)
            BlockPos floor = START.below();
            for (int dx = 1; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
                for (int dy = 0; dy >= -1; dy--) helper.setBlock(floor.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.AIR);
            }
        });
        helper.runAfterDelay(250, () -> {
            System.out.println("WA-DIAG edge x " + start[0] + " -> " + lav.getX() + " y " + start[1] + " -> " + lav.getY()
                    + " roll=" + PartManager.runtime(lav).edgeRoll + " pitch=" + PartManager.runtime(lav).edgePitch);
            if (lav.getY() > start[1] - 0.5 && Math.abs(lav.getX() - start[0]) < 0.5) helper.fail("hull stayed on the edge");
            helper.succeed();
        });
    }

    @GameTest(template = ARENA, timeoutTicks = 40)
    public static void developerApiReadsDamagesAndNotifies(GameTestHelper helper) {
        VehicleEntity tank = spawnVehicle(helper, "superbwarfare:m_1a_2", START);
        if (!com.componentdamage.neoforge.api.ComponentDamageAPI.hasParts(tank)) helper.fail("API sees no parts");
        var list = com.componentdamage.neoforge.api.ComponentDamageAPI.getParts(tank);
        if (list.isEmpty()) helper.fail("API returned no parts");
        String id = list.get(0).id();
        int[] events = {0};
        com.componentdamage.api.PartChangeListener l = (v, p, before, after) -> {
            if (v == tank && p.id().equals(id) && after == PartState.DESTROYED) events[0]++;
        };
        com.componentdamage.neoforge.api.ComponentDamageAPI.registerListener(l);
        try {
            if (!com.componentdamage.neoforge.api.ComponentDamageAPI.damagePart(tank, id, 1e6f)) helper.fail("damagePart did nothing");
            var info = com.componentdamage.neoforge.api.ComponentDamageAPI.getPart(tank, id).orElseThrow();
            if (info.state() != PartState.DESTROYED) helper.fail("part not destroyed: " + info.state());
            if (events[0] != 1) helper.fail("listener fired " + events[0] + " times");
            com.componentdamage.neoforge.api.ComponentDamageAPI.repairAll(tank);
            if (com.componentdamage.neoforge.api.ComponentDamageAPI.getPart(tank, id).orElseThrow().fraction() < 1f) helper.fail("repairAll failed");
            if (com.componentdamage.neoforge.api.ComponentDamageAPI.damagePart(tank, "no_such_part", 5f)) helper.fail("unknown part accepted");
        } finally {
            com.componentdamage.neoforge.api.ComponentDamageAPI.unregisterListener(l);
        }
        helper.succeed();
    }
}
