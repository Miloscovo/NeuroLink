package com.neurolink.entity;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.NeuralRenderMath;
import com.neurolink.logic.ProjectionRotationMath;
import com.neurolink.logic.TelekineticOperationConstants;
import com.neurolink.logic.TelekineticStandbyPlacement;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Lightweight floating entity hosting a player's telekinetically operated vanilla tool.
 * Immune to world/explosion damage; flags environmental hazards for emergency overload recall.
 */
public class TelekineticToolEntity extends Entity {
    private static final TrackedData<ItemStack> TOOL_STACK = DataTracker.registerData(
            TelekineticToolEntity.class,
            TrackedDataHandlerRegistry.ITEM_STACK
    );
    private static final TrackedData<Boolean> WORKING = DataTracker.registerData(
            TelekineticToolEntity.class,
            TrackedDataHandlerRegistry.BOOLEAN
    );
    private static final TrackedData<Optional<BlockPos>> TARGET_POS = DataTracker.registerData(
            TelekineticToolEntity.class,
            TrackedDataHandlerRegistry.OPTIONAL_BLOCK_POS
    );
    private static final TrackedData<Optional<UUID>> OWNER_UUID = DataTracker.registerData(
            TelekineticToolEntity.class,
            TrackedDataHandlerRegistry.OPTIONAL_UUID
    );
    private static final TrackedData<Boolean> RETURNING = DataTracker.registerData(
            TelekineticToolEntity.class,
            TrackedDataHandlerRegistry.BOOLEAN
    );

    private static Function<TelekineticToolEntity, Integer> clientTrailColorResolver =
            tool -> TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR;

    private boolean hazardTriggered = false;
    private Vec3d desiredPosition = Vec3d.ZERO;

    private boolean hasClientTrackTarget = false;
    private Vec3d clientTrackedPos = Vec3d.ZERO;
    private float clientTrackedYaw = 0.0f;
    private float clientTrackedPitch = 0.0f;
    private float clientPrevSpeed = 0.0f;
    private float clientSmoothSpeed = 0.0f;
    private float clientPrevYawDelta = 0.0f;
    private float clientSmoothYawDelta = 0.0f;
    private float clientPrevWorkBlend = 0.0f;
    private float clientWorkBlend = 0.0f;

    public TelekineticToolEntity(EntityType<? extends TelekineticToolEntity> type, World world) {
        super(type, world);
        this.noClip = true;
        this.setNoGravity(true);
    }

    public static void setClientTrailColorResolver(Function<TelekineticToolEntity, Integer> resolver) {
        clientTrailColorResolver = resolver != null
                ? resolver
                : tool -> TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR;
    }

    public float getSmoothSpeed(float tickDelta) {
        return MathHelper.lerp(tickDelta, this.clientPrevSpeed, this.clientSmoothSpeed);
    }

    public float getSmoothYawDelta(float tickDelta) {
        return MathHelper.lerp(tickDelta, this.clientPrevYawDelta, this.clientSmoothYawDelta);
    }

    public float getWorkBlend(float tickDelta) {
        return MathHelper.lerp(tickDelta, this.clientPrevWorkBlend, this.clientWorkBlend);
    }

    @Override
    public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch, int interpolationSteps, boolean interpolate) {
        this.clientTrackedPos = new Vec3d(x, y, z);
        this.clientTrackedYaw = yaw;
        this.clientTrackedPitch = pitch;
        this.hasClientTrackTarget = true;
        if (this.getPos().squaredDistanceTo(this.clientTrackedPos) > 64.0) {
            this.setPosition(x, y, z);
            this.prevX = x;
            this.prevY = y;
            this.prevZ = z;
            this.setYaw(yaw);
            this.prevYaw = yaw;
            this.setPitch(pitch);
            this.prevPitch = pitch;
        }
    }

    @Override
    protected void initDataTracker() {
        this.dataTracker.startTracking(TOOL_STACK, ItemStack.EMPTY);
        this.dataTracker.startTracking(WORKING, false);
        this.dataTracker.startTracking(TARGET_POS, Optional.empty());
        this.dataTracker.startTracking(OWNER_UUID, Optional.empty());
        this.dataTracker.startTracking(RETURNING, false);
    }

    public ItemStack getToolStack() {
        return this.dataTracker.get(TOOL_STACK);
    }

    public void setToolStack(ItemStack stack) {
        this.dataTracker.set(TOOL_STACK, stack == null ? ItemStack.EMPTY : stack.copy());
    }

    public boolean isWorking() {
        return this.dataTracker.get(WORKING);
    }

    public void setWorking(boolean working) {
        this.dataTracker.set(WORKING, working);
    }

    public boolean isReturning() {
        return this.dataTracker.get(RETURNING);
    }

    public void setReturning(boolean returning) {
        this.dataTracker.set(RETURNING, returning);
    }

    public Optional<BlockPos> getTargetPos() {
        return this.dataTracker.get(TARGET_POS);
    }

    public void setTargetPos(BlockPos pos) {
        this.dataTracker.set(TARGET_POS, Optional.ofNullable(pos));
    }

    public Optional<UUID> getOwnerUuid() {
        return this.dataTracker.get(OWNER_UUID);
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.dataTracker.set(OWNER_UUID, Optional.ofNullable(ownerUuid));
    }

    public void setDesiredPosition(Vec3d desiredPosition) {
        this.desiredPosition = desiredPosition;
    }

    public boolean consumeHazardTriggered() {
        boolean triggered = this.hazardTriggered;
        this.hazardTriggered = false;
        return triggered;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource damageSource) {
        if (!this.getWorld().isClient && damageSource.isIn(DamageTypeTags.IS_EXPLOSION)) {
            this.hazardTriggered = true;
        }
        return true;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (!this.getWorld().isClient && source.isIn(DamageTypeTags.IS_EXPLOSION)) {
            this.hazardTriggered = true;
        }
        return false;
    }

    @Override
    public boolean isFireImmune() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.getWorld().isClient) {
            tickClientMotionAndVisuals();
            return;
        }

        if (!(this.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }

        Optional<UUID> ownerId = getOwnerUuid();
        if (ownerId.isEmpty()) {
            this.discard();
            return;
        }
        ServerPlayerEntity owner = serverWorld.getServer().getPlayerManager().getPlayer(ownerId.get());
        if (owner == null) {
            // Owner offline/unloaded: discard silently; PlayerNeuralComponent owns the authoritative ItemStack
            this.discard();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(owner);
        if (!this.getUuid().equals(comp.getActiveToolEntityUuid())) {
            this.discard();
            return;
        }

        BlockPos currentPos = this.getBlockPos();
        if (this.isInLava()
                || this.isOnFire()
                || serverWorld.getFluidState(currentPos).isIn(FluidTags.LAVA)
                || serverWorld.getBlockState(currentPos).isIn(BlockTags.FIRE)) {
            this.hazardTriggered = true;
        }

        if (this.desiredPosition != null && !this.desiredPosition.equals(Vec3d.ZERO)) {
            boolean standbyMode = !isWorking() && getTargetPos().isEmpty();
            Vec3d next = standbyMode
                    ? TelekineticStandbyPlacement.computeStandbyStep(
                            this.getPos(),
                            this.desiredPosition,
                            TelekineticStandbyPlacement.createWorldStepProbe(serverWorld, this)
                    )
                    : NeuralRenderMath.computeSmoothTransitStep(
                            this.getPos(),
                            this.desiredPosition,
                            NeuralRenderMath.MAX_TOOL_TRANSIT_SPEED,
                            NeuralRenderMath.TOOL_TRANSIT_LERP,
                            NeuralRenderMath.MAX_TOOL_ARC_LIFT
                    );
            Vec3d moved = next.subtract(this.getPos());
            this.setPosition(next.x, next.y, next.z);

            Optional<BlockPos> targetBlock = getTargetPos();
            float desiredYaw = this.getYaw();
            boolean hasAimTarget = false;
            if (targetBlock.isPresent() && (isWorking() || next.squaredDistanceTo(this.desiredPosition) < 2.25)) {
                Vec3d toTarget = Vec3d.ofCenter(targetBlock.get()).subtract(next);
                if (toTarget.horizontalLengthSquared() > 1.0E-4) {
                    desiredYaw = (float) Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z));
                    hasAimTarget = true;
                }
            } else if (moved.horizontalLengthSquared() > 0.0025) {
                desiredYaw = (float) Math.toDegrees(Math.atan2(-moved.x, moved.z));
                hasAimTarget = true;
            } else if (standbyMode) {
                desiredYaw = owner.getYaw();
                hasAimTarget = true;
            }

            if (hasAimTarget) {
                float nextYaw = NeuralRenderMath.stepYawSmoothly(
                        this.getYaw(),
                        desiredYaw,
                        NeuralRenderMath.MAX_TOOL_YAW_STEP_DEG
                );
                this.setYaw(nextYaw);
            }
        }
    }

    private void tickClientMotionAndVisuals() {
        double startX = this.getX();
        double startY = this.getY();
        double startZ = this.getZ();
        float startYaw = this.getYaw();

        if (this.hasClientTrackTarget) {
            Vec3d nextPos = this.getPos().lerp(this.clientTrackedPos, 0.58);
            float nextYaw = NeuralRenderMath.stepYawSmoothly(startYaw, this.clientTrackedYaw, 38.0f);
            float nextPitch = NeuralRenderMath.approachValue(this.getPitch(), this.clientTrackedPitch, 0.5f);
            this.prevX = startX;
            this.prevY = startY;
            this.prevZ = startZ;
            this.setPosition(nextPos.x, nextPos.y, nextPos.z);
            this.setYaw(nextYaw);
            this.prevYaw = ProjectionRotationMath.normalizePrevAngleNearTarget(startYaw, nextYaw);
            this.setPitch(nextPitch);
        }

        double dx = this.getX() - startX;
        double dy = this.getY() - startY;
        double dz = this.getZ() - startZ;
        float instantSpeed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float rawYawDelta = MathHelper.wrapDegrees(this.getYaw() - startYaw);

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
            DustParticleEffect trail = new DustParticleEffect(colorVec, 0.68f);
            spawnTrailParticle(trail, this.getX() - dx * 0.45, this.getY() + 0.35 - dy * 0.45, this.getZ() - dz * 0.45);
            if (instantSpeed > 0.48f) {
                spawnTrailParticle(trail, this.getX() - dx * 0.9, this.getY() + 0.35 - dy * 0.9, this.getZ() - dz * 0.9);
            }
        }
    }

    private void spawnTrailParticle(DustParticleEffect effect, double x, double y, double z) {
        this.getWorld().addParticle(
                effect,
                x + (this.random.nextDouble() - 0.5) * 0.14,
                y + (this.random.nextDouble() - 0.5) * 0.14,
                z + (this.random.nextDouble() - 0.5) * 0.14,
                0.0, 0.0, 0.0
        );
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        if (nbt.contains("ToolStack", NbtElement.COMPOUND_TYPE)) {
            setToolStack(ItemStack.fromNbt(nbt.getCompound("ToolStack")));
        }
        setWorking(nbt.getBoolean("Working"));
        setReturning(nbt.getBoolean("Returning"));
        if (nbt.contains("TargetPos", NbtElement.LONG_TYPE)) {
            setTargetPos(BlockPos.fromLong(nbt.getLong("TargetPos")));
        }
        if (nbt.containsUuid("OwnerUuid")) {
            setOwnerUuid(nbt.getUuid("OwnerUuid"));
        }
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        ItemStack stack = getToolStack();
        if (!stack.isEmpty()) {
            nbt.put("ToolStack", stack.writeNbt(new NbtCompound()));
        }
        nbt.putBoolean("Working", isWorking());
        nbt.putBoolean("Returning", isReturning());
        getTargetPos().ifPresent(pos -> nbt.putLong("TargetPos", pos.asLong()));
        getOwnerUuid().ifPresent(uuid -> nbt.putUuid("OwnerUuid", uuid));
    }
}
