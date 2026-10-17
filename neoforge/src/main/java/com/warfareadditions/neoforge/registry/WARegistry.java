package com.warfareadditions.neoforge.registry;

import com.warfareadditions.core.WAConstants;
import com.warfareadditions.neoforge.item.FieldRepairKitItem;
import com.warfareadditions.neoforge.item.TankTrackItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class WARegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(WAConstants.MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, WAConstants.MOD_ID);

    public static final DeferredHolder<Item, FieldRepairKitItem> FIELD_REPAIR_KIT =
            ITEMS.register("field_repair_kit", () -> new FieldRepairKitItem(new Item.Properties().stacksTo(16)));

    public static final DeferredHolder<Item, TankTrackItem> TANK_TRACK =
            ITEMS.register("tank_track", () -> new TankTrackItem(new Item.Properties().stacksTo(8)));

    public static final DeferredHolder<SoundEvent, SoundEvent> PART_HIT = sound("part_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> TRACK_SNAP = sound("track_snap");
    public static final DeferredHolder<SoundEvent, SoundEvent> ENGINE_SPUTTER = sound("engine_sputter");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROTOR_SPIN_DOWN = sound("rotor_spin_down");
    public static final DeferredHolder<SoundEvent, SoundEvent> PART_DESTROYED = sound("part_destroyed");
    public static final DeferredHolder<SoundEvent, SoundEvent> FIRE_LOOP = sound("fire_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> REPAIR = sound("repair");

    private WARegistry() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WAConstants.MOD_ID, name);
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(WARegistry::creativeTabs);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(FIELD_REPAIR_KIT.get());
            event.accept(TANK_TRACK.get());
        }
    }
}
