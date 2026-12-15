package com.neurolink.entity;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.NeuralProjectionRules;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.network.ModNetworking;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

import java.util.Optional;
import java.util.UUID;

/**
 * Physical body proxy left behind at the player's origin while projecting consciousness.
 * Copies the player's skin and all 4 armor slots, emits soul resonance particles, and forwards
 * all incoming damage straight to the real ServerPlayerEntity.
 */
public class NeuralBodyEntity extends PathAwareEntity {
    private static final TrackedData<Optional<UUID>> OWNER_UUID = DataTracker.registerData(
            NeuralBodyEntity.class,
            TrackedDataHandlerRegistry.OPTIONAL_UUID
    );
    private static final TrackedData<Integer> INTERFACE_TIER = DataTracker.registerData(
            NeuralBodyEntity.class,
            TrackedDataHandlerRegistry.INTEGER
    );
    private static final TrackedData<Boolean> INTERFACE_POWERED = DataTracker.registerData(
            NeuralBodyEntity.class,
            TrackedDataHandlerRegistry.BOOLEAN
    );
    private static final TrackedData<Boolean> OWNER_PROTECTED = DataTracker.registerData(
            NeuralBodyEntity.class,
            TrackedDataHandlerRegistry.BOOLEAN
    );

    public NeuralBodyEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
        super(entityType, world);
        this.setPersistent();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setEquipmentDropChance(slot, 0.0f);
        }
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return PathAwareEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.0)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.35);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(OWNER_UUID, Optional.empty());
        this.dataTracker.startTracking(INTERFACE_TIER, 0);
        this.dataTracker.startTracking(INTERFACE_POWERED, false);
        this.dataTracker.startTracking(OWNER_PROTECTED, false);
    }

    public boolean isOwnerProtected() {
        return this.dataTracker.get(OWNER_PROTECTED);
    }

    @Override
    public boolean canTakeDamage() {
        return !isOwnerProtected() && super.canTakeDamage();
    }

    @Override
    public boolean isImmuneToExplosion() {
        return isOwnerProtected() || super.isImmuneToExplosion();
    }

    public int getInterfaceTier() {
        return this.dataTracker.get(INTERFACE_TIER);
    }

    public boolean isInterfacePowered() {
        return this.dataTracker.get(INTERFACE_POWERED);
    }

    @Override
    protected void initGoals() {
        // Silent, stationary bowed posture
    }

    public Optional<UUID> getOwnerUuid() {
        return this.dataTracker.get(OWNER_UUID);
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.dataTracker.set(OWNER_UUID, Optional.ofNullable(ownerUuid));
    }

    public void copyPlayerAppearance(ServerPlayerEntity player) {
        setOwnerUuid(player.getUuid());
        this.setCustomName(player.getDisplayName());
        this.setCustomNameVisible(true);
        syncArmorFromPlayer(player);
        syncInterfaceAppearance(ModComponents.PLAYER_NEURAL.get(player));
        syncOwnerProtection(player);
        this.setHealth(Math.max(1.0f, Math.min(this.getMaxHealth(), player.getHealth())));
    }

    private void syncOwnerProtection(ServerPlayerEntity owner) {
        boolean protectedNow = NeuralProjectionRules.shouldOwnerHaveImmunity(
                owner.isCreative(),
                owner.isSpectator(),
                owner.getAbilities().invulnerable
        );
        boolean wasProtected = isOwnerProtected();
        if (wasProtected != protectedNow) {
            this.dataTracker.set(OWNER_PROTECTED, protectedNow);
        }
        if (this.isInvulnerable() != protectedNow) {
            this.setInvulnerable(protectedNow);
        }
        if (protectedNow && !wasProtected) {
            clearMobAggro(owner.getServerWorld());
        }
    }

    private void clearMobAggro(ServerWorld world) {
        Box box = this.getBoundingBox().expand(64.0, 32.0, 64.0);
        for (MobEntity nearby : world.getEntitiesByClass(MobEntity.class, box, mob -> mob != this && mob.isAlive())) {
            if (nearby.getTarget() == this) {
                nearby.setTarget(null);
                nearby.setAttacking(false);
            }
            if (nearby.getAttacker() == this) {
                nearby.setAttacker(null);
            }
            if (nearby instanceof WardenEntity warden) {
                warden.removeSuspect(this);
            }
        }
    }

    private void syncInterfaceAppearance(PlayerNeuralComponent comp) {
        ItemStack equipped = comp.getEquippedInterface();
        int tier = 0;
        boolean powered = false;
        if (!equipped.isEmpty() && equipped.getItem() instanceof com.neurolink.item.NeuralInterfaceItem item) {
            tier = item.getTier();
            powered = com.neurolink.item.NeuralInterfaceItem.getEnergy(equipped) > 0;
        }
        if (this.dataTracker.get(INTERFACE_TIER) != tier) {
            this.dataTracker.set(INTERFACE_TIER, tier);
        }
        if (this.dataTracker.get(INTERFACE_POWERED) != powered) {
            this.dataTracker.set(INTERFACE_POWERED, powered);
        }
    }

    private void syncArmorFromPlayer(ServerPlayerEntity player) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack playerArmor = player.getEquippedStack(slot);
            if (!ItemStack.areEqual(this.getEquippedStack(slot), playerArmor)) {
                this.equipStack(slot, playerArmor.copy());
            }
        }
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        this.setPitch(32.0f);
        this.prevPitch = 32.0f;
        this.headYaw = this.bodyYaw;

        if (this.getWorld().isClient) {
            Optional<UUID> ownerId = getOwnerUuid();
            if (ownerId.isPresent()) {
                var ownerPlayer = this.getWorld().getPlayerByUuid(ownerId.get());
                if (ownerPlayer != null && !ModComponents.PLAYER_NEURAL.get(ownerPlayer).isProjecting()) {
                    return;
                }
            }
            if (this.random.nextInt(4) == 0) {
                this.getWorld().addParticle(
                        ParticleTypes.SCULK_SOUL,
                        this.getX() + (this.random.nextDouble() - 0.5) * 0.6,
                        this.getY() + 0.8 + this.random.nextDouble() * 0.9,
                        this.getZ() + (this.random.nextDouble() - 0.5) * 0.6,
                        0.0, 0.02, 0.0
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
            this.discard();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(owner);
        boolean validProjection = comp.isProjecting() && this.getUuid().equals(comp.getBodyEntityUuid());
        boolean validDive = comp.isDivingVirtualSpace() && this.getUuid().equals(comp.getDiveBodyEntityUuid());
        if (!validProjection && !validDive) {
            this.discard();
            return;
        }

        syncArmorFromPlayer(owner);
        syncInterfaceAppearance(comp);
        syncOwnerProtection(owner);
        this.setHealth(Math.max(1.0f, Math.min(this.getMaxHealth(), owner.getHealth())));
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (this.getWorld().isClient || !(this.getWorld() instanceof ServerWorld serverWorld)) {
            return false;
        }
        Optional<UUID> ownerId = getOwnerUuid();
        if (ownerId.isEmpty()) {
            return false;
        }
        ServerPlayerEntity owner = serverWorld.getServer().getPlayerManager().getPlayer(ownerId.get());
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        syncOwnerProtection(owner);
        if (!NeuralProjectionRules.shouldAllowBodyDamage(
                isOwnerProtected(),
                source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY),
                source.isSourceCreativePlayer()
        )) {
            return false;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(owner);
        boolean damaged;
        comp.setForwardingBodyDamage(true);
        try {
            damaged = owner.damage(source, amount);
        } finally {
            comp.setForwardingBodyDamage(false);
        }

        if (damaged) {
            this.hurtTime = 10;
            this.maxHurtTime = 10;
            serverWorld.sendEntityDamage(this, source);
            serverWorld.playSound(null, this.getBlockPos(), SoundEvents.ENTITY_PLAYER_HURT,
                    SoundCategory.PLAYERS, 1.0f, 1.0f);

            comp.setBodyAttackAlertTicks(60);
            ModNetworking.sendBodyAttackAlert(owner, 60);

            if (!owner.isAlive()) {
                if (comp.isDivingVirtualSpace()) {
                    VirtualSpaceManager.exitVirtualSpace(owner, true, false);
                } else {
                    NeuralProjectionManager.disconnectProjection(owner, false);
                }
            }
        }
        return damaged;
    }

    @Override
    protected void dropEquipment(DamageSource source, int lootingMultiplier, boolean allowDrops) {
        // Never drop copied player armor
    }

    @Override
    public void onDeath(DamageSource damageSource) {
        super.onDeath(damageSource);
        if (!this.getWorld().isClient && this.getWorld() instanceof ServerWorld serverWorld) {
            getOwnerUuid().ifPresent(uuid -> {
                ServerPlayerEntity owner = serverWorld.getServer().getPlayerManager().getPlayer(uuid);
                if (owner != null) {
                    PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(owner);
                    if (comp.isDivingVirtualSpace()) {
                        VirtualSpaceManager.exitVirtualSpace(owner, false, false);
                    } else {
                        NeuralProjectionManager.disconnectProjection(owner, false);
                    }
                }
            });
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        getOwnerUuid().ifPresent(uuid -> nbt.putUuid("OwnerUuid", uuid));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.containsUuid("OwnerUuid")) {
            setOwnerUuid(nbt.getUuid("OwnerUuid"));
        }
    }
}
