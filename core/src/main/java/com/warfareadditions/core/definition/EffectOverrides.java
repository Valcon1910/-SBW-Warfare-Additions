package com.warfareadditions.core.definition;

import com.warfareadditions.core.part.PartType;

/**
 * Optional per-part effect overrides from the {@code effects} JSON object. {@code null} means "use the part type's
 * default".
 */
public record EffectOverrides(Boolean smoke, Boolean fire, Boolean debris, double intensity) {
    public static final EffectOverrides NONE = new EffectOverrides(null, null, null, 1.0);

    public boolean smokes(PartType type) {
        return smoke != null ? smoke : type.smokes();
    }

    public boolean burns(PartType type) {
        return fire != null ? fire : type.burnsWhenDestroyed();
    }

    public boolean debris(PartType type) {
        return debris != null ? debris : (type.isLocomotion() || type.isRotorOrPropeller());
    }
}
