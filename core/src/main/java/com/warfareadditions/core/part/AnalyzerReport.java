package com.warfareadditions.core.part;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Part lines for SBW's Vehicle Damage Analyzer (SBW 0.8.9.2+): SBW reports each hit's raw and final damage to the
 * player tracking a vehicle; we add which of our parts that hit damaged, from a health snapshot taken before it.
 */
public final class AnalyzerReport {
    /** One damaged part: health lost to this hit, what is left, and its state now. */
    public record Line(int part, String id, float damage, float health, float maxHealth, PartState state) {
    }

    private AnalyzerReport() {
    }

    /** Every part's health now, into {@code out} (reallocated when too small). */
    public static float[] snapshot(VehicleParts parts, float[] out) {
        if (out == null || out.length < parts.size()) out = new float[parts.size()];
        for (int i = 0; i < parts.size(); i++) out[i] = parts.health(i);
        return out;
    }

    /** Parts that lost health since {@code before}, most damaged first. */
    public static List<Line> diff(VehicleParts parts, float[] before) {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < parts.size() && i < before.length; i++) {
            float lost = before[i] - parts.health(i);
            if (lost <= 0f) continue;
            lines.add(new Line(i, parts.part(i).id(), lost, parts.health(i), parts.maxHealth(i), parts.state(i)));
        }
        lines.sort((a, b) -> Float.compare(b.damage(), a.damage()));
        return lines;
    }

    /** Health value as the analyzer shows it: two decimals, like SBW's own raw/final values. */
    public static String format(float value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
