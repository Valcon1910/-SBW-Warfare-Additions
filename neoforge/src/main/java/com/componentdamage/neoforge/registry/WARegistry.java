package com.componentdamage.neoforge.registry;

import com.componentdamage.core.WAConstants;
import com.componentdamage.neoforge.item.DamageStickItem;
import com.componentdamage.neoforge.item.FieldRepairKitItem;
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

    /** Debug sticks, /give only (not in a creative tab). Add a percentage here for another variant. */
    public static final DeferredHolder<Item, DamageStickItem> DAMAGE_STICK_25 = damageStick(25);

    public static final DeferredHolder<SoundEvent, SoundEvent> PART_HIT = sound("part_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> TRACK_SNAP = sound("track_snap");
    public static final DeferredHolder<SoundEvent, SoundEvent> ENGINE_SPUTTER = sound("engine_sputter");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROTOR_SPIN_DOWN = sound("rotor_spin_down");
    public static final DeferredHolder<SoundEvent, SoundEvent> PART_DESTROYED = sound("part_destroyed");
    public static final DeferredHolder<SoundEvent, SoundEvent> FIRE_LOOP = sound("fire_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> REPAIR = sound("repair");

    /** Beta: wheel and track springs (hull heave, pitch and roll from the wheels). Off by default; synced to clients. */
    public static final net.minecraft.world.level.GameRules.Key<net.minecraft.world.level.GameRules.BooleanValue> SUSPENSION_BETA =
            net.minecraft.world.level.GameRules.register("betaVehicleSuspension", net.minecraft.world.level.GameRules.Category.MISC,
                    net.minecraft.world.level.GameRules.BooleanValue.create(false, (server, rule) -> server.getPlayerList().getPlayers().forEach(p -> net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, com.componentdamage.neoforge.network.WANetwork.definitionsPayload(server.getGameRules())))));
    /** Game rule {@code vehicleSlopeSliding}: ground vehicles roll down slopes and get a Space handbrake. */
    public static final net.minecraft.world.level.GameRules.Key<net.minecraft.world.level.GameRules.BooleanValue> SLOPE_SLIDING =
            net.minecraft.world.level.GameRules.register("vehicleSlopeSliding", net.minecraft.world.level.GameRules.Category.MISC,
                    net.minecraft.world.level.GameRules.BooleanValue.create(false, (server, rule) -> server.getPlayerList().getPlayers().forEach(p -> net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, com.componentdamage.neoforge.network.WANetwork.definitionsPayload(server.getGameRules())))));

    private WARegistry() {
    }

    private static DeferredHolder<Item, DamageStickItem> damageStick(int percent) {
        return ITEMS.register("damage_stick_" + percent, () -> new DamageStickItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC), percent));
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
        }
    }
}
