package com.neurolink.entity;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.NeuralRenderMath;
import com.neurolink.logic.ProjectionRotationMath;
import com.neurolink.logic.TelekineticOperationConstants;
import com.neurolink.logic.TelekineticStandbyPlacement;
import org.joml.Vector3f;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Lightweight floating entity hosting a player's telekinetically operated vanilla tool.
 * Immune to world/explosion damage; flags environmental hazards for emergency overload recall.
 */
public class TelekineticToolEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> TOOL_STACK = SynchedEntityData.defineId(
            TelekineticToolEntity.class,
            EntityDataSerializers.ITEM_STACK
    );
    private static final EntityDataAccessor<Boolean> WORKING = SynchedEntityData.defineId(
            TelekineticToolEntity.class,
            EntityDataSerializers.BOOLEAN
    );
    private static final EntityDataAccessor<Optional<BlockPos>> TARGET_POS = SynchedEntityData.defineId(
            TelekineticToolEntity.class,
            EntityDataSerializers.OPTIONAL_BLOCK_POS
    );
    private static final EntityDataAccessor<Optional<UUID>> OWNER_UUID = SynchedEntityData.defineId(
            TelekineticToolEntity.class,
            EntityDataSerializers.OPTIONAL_UUID
    );
    private static final EntityDataAccessor<Boolean> RETURNING = SynchedEntityData.defineId(
            TelekineticToolEntity.class,
            EntityDataSerializers.BOOLEAN
    );

    private static Function<TelekineticToolEntity, Integer> clientTrailColorResolver =
            tool -> TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR;

    private boolean hazardTriggered = false;
    private Vec3 desiredPosition = Vec3.ZERO;

    private boolean hasClientTrackTarget = false;
    private Vec3 clientTrackedPos = Vec3.ZERO;
    private float clientTrackedYaw = 0.0f;
    private float clientTrackedPitch = 0.0f;
    private float clientPrevSpeed = 0.0f;
    private float clientSmoothSpeed = 0.0f;
    private float clientPrevYawDelta = 0.0f;
    private float clientSmoothYawDelta = 0.0f;
    private float clientPrevWorkBlend = 0.0f;
    private float clientWorkBlend = 0.0f;

    public TelekineticToolEntity(EntityType<? extends TelekineticToolEntity> type, Level world) {
        super(type, world);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static void setClientTrailColorResolver(Function<TelekineticToolEntity, Integer> resolver) {
        clientTrailColorResolver = resolver != null
                ? resolver
                : tool -> TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR;
    }

    public float getSmoothSpeed(float tickDelta) {
        return Mth.lerp(tickDelta, this.clientPrevSpeed, this.clientSmoothSpeed);
    }

    public float getSmoothYawDelta(float tickDelta) {
        return Mth.lerp(tickDelta, this.clientPrevYawDelta, this.clientSmoothYawDelta);
    }

    public float getWorkBlend(float tickDelta) {
        return Mth.lerp(tickDelta, this.clientPrevWorkBlend, this.clientWorkBlend);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int interpolationSteps, boolean interpolate) {
        this.clientTrackedPos = new Vec3(x, y, z);
        this.clientTrackedYaw = yaw;
        this.clientTrackedPitch = pitch;
        this.hasClientTrackTarget = true;
        if (this.position().distanceToSqr(this.clientTrackedPos) > 64.0) {
            this.setPos(x, y, z);
            this.xo = x;
            this.yo = y;
            this.zo = z;
            this.setYRot(yaw);
            this.yRotO = yaw;
            this.setXRot(pitch);
            this.xRotO = pitch;
        }
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(TOOL_STACK, ItemStack.EMPTY);
        this.entityData.define(WORKING, false);
        this.entityData.define(TARGET_POS, Optional.empty());
        this.entityData.define(OWNER_UUID, Optional.empty());
        this.entityData.define(RETURNING, false);
    }

    public ItemStack getToolStack() {
        return this.entityData.get(TOOL_STACK);
    }

    public void setToolStack(ItemStack stack) {
        this.entityData.set(TOOL_STACK, stack == null ? ItemStack.EMPTY : stack.copy());
    }

    public boolean isWorking() {
        return this.entityData.get(WORKING);
    }

    public void setWorking(boolean working) {
        this.entityData.set(WORKING, working);
    }

    public boolean isReturning() {
        return this.entityData.get(RETURNING);
    }

    public void setReturning(boolean returning) {
        this.entityData.set(RETURNING, returning);
    }

    public Optional<BlockPos> getTargetPos() {
        return this.entityData.get(TARGET_POS);
    }

    public void setTargetPos(BlockPos pos) {
        this.entityData.set(TARGET_POS, Optional.ofNullable(pos));
    }

    public Optional<UUID> getOwnerUuid() {
        return this.entityData.get(OWNER_UUID);
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.entityData.set(OWNER_UUID, Optional.ofNullable(ownerUuid));
    }

    public void setDesiredPosition(Vec3 desiredPosition) {
        this.desiredPosition = desiredPosition;
    }

    public boolean consumeHazardTriggered() {
        boolean triggered = this.hazardTriggered;
        this.hazardTriggered = false;
        return triggered;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource damageSource) {
        if (!this.level().isClientSide && damageSource.is(DamageTypeTags.IS_EXPLOSION)) {
            this.hazardTriggered = true;
        }
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide && source.is(DamageTypeTags.IS_EXPLOSION)) {
            this.hazardTriggered = true;
        }
        return false;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            tickClientMotionAndVisuals();
            return;
        }

        if (!(this.level() instanceof ServerLevel serverWorld)) {
            return;
        }

        Optional<UUID> ownerId = getOwnerUuid();
        if (ownerId.isEmpty()) {
            this.discard();
            return;
        }
        ServerPlayer owner = serverWorld.getServer().getPlayerList().getPlayer(ownerId.get());
        if (owner == null) {
            // Owner offline/unloaded: discard silently; PlayerNeuralComponent owns the authoritative ItemStack
            this.discard();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(owner);
        if (!this.getUUID().equals(comp.getActiveToolEntityUuid())) {
            this.discard();
            return;
        }

        BlockPos currentPos = this.blockPosition();
        if (this.isInLava()
                || this.isOnFire()
                || serverWorld.getFluidState(currentPos).is(FluidTags.LAVA)
                || serverWorld.getBlockState(currentPos).is(BlockTags.FIRE)) {
            this.hazardTriggered = true;
        }

        if (this.desiredPosition != null && !this.desiredPosition.equals(Vec3.ZERO)) {
            boolean standbyMode = !isWorking() && getTargetPos().isEmpty();
            Vec3 next = standbyMode
                    ? TelekineticStandbyPlacement.computeStandbyStep(
                            this.position(),
                            this.desiredPosition,
                            TelekineticStandbyPlacement.createWorldStepProbe(serverWorld, this)
                    )
                    : NeuralRenderMath.computeSmoothTransitStep(
                            this.position(),
                            this.desiredPosition,
                            NeuralRenderMath.MAX_TOOL_TRANSIT_SPEED,
                            NeuralRenderMath.TOOL_TRANSIT_LERP,
                            NeuralRenderMath.MAX_TOOL_ARC_LIFT
                    );
            Vec3 moved = next.subtract(this.position());
            this.setPos(next.x, next.y, next.z);

            Optional<BlockPos> targetBlock = getTargetPos();
            float desiredYaw = this.getYRot();
            boolean hasAimTarget = false;
            if (targetBlock.isPresent() && (isWorking() || next.distanceToSqr(this.desiredPosition) < 2.25)) {
                Vec3 toTarget = Vec3.atCenterOf(targetBlock.get()).subtract(next);
                if (toTarget.horizontalDistanceSqr() > 1.0E-4) {
                    desiredYaw = (float) Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z));
                    hasAimTarget = true;
                }
            } else if (moved.horizontalDistanceSqr() > 0.0025) {
                desiredYaw = (float) Math.toDegrees(Math.atan2(-moved.x, moved.z));
                hasAimTarget = true;
            } else if (standbyMode) {
                desiredYaw = owner.getYRot();
                hasAimTarget = true;
            }

            if (hasAimTarget) {
                float nextYaw = NeuralRenderMath.stepYawSmoothly(
                        this.getYRot(),
                        desiredYaw,
                        NeuralRenderMath.MAX_TOOL_YAW_STEP_DEG
                );
                this.setYRot(nextYaw);
            }
        }
    }

    private void tickClientMotionAndVisuals() {
        double startX = this.getX();
        double startY = this.getY();
        double startZ = this.getZ();
        float startYaw = this.getYRot();

        if (this.hasClientTrackTarget) {
            Vec3 nextPos = this.position().lerp(this.clientTrackedPos, 0.58);
            float nextYaw = NeuralRenderMath.stepYawSmoothly(startYaw, this.clientTrackedYaw, 38.0f);
            float nextPitch = NeuralRenderMath.approachValue(this.getXRot(), this.clientTrackedPitch, 0.5f);
            this.xo = startX;
            this.yo = startY;
            this.zo = startZ;
            this.setPos(nextPos.x, nextPos.y, nextPos.z);
            this.setYRot(nextYaw);
            this.yRotO = ProjectionRotationMath.normalizePrevAngleNearTarget(startYaw, nextYaw);
            this.setXRot(nextPitch);
        }

        double dx = this.getX() - startX;
        double dy = this.getY() - startY;
        double dz = this.getZ() - startZ;
        float instantSpeed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float rawYawDelta = Mth.wrapDegrees(this.getYRot() - startYaw);

        this.clientPrevSpeed = this.clientSmoothSpeed;
        this.clientSmoothSpeed = NeuralRenderMath.approachValue(this.clientSmoothSpeed, instantSpeed, 0.45f);

        this.clientPrevYawDelta = this.clientSmoothYawDelta;
        this.clientSmoothYawDelta = NeuralRenderMath.approachValue(this.clientSmoothYawDelta, rawYawDelta, 0.42f);

        this.clientPrevWorkBlend = this.clientWorkBlend;
        boolean working = isWorking();
        this.clientWorkBlend = NeuralRenderMath.approachValue(
                this.clientWorkBlend,
                working ? 1.0f : 0.0f,
                working ? 0.36f : 0.24f
        );

        boolean activeFlight = getTargetPos().isPresent() || isReturning();
        if (!working && activeFlight && instantSpeed > 0.08f) {
            int colorHex = clientTrailColorResolver.apply(this);
            Vector3f colorVec = new Vector3f(
                    ((colorHex >> 16) & 0xFF) / 255.0f,
                    ((colorHex >> 8) & 0xFF) / 255.0f,
                    (colorHex & 0xFF) / 255.0f
            );
            DustParticleOptions trail = new DustParticleOptions(colorVec, 0.68f);
            spawnTrailParticle(trail, this.getX() - dx * 0.45, this.getY() + 0.35 - dy * 0.45, this.getZ() - dz * 0.45);
            if (instantSpeed > 0.48f) {
                spawnTrailParticle(trail, this.getX() - dx * 0.9, this.getY() + 0.35 - dy * 0.9, this.getZ() - dz * 0.9);
            }
        }
    }

    private void spawnTrailParticle(DustParticleOptions effect, double x, double y, double z) {
        this.level().addParticle(
                effect,
                x + (this.random.nextDouble() - 0.5) * 0.14,
                y + (this.random.nextDouble() - 0.5) * 0.14,
                z + (this.random.nextDouble() - 0.5) * 0.14,
                0.0, 0.0, 0.0
        );
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {
        if (nbt.contains("ToolStack", Tag.TAG_COMPOUND)) {
            setToolStack(ItemStack.of(nbt.getCompound("ToolStack")));
        }
        setWorking(nbt.getBoolean("Working"));
        setReturning(nbt.getBoolean("Returning"));
        if (nbt.contains("TargetPos", Tag.TAG_LONG)) {
            setTargetPos(BlockPos.of(nbt.getLong("TargetPos")));
        }
        if (nbt.hasUUID("OwnerUuid")) {
            setOwnerUuid(nbt.getUUID("OwnerUuid"));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag nbt) {
        ItemStack stack = getToolStack();
        if (!stack.isEmpty()) {
            nbt.put("ToolStack", stack.save(new CompoundTag()));
        }
        nbt.putBoolean("Working", isWorking());
        nbt.putBoolean("Returning", isReturning());
        getTargetPos().ifPresent(pos -> nbt.putLong("TargetPos", pos.asLong()));
        getOwnerUuid().ifPresent(uuid -> nbt.putUUID("OwnerUuid", uuid));
    }
}
