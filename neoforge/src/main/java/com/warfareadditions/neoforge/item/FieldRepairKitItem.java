package com.warfareadditions.neoforge.item;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.RepairHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Channelled field repair: hold right-click on (or inside) a damaged vehicle. Restores a share of every damaged
 * part's health; destroyed parts first come back working.
 */
public class FieldRepairKitItem extends Item {
    private static final double REACH = 5.0;

    public FieldRepairKitItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!WAConfig.get().repairKitEnabled()) {
            if (!level.isClientSide()) player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".repair_kit_disabled"), true);
            return InteractionResultHolder.fail(stack);
        }
        VehicleEntity vehicle = target(player);
        if (vehicle == null) {
            if (!level.isClientSide()) player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".repair_kit_no_target"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (remaining % 10 == 0) {
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.35f, 1.4f);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (level.isClientSide() || !(entity instanceof Player player)) return stack;
        VehicleEntity vehicle = target(player);
        int repaired = vehicle == null ? 0 : RepairHandler.repairKit(vehicle);
        if (repaired > 0) {
            player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".repair_kit_done", repaired), true);
            if (!player.getAbilities().instabuild) stack.shrink(1);
        } else {
            player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".repair_kit_no_target"), true);
        }
        return stack;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return Math.max(1, WAConfig.get().repairKitUseTicks());
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BRUSH;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item." + WAConstants.MOD_ID + ".field_repair_kit.tooltip"));
    }

    /** The ridden vehicle, otherwise the looked-at one within reach; only if it has damaged parts. */
    private static VehicleEntity target(Player player) {
        VehicleEntity vehicle = null;
        if (player.getVehicle() instanceof VehicleEntity ridden) {
            vehicle = ridden;
        } else {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle();
            Vec3 end = eye.add(look.scale(REACH));
            AABB area = player.getBoundingBox().expandTowards(look.scale(REACH)).inflate(1.0);
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(player.level(), player, eye, end, area, e -> e instanceof VehicleEntity, 0f);
            if (hit != null && hit.getEntity() instanceof VehicleEntity looked) vehicle = looked;
        }
        if (vehicle == null || vehicle.isWreck()) return null;
        VehicleParts parts = PartManager.get(vehicle);
        return parts != null && parts.anyDamaged() ? vehicle : null;
    }
}
