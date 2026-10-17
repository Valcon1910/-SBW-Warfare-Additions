package com.warfareadditions.core.effect;

import com.warfareadditions.core.part.PartState;

/** HUD/debug colours (ARGB): green, yellow, orange, red, black. */
public final class HudColors {
    public static final int GREEN = 0xFF55FF55;
    public static final int YELLOW = 0xFFFFEE44;
    public static final int ORANGE = 0xFFFF9922;
    public static final int RED = 0xFFFF3333;
    public static final int BLACK = 0xFF202020;
    /** Text colour for destroyed parts (black text would be unreadable). */
    public static final int DESTROYED_TEXT = 0xFF888888;

    private HudColors() {
    }

    public static int forFraction(float fraction, PartState state) {
        if (state == PartState.DESTROYED || fraction <= 0f) return BLACK;
        if (state == PartState.CRITICAL) return fraction <= 0.1f ? RED : ORANGE;
        if (state == PartState.DAMAGED) return YELLOW;
        return GREEN;
    }

    public static float[] rgb(int argb) {
        return new float[]{((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f, (argb & 0xFF) / 255f};
    }
}
