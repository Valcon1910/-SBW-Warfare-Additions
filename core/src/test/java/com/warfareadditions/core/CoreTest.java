package com.warfareadditions.core;

import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.damage.DamageModel;
import com.warfareadditions.core.damage.ModifierCalculator;
import com.warfareadditions.core.damage.Modifiers;
import com.warfareadditions.core.definition.DefinitionParser;
import com.warfareadditions.core.definition.VehicleDefinition;
import com.warfareadditions.core.effect.AirshipCrash;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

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
    void planViewProjectsAndFits() {
        com.warfareadditions.core.effect.PlanView plan = new com.warfareadditions.core.effect.PlanView();
        plan.begin(0, 0, 0); // yaw 0: facing +z
        // A long hull (z) and a box at its front (+z) on the vehicle's left (+x)
        plan.addBox(new com.warfareadditions.core.math.Obb().setAxisAligned(0, 1, 0, 1, 1, 3), 0xFF00FF00);
        plan.addBox(new com.warfareadditions.core.math.Obb().setAxisAligned(0.5, 1, 2.5, 0.5, 0.5, 0.5), 0xFFFF0000);
        assertEquals(2, plan.size());
        assertEquals(4, plan.count(0), "a box seen from above is a rectangle");
        plan.fit(10, 20, 40, 60);
        float minY = Float.MAX_VALUE, minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        for (int k = 0; k < plan.count(0); k++) {
            assertTrue(plan.x(0, k) >= 10 - 1e-3 && plan.x(0, k) <= 50 + 1e-3);
            assertTrue(plan.y(0, k) >= 20 - 1e-3 && plan.y(0, k) <= 80 + 1e-3);
            minY = Math.min(minY, plan.y(0, k));
            minX = Math.min(minX, plan.x(0, k));
            maxX = Math.max(maxX, plan.x(0, k));
        }
        float cy = 0, cx = 0;
        for (int k = 0; k < 4; k++) {
            cy += plan.y(1, k) / 4;
            cx += plan.x(1, k) / 4;
        }
        assertTrue(cy < minY + 15, "front part is drawn at the top");
        assertTrue(cx < (minX + maxX) / 2, "left part is drawn on the left");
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
}
