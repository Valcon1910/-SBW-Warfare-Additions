package com.componentdamage.forge.registry;

import com.componentdamage.core.WAConstants;
import com.componentdamage.forge.item.DamageStickItem;
import com.componentdamage.forge.item.FieldRepairKitItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class WARegistry {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, WAConstants.MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, WAConstants.MOD_ID);

    public static final RegistryObject<FieldRepairKitItem> FIELD_REPAIR_KIT =
            ITEMS.register("field_repair_kit", () -> new FieldRepairKitItem(new Item.Properties().stacksTo(16)));

    /** Debug sticks, /give only (not in a creative tab). Add a percentage here for another variant. */
    public static final RegistryObject<DamageStickItem> DAMAGE_STICK_25 = damageStick(25);

    public static final RegistryObject<SoundEvent> PART_HIT = sound("part_hit");
    public static final RegistryObject<SoundEvent> TRACK_SNAP = sound("track_snap");
    public static final RegistryObject<SoundEvent> ENGINE_SPUTTER = sound("engine_sputter");
    public static final RegistryObject<SoundEvent> ROTOR_SPIN_DOWN = sound("rotor_spin_down");
    public static final RegistryObject<SoundEvent> PART_DESTROYED = sound("part_destroyed");
    public static final RegistryObject<SoundEvent> FIRE_LOOP = sound("fire_loop");
    public static final RegistryObject<SoundEvent> REPAIR = sound("repair");

    /** Beta: wheel and track springs (hull heave, pitch and roll from the wheels). Off by default; synced to clients. */
    public static final net.minecraft.world.level.GameRules.Key<net.minecraft.world.level.GameRules.BooleanValue> SUSPENSION_BETA =
            net.minecraft.world.level.GameRules.register("betaVehicleSuspension", net.minecraft.world.level.GameRules.Category.MISC,
                    net.minecraft.world.level.GameRules.BooleanValue.create(false, (server, rule) -> server.getPlayerList().getPlayers().forEach(com.componentdamage.forge.network.WANetwork::sendDefinitions)));
    /** Game rule {@code vehicleSlopeSliding}: ground vehicles roll down slopes and get a Space handbrake. */
    public static final net.minecraft.world.level.GameRules.Key<net.minecraft.world.level.GameRules.BooleanValue> SLOPE_SLIDING =
            net.minecraft.world.level.GameRules.register("vehicleSlopeSliding", net.minecraft.world.level.GameRules.Category.MISC,
                    net.minecraft.world.level.GameRules.BooleanValue.create(false, (server, rule) -> server.getPlayerList().getPlayers().forEach(com.componentdamage.forge.network.WANetwork::sendDefinitions)));

    private WARegistry() {
    }

    private static RegistryObject<DamageStickItem> damageStick(int percent) {
        return ITEMS.register("damage_stick_" + percent, () -> new DamageStickItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC), percent));
    }

    private static RegistryObject<SoundEvent> sound(String name) {
        ResourceLocation id = new ResourceLocation(WAConstants.MOD_ID, name);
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
        }
    }
}
