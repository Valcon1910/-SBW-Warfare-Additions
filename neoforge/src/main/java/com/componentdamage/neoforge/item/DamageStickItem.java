package com.componentdamage.neoforge.item;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.damage.DamageModel;
import com.componentdamage.core.part.PartLabels;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartDamageHandler;
import com.componentdamage.neoforge.part.PartManager;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Debug/admin tool: left-click (swing) deals a fixed share of the looked-at component's max health, at any range up to
 * {@link #RANGE} blocks (stops at blocks). Aiming at the hull but no component hits the body part.
 */
public class DamageStickItem extends Item {
    // Always show the enchantment glint, without a real enchantment.
    @Override
    public boolean isFoil(net.minecraft.world.item.ItemStack stack) {
        return true;
    }

    private static final double RANGE = 512.0;
    private static final DamageModel.SegmentHit HIT = new DamageModel.SegmentHit();

    private final int percent;

    public DamageStickItem(Properties properties, int percent) {
        super(properties);
        this.percent = percent;
    }

    /** Left-click: the swing reaches the server through the vanilla swing packet, so it works aimed at air too. */
    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity, InteractionHand hand) {
        if (entity instanceof Player player && !entity.level().isClientSide() && player.getMainHandItem() == stack
                && !player.getCooldowns().isOnCooldown(this)) {
            strike(entity.level(), player);
        }
        return false;
    }

    /** No melee hit and no block breaking: only the ranged strike. */
    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        return true;
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return false;
    }

    private void strike(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
        HitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        AABB area = new AABB(eye, end).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, player, eye, end, area,
                e -> e instanceof VehicleEntity v && !v.isWreck() && v.getPassengers().stream().noneMatch(p -> p == player), 0f);
        VehicleParts parts = hit != null && hit.getEntity() instanceof VehicleEntity v ? PartManager.get(v) : null;
        if (parts == null) {
            player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".damage_stick_no_target"), true);
            return;
        }
        VehicleEntity vehicle = (VehicleEntity) hit.getEntity();
        PartManager.updateObbs(vehicle, parts, 1f);
        int index = DamageModel.closestPartOnSegment(parts, eye.x, eye.y, eye.z, end.x, end.y, end.z, HIT)
                ? HIT.part : DamageModel.bodyIndex(parts);
        if (index < 0) {
            player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".damage_stick_no_target"), true);
            return;
        }
        PartDamageHandler.damagePart(vehicle, parts, index, parts.maxHealth(index) * percent / 100f);
        String id = parts.part(index).id();
        Component name = Component.translatableWithFallback(PartLabels.key(WAConstants.MOD_ID, id), PartLabels.prettify(id));
        player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".damage_stick_hit", name,
                Math.round(parts.fraction(index) * 100)), true);
        player.getCooldowns().addCooldown(this, 4);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item." + WAConstants.MOD_ID + ".damage_stick.tooltip", percent));
    }
}
