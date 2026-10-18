package com.warfareadditions.core.definition;

import com.warfareadditions.core.part.PartType;

import java.util.List;

/**
 * All part definitions of one vehicle entity type.
 *
 * @param vehicleId           entity type id, e.g. {@code superbwarfare:m_1a_2}
 * @param parts               parts in file order (index = network/state index)
 * @param replaceBuiltinParts when true (default), SBW's own five built-in part healths are pinned at max for this
 *                            vehicle so only this system applies
 * @param healthMultiplier    per-vehicle multiplier on every part's max health
 * @param balloonDetach       balloon vehicles (the Air Sheep): the body (basket) and the gas cell (balloon) part
 *                            ways when one of them is destroyed, see {@link com.warfareadditions.core.effect.BalloonSplit}
 * @param sourceJson          the original JSON text (synced to clients verbatim)
 */
public record VehicleDefinition(
        String vehicleId,
        List<PartDefinition> parts,
        boolean replaceBuiltinParts,
        double healthMultiplier,
        boolean balloonDetach,
        String sourceJson
) {
    public int size() {
        return parts.size();
    }

    public PartDefinition part(int index) {
        return parts.get(index);
    }

    public int indexOf(String partId) {
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).id().equals(partId)) return i;
        }
        return -1;
    }

    public boolean has(PartType type) {
        for (PartDefinition p : parts) {
            if (p.type() == type) return true;
        }
        return false;
    }

    /** True if any part hides model bones when destroyed (lets the renderer mixins skip vehicles quickly). */
    public boolean hidesBones() {
        for (PartDefinition p : parts) {
            if (!p.hideBones().isEmpty()) return true;
        }
        return false;
    }
}
