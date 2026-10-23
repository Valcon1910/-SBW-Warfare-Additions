package com.componentdamage.core;

import com.componentdamage.core.config.WAConfig;
import com.componentdamage.core.damage.DamageModel;
import com.componentdamage.core.damage.ModifierCalculator;
import com.componentdamage.core.damage.Modifiers;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.componentdamage.core.definition.DefinitionParser;
import com.componentdamage.core.definition.VehicleDefinition;
import com.componentdamage.core.effect.AirshipCrash;
import com.componentdamage.core.math.Obb;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.TrackFitting;
import com.componentdamage.core.part.VehicleParts;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class CoreTest {
    static final String TANK = """
            {
              "parts": [
                {"id": "track_left", "type": "TRACK_LEFT", "center": [1.8, 0.8, 0], "size": [0.9, 1.6, 8], "max_health": 100, "hide_bones": ["TrackL"]},
                {"id": "track_right", "type": "TRACK_RIGHT", "center": [-1.8, 0.8, 0], "size": [0.9, 1.6, 8], "max_health": 100},
                {"id": "engine", "type": "ENGINE", "center": [0, 1.5, -4], "size": [2, 1, 1.5], "max_health": 80, "armor": 5},
                {"id": "turret_ring", "type": "TURRET_RING", "center": [0, 0.3, 0], "size": [3, 0.6, 3], "attached_to": "turret"},
                {"id": "main_gun", "type": "MAIN_GUN", "center": [0, 0, 2.5], "size": [0.4, 0.4, 4], "attached_to": "gun", "weapons": ["Cannon"]},
                {"id": "bad", "type": "NOPE", "center": [0, 0, 0], "size": [1, 1, 1]}
              ]
            }
            """;

    static final double[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    static VehicleParts tank() {
        List<String> warnings = new ArrayList<>();
        VehicleDefinition def = DefinitionParser.parse("superbwarfare:m_1a_2", TANK, warnings::add);
        assertNotNull(def);
        assertEquals(1, warnings.size(), "the unknown type is skipped with one warning");
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        for (int i = 0; i < parts.size(); i++) parts.obb(i).set(IDENTITY, parts.part(i));
        return parts;
    }

    @Test
    void parsesDefinition() {
        VehicleParts parts = tank();
        assertEquals(5, parts.size());
        assertEquals("superbwarfare:m_1a_2", parts.definition().vehicleId());
        assertEquals(PartType.TRACK_LEFT, parts.part(0).type());
        assertEquals("Turret", parts.part(3).transform());
        assertEquals("Barrel", parts.part(4).transform());
        assertEquals(List.of("TrackL"), parts.part(0).hideBones());
        assertEquals("superbwarfare:m_1a_2", DefinitionParser.vehicleIdFromPath("superbwarfare/m_1a_2"));
    }

    @Test
    void obbClipAndDistance() {
        Obb box = new Obb().setAxisAligned(0, 0, 0, 1, 1, 1);
        assertEquals(0.25, box.clip(-3, 0, 0, 5, 0, 0), 1e-9);
        assertEquals(-1, box.clip(-3, 2, 0, 5, 2, 0));
        assertEquals(0.0, box.clip(0, 0, 0, 5, 0, 0), 1e-9, "start inside");
        assertEquals(4.0, box.distanceSq(3, 0, 0), 1e-9);
        assertTrue(box.contains(0.5, -0.5, 0.9));
    }

    @Test
    void rotatedTransformMovesBox() {
        // 90 degrees about Y (column-major): x' = z, z' = -x, plus a translation of (10, 0, 0)
        double[] m = {0, 0, -1, 0, 0, 1, 0, 0, 1, 0, 0, 0, 10, 0, 0, 1};
        VehicleParts parts = tank();
        Obb o = parts.obb(0).set(m, parts.part(0)); // centre (1.8, 0.8, 0) -> (10, 0.8, -1.8)
        assertEquals(10, o.cx, 1e-9);
        assertEquals(-1.8, o.cz, 1e-9);
        assertTrue(o.contains(10, 0.8, -1.8));
        assertTrue(o.contains(13.9, 0.8, -1.8), "track length now runs along world x");
    }

    @Test
    void closestPartWins() {
        VehicleParts parts = tank();
        DamageModel.SegmentHit hit = new DamageModel.SegmentHit();
        // Shot from the left side at track height passes the left track first, then (hull) the right track
        assertTrue(DamageModel.closestPartOnSegment(parts, 10, 0.8, 0, -10, 0.8, 0, hit));
        assertEquals("track_left", parts.part(hit.part).id());
        // Shot from behind at engine height hits the engine
        assertTrue(DamageModel.closestPartOnSegment(parts, 0, 1.5, -20, 0, 1.5, 0, hit));
        assertEquals("engine", parts.part(hit.part).id());
    }

    @Test
    void statesAndArmor() {
        VehicleParts parts = tank();
        int engine = parts.definition().indexOf("engine");
        assertEquals(0f, DamageModel.directPartDamage(parts.part(engine), 4f, WAConfig.get()), "armor absorbs small hits");
        assertEquals(15f, DamageModel.directPartDamage(parts.part(engine), 20f, WAConfig.get()));
        parts.damage(engine, 40); // 40/80
        assertEquals(PartState.DAMAGED, parts.state(engine));
        parts.damage(engine, 25); // 15/80
        assertEquals(PartState.CRITICAL, parts.state(engine));
        VehicleParts.Change c = parts.damage(engine, 100);
        assertTrue(c.becameDestroyed());
        assertTrue(c.ignited(), "destroyed engine catches fire");
        assertTrue(parts.burning(engine));
        assertTrue(parts.repair(engine, 1f));
        assertFalse(parts.burning(engine), "repair puts the fire out");
        assertTrue(parts.fraction(engine) >= 0.3f - 1e-6, "destroyed parts come back at the minimum fraction");
    }

    @Test
    void brokenWheelsLean() {
        VehicleDefinition def = DefinitionParser.parse("test:car", """
                {"parts": [
                  {"id": "wl0", "type": "WHEEL_LEFT", "center": [1, 0.5, 1], "size": [0.5, 1, 1]},
                  {"id": "wl1", "type": "WHEEL_LEFT", "center": [1, 0.5, -1], "size": [0.5, 1, 1]},
                  {"id": "wr0", "type": "WHEEL_RIGHT", "center": [-1, 0.5, 1], "size": [0.5, 1, 1]},
                  {"id": "wr1", "type": "WHEEL_RIGHT", "center": [-1, 0.5, -1], "size": [0.5, 1, 1]}
                ]}""", w -> {});
        assertNotNull(def);
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        Modifiers m = new Modifiers();
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertEquals(0f, m.wheelRoll);
        parts.damage(2, 100000); // one right wheel broken
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertTrue(m.wheelRoll > 0, "leans toward the broken right side");
        assertTrue(m.powerCap < 0.75f, "a missing wheel costs speed");
        assertTrue(m.steering < 1f, "and steering");
        assertTrue(m.yawPull != 0f, "and pulls to one side");
        assertTrue(m.anyEffect());
        parts.damage(0, 100000); // one left wheel too: level again
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertEquals(0f, m.wheelRoll, 1e-6);
    }

    @Test
    void destroyedWheelLosesHitbox() {
        VehicleDefinition def = DefinitionParser.parse("test:car", """
                {"parts": [
                  {"id": "wl0", "type": "WHEEL_LEFT", "center": [1, 0.5, 1], "size": [0.5, 1, 1]},
                  {"id": "wr0", "type": "WHEEL_RIGHT", "center": [-1, 0.5, 1], "size": [0.5, 1, 1]}
                ]}""", w -> {});
        assertNotNull(def);
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        for (int i = 0; i < parts.size(); i++) parts.obb(i).set(IDENTITY, parts.part(i));
        DamageModel.SegmentHit hit = new DamageModel.SegmentHit();
        assertTrue(DamageModel.closestPartOnSegment(parts, 10, 0.5, 1, -10, 0.5, 1, hit));
        assertEquals("wl0", parts.part(hit.part).id());
        parts.damage(0, 100000);
        assertTrue(parts.hitboxGone(0));
        assertTrue(DamageModel.closestPartOnSegment(parts, 10, 0.5, 1, -10, 0.5, 1, hit));
        assertEquals("wr0", parts.part(hit.part).id(), "the shot passes through the destroyed wheel");
        assertTrue(parts.nearestWheelGone(1.1, 0.5, 1), "SBW's box at the left wheel is dropped");
        assertFalse(parts.nearestWheelGone(-1.1, 0.5, 1));
        assertEquals(0, parts.pick(1, 5, 1, 1, -5, 1), "repairs can still aim at the empty wheel spot");
    }

    @Test
    void thrownOffTurretLosesHitbox() {
        VehicleDefinition def = DefinitionParser.parse("test:tank", """
                {"parts": [
                  {"id": "ring", "type": "TURRET_RING", "center": [0, 1, 0], "size": [2, 0.2, 2]},
                  {"id": "gun", "type": "MAIN_GUN", "attached_to": "gun", "center": [0, 1.5, 2], "size": [0.3, 0.3, 3]}
                ]}""", w -> {});
        assertNotNull(def);
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        assertFalse(parts.hitboxGone(1));
        parts.damage(0, 100000);
        assertTrue(parts.turretOff());
        assertTrue(parts.hitboxGone(1), "the gun flew off with the turret");
        assertTrue(parts.hitboxGone(0), "a destroyed part takes no more hits");
    }

    @Test
    void turretThatStaysOnKeepsItsGuns() {
        VehicleDefinition def = DefinitionParser.parse("test:boat", """
                {"parts": [
                  {"id": "body", "type": "BODY", "center": [0, 1, 0], "size": [3, 2, 8]},
                  {"id": "turret", "type": "TURRET_RING", "attached_to": "turret", "falls_off": false, "weapons": ["MachineGun"],
                   "center": [0, 0.3, 0], "size": [0.8, 0.6, 1], "effects": {"fire": true}},
                  {"id": "gun", "type": "MAIN_GUN", "attached_to": "gun", "center": [0, 0, 1], "size": [0.3, 0.3, 1]}
                ]}""", w -> {});
        assertNotNull(def);
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        parts.damage(1, 100000);
        assertFalse(parts.turretOff(), "falls_off false keeps the turret on");
        assertTrue(parts.burning(1), "it burns where it is");
        assertTrue(parts.hitboxGone(1));
        assertFalse(parts.hitboxGone(2), "the gun on it can still be hit");
        assertFalse(parts.hitboxGone(0), "the hull body always takes hits");
    }

    @Test
    void modifiers() {
        VehicleParts parts = tank();
        Modifiers m = new Modifiers();
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertFalse(m.anyEffect());

        parts.damage(0, 1000); // left track destroyed
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertFalse(m.immobilized, "one track: weak pivot by default");
        assertEquals(ModifierCalculator.SINGLE_TRACK_PIVOT, m.powerCap, 1e-6);
        assertTrue(m.yawPull < 0, "pulls toward the broken left side");

        parts.damage(1, 1000); // right track destroyed
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertTrue(m.immobilized);
        assertEquals(0f, m.powerCap);

        parts.damage(3, 1000);
        parts.damage(4, 1000);
        parts.damage(2, 1000);
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertTrue(m.turretJammed);
        assertTrue(m.weaponDisabled("Cannon"));
        assertFalse(m.weaponDisabled("MachineGun"), "other weapons keep working");
        assertTrue(m.propulsionDead);
    }

    @Test
    void planViewFootprintsInHullFrame() {
        com.componentdamage.core.effect.PlanView plan = new com.componentdamage.core.effect.PlanView();
        com.componentdamage.core.effect.PlanView.Extents ext = new com.componentdamage.core.effect.PlanView.Extents();
        // Vehicle at (10, 20) facing east (yaw -90): its forward is +x in the world
        plan.begin(10, 20, -90);
        // A box 3 blocks ahead of the origin, 1 to the vehicle's left (north, -z)
        assertEquals(4, plan.footprint(new com.componentdamage.core.math.Obb().setAxisAligned(13, 1, 19, 0.5, 0.5, 0.5), ext),
                "a box seen from above is a rectangle");
        float cx = 0, cz = 0;
        for (int i = 0; i < plan.count(); i++) {
            cx += plan.x(i) / plan.count();
            cz += plan.z(i) / plan.count();
        }
        assertEquals(3, cz, 1e-4, "forward is +z in the hull frame");
        assertEquals(1, cx, 1e-4, "left is +x in the hull frame");
        assertEquals(0.5f, ext.minX, 1e-4);
        assertEquals(3.5f, ext.maxZ, 1e-4);

        // The same box seen while turned 45 degrees keeps its place in the hull frame, and the zoom is unchanged
        float scale = ext.hullScale(100, 100);
        plan.begin(10, 20, -45);
        com.componentdamage.core.math.Obb turned = new com.componentdamage.core.math.Obb().setAxisAligned(0, 1, 0, 0.5, 0.5, 0.5);
        double fx = -Math.sin(Math.toRadians(-45)), fz = Math.cos(Math.toRadians(-45)); // forward
        double lx = fz, lz = -fx; // left
        turned.cx = 10 + 3 * fx + lx;
        turned.cz = 20 + 3 * fz + lz;
        turned.ax[0] = lx; turned.ax[2] = lz; turned.ax[6] = fx; turned.ax[8] = fz;
        assertEquals(4, plan.footprint(turned, ext));
        assertEquals(scale, ext.hullScale(100, 100), 1e-3, "zoom stays put while turning");

        // A rotated box gives a slanted footprint, not a snapped rectangle
        plan.begin(0, 0, 0);
        com.componentdamage.core.math.Obb slanted = new com.componentdamage.core.math.Obb().setAxisAligned(0, 0, 0, 2, 0.5, 0.25);
        double c = Math.cos(Math.toRadians(30)), s = Math.sin(Math.toRadians(30));
        slanted.ax[0] = c; slanted.ax[2] = s; slanted.ax[6] = -s; slanted.ax[8] = c;
        assertEquals(4, plan.footprint(slanted, null));
        float minX = Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) minX = Math.min(minX, plan.x(i));
        assertEquals(-(2 * c + 0.25 * s), minX, 1e-4);

        assertEquals(0, com.componentdamage.core.effect.PlanView.tint(1f, com.componentdamage.core.part.PartState.HEALTHY, false, true),
                "healthy parts are not tinted");
        assertTrue(com.componentdamage.core.effect.PlanView.tint(0f, com.componentdamage.core.part.PartState.DESTROYED, false, true) != 0);
        assertTrue(com.componentdamage.core.effect.PlanView.isDestroyed(
                com.componentdamage.core.effect.PlanView.tint(0f, com.componentdamage.core.part.PartState.DESTROYED, true, true)),
                "destroyed parts keep the destroyed look while burning");
    }

    @Test
    void oneBarrelOfAWeapon() {
        Modifiers m = new Modifiers();
        m.disabledBarrels.add("Cannon#1");
        assertEquals("Cannon", Modifiers.weaponName("Cannon#1"));
        assertTrue(m.barrelDisabled("Cannon", 1));
        assertFalse(m.barrelDisabled("Cannon", 0));
        assertFalse(m.weaponDisabled("Cannon"), "the other barrel still fires");
    }

    static final String AIRSHIP = """
            {
              "parts": [
                {"id": "body", "type": "BODY", "center": [0, 10, 0], "size": [10, 10, 40], "max_health": 1000},
                {"id": "gas_fore", "type": "GAS_CELL", "center": [0, 10, 10], "size": [10, 10, 20], "max_health": 100},
                {"id": "gas_aft", "type": "envelope", "center": [0, 10, -10], "size": [10, 10, 20], "max_health": 100},
                {"id": "prop_left", "type": "PROPELLER", "side": "left", "center": [6, 10, -15], "size": [3, 3, 1], "max_health": 50},
                {"id": "prop_right", "type": "PROPELLER", "side": "right", "center": [-6, 10, -15], "size": [3, 3, 1], "max_health": 50},
                {"id": "lift_fan", "type": "LIFT_FAN", "center": [0, 16, 0], "size": [4, 1, 4], "max_health": 50}
              ]
            }
            """;

    @Test
    void airshipModifiers() {
        List<String> warnings = new ArrayList<>();
        VehicleDefinition def = DefinitionParser.parse("superbwarfare:kirov", AIRSHIP, warnings::add);
        assertNotNull(def);
        assertTrue(warnings.isEmpty(), warnings.toString());
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        assertEquals(PartType.GAS_CELL, parts.part(2).type(), "ENVELOPE is an alias of GAS_CELL");
        Modifiers m = new Modifiers();
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertTrue(m.airship);
        assertFalse(m.anyEffect());

        parts.damage(def.indexOf("gas_fore"), 1000);
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertEquals(0.5f, m.buoyancy, 1e-6, "one of two cells left");
        assertTrue(m.anyEffect());

        parts.damage(def.indexOf("prop_left"), 1000);
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertTrue(m.airYawPull < 0, "thrust from the right side turns the nose left");
        assertFalse(m.propulsionDead);

        parts.damage(def.indexOf("lift_fan"), 30); // 20/50: critical
        parts.damage(def.indexOf("prop_right"), 1000);
        parts.damage(def.indexOf("gas_aft"), 1000);
        ModifierCalculator.compute(parts, 0, 0, WAConfig.get(), m);
        assertEquals(0f, m.airYawPull, 1e-6, "both sides dead: no pull");
        assertTrue(m.propulsionDead);
        assertEquals(0f, m.buoyancy, 1e-6);
        assertEquals(1f, m.fanLift, 1e-6, "a damaged fan still lifts fully");
    }

    /** Every bundled definition parses cleanly, and every part id has a HUD name. */
    @Test
    void bundledDefinitionsParse() throws IOException {
        Path dir = Path.of("src/main/resources/data/sbw_component_damage/vehicle_parts/superbwarfare");
        JsonObject lang = JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/assets/sbw_component_damage/lang/en_us.json"))).getAsJsonObject();
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(f -> f.toString().endsWith(".json")).sorted().toList();
        }
        assertTrue(files.size() >= 39, "definitions found: " + files.size());
        for (Path f : files) {
            List<String> warnings = new ArrayList<>();
            String name = f.getFileName().toString().replace(".json", "");
            VehicleDefinition def = DefinitionParser.parse("superbwarfare:" + name, Files.readString(f), warnings::add);
            assertNotNull(def, name);
            assertTrue(warnings.isEmpty(), name + ": " + warnings);
            assertEquals("superbwarfare:" + name, def.vehicleId());
            for (int i = 0; i < def.parts().size(); i++) {
                String id = def.parts().get(i).id();
                assertTrue(lang.has("part.sbw_component_damage.id." + id), name + ": no name for part " + id);
            }
        }
    }

    @Test
    void analyzerReportListsDamagedParts() {
        VehicleParts parts = tank();
        float[] before = com.componentdamage.core.part.AnalyzerReport.snapshot(parts, null);
        assertTrue(com.componentdamage.core.part.AnalyzerReport.diff(parts, before).isEmpty(), "nothing hit yet");
        parts.damage(4, 5);
        parts.damage(0, 1000);
        List<com.componentdamage.core.part.AnalyzerReport.Line> lines = com.componentdamage.core.part.AnalyzerReport.diff(parts, before);
        assertEquals(2, lines.size());
        assertEquals(0, lines.get(0).part(), "most damaged first");
        assertEquals(PartState.DESTROYED, lines.get(0).state());
        assertEquals(before[0], lines.get(0).damage(), 1e-4, "damage is capped at the health the part had");
        assertEquals(parts.maxHealth(4) - 5, lines.get(1).health(), 1e-4);
        assertEquals("Wheel Left 0", com.componentdamage.core.part.PartLabels.prettify("wheel_left_0"));
        assertEquals("12.50", com.componentdamage.core.part.AnalyzerReport.format(12.5f));
    }

    @Test
    void boatSinkDepth() {
        assertEquals(0f, com.componentdamage.core.effect.BoatSink.severity(100f, 100f));
        assertEquals(0f, com.componentdamage.core.effect.BoatSink.severity(30f, 100f));
        assertTrue(com.componentdamage.core.effect.BoatSink.severity(20f, 100f) > 0f);
        assertTrue(com.componentdamage.core.effect.BoatSink.severity(5f, 100f) > com.componentdamage.core.effect.BoatSink.severity(20f, 100f));
        assertEquals(1f, com.componentdamage.core.effect.BoatSink.severity(1f, 100f), 1e-5);
        assertEquals(0.5, com.componentdamage.core.effect.BoatSink.targetDepth(0.5, 2.0, 0f), 1e-9);
        assertTrue(com.componentdamage.core.effect.BoatSink.targetDepth(0.5, 2.0, 1f) <= 2.0 * com.componentdamage.core.effect.BoatSink.MAX_DRAFT);
        // Easing never overshoots and settles without bobbing
        double y = 64.0;
        for (int t = 0; t < 400; t++) {
            double next = com.componentdamage.core.effect.BoatSink.ease(y, 63.0);
            assertTrue(next <= y && next >= 63.0);
            y = next;
        }
        assertEquals(63.0, y, 1e-3);
    }

    @Test
    void airshipCrashTimeline() {
        int blasts = 0;
        for (int t = 0; t < 200; t++) if (AirshipCrash.isBlastTick(t, 4)) blasts++;
        assertEquals(4, blasts);
        assertFalse(AirshipCrash.isBlastTick(1, 4));

        float pitch = 0f, roll = 0f;
        float maxRoll = 0f;
        for (int t = 0; t < 400; t++) {
            float before = pitch;
            pitch = AirshipCrash.nextPitch(t, pitch, 40f);
            roll = AirshipCrash.nextRoll(t, roll, -1);
            if (t < AirshipCrash.HANG_TICKS) assertEquals(before, pitch, "the nose holds during the hang");
            maxRoll = Math.max(maxRoll, Math.abs(roll));
        }
        assertEquals(40f, pitch, 1e-4, "the dive settles at the configured angle");
        assertEquals(-AirshipCrash.MAX_ROLL, roll, 1e-4, "it rolls toward its side");
        assertTrue(maxRoll <= AirshipCrash.MAX_ROLL + 1e-4);

        assertEquals(0f, AirshipCrash.diveProgress(0));
        assertEquals(1f, AirshipCrash.diveProgress(AirshipCrash.HANG_TICKS + AirshipCrash.DIVE_RAMP_TICKS));
        assertTrue(AirshipCrash.downAccel(500) > AirshipCrash.downAccel(0));
        assertEquals(AirshipCrash.side(42), AirshipCrash.side(42));
        assertEquals(-1, AirshipCrash.spreadIndex(3, 0));
        for (int n = 0; n < 50; n++) assertTrue(AirshipCrash.spreadIndex(n, 5) < 5);
    }

    @Test
    void trackFittingNeedsFiveSecondsOfHolding() {
        TrackFitting fitting = new TrackFitting();
        java.util.UUID player = java.util.UUID.randomUUID();
        // Right-click held on an entity repeats every 4 ticks
        int held = 0;
        for (long t = 0; t <= 96; t += 4) held = fitting.advance(player, 7, 1, t, 100);
        assertEquals(96, held);
        assertEquals(100, fitting.advance(player, 7, 1, 100, 100), "done after 5 s");
        assertEquals(0, fitting.advance(player, 7, 1, 104, 100), "a new session starts after fitting");
        // Letting go, or switching track or vehicle, starts over
        fitting.advance(player, 7, 1, 120, 100);
        assertEquals(0, fitting.advance(player, 7, 1, 140, 100));
        assertEquals(0, fitting.advance(player, 7, 2, 144, 100));
        assertEquals(0, fitting.advance(player, 8, 2, 148, 100));
        assertEquals(4, fitting.advance(player, 8, 2, 152, 100));
        assertEquals(60, com.componentdamage.core.part.FitKind.ticks(com.componentdamage.core.part.FitKind.SMALL_PROPELLER.defaultSeconds));
        assertEquals(1, com.componentdamage.core.part.FitKind.ticks(0));
    }

    @Test
    void pickTheLookedAtPart() {
        VehicleParts parts = tank();
        int i = 0;
        // A ray straight at the centre of part 0's box hits it (or the body if it is the body)
        com.componentdamage.core.math.Obb box = parts.obb(i);
        int hit = parts.pick(box.cx, box.cy + 50, box.cz, box.cx, box.cy - 50, box.cz);
        assertTrue(hit >= 0);
        assertEquals(-1, parts.pick(1000, 1000, 1000, 1001, 1000, 1000), "a ray far away hits nothing");
    }

    @Test
    void partEffects() {
        Obb gun = new Obb().setAxisAligned(0, 0, 0, 0.3, 0.3, 1.5);
        Obb deck = new Obb().setAxisAligned(0, 0, 0, 1.5, 0.5, 1.5);
        assertEquals(com.componentdamage.core.effect.FireScale.of(gun, PartType.MAIN_GUN),
                com.componentdamage.core.effect.FireScale.of(deck, PartType.ENGINE), "fire is the same size on a big box");
        assertEquals(com.componentdamage.core.effect.PartExplosion.NONE, com.componentdamage.core.effect.PartExplosion.tier(PartType.TRACK_LEFT, deck));
        assertEquals(com.componentdamage.core.effect.PartExplosion.NONE, com.componentdamage.core.effect.PartExplosion.tier(PartType.WHEEL, gun));
        assertEquals(com.componentdamage.core.effect.PartExplosion.NONE, com.componentdamage.core.effect.PartExplosion.tier(PartType.MAIN_GUN, gun));
        assertEquals(com.componentdamage.core.effect.PartExplosion.MINI, com.componentdamage.core.effect.PartExplosion.tier(PartType.MAIN_ROTOR, gun));
        assertEquals(com.componentdamage.core.effect.PartExplosion.SMALL, com.componentdamage.core.effect.PartExplosion.tier(PartType.ENGINE, deck));
        assertEquals(com.componentdamage.core.effect.PartExplosion.MEDIUM,
                com.componentdamage.core.effect.PartExplosion.tier(PartType.FUEL_TANK, new Obb().setAxisAligned(0, 0, 0, 2, 1, 2)), "large parts blow harder");
    }

    @Test
    void wreckFireAnywhereInTheBox() {
        Obb box = new Obb().setAxisAligned(0, 1, 0, 2, 1, 4);
        java.util.SplittableRandom random = new java.util.SplittableRandom(3);
        double[] p = new double[3];
        for (int k = 0; k < 200; k++) {
            com.componentdamage.core.effect.WreckFire.point(box, random, p);
            assertTrue(box.contains(p[0], p[1], p[2]));
        }
    }

    @Test
    void destroyedTrackSparksOnlyWhileMoving() {
        VehicleParts parts = tank();
        parts.damage(0, parts.maxHealth(0));
        com.componentdamage.core.effect.EmissionBuffer buffer = new com.componentdamage.core.effect.EmissionBuffer(64);
        java.util.SplittableRandom random = new java.util.SplittableRandom(1);
        int sparks = 0;
        for (int t = 0; t < 50; t++) {
            com.componentdamage.core.effect.EffectPlanner.plan(parts, 1.0, 64, false, 0.0, random, buffer);
            for (int k = 0; k < buffer.size(); k++) assertNotEquals(com.componentdamage.core.effect.EffectKind.WHEEL_SPARK, buffer.kind(k));
            com.componentdamage.core.effect.EffectPlanner.plan(parts, 1.0, 64, false, 0.3, random, buffer);
            for (int k = 0; k < buffer.size(); k++) {
                if (buffer.kind(k) == com.componentdamage.core.effect.EffectKind.WHEEL_SPARK) {
                    sparks++;
                    assertEquals(-1f, buffer.localY(k), "from the bottom of the track");
                }
                assertNotEquals(com.componentdamage.core.effect.EffectKind.WRECK_FIRE, buffer.kind(k), "a track never burns");
            }
        }
        assertTrue(sparks > 0);
    }

    @Test
    void balloonSplitKeepsTheVehicleAliveUntilBothHalvesAreGone() {
        String json = """
                {"balloon_detach": true, "parts": [
                  {"id": "body", "type": "BODY", "center": [0, 1, 0], "size": [2, 2, 2], "max_health": 25},
                  {"id": "balloon", "type": "GAS_CELL", "center": [0, 3.5, 0], "size": [3, 3, 3], "max_health": 6}
                ]}
                """;
        VehicleDefinition def = DefinitionParser.parse("superbwarfare:air_sheep", json, s -> {});
        assertNotNull(def);
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        assertEquals(com.componentdamage.core.effect.BalloonSplit.State.NONE, com.componentdamage.core.effect.BalloonSplit.state(parts));
        parts.damage(def.indexOf("body"), 1000);
        assertEquals(com.componentdamage.core.effect.BalloonSplit.State.RISING, com.componentdamage.core.effect.BalloonSplit.state(parts));
        assertTrue(com.componentdamage.core.damage.DamageModel.vehicleHealthFraction(parts) > 0f, "the freed balloon lives on");
        parts.damage(def.indexOf("balloon"), 1000);
        assertEquals(com.componentdamage.core.effect.BalloonSplit.State.GONE, com.componentdamage.core.effect.BalloonSplit.state(parts));
        assertEquals(0f, com.componentdamage.core.damage.DamageModel.vehicleHealthFraction(parts));
    }

    @Test
    void destroyedTurretRingSmokesButDoesNotBurn() {
        VehicleParts parts = tank();
        parts.setHealth(3, 0);
        var buffer = new com.componentdamage.core.effect.EmissionBuffer(4096);
        var random = new java.util.SplittableRandom(1);
        for (int tick = 0; tick < 200; tick++) {
            com.componentdamage.core.effect.EffectPlanner.plan(parts, 1, 4096, false, 0, random, buffer);
            for (int k = 0; k < buffer.size(); k++) {
                if (buffer.part(k) != 3) continue;
                assertNotEquals(com.componentdamage.core.effect.EffectKind.WRECK_FIRE, buffer.kind(k), "the turret ring never burns");
                assertNotEquals(com.componentdamage.core.effect.EffectKind.FIRE, buffer.kind(k), "the turret ring never burns");
            }
        }
    }

    @Test
    void quietPartsDoNotBurnWhenDestroyed() {
        String json = """
                {"parts": [
                  {"id": "body", "type": "BODY", "center": [0, 1, 0], "size": [2, 2, 4], "max_health": 50},
                  {"id": "tail_rotor", "type": "TAIL_ROTOR", "center": [0, 1, -3], "size": [0.3, 1, 1], "max_health": 10},
                  {"id": "main_rotor", "type": "MAIN_ROTOR", "center": [0, 3, 0], "size": [6, 0.3, 6], "max_health": 10},
                  {"id": "prop", "type": "PROPELLER", "center": [0, 0, -2], "size": [0.5, 0.5, 0.3], "max_health": 10,
                   "effects": {"smoke": false, "fire": false}}
                ]}
                """;
        VehicleDefinition def = DefinitionParser.parse("test:heli", json, s -> {});
        VehicleParts parts = new VehicleParts(def, 1, WAConfig.get());
        int tail = def.indexOf("tail_rotor"), main = def.indexOf("main_rotor"), prop = def.indexOf("prop");
        parts.setHealth(tail, 0);
        parts.setHealth(main, 0);
        parts.setHealth(prop, 0);
        var buffer = new com.componentdamage.core.effect.EmissionBuffer(4096);
        var random = new java.util.SplittableRandom(1);
        for (int tick = 0; tick < 200; tick++) {
            com.componentdamage.core.effect.EffectPlanner.plan(parts, 1, 4096, false, 0, random, buffer);
            for (int k = 0; k < buffer.size(); k++) {
                assertNotEquals(tail, buffer.part(k), "a broken tail rotor neither smokes nor burns");
                assertNotEquals(prop, buffer.part(k), "a boat propeller neither smokes nor burns");
                assertNotEquals(main, buffer.part(k), "a broken main rotor neither smokes nor burns");
            }
        }
    }

    @Test
    void freedBalloonKeepsSpeedingUp() {
        double a = com.componentdamage.core.effect.BalloonSplit.riseSpeed(0);
        double b = com.componentdamage.core.effect.BalloonSplit.riseSpeed(40);
        double c = com.componentdamage.core.effect.BalloonSplit.riseSpeed(100);
        assertTrue(a < b && b < c, "faster the longer it rises");
        assertEquals(com.componentdamage.core.effect.BalloonSplit.RISE_SPEED,
                com.componentdamage.core.effect.BalloonSplit.riseSpeed(100_000), 1e-9);
    }

    @Test
    void bigPropellersNeedTheLargePropeller() {
        String json = """
                {"parts": [
                  {"id": "body", "type": "BODY", "center": [0, 1, 0], "size": [2, 2, 4], "max_health": 50},
                  {"id": "big", "type": "PROPELLER", "center": [0, 1, -3], "size": [4.2, 1.95, 4.77], "max_health": 10},
                  {"id": "small", "type": "PROPELLER", "center": [0, 1, 3], "size": [3.2, 3.2, 0.4], "max_health": 10}
                ]}
                """;
        VehicleDefinition def = DefinitionParser.parse("test:ship", json, s -> {});
        assertTrue(def.parts().get(def.indexOf("big")).isLargePropeller());
        assertFalse(def.parts().get(def.indexOf("small")).isLargePropeller());
    }

    @Test
    void turretFliesUpLandsAndIsGone() {
        float[] pose = new float[5];
        double land = com.componentdamage.core.effect.TurretFlight.LAND_TICKS;
        assertTrue(com.componentdamage.core.effect.TurretFlight.pose(0, 0, pose));
        assertEquals(0, pose[1], 1e-6);
        assertTrue(com.componentdamage.core.effect.TurretFlight.pose(land / 2, 0, pose));
        assertTrue(pose[1] > 32, "high in the air halfway");
        assertTrue(com.componentdamage.core.effect.TurretFlight.pose(land + 1, 0, pose));
        assertEquals(-1.2 * 16, pose[1], 0.01, "lands beside the hull");
        assertEquals(Math.PI, pose[4], 1e-4, "upside down");
        com.componentdamage.core.effect.TurretFlight.pose(land + 1, 1, pose);
        assertTrue(pose[0] < 0, "the other side for the other seed");
        assertFalse(com.componentdamage.core.effect.TurretFlight.pose(land + com.componentdamage.core.effect.TurretFlight.REST_TICKS, 0, pose));
    }
}
