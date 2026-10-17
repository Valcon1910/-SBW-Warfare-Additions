package com.warfareadditions.core.definition;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds a starter definition for {@code /warfareadditions dump}. It uses SBW's own tagged OBBs when the vehicle has
 * them, otherwise guesses parts from the bounding box.
 */
public final class TemplateBuilder {

    /** A box SBW knows about: its {@code Part} tag, transform key and centre/half-extents in that transform's space. */
    public record SbwBox(String sbwPart, String transform, double[] center, double[] halfExtents) {
    }

    private TemplateBuilder() {
    }

    /**
     * @param vehicleId  entity type id
     * @param boxes      SBW OBB entries (may be empty)
     * @param width      entity bounding box width
     * @param height     entity bounding box height
     * @param tracked    SBW engine type is Track (WheelLeft/Right become tracks)
     * @param rotorcraft SBW engine type is Helicopter
     * @param weapons    SBW weapon names
     */
    public static String build(String vehicleId, List<SbwBox> boxes, double width, double height,
                               boolean tracked, boolean rotorcraft, List<String> weapons) {
        JsonObject root = new JsonObject();
        root.addProperty("vehicle", vehicleId);
        JsonArray parts = new JsonArray();
        int wheelL = 0, wheelR = 0, engines = 0;
        boolean hasTurret = false;
        List<String> used = new ArrayList<>();

        for (SbwBox b : boxes) {
            String tag = b.sbwPart() == null ? "Body" : b.sbwPart();
            String type;
            String id;
            String side = null;
            int axle = -1;
            switch (tag) {
                case "WheelLeft" -> {
                    type = tracked ? "TRACK_LEFT" : "WHEEL";
                    id = tracked ? "track_left" : "wheel_left_" + wheelL;
                    if (!tracked) {
                        side = "left";
                        axle = wheelL++;
                    }
                }
                case "WheelRight" -> {
                    type = tracked ? "TRACK_RIGHT" : "WHEEL";
                    id = tracked ? "track_right" : "wheel_right_" + wheelR;
                    if (!tracked) {
                        side = "right";
                        axle = wheelR++;
                    }
                }
                case "MainEngine" -> {
                    type = "ENGINE";
                    id = engines++ == 0 ? "engine" : "engine_" + engines;
                }
                case "SubEngine" -> {
                    type = rotorcraft ? "TAIL_ROTOR" : "ENGINE";
                    id = rotorcraft ? "tail_rotor" : "engine_" + (++engines);
                }
                case "Turret" -> {
                    type = "TURRET_RING";
                    id = "turret_ring";
                    hasTurret = true;
                }
                default -> {
                    continue;
                }
            }
            if (used.contains(id)) continue;
            used.add(id);
            JsonObject p = part(id, type, b.center(), scale(b.halfExtents(), 2.0), attachmentFor(b.transform()), 100);
            if (side != null) p.addProperty("side", side);
            if (axle >= 0) p.addProperty("axle", axle);
            if (type.startsWith("TRACK")) {
                JsonArray bones = new JsonArray();
                bones.add(type.equals("TRACK_LEFT") ? "TrackL" : "TrackR");
                bones.add(type.equals("TRACK_LEFT") ? "trackMovL*" : "trackMovR*");
                p.add("hide_bones", bones);
            }
            parts.add(p);
        }

        if (parts.isEmpty()) {
            // Bounding-box guess: engine at the rear, one generic hull part
            double w = Math.max(0.5, width), h = Math.max(0.5, height);
            parts.add(part("engine", "ENGINE", new double[]{0, h * 0.5, -w * 0.3}, new double[]{w * 0.5, h * 0.4, w * 0.3}, "hull", 100));
            if (rotorcraft) {
                parts.add(part("main_rotor", "MAIN_ROTOR", new double[]{0, h + 0.2, 0}, new double[]{w * 2.5, 0.2, w * 2.5}, "hull", 80));
                parts.add(part("tail_rotor", "TAIL_ROTOR", new double[]{0, h * 0.7, -w * 1.8}, new double[]{0.3, 1.0, 1.0}, "hull", 50));
            }
        }

        if (!weapons.isEmpty()) {
            JsonObject gun = part("main_gun", "MAIN_GUN", new double[]{0, 0, 1.5}, new double[]{0.4, 0.4, 3.0},
                    hasTurret ? "gun" : "hull", 80);
            JsonArray ws = new JsonArray();
            ws.add(weapons.get(0));
            gun.add("weapons", ws);
            parts.add(gun);
        }
        root.add("parts", parts);
        return new GsonBuilder().setPrettyPrinting().create().toJson(root);
    }

    private static String attachmentFor(String transform) {
        if (transform == null) return "hull";
        return switch (transform.toLowerCase(Locale.ROOT)) {
            case "turret" -> "turret";
            case "barrel" -> "gun";
            default -> "hull";
        };
    }

    private static JsonObject part(String id, String type, double[] center, double[] size, String attachedTo, int hp) {
        JsonObject p = new JsonObject();
        p.addProperty("id", id);
        p.addProperty("type", type);
        p.add("center", arr(center));
        p.add("size", arr(size));
        p.addProperty("attached_to", attachedTo);
        p.addProperty("max_health", hp);
        p.addProperty("armor", 0);
        return p;
    }

    private static JsonArray arr(double[] v) {
        JsonArray a = new JsonArray();
        for (double d : v) a.add(Math.round(d * 1000.0) / 1000.0);
        return a;
    }

    private static double[] scale(double[] v, double f) {
        return new double[]{v[0] * f, v[1] * f, v[2] * f};
    }
}
