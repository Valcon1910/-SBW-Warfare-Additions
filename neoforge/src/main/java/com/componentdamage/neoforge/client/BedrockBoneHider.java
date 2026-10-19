package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.neoforge.ComponentDamageNeoForge;
import com.componentdamage.neoforge.part.PartManager;

import org.joml.Quaternionf;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hides bones on SBW 0.8.9.2's SimpleBedrockModel instances ({@code getBoneIndexes()} → {@code BoneState.name()},
 * {@code getBone(int)}, {@code BoneState.visible}), the same calls the reference addon uses. Reflective so this mod
 * compiles against 0.8.9-final; members are resolved once and cached. Render thread only.
 */
public final class BedrockBoneHider {
    /** Per model instance: bone name → index cache and the bones we hid last time (to restore them). */
    private static final Map<Object, InstanceState> STATES = new WeakHashMap<>();

    private static Method getBoneIndexes;
    private static Method boneName;
    private static Method boneChildren;
    private static Method getBone;
    private static Field visible;
    private static Field posX, posY, posZ, rotation;
    private static final float[] POSE = new float[5];
    private static final Quaternionf TUMBLE = new Quaternionf();
    private static boolean broken;

    private static final class InstanceState {
        Map<String, Integer> indices;
        /** Bone name → indices of that bone and all its descendants. */
        final Map<String, int[]> subtrees = new HashMap<>();
        int[] hidden = new int[8];
        int hiddenCount;
        /** The turret bone we moved for a flying turret (-1 = none): its pose before and after our change. */
        int moved = -1;
        final float[] before = new float[3], after = new float[3];
        final Quaternionf rotBefore = new Quaternionf(), rotAfter = new Quaternionf();
        /** Wheel bones shifted for suspension: index, y before, y after (repeated). */
        float[] sprung = new float[12];
        int sprungCount;
    }

    private BedrockBoneHider() {
    }

    public static void apply(VehicleEntity vehicle, Object instance, float partialTicks) {
        if (broken || instance == null) return;
        boolean wanted = BoneHider.any(vehicle);
        InstanceState state = STATES.get(instance);
        if (state == null) {
            if (!wanted && PartManager.peek(vehicle) == null) return;
            state = new InstanceState();
            STATES.put(instance, state);
        }
        try {
            resolve(instance);
            if (state.indices == null) state.indices = indexBones(instance);
            // Model instances can be shared between vehicles: undo what we hid for the previous one first
            for (int k = 0; k < state.hiddenCount; k++) {
                setVisible(instance, state.hidden[k], true);
            }
            state.hiddenCount = 0;
            restoreTurret(instance, state);
            restoreSprung(instance, state);
            spring(vehicle, instance, state, partialTicks);
            if (!wanted) return;
            for (Map.Entry<String, Integer> e : state.indices.entrySet()) {
                if (!BoneHider.isHidden(vehicle, e.getKey())) continue;
                int[] subtree = state.subtrees.get(e.getKey());
                if (subtree == null) {
                    subtree = subtree(instance, e.getValue());
                    state.subtrees.put(e.getKey(), subtree);
                }
                // SimpleBedrockModel checks each bone's own flag, so hide the whole subtree
                for (int index : subtree) {
                    Object bone = getBone.invoke(instance, index);
                    if (bone == null || !visible.getBoolean(bone)) continue;
                    visible.setBoolean(bone, false);
                    if (state.hiddenCount == state.hidden.length) {
                        state.hidden = java.util.Arrays.copyOf(state.hidden, state.hidden.length * 2);
                    }
                    state.hidden[state.hiddenCount++] = index;
                }
            }
            if (TurretFlightRender.flying(vehicle, partialTicks, POSE, TUMBLE)) moveTurret(instance, state);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            ComponentDamageNeoForge.LOGGER.warn("[{}] Cannot hide model bones on this SBW version ({}); destroyed tracks stay visible",
                    WAConstants.MOD_NAME, e.toString());
        }
    }

    /** Throws the turret bone off its seat (TurretFlight offsets are in model pixels, as BoneState's are). */
    private static void moveTurret(Object instance, InstanceState state) throws ReflectiveOperationException {
        Integer index = state.indices.get(TurretFlightRender.BONE);
        if (index == null) return;
        Object bone = getBone.invoke(instance, index);
        if (bone == null) return;
        Quaternionf rot = (Quaternionf) rotation.get(bone);
        state.before[0] = posX.getFloat(bone);
        state.before[1] = posY.getFloat(bone);
        state.before[2] = posZ.getFloat(bone);
        state.rotBefore.set(rot);
        posX.setFloat(bone, state.after[0] = state.before[0] + POSE[0]);
        posY.setFloat(bone, state.after[1] = state.before[1] + POSE[1]);
        posZ.setFloat(bone, state.after[2] = state.before[2] + POSE[2]);
        TUMBLE.mul(state.rotBefore, rot);
        state.rotAfter.set(rot);
        state.moved = index;
    }

    /**
     * Undoes last frame's turret move where SBW has not set the bone again since (it re-poses some bones every frame and
     * leaves others), so the offset never piles up and a repaired turret sits back in its seat.
     */
    private static void restoreTurret(Object instance, InstanceState state) throws ReflectiveOperationException {
        if (state.moved < 0) return;
        Object bone = getBone.invoke(instance, state.moved);
        state.moved = -1;
        if (bone == null) return;
        if (posX.getFloat(bone) == state.after[0]) posX.setFloat(bone, state.before[0]);
        if (posY.getFloat(bone) == state.after[1]) posY.setFloat(bone, state.before[1]);
        if (posZ.getFloat(bone) == state.after[2]) posZ.setFloat(bone, state.before[2]);
        Quaternionf rot = (Quaternionf) rotation.get(bone);
        if (rot.equals(state.rotAfter)) rot.set(state.rotBefore);
    }

    /** Suspension: moves intact wheel bones up or down to meet the ground (BoneState positions are in model pixels). */
    private static void spring(VehicleEntity vehicle, Object instance, InstanceState state, float partialTicks)
            throws ReflectiveOperationException {
        for (Map.Entry<String, Integer> e : state.indices.entrySet()) {
            float off = WheelSuspension.offset(vehicle, e.getKey(), partialTicks);
            Object bone = null;
            if (off == 0f && (e.getKey().startsWith("trackMov") || e.getKey().startsWith("wheel"))) {
                // Tracks bend over their sprung road wheels
                bone = getBone.invoke(instance, e.getValue());
                if (bone == null) continue;
                off = TrackBend.offset(vehicle, e.getKey(), partialTicks, posY.getFloat(bone), posZ.getFloat(bone));
            }
            if (off == 0f) continue;
            if (bone == null) bone = getBone.invoke(instance, e.getValue());
            if (bone == null) continue;
            if (state.sprungCount + 3 > state.sprung.length) state.sprung = java.util.Arrays.copyOf(state.sprung, state.sprung.length * 2);
            float before = posY.getFloat(bone), after = before + off * 16f;
            posY.setFloat(bone, after);
            state.sprung[state.sprungCount++] = e.getValue();
            state.sprung[state.sprungCount++] = before;
            state.sprung[state.sprungCount++] = after;
        }
    }

    /** Undoes last frame's suspension shift where SBW has not re-posed the bone since. */
    private static void restoreSprung(Object instance, InstanceState state) throws ReflectiveOperationException {
        for (int k = 0; k < state.sprungCount; k += 3) {
            Object bone = getBone.invoke(instance, (int) state.sprung[k]);
            if (bone != null && posY.getFloat(bone) == state.sprung[k + 2]) posY.setFloat(bone, state.sprung[k + 1]);
        }
        state.sprungCount = 0;
    }

    private static void resolve(Object instance) throws ReflectiveOperationException {
        if (getBone != null) return;
        Class<?> c = instance.getClass();
        getBoneIndexes = c.getMethod("getBoneIndexes");
        getBone = c.getMethod("getBone", int.class);
        Class<?> boneClass = getBone.getReturnType();
        boneName = boneClass.getMethod("name");
        boneChildren = boneClass.getMethod("children");
        visible = boneClass.getField("visible");
        posX = boneClass.getField("x");
        posY = boneClass.getField("y");
        posZ = boneClass.getField("z");
        rotation = boneClass.getField("rotation");
    }

    private static int[] subtree(Object instance, int root) throws ReflectiveOperationException {
        java.util.ArrayList<Integer> out = new java.util.ArrayList<>();
        java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>();
        todo.push(root);
        while (!todo.isEmpty()) {
            int index = todo.pop();
            out.add(index);
            Object bone = getBone.invoke(instance, index);
            if (bone == null) continue;
            int[] children = (int[]) boneChildren.invoke(bone);
            if (children != null) for (int c : children) todo.push(c);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Bone name → index for one model instance (bone order is fixed per baked model). */
    private static Map<String, Integer> indexBones(Object instance) throws ReflectiveOperationException {
        Map<String, Integer> map = new HashMap<>();
        Object[] bones = (Object[]) getBoneIndexes.invoke(instance);
        for (int i = 0; i < bones.length; i++) {
            if (bones[i] != null) map.putIfAbsent((String) boneName.invoke(bones[i]), i);
        }
        return map;
    }

    private static void setVisible(Object instance, int index, boolean value) throws ReflectiveOperationException {
        Object bone = getBone.invoke(instance, index);
        if (bone != null) visible.setBoolean(bone, value);
    }
}
