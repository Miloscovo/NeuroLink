package com.neurolink.entity;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.ConsciousnessStealthManager;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.NeuralProjectionRules;
import com.neurolink.network.ModNetworking;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Physical body proxy left behind at the player's origin while projecting consciousness.
 * Copies the player's skin and all 4 armor slots, and forwards all incoming damage straight
 * to the real ServerPlayerEntity.
 */
public class NeuralBodyEntity extends PathfinderMob {
    private static final EntityDataAccessor<Optional<UUID>> OWNER_UUID = SynchedEntityData.defineId(
            NeuralBodyEntity.class,
            EntityDataSerializers.OPTIONAL_UUID
    );
    private static final EntityDataAccessor<Integer> INTERFACE_TIER = SynchedEntityData.defineId(
            NeuralBodyEntity.class,
            EntityDataSerializers.INT
    );
    private static final EntityDataAccessor<Boolean> INTERFACE_POWERED = SynchedEntityData.defineId(
            NeuralBodyEntity.class,
            EntityDataSerializers.BOOLEAN
    );
    private static final EntityDataAccessor<Boolean> OWNER_PROTECTED = SynchedEntityData.defineId(
            NeuralBodyEntity.class,
            EntityDataSerializers.BOOLEAN
    );

    public NeuralBodyEntity(EntityType<? extends PathfinderMob> entityType, Level world) {
        super(entityType, world);
        this.setPersistenceRequired();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setDropChance(slot, 0.0f);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.35);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(OWNER_UUID, Optional.empty());
        this.entityData.define(INTERFACE_TIER, 0);
        this.entityData.define(INTERFACE_POWERED, false);
        this.entityData.define(OWNER_PROTECTED, false);
    }

    public boolean isOwnerProtected() {
        return this.entityData.get(OWNER_PROTECTED);
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return !isOwnerProtected() && super.canBeSeenAsEnemy();
    }

    @Override
    public boolean ignoreExplosion() {
        return isOwnerProtected() || super.ignoreExplosion();
    }

    public int getInterfaceTier() {
        return this.entityData.get(INTERFACE_TIER);
    }

    public boolean isInterfacePowered() {
        return this.entityData.get(INTERFACE_POWERED);
    }

    @Override
    protected void registerGoals() {
        // Silent, stationary bowed posture
    }

    public Optional<UUID> getOwnerUuid() {
        return this.entityData.get(OWNER_UUID);
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.entityData.set(OWNER_UUID, Optional.ofNullable(ownerUuid));
    }

    public void copyPlayerAppearance(ServerPlayer player) {
        setOwnerUuid(player.getUUID());
        this.setCustomName(player.getDisplayName());
        this.setCustomNameVisible(true);
        syncArmorFromPlayer(player);
        syncInterfaceAppearance(ModComponents.getPlayerNeural(player));
        syncOwnerProtection(player);
        this.setHealth(Math.max(1.0f, Math.min(this.getMaxHealth(), player.getHealth())));
    }

    private void syncOwnerProtection(ServerPlayer owner) {
        boolean protectedNow = NeuralProjectionRules.shouldOwnerHaveImmunity(
                owner.isCreative(),
                owner.isSpectator(),
                owner.getAbilities().invulnerable
        );
        boolean wasProtected = isOwnerProtected();
        if (wasProtected != protectedNow) {
            this.entityData.set(OWNER_PROTECTED, protectedNow);
        }
        if (this.isInvulnerable() != protectedNow) {
            this.setInvulnerable(protectedNow);
        }
        if (protectedNow && !wasProtected) {
            clearMobAggro(owner.serverLevel());
        }
    }

    private void clearMobAggro(ServerLevel world) {
        AABB box = this.getBoundingBox().inflate(64.0, 32.0, 64.0);
        for (Mob nearby : world.getEntitiesOfClass(Mob.class, box, mob -> mob != this && mob.isAlive())) {
            if (nearby.getTarget() == this) {
                nearby.setTarget(null);
                nearby.setAggressive(false);
            }
            if (nearby.getLastHurtByMob() == this) {
                nearby.setLastHurtByMob(null);
            }
            if (nearby instanceof Warden warden) {
                warden.clearAnger(this);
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
        if (this.entityData.get(INTERFACE_TIER) != tier) {
            this.entityData.set(INTERFACE_TIER, tier);
        }
        if (this.entityData.get(INTERFACE_POWERED) != powered) {
            this.entityData.set(INTERFACE_POWERED, powered);
        }
    }

    private void syncArmorFromPlayer(ServerPlayer player) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack playerArmor = player.getItemBySlot(slot);
            if (!ItemStack.matches(this.getItemBySlot(slot), playerArmor)) {
                this.setItemSlot(slot, playerArmor.copy());
            }
        }
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        this.setXRot(32.0f);
        this.xRotO = 32.0f;
        this.yHeadRot = this.yBodyRot;

        if (this.level().isClientSide) {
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
            this.discard();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(owner);
        boolean validDetached = comp.isConsciousnessDetached() && this.getUUID().equals(comp.getBodyEntityUuid());
        if (!validDetached) {
            this.discard();
            return;
        }

        syncArmorFromPlayer(owner);
        syncInterfaceAppearance(comp);
        syncOwnerProtection(owner);
        this.setHealth(Math.max(1.0f, Math.min(this.getMaxHealth(), owner.getHealth())));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide || !(this.level() instanceof ServerLevel serverWorld)) {
            return false;
        }
        Optional<UUID> ownerId = getOwnerUuid();
        if (ownerId.isEmpty()) {
            return false;
        }
        ServerPlayer owner = serverWorld.getServer().getPlayerList().getPlayer(ownerId.get());
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        syncOwnerProtection(owner);
        if (!NeuralProjectionRules.shouldAllowBodyDamage(
                isOwnerProtected(),
                source.is(DamageTypeTags.BYPASSES_INVULNERABILITY),
                source.isCreativePlayer()
        )) {
            return false;
        }

        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(owner);
        boolean damaged;
        comp.setForwardingBodyDamage(true);
        try {
            damaged = owner.hurt(source, amount);
        } finally {
            comp.setForwardingBodyDamage(false);
        }

        if (damaged) {
            this.hurtTime = 10;
            this.hurtDuration = 10;
            serverWorld.broadcastDamageEvent(this, source);
            serverWorld.playSound(null, this.blockPosition(), SoundEvents.PLAYER_HURT,
                    SoundSource.PLAYERS, 1.0f, 1.0f);

            comp.setBodyAttackAlertTicks(60);
            ModNetworking.sendBodyAttackAlert(owner, 60);

            if (comp.isStealthing()) {
                ConsciousnessStealthManager.stopStealth(owner, true);
            } else if (!owner.isAlive()) {
                NeuralProjectionManager.disconnectProjection(owner, false);
            }
        }
        return damaged;
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int lootingMultiplier, boolean allowDrops) {
        // Never drop copied player armor
    }

    @Override
    public void die(DamageSource damageSource) {
        super.die(damageSource);
        if (!this.level().isClientSide && this.level() instanceof ServerLevel serverWorld) {
            getOwnerUuid().ifPresent(uuid -> {
                ServerPlayer owner = serverWorld.getServer().getPlayerList().getPlayer(uuid);
                if (owner != null) {
                    PlayerNeuralComponent comp = ModComponents.getPlayerNeural(owner);
                    if (comp.isStealthing()) {
                        ConsciousnessStealthManager.stopStealth(owner, false);
                    } else {
                        NeuralProjectionManager.disconnectProjection(owner, false);
                    }
                }
            });
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        getOwnerUuid().ifPresent(uuid -> nbt.putUUID("OwnerUuid", uuid));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        if (nbt.hasUUID("OwnerUuid")) {
            setOwnerUuid(nbt.getUUID("OwnerUuid"));
        }
    }
}
