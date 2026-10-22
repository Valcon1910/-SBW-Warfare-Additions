package com.componentdamage.core.definition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.componentdamage.core.math.Mat3;
import com.componentdamage.core.part.Attachment;
import com.componentdamage.core.part.PartSide;
import com.componentdamage.core.part.PartType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Parses vehicle part definition JSON. Invalid parts are skipped with a warning instead of failing the whole file.
 */
public final class DefinitionParser {
    private DefinitionParser() {
    }

    /**
     * Converts a datapack file path relative to the {@code vehicle_parts} folder
     * ({@code superbwarfare/m_1a_2}) to a vehicle id ({@code superbwarfare:m_1a_2}). Returns null if the path has no
     * namespace folder.
     */
    public static String vehicleIdFromPath(String path) {
        int slash = path.indexOf('/');
        if (slash <= 0 || slash == path.length() - 1) return null;
        return path.substring(0, slash) + ":" + path.substring(slash + 1);
    }

    public static VehicleDefinition parse(String defaultVehicleId, String json, Consumer<String> warn) {
        return parse(defaultVehicleId, JsonParser.parseString(json), warn);
    }

    public static VehicleDefinition parse(String defaultVehicleId, JsonElement element, Consumer<String> warn) {
        if (!element.isJsonObject()) {
            warn.accept("root is not a JSON object");
            return null;
        }
        JsonObject root = element.getAsJsonObject();
        String vehicleId = root.has("vehicle") ? root.get("vehicle").getAsString() : defaultVehicleId;
        if (vehicleId == null || !vehicleId.contains(":")) {
            warn.accept("missing or invalid vehicle id '" + vehicleId + "'");
            return null;
        }
        vehicleId = vehicleId.toLowerCase(Locale.ROOT);

        boolean replace = getBool(root, "replace_builtin_parts", true);
        double healthMul = getDouble(root, "health_multiplier", 1.0);
        boolean balloonDetach = getBool(root, "balloon_detach", false);

        List<PartDefinition> parts = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        JsonArray arr = root.has("parts") && root.get("parts").isJsonArray() ? root.getAsJsonArray("parts") : new JsonArray();
        for (int i = 0; i < arr.size(); i++) {
            JsonElement e = arr.get(i);
            String where = vehicleId + " part #" + i;
            try {
                if (!e.isJsonObject()) throw new IllegalArgumentException("not an object");
                PartDefinition part = parsePart(e.getAsJsonObject());
                if (!ids.add(part.id())) throw new IllegalArgumentException("duplicate id '" + part.id() + "'");
                parts.add(part);
            } catch (RuntimeException ex) {
                warn.accept(where + ": " + ex.getMessage() + " (skipped)");
            }
        }
        if (parts.size() > 64) {
            warn.accept(vehicleId + ": more than 64 parts, extra parts ignored");
            parts = new ArrayList<>(parts.subList(0, 64));
        }
        return new VehicleDefinition(vehicleId, List.copyOf(parts), replace, healthMul, balloonDetach, root.toString());
    }

    static PartDefinition parsePart(JsonObject o) {
        String id = req(o, "id").getAsString();
        if (id.isBlank()) throw new IllegalArgumentException("blank id");
        String rawType = req(o, "type").getAsString();
        PartType type;
        try {
            type = PartType.parse(rawType);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("unknown type '" + rawType + "'");
        }

        PartSide side = o.has("side") ? PartSide.parse(o.get("side").getAsString()) : PartSide.NONE;
        String upper = rawType.toUpperCase(Locale.ROOT);
        if (side == PartSide.NONE && upper.equals("WHEEL_LEFT")) side = PartSide.LEFT;
        if (side == PartSide.NONE && upper.equals("WHEEL_RIGHT")) side = PartSide.RIGHT;
        int axle = o.has("axle") ? o.get("axle").getAsInt() : 0;

        double[] center = vec3(req(o, "center"), "center");
        double[] size = vec3(req(o, "size"), "size");
        for (double d : size) {
            if (!(d > 0)) throw new IllegalArgumentException("size components must be > 0");
        }
        double[] rotation = o.has("rotation") ? vec3(o.get("rotation"), "rotation") : new double[]{0, 0, 0};

        Attachment attachment = o.has("attached_to") ? Attachment.parse(o.get("attached_to").getAsString()) : Attachment.HULL;
        String transform = o.has("transform") ? o.get("transform").getAsString() : attachment.sbwTransform();

        float maxHealth = (float) getDouble(o, "max_health", 100.0);
        if (!(maxHealth > 0)) throw new IllegalArgumentException("max_health must be > 0");
        float armor = (float) Math.max(0, getDouble(o, "armor", 0.0));

        List<String> weapons = strings(o, "weapons");
        List<String> hideBones = strings(o, "hide_bones");
        List<String> freezeBones = strings(o, "freeze_bones");

        EffectOverrides effects = EffectOverrides.NONE;
        if (o.has("effects") && o.get("effects").isJsonObject()) {
            JsonObject eo = o.getAsJsonObject("effects");
            effects = new EffectOverrides(
                    eo.has("smoke") ? eo.get("smoke").getAsBoolean() : null,
                    eo.has("fire") ? eo.get("fire").getAsBoolean() : null,
                    eo.has("debris") ? eo.get("debris").getAsBoolean() : null,
                    getDouble(eo, "intensity", 1.0));
        }

        return new PartDefinition(id, type, side, axle, center, size, rotation, attachment, transform,
                maxHealth, armor, weapons, hideBones, freezeBones, effects,
                o.has("counts_for_vehicle_health") ? o.get("counts_for_vehicle_health").getAsBoolean() : type.essential(),
                Mat3.fromEulerDegrees(rotation[0], rotation[1], rotation[2]),
                getBool(o, "falls_off", true),
                getBool(o, "destroys_vehicle", false));
    }

    private static JsonElement req(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) throw new IllegalArgumentException("missing '" + key + "'");
        return e;
    }

    private static double[] vec3(JsonElement e, String name) {
        if (!e.isJsonArray() || e.getAsJsonArray().size() != 3) {
            throw new IllegalArgumentException("'" + name + "' must be [x, y, z]");
        }
        JsonArray a = e.getAsJsonArray();
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    private static List<String> strings(JsonObject o, String key) {
        if (!o.has(key)) return List.of();
        JsonElement e = o.get(key);
        List<String> out = new ArrayList<>();
        if (e.isJsonArray()) {
            for (JsonElement s : e.getAsJsonArray()) out.add(s.getAsString());
        } else {
            out.add(e.getAsString());
        }
        return List.copyOf(out);
    }

    private static boolean getBool(JsonObject o, String key, boolean def) {
        return o.has(key) ? o.get(key).getAsBoolean() : def;
    }

    private static double getDouble(JsonObject o, String key, double def) {
        return o.has(key) ? o.get(key).getAsDouble() : def;
    }
}
