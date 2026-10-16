package com.warfareadditions.neoforge.mixin;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.part.MovementHandler;
import com.warfareadditions.neoforge.part.PartDamageHandler;
import com.warfareadditions.neoforge.part.PartHolder;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.PartRuntime;
import com.warfareadditions.neoforge.part.WeaponHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * All hooks into SBW's {@code com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity}. Every target is an
 * SBW-defined method (no vanilla names), so {@code remap = false} works without a refmap on both loaders. Each was
 * verified to exist with the same descriptor in SBW 0.8.9-final and 0.8.9.2, except the {@code vehicleShoot(String...)}
 * overloads, which differ per version and are {@code require = 0}.
 */
@Mixin(value = VehicleEntity.class, remap = false)
public abstract class VehicleEntityMixin implements PartHolder {
    @Unique
    private PartRuntime wa$runtime;

    @Override
    public PartRuntime wa$runtime() {
        PartRuntime rt = wa$runtime;
        if (rt == null) {
            rt = new PartRuntime();
            wa$runtime = rt;
        }
        return rt;
    }

    @Unique
    private VehicleEntity wa$self() {
        return (VehicleEntity) (Object) this;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Damage: VehicleEntity.onHurt(float, Entity, boolean). SBW's hurt() calls it with send = true after its own
    // damage modifiers and after storing lastDamageSource; it subtracts the hull health.
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "onHurt(FLnet/minecraft/world/entity/Entity;Z)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$routeDamageToParts(float amount, Entity attacker, boolean send, CallbackInfo ci) {
        PartRuntime rt = wa$runtime();
        if (!send || rt.reentrant) return;
        VehicleEntity self = wa$self();
        float hull = PartDamageHandler.onVehicleHurt(self, amount);
        if (hull != amount) {
            // Re-run SBW's onHurt with the adjusted hull amount (indicator sounds, repair cooldown, health)
            ci.cancel();
            rt.reentrant = true;
            try {
                self.onHurt(hull, attacker, true);
            } finally {
                rt.reentrant = false;
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // VehicleEntity.handlePartHealth(): SBW's built-in 5-part system (regenerating). Disabled for vehicles we define.
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "handlePartHealth()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$replaceBuiltinParts(CallbackInfo ci) {
        VehicleEntity self = wa$self();
        VehicleParts parts = PartManager.peek(self);
        if (parts == null || !parts.definition().replaceBuiltinParts()) return;
        self.setTurretHealth(self.getTurretMaxHealth());
        self.setLeftWheelHealth(self.getWheelMaxHealth());
        self.setRightWheelHealth(self.getWheelMaxHealth());
        self.setMainEngineHealth(self.getEngineMaxHealth());
        self.setSubEngineHealth(self.getEngineMaxHealth());
        self.setTurretDamaged(false);
        self.setLeftWheelDamaged(false);
        self.setRightWheelDamaged(false);
        self.setMainEngineDamaged(false);
        self.setSubEngineDamaged(false);
        ci.cancel();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Movement: VehicleEntity.travel() dispatches to VehicleEngineUtils.trackEngine/wheelEngine/helicopterEngine/...
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "travel()V", at = @At("HEAD"), require = 1)
    private void wa$beforeTravel(CallbackInfo ci) {
        MovementHandler.beforeTravel(wa$self());
    }

    @Inject(method = "travel()V", at = @At("RETURN"), require = 1)
    private void wa$afterTravel(CallbackInfo ci) {
        MovementHandler.afterTravel(wa$self());
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Turret ring: Kotlin property setters of VehicleEntity.turretYRot / turretXRot / turretYRotLock. Every turret
    // writer (VehicleWeaponUtils.turretAutoAimFromVector for players and AI) goes through them.
    // ---------------------------------------------------------------------------------------------------------------

    @ModifyVariable(method = "setTurretYRot(F)V", at = @At("HEAD"), argsOnly = true, require = 1)
    private float wa$turretYaw(float value) {
        return WeaponHandler.turretRotation(wa$self(), wa$self().getTurretYRot(), value);
    }

    @ModifyVariable(method = "setTurretXRot(F)V", at = @At("HEAD"), argsOnly = true, require = 1)
    private float wa$turretPitch(float value) {
        return WeaponHandler.turretRotation(wa$self(), wa$self().getTurretXRot(), value);
    }

    @ModifyVariable(method = "setTurretYRotLock(F)V", at = @At("HEAD"), argsOnly = true, require = 1)
    private float wa$turretLock(float value) {
        return WeaponHandler.turretLock(wa$self(), value);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Main gun: VehicleEntity.canShoot(LivingEntity) gates HUD/AI; vehicleShoot(...) is the server fire entry point
    // (VehicleFireMessage). getShootVec(...) gives the shot direction (spread when the gun is damaged).
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "canShoot(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$canShoot(LivingEntity living, CallbackInfoReturnable<Boolean> cir) {
        VehicleEntity self = wa$self();
        if (WeaponHandler.disabled(self, WeaponHandler.weaponOf(self, living))) cir.setReturnValue(false);
    }

    /** Both SBW versions: vehicleShoot(LivingEntity, UUID, Vec3), the seat's selected weapon. */
    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/util/UUID;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$shootSeat(LivingEntity living, UUID uuid, Vec3 target, CallbackInfo ci) {
        VehicleEntity self = wa$self();
        if (WeaponHandler.blockShot(self, living, WeaponHandler.weaponOf(self, living))) ci.cancel();
    }

    /** 0.8.9-final: vehicleShoot(LivingEntity, String). */
    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void wa$shootNamed(LivingEntity living, String weapon, CallbackInfo ci) {
        if (WeaponHandler.blockShot(wa$self(), living, weapon)) ci.cancel();
    }

    /** 0.8.9.2: vehicleShoot(LivingEntity, String, Vec3). */
    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void wa$shootNamedAt(LivingEntity living, String weapon, Vec3 target, CallbackInfo ci) {
        if (WeaponHandler.blockShot(wa$self(), living, weapon)) ci.cancel();
    }

    /** 0.8.9.2: vehicleShoot(LivingEntity, String, UUID, Vec3). */
    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;Ljava/util/UUID;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void wa$shootNamedTarget(LivingEntity living, String weapon, UUID uuid, Vec3 target, CallbackInfo ci) {
        if (WeaponHandler.blockShot(wa$self(), living, weapon)) ci.cancel();
    }

    @Inject(method = "getShootVec(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/world/phys/Vec3;",
            at = @At("RETURN"), cancellable = true, require = 1)
    private void wa$spreadSeat(Entity entity, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        VehicleEntity self = wa$self();
        if (!(self.level() instanceof ServerLevel) || !(entity instanceof LivingEntity living)) return;
        if (PartManager.peek(self) == null) return;
        cir.setReturnValue(WeaponHandler.spread(self, cir.getReturnValue(), WeaponHandler.weaponOf(self, living)));
    }

    @Inject(method = "getShootVec(Ljava/lang/String;F)Lnet/minecraft/world/phys/Vec3;",
            at = @At("RETURN"), cancellable = true, require = 1)
    private void wa$spreadNamed(String weapon, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        VehicleEntity self = wa$self();
        if (!(self.level() instanceof ServerLevel) || PartManager.peek(self) == null) return;
        cir.setReturnValue(WeaponHandler.spread(self, cir.getReturnValue(), weapon));
    }
}
