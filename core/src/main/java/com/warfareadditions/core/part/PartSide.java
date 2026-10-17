package com.warfareadditions.core.part;

import java.util.Locale;

public enum PartSide {
    NONE,
    LEFT,
    RIGHT;

    public static PartSide parse(String raw) {
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "left", "l" -> LEFT;
            case "right", "r" -> RIGHT;
            default -> NONE;
        };
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
