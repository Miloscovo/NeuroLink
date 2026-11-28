package com.neurolink.entity;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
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
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Optional;
import java.util.UUID;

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

    private boolean hazardTriggered = false;
    private Vec3d desiredPosition = Vec3d.ZERO;

    public TelekineticToolEntity(EntityType<? extends TelekineticToolEntity> type, World world) {
        super(type, world);
        this.noClip = true;
        this.setNoGravity(true);
    }

    @Override
    protected void initDataTracker() {
        this.dataTracker.startTracking(TOOL_STACK, ItemStack.EMPTY);
        this.dataTracker.startTracking(WORKING, false);
        this.dataTracker.startTracking(TARGET_POS, Optional.empty());
        this.dataTracker.startTracking(OWNER_UUID, Optional.empty());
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
            if (this.isWorking() && this.age % 3 == 0) {
                this.getWorld().addParticle(
                        ParticleTypes.SCULK_SOUL,
                        this.getX() + (this.random.nextDouble() - 0.5) * 0.35,
                        this.getY() + 0.35 + (this.random.nextDouble() - 0.5) * 0.25,
                        this.getZ() + (this.random.nextDouble() - 0.5) * 0.35,
                        0.0, 0.015, 0.0
                );
            }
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
                    : this.getPos().lerp(this.desiredPosition, 0.35);
            this.setPosition(next.x, next.y, next.z);
            Vec3d delta = this.desiredPosition.subtract(this.getPos());
            if (delta.horizontalLengthSquared() > 1.0E-4) {
                float targetYaw = (float) (Math.toDegrees(Math.atan2(-delta.x, delta.z)));
                this.setYaw(targetYaw);
            }
        }
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        if (nbt.contains("ToolStack", NbtElement.COMPOUND_TYPE)) {
            setToolStack(ItemStack.fromNbt(nbt.getCompound("ToolStack")));
        }
        setWorking(nbt.getBoolean("Working"));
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
        getTargetPos().ifPresent(pos -> nbt.putLong("TargetPos", pos.asLong()));
        getOwnerUuid().ifPresent(uuid -> nbt.putUuid("OwnerUuid", uuid));
    }
}
