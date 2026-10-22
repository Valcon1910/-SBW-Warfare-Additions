package com.componentdamage.neoforge.mixin;

import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.MountPose;
import com.componentdamage.neoforge.part.PartManager;
import com.warfarevehicles.entity.WarshipEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Warfare Vehicles warships (Yamato, Zumwalt) aim each gun mount on their own in {@code tickMounts}. A destroyed part
 * listing a mount's yaw bone in {@code freeze_bones} holds that mount where it is and stops it from firing; the
 * ship's other mounts keep working. Runs on both sides, so the frozen turret also renders still. Optional mod, so
 * {@code @Pseudo} with a string target and {@code require = 0}: without Warfare Vehicles this class is never loaded.
 */
@Pseudo
@Mixin(targets = "com.warfarevehicles.entity.WarshipEntity", remap = false)
public abstract class WarshipMountMixin implements MountPose {
    @Shadow @Final protected float[] mountYaw;
    @Shadow @Final protected float[] mountYawO;
    @Shadow @Final protected float[] mountElev;
    @Shadow @Final protected float[] mountElevO;
    @Shadow @Final protected boolean[] mountBears;

    @Shadow
    protected abstract net.minecraft.world.phys.Vec3 pivotLocal(int mount);

    @Override
    public int wa$mountIndex(String bone) {
        WarshipEntity.Mount[] mounts = ((WarshipEntity) (Object) this).mounts();
        for (int i = 0; i < mounts.length; i++) {
            if (bone.equals(mounts[i].yawBone())) return i;
        }
        return -1;
    }

    @Override
    public double[] wa$mountPivot(int mount) {
        net.minecraft.world.phys.Vec3 p = pivotLocal(mount);
        return new double[]{p.x, p.y, p.z};
    }

    @Override
    public float wa$mountTurn(int mount, float partialTick) {
        WarshipEntity self = (WarshipEntity) (Object) this;
        return net.minecraft.util.Mth.wrapDegrees(self.getMountYaw(mount, partialTick) - self.mounts()[mount].restYaw());
    }

    @Inject(method = "tickMounts", at = @At("TAIL"), require = 0)
    private void wa$freezeBrokenMounts(CallbackInfo ci) {
        WarshipEntity self = (WarshipEntity) (Object) this;
        VehicleParts parts = PartManager.peek(self);
        if (parts == null) return;
        WarshipEntity.Mount[] mounts = null;
        for (int p = 0; p < parts.size(); p++) {
            PartDefinition def = parts.part(p);
            if (def.freezeBones().isEmpty() || parts.state(p) != PartState.DESTROYED) continue;
            if (mounts == null) mounts = self.mounts();
            for (int i = 0; i < mounts.length; i++) {
                if (!def.freezeBones().contains(mounts[i].yawBone())) continue;
                // tickMounts copied the last pose into the O arrays first, so this holds the mount still
                mountYaw[i] = mountYawO[i];
                mountElev[i] = mountElevO[i];
                mountBears[i] = false;
            }
        }
    }
}
