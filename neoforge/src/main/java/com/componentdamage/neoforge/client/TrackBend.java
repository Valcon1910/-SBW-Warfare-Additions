package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.PartRuntime;
import com.componentdamage.neoforge.part.Suspension;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Model side of the track suspension: bends each track's lower run and moves its road wheels by the springs of
 * {@link Suspension}. Road wheels are the {@code wheelL<n>}/{@code wheelR<n>} bones (front to rear, the first and last
 * being the sprocket and idler, which stay put); track links are the {@code trackMovL<n>}/{@code trackMovR<n>} bones
 * that SBW slides around the track. Links are placed by where SBW put them this frame,
 * measured against the track's box. Render thread only.
 */
public final class TrackBend {
    /** Share of the track's height, from the bottom, whose links follow the road wheels (fading out above). */
    private static final float LOWER_RUN = 0.35f;

    private static final Map<VehicleEntity, State> STATES = new WeakHashMap<>();

    private static final class State {
        /** Highest road wheel index seen per side. */
        final int[] lastWheel = {-1, -1};
    }

    private TrackBend() {
    }

    /**
     * Vertical offset (blocks, + = up) for {@code bone} this frame; {@code y} and {@code z} are the bone's current
     * position in model pixels. 0 when the bone is not a sprung track link or road wheel.
     */
    public static float offset(VehicleEntity vehicle, String bone, float partialTick, float y, float z) {
        if (BoneHider.showAll || bone.length() < 7) return 0f;
        boolean link = bone.startsWith("trackMov");
        boolean wheel = !link && bone.startsWith("wheel");
        if (!link && !wheel) return 0f;
        int at = link ? 8 : 5;
        char sideChar = bone.charAt(at);
        if (sideChar != 'L' && sideChar != 'R') return 0f;
        int side = sideChar == 'L' ? 0 : 1;
        String digits = bone.substring(at + 1);
        // Road wheels: one digit (plz_05's two-digit bones are parts of a wheel, which move with it)
        if (digits.isEmpty() || (wheel && digits.length() != 1)) return 0f;
        for (int i = 0; i < digits.length(); i++) if (!Character.isDigit(digits.charAt(i))) return 0f;
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null) return 0f;
        PartRuntime rt = PartManager.runtime(vehicle);
        if (rt.trackSuspension == null) return 0f;
        int part = -1;
        PartType want = side == 0 ? PartType.TRACK_LEFT : PartType.TRACK_RIGHT;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.part(i).type() == want) {
                part = i;
                break;
            }
        }
        if (part < 0) return 0f;
        State s = STATES.computeIfAbsent(vehicle, v -> new State());
        float u;
        float weight = 1f;
        if (wheel) {
            int index = digits.charAt(0) - '0';
            s.lastWheel[side] = Math.max(s.lastWheel[side], index);
            int last = s.lastWheel[side];
            // Sprocket and idler stay put
            if (index == 0 || last < 2 || index >= last) return 0f;
            u = index / (float) last;
        } else {
            // Links by where SBW put them (model pixels, same frame as the track's box): along the box, and how far
            // above its bottom
            com.componentdamage.core.definition.PartDefinition def = parts.part(part);
            double[] c = def.center(), size = def.size();
            u = (float) ((z / 16.0 - (c[2] - size[2] / 2)) / size[2]);
            if (u < -0.1f || u > 1.1f) return 0f;
            weight = (float) (1 - (y / 16.0 - (c[1] - size[1] / 2)) / (size[1] * LOWER_RUN));
            if (weight <= 0f) return 0f;
            weight = Math.min(weight, 1f);
        }
        return weight * Suspension.trackOffset(rt, parts, part, u, partialTick);
    }
}
