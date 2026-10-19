package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartManager;
import org.joml.Quaternionf;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Engine-driven fans that SBW spins on the client regardless of the vehicle's state (the Prism Tank's {@code fanL} /
 * {@code fanR}, {@code move_fanL} / {@code move_fanR} on SBW 0.8.9.2): once every engine is destroyed, or the
 * vehicle is wrecked, they coast down to a stop, and spin back up after a repair. Render thread only.
 */
public final class EngineFans {
    /** SBW 0.8.9-final (GeckoLib) bone names. */
    public static final String FAN_L = "fanL", FAN_R = "fanR";
    /** SBW 0.8.9.2 (SimpleBedrockModel) bone names. */
    private static final String[] BEDROCK_FANS = {"move_fanL", "move_fanR"};

    /** SBW 0.8.9.2's fan speed: {@code currentTimeMillis / 75} radians. */
    private static final float FULL_SPEED = 1000f / 75f;
    /** Seconds to coast from full speed to a stop, and to spin back up. */
    private static final float SPIN_DOWN = 3f, SPIN_UP = 2f;

    private static final Map<VehicleEntity, Spin> SPINS = new WeakHashMap<>();

    private static Method getBone;
    private static Field rotation;
    private static boolean broken;

    private EngineFans() {
    }

    public static boolean isFan(String bone) {
        return FAN_L.equals(bone) || FAN_R.equals(bone);
    }

    /** Per-vehicle fan state: speed as a fraction of full and the angle it has turned to. */
    private static final class Spin {
        float speed = 1f, angle;
        long lastNanos;
        boolean own;
    }

    /**
     * Advances the vehicle's fan spin to now and returns the angle to draw, or NaN while the fans run at full speed
     * under SBW's own animation. {@code current} is SBW's angle this frame, taken over when the fans start to slow.
     */
    public static float angle(VehicleEntity vehicle, float current) {
        boolean off = vehicle.isWreck() || stopped(vehicle);
        Spin spin = SPINS.get(vehicle);
        if (spin == null) {
            // First seen already dead (e.g. on joining): the fans are standing still, not coasting
            spin = new Spin();
            spin.speed = off ? 0f : 1f;
            SPINS.put(vehicle, spin);
        }
        long now = System.nanoTime();
        float dt = spin.lastNanos == 0 ? 0f : Math.min((now - spin.lastNanos) / 1e9f, 0.25f);
        spin.lastNanos = now;
        spin.speed = off ? Math.max(0f, spin.speed - dt / SPIN_DOWN) : Math.min(1f, spin.speed + dt / SPIN_UP);
        if (!off && spin.speed >= 1f) {
            spin.own = false;
            return Float.NaN;
        }
        if (!spin.own) {
            spin.own = true;
            spin.angle = current;
        }
        // Ease out: the speed falls off faster at first, like a fan losing drive against drag
        float s = spin.speed * spin.speed;
        spin.angle = (spin.angle + FULL_SPEED * s * dt) % ((float) Math.PI * 2f);
        return spin.angle;
    }

    /** True when the vehicle has engines and all of them are destroyed. */
    public static boolean stopped(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null) return false;
        boolean any = false;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i) || parts.part(i).type() != PartType.ENGINE) continue;
            if (parts.state(i) != PartState.DESTROYED) return false;
            any = true;
        }
        return any;
    }

    /** SBW 0.8.9.2: replaces the fan spin SBW set on the model instance this frame while the fans slow or speed up. */
    public static void stopBedrock(VehicleEntity vehicle, Object instance) {
        if (broken || instance == null) return;
        float sbwAngle = (System.currentTimeMillis() % 36000000L) / 75f;
        float angle = angle(vehicle, sbwAngle % ((float) Math.PI * 2f));
        if (Float.isNaN(angle)) return;
        try {
            if (getBone == null) {
                getBone = instance.getClass().getMethod("getBone", String.class);
                rotation = getBone.getReturnType().getField("rotation");
            }
            for (String name : BEDROCK_FANS) {
                Object bone = getBone.invoke(instance, name);
                if (bone != null) ((Quaternionf) rotation.get(bone)).rotationY(angle);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
        }
    }
}
