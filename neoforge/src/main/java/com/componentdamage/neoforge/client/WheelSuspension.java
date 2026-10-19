package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartManager;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Cosmetic wheel suspension: each intact wheel hangs on its own spring and shock absorber and is pulled toward the
 * ground under it, so it compresses over bumps, droops into dips, overshoots a little and settles. Wheels differ:
 * bigger wheels get softer springs and more travel, front axles are softer and bouncier than rear ones. Render
 * thread only; one ground probe per wheel per frame.
 */
public final class WheelSuspension {
    /** Wheel travel up or down from rest, as a share of the wheel's radius. */
    private static final double TRAVEL = 0.4;
    /** Spring stiffness (1/s²) of a 0.5-block-radius wheel; scales with 1/radius. */
    private static final double STIFFNESS = 260;
    /** Shock absorber damping ratio of the front axle and the rearmost one (in between: interpolated). */
    private static final double DAMPING_FRONT = 0.35, DAMPING_REAR = 0.6;

    private static final Map<VehicleEntity, State> STATES = new WeakHashMap<>();

    private static final class State {
        /** Bone name → current offset (blocks, + = up). */
        final Map<String, Float> bones = new HashMap<>();
        /** Per wheel part: {offset, velocity} (blocks, blocks/s; + = up). */
        final Map<Integer, double[]> wheels = new HashMap<>();
        long frame = Long.MIN_VALUE, nanos;
        float partialTick = Float.NaN;
    }

    private WheelSuspension() {
    }

    /** Vertical offset (blocks, + = up) for {@code bone} this frame, 0 when it is not a sprung wheel bone. */
    public static float offset(VehicleEntity vehicle, String bone, float partialTick) {
        State s = update(vehicle, partialTick);
        if (s == null) return 0f;
        Float v = s.bones.get(bone);
        return v == null ? 0f : v;
    }

    private static State update(VehicleEntity vehicle, float partialTick) {
        if (BoneHider.showAll || vehicle.isWreck()) return null;
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null) return null;
        State s = STATES.computeIfAbsent(vehicle, v -> new State());
        long frame = vehicle.level().getGameTime();
        if (s.frame == frame && s.partialTick == partialTick) return s;
        s.frame = frame;
        s.partialTick = partialTick;
        s.bones.clear();
        long now = System.nanoTime();
        double dt = s.nanos == 0 ? 0 : Math.min((now - s.nanos) / 1e9, 0.05);
        s.nanos = now;
        int lastAxle = 0;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.part(i).type() == PartType.WHEEL) lastAxle = Math.max(lastAxle, parts.part(i).axle());
        }
        for (int i = 0; i < parts.size(); i++) {
            PartDefinition def = parts.part(i);
            if (def.type() != PartType.WHEEL || def.hideBones().isEmpty()) continue;
            double radius = Math.max(0.15, def.size()[1] * 0.5);
            double travel = TRAVEL * radius;
            double target = 0;
            if (parts.state(i) != PartState.DESTROYED && vehicle.onGround()) {
                double[] c = def.center();
                Vector3d bottom = vehicle.getTransformFromString(def.transform(), partialTick)
                        .transformPosition(new Vector3d(c[0], c[1] - radius, c[2]));
                BlockHitResult hit = vehicle.level().clip(new ClipContext(new Vec3(bottom.x, bottom.y + travel, bottom.z),
                        new Vec3(bottom.x, bottom.y - travel, bottom.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle));
                double ground = hit.getType() == HitResult.Type.MISS ? bottom.y - travel : hit.getLocation().y;
                target = Mth.clamp(ground - bottom.y, -travel, travel);
            }
            // Spring pulls the wheel to the ground, the shock absorber resists its speed (semi-implicit Euler)
            double k = STIFFNESS * 0.5 / radius;
            double rearness = lastAxle > 0 ? def.axle() / (double) lastAxle : 0;
            double zeta = DAMPING_FRONT + (DAMPING_REAR - DAMPING_FRONT) * rearness;
            double[] w = s.wheels.computeIfAbsent(i, n -> new double[2]);
            w[1] += (k * (target - w[0]) - 2 * zeta * Math.sqrt(k) * w[1]) * dt;
            w[0] += w[1] * dt;
            if (w[0] > travel || w[0] < -travel) {
                // Bump stop
                w[0] = Mth.clamp(w[0], -travel, travel);
                w[1] = 0;
            }
            if (Math.abs(w[0]) < 1e-4 && Math.abs(w[1]) < 1e-3) w[0] = w[1] = 0;
            if (w[0] != 0) for (String bone : def.hideBones()) s.bones.put(bone, (float) w[0]);
        }
        return s;
    }
}
