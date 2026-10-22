package com.componentdamage.neoforge.mixin;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.damage.DamageModel;
import com.componentdamage.core.part.BuiltinPartMirror;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.AirshipCrashHandler;
import com.componentdamage.neoforge.part.MovementHandler;
import com.componentdamage.neoforge.part.PartDamageHandler;
import com.componentdamage.neoforge.part.PartHolder;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.PartRuntime;
import com.componentdamage.neoforge.part.SbwTurretWreck;
import com.componentdamage.neoforge.part.WeaponHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.atsuishio.superbwarfare.tools.OBB;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * All hooks into SBW's {@code com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity}. Every target is an
 * SBW-defined method (no vanilla names), so {@code remap = false} works without a refmap on both loaders. Each was
 * verified to exist with the same descriptor in SBW 0.8.9-final and 0.8.9.2. The version-specific
 * {@code vehicleShoot(LivingEntity, String...)} overloads live in {@link VehicleShootFinalMixin} and
 * {@link VehicleShoot0892Mixin}, which {@link WAMixinPlugin} applies only to the SBW version that has them.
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
    // Hitboxes: VehicleEntity.getOBBs(). SBW's projectiles, explosions and our own hull checks all read it, so the
    // boxes of destroyed wheels/tracks and of a thrown-off turret are dropped here (repairs aim at our part boxes).
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "getOBBs()Ljava/util/List;", at = @At("RETURN"), cancellable = true, require = 1)
    private void wa$dropDestroyedWheelBoxes(CallbackInfoReturnable<List<OBB>> cir) {
        List<OBB> obbs = cir.getReturnValue();
        if (obbs == null || obbs.isEmpty()) return;
        VehicleEntity self = wa$self();
        VehicleParts parts = PartManager.peek(self);
        if (parts == null) return;
        // Wheels gone: the collision box loses its bottom down to the hull's underside, so the vehicle settles
        double lift = MovementHandler.floorLift(self);
        if (lift > 0) {
            obbs = new ArrayList<>(obbs);
            for (int k = 0; k < obbs.size(); k++) {
                OBB o = obbs.get(k);
                if (!"COLLISION".equals(o.part.name())) continue;
                org.joml.Vector3d ext = new org.joml.Vector3d(o.extents());
                double cut = Math.min(lift, ext.y * 2 - 0.2) * 0.5;
                if (cut <= 0) continue;
                ext.y -= cut;
                org.joml.Vector3d up = o.rotation().transform(new org.joml.Vector3d(0, cut, 0));
                obbs.set(k, new OBB(new org.joml.Vector3d(o.center).add(up), ext, new org.joml.Quaterniond(o.rotation()), o.part));
            }
            cir.setReturnValue(obbs);
        }
        if (!parts.anyHitboxGone()) return;
        PartManager.updateObbs(self, parts, 1f);
        boolean turretOff = parts.turretOff();
        List<OBB> kept = null;
        for (int k = 0; k < obbs.size(); k++) {
            OBB o = obbs.get(k);
            String tag = o.part.name();
            boolean gone = tag.startsWith("WHEEL") ? parts.nearestWheelGone(o.center.x, o.center.y, o.center.z)
                    : turretOff && "TURRET".equals(tag);
            if (gone && kept == null) {
                kept = new ArrayList<>(obbs.subList(0, k));
            } else if (!gone && kept != null) {
                kept.add(o);
            }
        }
        if (kept != null) cir.setReturnValue(kept);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Broken-wheel pose: SBW builds hitboxes, turret, seats and shoot positions from these two transforms. SBW's own
    // terrain tilt resets the hull rotation every tick, so the drop and lean go on top of its result here instead.
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "getVehicleYOffsetTransform(F)Lorg/joml/Matrix4d;", at = @At("RETURN"), require = 0)
    private void wa$wheelPoseTransform(float partialTick, CallbackInfoReturnable<org.joml.Matrix4d> cir) {
        if (MovementHandler.hasWheelPose(wa$self())) MovementHandler.wheelPose(wa$self(), partialTick, cir.getReturnValue());
    }

    @Inject(method = "getClientVehicleTransform(F)Lorg/joml/Matrix4d;", at = @At("RETURN"), require = 0)
    private void wa$wheelPoseClientTransform(float partialTick, CallbackInfoReturnable<org.joml.Matrix4d> cir) {
        if (MovementHandler.hasWheelPose(wa$self())) MovementHandler.wheelPose(wa$self(), partialTick, cir.getReturnValue());
    }

    /** SBW 0.8.9-final: a hull that explodes throws its turret off only when the turret ring and main gun are both at or below 30%. */
    @Redirect(method = "destroy()V", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;hasTurret()Z"), require = 0)
    private boolean wa$oneTurretWreck(VehicleEntity self) {
        return self.hasTurret() && SbwTurretWreck.hullMayThrow(self);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Damage: VehicleEntity.onHurt(float, Entity, boolean). SBW's hurt() calls it with send = true after its own
    // damage modifiers and after storing lastDamageSource; it subtracts the hull health.
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "onHurt(FLnet/minecraft/world/entity/Entity;Z)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$routeDamageToParts(float amount, Entity attacker, boolean send, CallbackInfo ci) {
        if (AirshipCrashHandler.ignoresDamage(wa$self())) {
            // A crashing airship finishes its dive (SBW discards wrecks at -max health)
            ci.cancel();
            return;
        }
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
    // VehicleEntity.handlePartHealth(): SBW's built-in 5-part system (regenerating). Replaced for vehicles we define:
    // its health values mirror our parts so SBW's own vehicle damage display shows them, while its *_DAMAGED flags
    // (the only thing SBW's movement code reads) stay off, so penalties are never applied twice.
    // ---------------------------------------------------------------------------------------------------------------

    @Inject(method = "handlePartHealth()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$replaceBuiltinParts(CallbackInfo ci) {
        VehicleEntity self = wa$self();
        VehicleParts parts = PartManager.peek(self);
        if (parts == null || !parts.definition().replaceBuiltinParts()) return;
        float[] f = PartManager.runtime(self).builtinFractions;
        BuiltinPartMirror.compute(parts, f);
        self.setTurretHealth(self.getTurretMaxHealth() * f[BuiltinPartMirror.TURRET]);
        self.setLeftWheelHealth(self.getWheelMaxHealth() * f[BuiltinPartMirror.LEFT_WHEEL]);
        self.setRightWheelHealth(self.getWheelMaxHealth() * f[BuiltinPartMirror.RIGHT_WHEEL]);
        self.setMainEngineHealth(self.getEngineMaxHealth() * f[BuiltinPartMirror.MAIN_ENGINE]);
        self.setSubEngineHealth(self.getEngineMaxHealth() * f[BuiltinPartMirror.SUB_ENGINE]);
        self.setTurretDamaged(false);
        self.setLeftWheelDamaged(false);
        self.setRightWheelDamaged(false);
        self.setMainEngineDamaged(false);
        self.setSubEngineDamaged(false);
        // Vehicle health follows the parts (definitions with a body part); also catches SBW's own hull heals
        float fraction = DamageModel.vehicleHealthFraction(parts);
        if (!Float.isNaN(fraction) && !self.isWreck() && !self.level().isClientSide()
                && !PartManager.runtime(self).forcedDeath) {
            float target = self.getMaxHealth() * fraction;
            if (Math.abs(self.getHealth() - target) > 0.01f) self.setHealth(target);
        }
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

    // Gunner gun mounts (gunYRot / gunXRot, VehicleWeaponUtils) sit on the turret: they jam with it
    @ModifyVariable(method = "setGunYRot(F)V", at = @At("HEAD"), argsOnly = true, require = 1)
    private float wa$gunYaw(float value) {
        return WeaponHandler.turretRotation(wa$self(), wa$self().getGunYRot(), value);
    }

    @ModifyVariable(method = "setGunXRot(F)V", at = @At("HEAD"), argsOnly = true, require = 1)
    private float wa$gunPitch(float value) {
        return WeaponHandler.turretRotation(wa$self(), wa$self().getGunXRot(), value);
    }

    // Propeller / rotor spin (renderers draw propellerRot): a destroyed propeller or main rotor never turns
    @ModifyVariable(method = "setPropellerRot(F)V", at = @At("HEAD"), argsOnly = true, require = 1)
    private float wa$propeller(float value) {
        return MovementHandler.propellerRotation(wa$self(), wa$self().getPropellerRot(), value);
    }

    // ...and never spins back up: the synced rotor speed drives SBW's helicopter sound on every client
    @ModifyVariable(method = "setSynchedPropellerRot(F)V", at = @At("HEAD"), argsOnly = true, require = 1)
    private float wa$rotorSpeed(float value) {
        return MovementHandler.rotorSpeed(wa$self(), wa$self().getSynchedPropellerRot(), value);
    }

    // ...and makes no rotor/engine noise: SBW's engine sound loop takes its volume from here
    @Inject(method = "getEngineSoundVolume()F", at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$engineVolume(CallbackInfoReturnable<Float> cir) {
        if (MovementHandler.engineSilenced(wa$self())) cir.setReturnValue(0f);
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

    /** Broken weapons drop out of the loadout: weapon switching skips them. */
    @Inject(method = "changeWeapon(IIZ)V", at = @At("RETURN"), require = 1)
    private void wa$skipBrokenWeapons(int seat, int value, boolean scroll, CallbackInfo ci) {
        WeaponHandler.afterWeaponChange(wa$self(), seat, value, scroll);
    }

    /** Both SBW versions: vehicleShoot(LivingEntity, UUID, Vec3), the seat's selected weapon. */
    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/util/UUID;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$shootSeat(LivingEntity living, UUID uuid, Vec3 target, CallbackInfo ci) {
        VehicleEntity self = wa$self();
        if (WeaponHandler.blockShot(self, living, WeaponHandler.weaponOf(self, living))) ci.cancel();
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
