package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.neoforge.WarfareAdditionsNeoForge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Hides bones on SBW 0.8.9.2's SimpleBedrockModel instances ({@code BakedModelInstance.getIndex(String)},
 * {@code getBone(int)}, {@code BoneState.visible}). Reflective so this mod compiles against 0.8.9-final; members
 * are resolved once and cached. Render thread only.
 */
public final class BedrockBoneHider {
    /** Per model instance: bone name → index cache and the bones we hid last time (to restore them). */
    private static final Map<Object, InstanceState> STATES = new WeakHashMap<>();

    private static Method getIndex;
    private static Method getBone;
    private static Field visible;
    private static boolean broken;

    private static final class InstanceState {
        final Map<String, Integer> indices = new HashMap<>();
        int[] hidden = new int[8];
        int hiddenCount;
    }

    private BedrockBoneHider() {
    }

    public static void apply(VehicleEntity vehicle, Object instance) {
        if (broken || instance == null) return;
        Set<String> wanted = BoneHider.hidden(vehicle);
        InstanceState state = STATES.get(instance);
        if (state == null) {
            if (wanted.isEmpty()) return;
            state = new InstanceState();
            STATES.put(instance, state);
        }
        try {
            resolve(instance);
            // Model instances can be shared between vehicles: undo what we hid for the previous one first
            for (int k = 0; k < state.hiddenCount; k++) {
                setVisible(instance, state.hidden[k], true);
            }
            state.hiddenCount = 0;
            for (String name : wanted) {
                int index = state.indices.computeIfAbsent(name, n -> indexOf(instance, n));
                if (index < 0) continue;
                Object bone = getBone.invoke(instance, index);
                if (bone == null || !visible.getBoolean(bone)) continue;
                visible.setBoolean(bone, false);
                if (state.hiddenCount == state.hidden.length) {
                    state.hidden = java.util.Arrays.copyOf(state.hidden, state.hidden.length * 2);
                }
                state.hidden[state.hiddenCount++] = index;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            WarfareAdditionsNeoForge.LOGGER.warn("[{}] Cannot hide model bones on this SBW version ({}); destroyed tracks stay visible",
                    WAConstants.MOD_NAME, e.toString());
        }
    }

    private static void resolve(Object instance) throws ReflectiveOperationException {
        if (getIndex != null) return;
        Class<?> c = instance.getClass();
        getIndex = c.getMethod("getIndex", String.class);
        getBone = c.getMethod("getBone", int.class);
        visible = getBone.getReturnType().getField("visible");
    }

    private static int indexOf(Object instance, String name) {
        try {
            Object r = getIndex.invoke(instance, name);
            return r instanceof Integer i ? i : -1;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    private static void setVisible(Object instance, int index, boolean value) throws ReflectiveOperationException {
        Object bone = getBone.invoke(instance, index);
        if (bone != null) visible.setBoolean(bone, value);
    }
}
