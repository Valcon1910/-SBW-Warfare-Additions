package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.TrackFitting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Fitting a destroyed track with SBW's own Track item, or a destroyed rotor/propeller with SBW's Large Propeller (main
 * rotors, lift fans, big propellers like the Kirov's) or Propeller (tail rotors, small propellers), or a destroyed wheel with SBW's Wheel, or a destroyed engine with SBW's Large Motor (normal engines) or Motor
 * (small engines, see {@link com.warfareadditions.core.definition.PartDefinition#isSmallEngine}): hold right-click on the vehicle (standing next to it)
 * for 5 seconds while looking at the destroyed part. The interaction is taken over on both sides, so the player never
 * mounts the vehicle while doing it.
 */
public final class TrackFittingHandler {
    public static final ResourceLocation SBW_TRACK = ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "track");
    private static final TrackFitting FITTING = new TrackFitting();

    private TrackFittingHandler() {
    }

    public static final ResourceLocation SBW_PROPELLER = ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "propeller");
    public static final ResourceLocation SBW_LARGE_PROPELLER = ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "large_propeller");
    public static final ResourceLocation SBW_WHEEL = ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "wheel");
    public static final ResourceLocation SBW_MOTOR = ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "motor");
    public static final ResourceLocation SBW_LARGE_MOTOR = ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "large_motor");

    public static boolean isTrackItem(ItemStack stack) {
        return !stack.isEmpty() && SBW_TRACK.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    /** Part types {@code stack} can replace, or null when it is not a fitting item. */
    public static java.util.function.Predicate<com.warfareadditions.core.definition.PartDefinition> fits(ItemStack stack) {
        if (stack.isEmpty()) return null;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (SBW_TRACK.equals(id)) return d -> d.type().isTrack();
        if (SBW_LARGE_PROPELLER.equals(id)) return d -> d.type() == PartType.MAIN_ROTOR || d.type() == PartType.LIFT_FAN || d.isLargePropeller();
        if (SBW_WHEEL.equals(id)) return d -> d.type() == PartType.WHEEL;
        if (SBW_PROPELLER.equals(id)) return d -> d.type() == PartType.TAIL_ROTOR || d.type() == PartType.PROPELLER && !d.isLargePropeller();
        if (SBW_LARGE_MOTOR.equals(id)) return d -> d.type() == PartType.ENGINE && !d.isSmallEngine();
        if (SBW_MOTOR.equals(id)) return com.warfareadditions.core.definition.PartDefinition::isSmallEngine;
        return null;
    }

    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof VehicleEntity vehicle)) return;
        java.util.function.Predicate<com.warfareadditions.core.definition.PartDefinition> types = fits(event.getItemStack());
        if (types == null) return;
        boolean track = isTrackItem(event.getItemStack());
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem());
        String kind = track ? "track" : SBW_WHEEL.equals(itemId) ? "wheel"
                : SBW_MOTOR.equals(itemId) || SBW_LARGE_MOTOR.equals(itemId) ? "engine" : "propeller";
        Player player = event.getEntity();
        if (player.getRootVehicle() == vehicle || vehicle.isWreck()) return;
        int part = RepairHandler.destroyedPart(vehicle, player.getEyePosition(), player.getLookAngle(), types);
        // No matching destroyed part: right-click works as usual (e.g. getting in)
        if (part < 0) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (player.level().isClientSide()) return;

        long now = player.level().getGameTime();
        int held = FITTING.advance(player.getUUID(), vehicle.getId(), part, now);
        if (held >= TrackFitting.FIT_TICKS) {
            RepairHandler.fitTrack(vehicle, part);
            if (!player.getAbilities().instabuild) event.getItemStack().shrink(1);
            player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + "." + kind + "_replaced"), true);
            return;
        }
        int seconds = (TrackFitting.FIT_TICKS - held + 19) / 20;
        player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + "." + kind + "_fitting", seconds), true);
        if (held % 8 == 0) {
            vehicle.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.6f,
                    0.8f + 0.2f * held / TrackFitting.FIT_TICKS);
        }
    }

    public static void clear() {
        FITTING.clear();
    }
}
