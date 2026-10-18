package com.warfareadditions.neoforge.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.definition.DefinitionParser;
import com.warfareadditions.core.definition.DefinitionRegistry;
import com.warfareadditions.core.definition.VehicleDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads {@code data/<any namespace>/vehicle_parts/<vehicle namespace>/<vehicle path>.json}
 * (canonically {@code data/sbw_warfare_additions/vehicle_parts/superbwarfare/m_1a_2.json}). Reloads with /reload.
 */
public final class PartDefinitionLoader extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();

    public PartDefinitionLoader() {
        super(new Gson(), WAConstants.DEFINITION_FOLDER);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<String, VehicleDefinition> result = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> e : files.entrySet()) {
            ResourceLocation file = e.getKey();
            String defaultId = DefinitionParser.vehicleIdFromPath(file.getPath());
            String where = file.getNamespace() + ":" + WAConstants.DEFINITION_FOLDER + "/" + file.getPath() + ".json";
            try {
                VehicleDefinition def = DefinitionParser.parse(defaultId, e.getValue(),
                        msg -> LOGGER.warn("[{}] {}: {}", WAConstants.MOD_NAME, where, msg));
                if (def == null) continue;
                if (WAConstants.EXCLUDED_VEHICLES.contains(def.vehicleId())) continue; // no component damage by design
                ResourceLocation vehicle = ResourceLocation.tryParse(def.vehicleId());
                if (vehicle == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(vehicle)) {
                    // Fail soft: e.g. a definition for an addon vehicle that is not installed
                    LOGGER.warn("[{}] {}: unknown vehicle '{}', definition ignored", WAConstants.MOD_NAME, where, def.vehicleId());
                    continue;
                }
                if (def.parts().isEmpty()) {
                    LOGGER.warn("[{}] {}: no valid parts, definition ignored", WAConstants.MOD_NAME, where);
                    continue;
                }
                VehicleDefinition previous = result.put(def.vehicleId(), def);
                if (previous != null) {
                    LOGGER.info("[{}] {} overrides an earlier definition of {}", WAConstants.MOD_NAME, where, def.vehicleId());
                }
            } catch (RuntimeException ex) {
                LOGGER.error("[{}] {}: failed to parse: {}", WAConstants.MOD_NAME, where, ex.toString());
            }
        }
        DefinitionRegistry.server().replace(result);
        LOGGER.info("[{}] Loaded part definitions for {} vehicles", WAConstants.MOD_NAME, result.size());
    }
}
