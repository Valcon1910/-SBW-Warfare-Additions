package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.part.PartManager;
import org.joml.Quaternionf;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Engine-driven fans that SBW spins on the client regardless of the vehicle's state (the Prism Tank's {@code fanL} /
 * {@code fanR}, {@code move_fanL} / {@code move_fanR} on SBW 0.8.9.2): they stop once every engine is destroyed.
 * Render thread only.
 */
public final class EngineFans {
    /** SBW 0.8.9-final (GeckoLib) bone names. */
    public static final String FAN_L = "fanL", FAN_R = "fanR";
    /** SBW 0.8.9.2 (SimpleBedrockModel) bone names. */
    private static final String[] BEDROCK_FANS = {"move_fanL", "move_fanR"};

    private static Method getBone;
    private static Field rotation;
    private static boolean broken;

    private EngineFans() {
    }

    public static boolean isFan(String bone) {
        return FAN_L.equals(bone) || FAN_R.equals(bone);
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

    /** SBW 0.8.9.2: undoes the fan spin SBW set on the model instance this frame. */
    public static void stopBedrock(VehicleEntity vehicle, Object instance) {
        if (broken || instance == null || !stopped(vehicle)) return;
        try {
            if (getBone == null) {
                getBone = instance.getClass().getMethod("getBone", String.class);
                rotation = getBone.getReturnType().getField("rotation");
            }
            for (String name : BEDROCK_FANS) {
                Object bone = getBone.invoke(instance, name);
                if (bone != null) ((Quaternionf) rotation.get(bone)).identity();
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
        }
    }
}
