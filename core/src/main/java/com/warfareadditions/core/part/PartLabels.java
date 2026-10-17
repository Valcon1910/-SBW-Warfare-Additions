package com.warfareadditions.core.part;

import java.util.Locale;

/** Display names of parts. */
public final class PartLabels {
    private PartLabels() {
    }

    /** Translation key of a part's name: {@code part.<modid>.id.<id>}. */
    public static String key(String modId, String id) {
        return "part." + modId + ".id." + id;
    }

    /** Readable fallback for a part id without a translation ("wheel_left_0" → "Wheel Left 0"). */
    public static String prettify(String id) {
        StringBuilder sb = new StringBuilder();
        for (String piece : id.split("_")) {
            if (piece.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(piece.charAt(0))).append(piece.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }
}
