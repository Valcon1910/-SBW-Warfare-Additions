package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.effect.BalloonSplit;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Balloon vehicles that split in two ({@link BalloonSplit}, the Air Sheep). Runs from {@code travel()} RETURN; the
 * motion on both sides (the driving client is authoritative for position), impacts and removal on the server.
 */
public final class BalloonHandler {
    /** Persistent data: Y where the split happened (so a reload keeps the 500-block limit). */
    private static final String TAG_FROM = "wa_balloon_from";
    /** Persistent data: ticks since the split. */
    private static final String TAG_TICK = "wa_balloon_tick";

    private BalloonHandler() {
    }

    /** @return true while the vehicle is split, so the normal movement penalties are skipped */
    public static boolean tick(VehicleEntity vehicle) {
        BalloonSplit.State state = BalloonSplit.state(PartManager.peek(vehicle));
        CompoundTag data = vehicle.getPersistentData();
        if (state != BalloonSplit.State.FALLING && state != BalloonSplit.State.RISING) {
            data.remove(TAG_FROM);
            data.remove(TAG_TICK);
            return false;
        }
        ServerLevel level = vehicle.level() instanceof ServerLevel s ? s : null;
        if (!data.contains(TAG_FROM)) {
            data.putDouble(TAG_FROM, vehicle.getY());
            data.putInt(TAG_TICK, 0);
            // Nobody stays on a balloon that lost its basket
            if (state == BalloonSplit.State.RISING && level != null) vehicle.ejectPassengers();
        }
        int t = data.getInt(TAG_TICK);
        data.putInt(TAG_TICK, t + 1);

        // Neither half can be steered any more
        vehicle.setUpInputDown(false);
        vehicle.setDownInputDown(false);
        vehicle.setPower(0f);
        vehicle.setDeltaRot(0f);
        Vec3 dm = vehicle.getDeltaMovement();
        boolean rising = state == BalloonSplit.State.RISING;
        double dy = rising ? BalloonSplit.riseSpeed(dm.y) : BalloonSplit.fallSpeed(dm.y);
        vehicle.setDeltaMovement(dm.x * 0.9, dy, dm.z * 0.9);

        if (level == null || t < BalloonSplit.GRACE_TICKS) return true;
        boolean hit = vehicle.horizontalCollision || vehicle.verticalCollision || vehicle.onGround()
                || vehicle.isInWater() || vehicle.isInLava();
        boolean high = rising && vehicle.getY() - data.getDouble(TAG_FROM) >= BalloonSplit.RISE_HEIGHT;
        if (hit || high) burst(vehicle, level, rising);
        return true;
    }

    /** The basket blows up on the ground, the balloon bursts on a surface or at its height limit. */
    private static void burst(VehicleEntity vehicle, ServerLevel level, boolean balloon) {
        Vec3 c = vehicle.getBoundingBox().getCenter();
        PartManager.runtime(vehicle).crashRemoved = true;
        vehicle.ejectPassengers();
        vehicle.discard();
        if (balloon) level.sendParticles(SbwParticles.smoke(0.85f, 30, 2.0f), c.x, c.y, c.z, 24, 1.0, 1.0, 1.0, 0.1);
        vehicle.createCustomExplosion()
                .position(c)
                .radius(BalloonSplit.EXPLOSION_RADIUS)
                .damage(BalloonSplit.EXPLOSION_DAMAGE)
                .keepBlock()
                .explode();
    }
}
