package com.componentdamage.neoforge.gametest;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.MountPose;
import com.componentdamage.neoforge.part.PartDamageHandler;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.WeaponHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

/**
 * Warfare Vehicles warships (only when that mod is loaded: dev runs with SBW 0.8.9.2). Each test passes at once
 * without it.
 */
@GameTestHolder(WAConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WarshipGameTests {
    private static final BlockPos START = new BlockPos(8, 2, 8);

    private WarshipGameTests() {
    }

    private static VehicleEntity spawn(GameTestHelper helper, String id) {
        EntityType<?> type = EntityType.byString(id).orElse(null);
        if (type == null) return null;
        VehicleEntity v = (VehicleEntity) helper.spawn(type, START);
        v.setYRot(0f);
        // Mounts only aim with someone at the helm
        var crew = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        crew.moveTo(v.position().add(0, 3, 0));
        crew.startRiding(v, true);
        return v;
    }

    /** A destroyed Yamato turret stops aiming and firing; the ship keeps its main battery (the other turrets). */
    @GameTest(template = "arena", timeoutTicks = 340)
    public static void yamatoBrokenTurretFreezes(GameTestHelper helper) {
        VehicleEntity v = spawn(helper, "warfare_vehicles:yamato");
        if (v == null) {
            helper.succeed();
            return;
        }
        VehicleParts parts = PartManager.get(v);
        PartDamageHandler.damagePart(v, parts, parts.definition().indexOf("main_turret_3"), 1.0e7f);
        MountPose pose = (MountPose) v;
        int broken = pose.wa$mountIndex("move_turret3");
        float[] start = new float[1];
        helper.runAfterDelay(2, () -> {
            start[0] = pose.wa$mountTurn(broken, 1f);
        });
        helper.onEachTick(() -> {
            if (v instanceof com.warfarevehicles.entity.WarshipEntity w) w.setSeatAim(0, v.position().add(200, 5, 0));
        });
        helper.runAfterDelay(300, () -> {
            helper.assertFalse(WeaponHandler.disabled(v, "Main"), "one broken turret silenced the main battery");
            helper.assertTrue(Math.abs(pose.wa$mountTurn(broken, 1f) - start[0]) < 1.0e-3f, "broken turret still turns");
            helper.succeed();
        });
    }

    /** Turret part boxes turn with their mount. */
    @GameTest(template = "arena", timeoutTicks = 340)
    public static void yamatoTurretBoxTurns(GameTestHelper helper) {
        VehicleEntity v = spawn(helper, "warfare_vehicles:yamato");
        if (v == null) {
            helper.succeed();
            return;
        }
        VehicleParts parts = PartManager.get(v);
        int part = parts.definition().indexOf("main_turret_1");
        helper.onEachTick(() -> {
            if (v instanceof com.warfarevehicles.entity.WarshipEntity w) w.setSeatAim(0, v.position().add(200, 5, 40));
        });
        helper.runAfterDelay(300, () -> {
            PartManager.updateObbs(v, parts, 1f);
            var box = parts.obb(part);
            // The box swings by the mount's own turn (hull yaw 0: hull frame = world frame)
            Vector3d zAxis = new Vector3d(box.ax[6], box.ax[7], box.ax[8]);
            float turn = ((MountPose) v).wa$mountTurn(((MountPose) v).wa$mountIndex("move_turret1"), 1f);
            double boxTurn = Math.toDegrees(Math.atan2(zAxis.x, zAxis.z));
            helper.assertTrue(Math.abs(turn) > 3f, "turret did not turn");
            helper.assertTrue(Math.abs(boxTurn + turn) < 2.0, "box turned " + boxTurn + " for a mount turn of " + turn);
            helper.succeed();
        });
    }

    /** Shots onto the Zumwalt's deck launchers hit them, not the hull. */
    @GameTest(template = "arena", timeoutTicks = 40)
    public static void zumwaltLaunchersTakeHits(GameTestHelper helper) {
        VehicleEntity v = spawn(helper, "warfare_vehicles:zumwalt");
        if (v == null) {
            helper.succeed();
            return;
        }
        helper.runAfterDelay(5, () -> {
            VehicleParts parts = PartManager.get(v);
            PartManager.updateObbs(v, parts, 1f);
            var m = v.getTransformFromString("Default", 1f);
            for (String[] t : new String[][]{{"vls", "33.8"}, {"cps_launcher", "28.2"}}) {
                int i = parts.definition().indexOf(t[0]);
                double z = Double.parseDouble(t[1]);
                Vector3d top = m.transformPosition(new Vector3d(0, 12, z));
                Vector3d box = new Vector3d(parts.obb(i).cx, parts.obb(i).cy, parts.obb(i).cz);
                double dist = new Vec3(top.x, top.y, top.z).distanceTo(new Vec3(box.x, box.y, box.z));
                helper.assertTrue(dist < 8, t[0] + " box is not under its deck spot");
            }
            helper.succeed();
        });
    }
}
