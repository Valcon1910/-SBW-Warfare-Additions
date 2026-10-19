package com.warfareadditions.forge.entity;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.effect.TurretFlight;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.forge.part.PartManager;
import com.warfareadditions.forge.part.SbwParticles;
import com.warfareadditions.forge.registry.WARegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/**
 * The wreck of a turret thrown off its destroyed ring, lying beside the hull: it has its own health and hitbox, and
 * when shot to pieces it blows up in a small blast and is gone. It draws nothing itself: the vehicle keeps drawing its
 * turret bone, placed where this wreck lies (TurretFlightRender). Not saved with the world.
 */
public class TurretWreckEntity extends Entity {
    private static final EntityDataAccessor<Integer> VEHICLE = SynchedEntityData.defineId(TurretWreckEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> WIDTH = SynchedEntityData.defineId(TurretWreckEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(TurretWreckEntity.class, EntityDataSerializers.FLOAT);
    private static final float[] LAND = new float[5];

    private float health = 1f;

    public TurretWreckEntity(EntityType<? extends TurretWreckEntity> type, Level level) {
        super(type, level);
    }

    /** Server: spawns the wreck where the turret of {@code vehicle} (ring part {@code ring}) will land. */
    public static void spawn(VehicleEntity vehicle, VehicleParts parts, int ring) {
        if (!(vehicle.level() instanceof ServerLevel level)) return;
        PartDefinition def = parts.part(ring);
        Obb box = parts.obb(ring);
        TurretFlight.landing(vehicle.getUUID().hashCode(), LAND);
        // Model pixels → SBW local blocks (model z is mirrored) → world through the hull transform
        Vector3d offset = new Vector3d(LAND[0] / 16.0, LAND[1] / 16.0, -LAND[2] / 16.0);
        hullRotation(vehicle, 1f).transformDirection(offset);
        double width = TurretFlight.wreckWidth(def.size()[0], def.size()[2]);
        double height = TurretFlight.wreckHeight(width);
        TurretWreckEntity wreck = new TurretWreckEntity(WARegistry.TURRET_WRECK.get(), level);
        wreck.entityData.set(VEHICLE, vehicle.getId());
        wreck.entityData.set(WIDTH, (float) width);
        wreck.entityData.set(HEIGHT, (float) height);
        wreck.health = (float) (parts.maxHealth(ring) * TurretFlight.WRECK_HEALTH);
        wreck.refreshDimensions();
        wreck.moveTo(box.cx + offset.x, box.cy + offset.y - height * 0.5, box.cz + offset.z, vehicle.getYRot(), 0f);
        level.addFreshEntity(wreck);
    }

    /** The hull's rotation (no translation or scale), local SBW axes → world. */
    public static Matrix4d hullRotation(VehicleEntity vehicle, float partialTick) {
        Matrix4d m = new Matrix4d(vehicle.getTransformFromString("Default", partialTick));
        m.setTranslation(0, 0, 0);
        return m.normalize3x3();
    }

    public VehicleEntity vehicle() {
        return level().getEntity(entityData.get(VEHICLE)) instanceof VehicleEntity v && !v.isRemoved() ? v : null;
    }

    /** Whether the turret has landed (it can't be hit in the air). */
    public boolean landed() {
        return tickCount >= TurretFlight.LAND_TICKS;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(VEHICLE, -1);
        entityData.define(WIDTH, 1f);
        entityData.define(HEIGHT, 0.8f);
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket() {
        return new net.minecraft.network.protocol.game.ClientboundAddEntityPacket(this);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (WIDTH.equals(key) || HEIGHT.equals(key)) refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(entityData.get(WIDTH), entityData.get(HEIGHT));
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            VehicleEntity vehicle = vehicle();
            // The vehicle is gone, or its ring was repaired (the turret is back in its seat)
            if (vehicle == null || !ringDestroyed(vehicle)) {
                discard();
                return;
            }
        } else {
            WreckClient.tick(this);
        }
        if (landed()) {
            Vec3 motion = getDeltaMovement().add(0, -0.04, 0);
            if (onGround()) motion = Vec3.ZERO;
            setDeltaMovement(motion);
            move(MoverType.SELF, motion);
        }
    }

    private static boolean ringDestroyed(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null) return false;
        for (int i = 0; i < parts.size(); i++) {
            PartDefinition d = parts.part(i);
            if (d.type() == PartType.TURRET_RING && d.fallsOff() && parts.enabled(i) && parts.health(i) <= 0) return true;
        }
        return false;
    }

    @Override
    public boolean isPickable() {
        return landed() && !isRemoved();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide() || !landed() || isRemoved() || isInvulnerableTo(source) || amount <= 0) return false;
        health -= amount;
        if (health <= 0 && level() instanceof ServerLevel level) {
            Vec3 c = getBoundingBox().getCenter();
            SbwParticles.blast(level, c.x, c.y, c.z, 1f, 1.2f, 1.3f);
            discard();
        }
        return true;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
