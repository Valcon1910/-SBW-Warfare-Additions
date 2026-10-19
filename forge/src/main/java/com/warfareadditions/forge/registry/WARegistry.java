package com.warfareadditions.forge.registry;

import com.warfareadditions.core.WAConstants;
import com.warfareadditions.forge.item.DamageStickItem;
import com.warfareadditions.forge.item.FieldRepairKitItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import com.warfareadditions.forge.entity.TurretWreckEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class WARegistry {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, WAConstants.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, WAConstants.MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, WAConstants.MOD_ID);

    public static final RegistryObject<FieldRepairKitItem> FIELD_REPAIR_KIT =
            ITEMS.register("field_repair_kit", () -> new FieldRepairKitItem(new Item.Properties().stacksTo(16)));

    /** Debug sticks, /give only (not in a creative tab). Add a percentage here for another variant. */
    public static final RegistryObject<DamageStickItem> DAMAGE_STICK_25 = damageStick(25);

    /** A thrown-off turret lying beside its hull (own health and hitbox). */
    public static final RegistryObject<EntityType<TurretWreckEntity>> TURRET_WRECK = ENTITIES.register("turret_wreck",
            () -> EntityType.Builder.<TurretWreckEntity>of(TurretWreckEntity::new, MobCategory.MISC).sized(1f, 0.8f)
                    .clientTrackingRange(8).updateInterval(10).noSave().build("turret_wreck"));

    public static final RegistryObject<SoundEvent> PART_HIT = sound("part_hit");
    public static final RegistryObject<SoundEvent> TRACK_SNAP = sound("track_snap");
    public static final RegistryObject<SoundEvent> ENGINE_SPUTTER = sound("engine_sputter");
    public static final RegistryObject<SoundEvent> ROTOR_SPIN_DOWN = sound("rotor_spin_down");
    public static final RegistryObject<SoundEvent> PART_DESTROYED = sound("part_destroyed");
    public static final RegistryObject<SoundEvent> FIRE_LOOP = sound("fire_loop");
    public static final RegistryObject<SoundEvent> REPAIR = sound("repair");

    private WARegistry() {
    }

    private static RegistryObject<DamageStickItem> damageStick(int percent) {
        return ITEMS.register("damage_stick_" + percent, () -> new DamageStickItem(new Item.Properties().stacksTo(1), percent));
    }

    private static RegistryObject<SoundEvent> sound(String name) {
        ResourceLocation id = new ResourceLocation(WAConstants.MOD_ID, name);
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(WARegistry::creativeTabs);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(FIELD_REPAIR_KIT.get());
        }
    }
}
