package com.neurolink.component;

import com.neurolink.logic.OverloadCalculator;
import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.UUID;

/**
 * Stores the player's independent neural interface slot, active projection state, overload level, and cooldowns.
 */
public class PlayerNeuralComponent implements AutoSyncedComponent {
    private final PlayerEntity player;

    private ItemStack equippedInterface = ItemStack.EMPTY;

    private boolean projecting = false;
    private boolean stealthing = false;
    private int stealthTicksRemaining = 0;
    private int stealthCooldownTicks = 0;
    private UUID possessedEntityUuid = null;
    private UUID bodyEntityUuid = null;
    private String bodyDimensionId = null;
    private boolean hasBodyFallbackPos = false;
    private double bodyFallbackX = 0.0;
    private double bodyFallbackY = 0.0;
    private double bodyFallbackZ = 0.0;
    private float bodyFallbackYaw = 0.0f;

    private double overload = 0.0;
    private int outOfRangeTicks = 0;
    private int projectionCooldownTicks = 0;
    private int bodyAttackAlertTicks = 0;
    private int creeperChargeTicks = 0;
    private int golemAttackCooldownTicks = 0;
    private double lastSignalRatio = 0.0;

    // Telekinetic Operation hosted tool persistence
    private ItemStack activeToolStack = ItemStack.EMPTY;
    private UUID activeToolEntityUuid = null;

    // Server-side transient bypass flag when forwarding damage from NeuralBodyEntity
    private transient boolean forwardingBodyDamage = false;
    // Client-side appearance cache replicated to non-owner observers for 3D headgear rendering
    private transient int remoteInterfaceTier = 0;
    private transient boolean remoteInterfacePowered = false;

    public PlayerNeuralComponent(PlayerEntity player) {
        this.player = player;
    }

    public ItemStack getEquippedInterface() {
        return equippedInterface;
    }

    public void setEquippedInterface(ItemStack stack) {
        this.equippedInterface = stack == null ? ItemStack.EMPTY : stack;
        sync();
    }

    public int getVisibleInterfaceTier() {
        if (!equippedInterface.isEmpty() && equippedInterface.getItem() instanceof com.neurolink.item.NeuralInterfaceItem item) {
            return item.getTier();
        }
        return player.getWorld().isClient ? remoteInterfaceTier : 0;
    }

    public boolean isVisibleInterfacePowered() {
        if (!equippedInterface.isEmpty() && equippedInterface.getItem() instanceof com.neurolink.item.NeuralInterfaceItem) {
            return com.neurolink.item.NeuralInterfaceItem.getEnergy(equippedInterface) > 0;
        }
        return player.getWorld().isClient && remoteInterfacePowered;
    }

    private int computeLocalInterfaceTier() {
        if (!equippedInterface.isEmpty() && equippedInterface.getItem() instanceof com.neurolink.item.NeuralInterfaceItem item) {
            return item.getTier();
        }
        return 0;
    }

    private boolean computeLocalInterfacePowered() {
        return !equippedInterface.isEmpty()
                && equippedInterface.getItem() instanceof com.neurolink.item.NeuralInterfaceItem
                && com.neurolink.item.NeuralInterfaceItem.getEnergy(equippedInterface) > 0;
    }

    public boolean isProjecting() {
        return projecting;
    }

    public void setProjecting(boolean projecting) {
        this.projecting = projecting;
    }

    public boolean isStealthing() {
        return stealthing;
    }

    public void setStealthing(boolean stealthing) {
        this.stealthing = stealthing;
    }

    public int getStealthTicksRemaining() {
        return stealthTicksRemaining;
    }

    public void setStealthTicksRemaining(int stealthTicksRemaining) {
        this.stealthTicksRemaining = Math.max(0, stealthTicksRemaining);
    }

    public int getStealthCooldownTicks() {
        return stealthCooldownTicks;
    }

    public void setStealthCooldownTicks(int stealthCooldownTicks) {
        this.stealthCooldownTicks = Math.max(0, stealthCooldownTicks);
    }

    public boolean isConsciousnessDetached() {
        return projecting || stealthing;
    }

    public UUID getPossessedEntityUuid() {
        return possessedEntityUuid;
    }

    public void setPossessedEntityUuid(UUID possessedEntityUuid) {
        this.possessedEntityUuid = possessedEntityUuid;
    }

    public UUID getBodyEntityUuid() {
        return bodyEntityUuid;
    }

    public void setBodyEntityUuid(UUID bodyEntityUuid) {
        this.bodyEntityUuid = bodyEntityUuid;
    }

    public String getBodyDimensionId() {
        return bodyDimensionId;
    }

    public boolean hasBodyFallbackPos() {
        return hasBodyFallbackPos;
    }

    public double getBodyFallbackX() {
        return bodyFallbackX;
    }

    public double getBodyFallbackY() {
        return bodyFallbackY;
    }

    public double getBodyFallbackZ() {
        return bodyFallbackZ;
    }

    public float getBodyFallbackYaw() {
        return bodyFallbackYaw;
    }

    public void setBodyFallbackLocation(String dimId, Vec3d pos, float yaw) {
        if (dimId == null || dimId.isBlank() || pos == null) {
            clearBodyFallbackLocation();
            return;
        }
        this.bodyDimensionId = dimId;
        this.hasBodyFallbackPos = true;
        this.bodyFallbackX = pos.x;
        this.bodyFallbackY = pos.y;
        this.bodyFallbackZ = pos.z;
        this.bodyFallbackYaw = yaw;
    }

    public void clearBodyFallbackLocation() {
        this.bodyDimensionId = null;
        this.hasBodyFallbackPos = false;
        this.bodyFallbackX = 0.0;
        this.bodyFallbackY = 0.0;
        this.bodyFallbackZ = 0.0;
        this.bodyFallbackYaw = 0.0f;
    }

    public double getOverload() {
        return overload;
    }

    public void setOverload(double overload) {
        this.overload = OverloadCalculator.clampOverload(overload);
    }

    public int getOutOfRangeTicks() {
        return outOfRangeTicks;
    }

    public void setOutOfRangeTicks(int outOfRangeTicks) {
        this.outOfRangeTicks = Math.max(0, outOfRangeTicks);
    }

    public int getProjectionCooldownTicks() {
        return projectionCooldownTicks;
    }

    public void setProjectionCooldownTicks(int projectionCooldownTicks) {
        this.projectionCooldownTicks = Math.max(0, projectionCooldownTicks);
    }

    public int getBodyAttackAlertTicks() {
        return bodyAttackAlertTicks;
    }

    public void setBodyAttackAlertTicks(int bodyAttackAlertTicks) {
        this.bodyAttackAlertTicks = Math.max(0, bodyAttackAlertTicks);
    }

    public int getCreeperChargeTicks() {
        return creeperChargeTicks;
    }

    public void setCreeperChargeTicks(int creeperChargeTicks) {
        this.creeperChargeTicks = Math.max(0, creeperChargeTicks);
    }

    public int getGolemAttackCooldownTicks() {
        return golemAttackCooldownTicks;
    }

    public void setGolemAttackCooldownTicks(int golemAttackCooldownTicks) {
        this.golemAttackCooldownTicks = Math.max(0, golemAttackCooldownTicks);
    }

    public int getAbilityStateTicks() {
        return creeperChargeTicks;
    }

    public void setAbilityStateTicks(int ticks) {
        this.creeperChargeTicks = Math.max(0, ticks);
    }

    public int getAbilityCooldownTicks() {
        return golemAttackCooldownTicks;
    }

    public void setAbilityCooldownTicks(int ticks) {
        this.golemAttackCooldownTicks = Math.max(0, ticks);
    }

    public double getLastSignalRatio() {
        return lastSignalRatio;
    }

    public void setLastSignalRatio(double lastSignalRatio) {
        this.lastSignalRatio = Math.max(0.0, lastSignalRatio);
    }

    public boolean isForwardingBodyDamage() {
        return forwardingBodyDamage;
    }

    public void setForwardingBodyDamage(boolean forwardingBodyDamage) {
        this.forwardingBodyDamage = forwardingBodyDamage;
    }

    public ItemStack getActiveToolStack() {
        return activeToolStack;
    }

    public UUID getActiveToolEntityUuid() {
        return activeToolEntityUuid;
    }

    public boolean hasActiveTool() {
        return !activeToolStack.isEmpty() || activeToolEntityUuid != null;
    }

    public void setActiveTool(ItemStack stack, UUID entityUuid) {
        this.activeToolStack = stack == null ? ItemStack.EMPTY : stack.copy();
        this.activeToolEntityUuid = entityUuid;
        sync();
    }

    public void updateActiveToolStack(ItemStack stack) {
        this.activeToolStack = stack == null ? ItemStack.EMPTY : stack.copy();
        sync();
    }

    public record PoppedTool(ItemStack stack, UUID entityUuid) {
    }

    /**
     * Atomically extracts and clears the hosted telekinetic tool state for idempotent recall.
     */
    public PoppedTool popActiveTool() {
        if (this.activeToolStack.isEmpty() && this.activeToolEntityUuid == null) {
            return null;
        }
        PoppedTool popped = new PoppedTool(this.activeToolStack.copy(), this.activeToolEntityUuid);
        this.activeToolStack = ItemStack.EMPTY;
        this.activeToolEntityUuid = null;
        sync();
        return popped;
    }

    public void clearProjectionTransientState() {
        this.projecting = false;
        this.possessedEntityUuid = null;
        this.bodyEntityUuid = null;
        clearBodyFallbackLocation();
        this.outOfRangeTicks = 0;
        this.creeperChargeTicks = 0;
        this.golemAttackCooldownTicks = 0;
        this.lastSignalRatio = 0.0;
    }

    public void clearStealthTransientState() {
        this.stealthing = false;
        this.stealthTicksRemaining = 0;
        if (!this.projecting) {
            this.bodyEntityUuid = null;
            clearBodyFallbackLocation();
            this.outOfRangeTicks = 0;
            this.lastSignalRatio = 0.0;
        }
    }

    public void copyFromRespawn(PlayerNeuralComponent original, boolean lossless, boolean keepInventory) {
        if (lossless || keepInventory) {
            this.equippedInterface = original.equippedInterface.copy();
            this.activeToolStack = original.activeToolStack.copy();
            this.activeToolEntityUuid = original.activeToolEntityUuid;
        } else {
            this.equippedInterface = ItemStack.EMPTY;
            this.activeToolStack = ItemStack.EMPTY;
            this.activeToolEntityUuid = null;
        }
        clearProjectionTransientState();
        clearStealthTransientState();
        this.overload = 0.0;
        this.projectionCooldownTicks = 0;
        this.stealthCooldownTicks = 0;
        this.bodyAttackAlertTicks = 0;
    }

    public void sync() {
        if (!player.getWorld().isClient) {
            ModComponents.PLAYER_NEURAL.sync(player);
        }
    }

    @Override
    public boolean shouldSyncWith(ServerPlayerEntity recipient) {
        return true;
    }

    @Override
    public void writeSyncPacket(PacketByteBuf buf, ServerPlayerEntity recipient) {
        boolean isOwner = recipient == this.player;
        buf.writeBoolean(isOwner);
        if (isOwner) {
            NbtCompound nbt = new NbtCompound();
            writeToNbt(nbt);
            buf.writeNbt(nbt);
        } else {
            buf.writeBoolean(this.projecting);
            buf.writeBoolean(this.stealthing);
            buf.writeByte(computeLocalInterfaceTier());
            buf.writeBoolean(computeLocalInterfacePowered());
        }
    }

    @Override
    public void applySyncPacket(PacketByteBuf buf) {
        boolean isOwner = buf.readBoolean();
        if (isOwner) {
            NbtCompound nbt = buf.readNbt();
            if (nbt != null) {
                readFromNbt(nbt);
            }
        } else {
            this.projecting = buf.readBoolean();
            this.stealthing = buf.readBoolean();
            this.remoteInterfaceTier = buf.readByte();
            this.remoteInterfacePowered = buf.readBoolean();
        }
    }

    @Override
    public void readFromNbt(NbtCompound tag) {
        if (tag.contains("EquippedInterface", NbtElement.COMPOUND_TYPE)) {
            this.equippedInterface = ItemStack.fromNbt(tag.getCompound("EquippedInterface"));
        } else {
            this.equippedInterface = ItemStack.EMPTY;
        }

        this.projecting = tag.getBoolean("Projecting");
        this.stealthing = tag.getBoolean("Stealthing");
        this.stealthTicksRemaining = Math.max(0, tag.getInt("StealthTicksRemaining"));
        this.stealthCooldownTicks = Math.max(0, tag.getInt("StealthCooldown"));
        this.possessedEntityUuid = tag.containsUuid("PossessedUuid") ? tag.getUuid("PossessedUuid") : null;
        this.bodyEntityUuid = tag.containsUuid("BodyUuid") ? tag.getUuid("BodyUuid") : null;
        if (tag.contains("BodyDimensionId", NbtElement.STRING_TYPE) && tag.getBoolean("HasBodyFallbackPos")) {
            this.bodyDimensionId = tag.getString("BodyDimensionId");
            this.hasBodyFallbackPos = true;
            this.bodyFallbackX = tag.getDouble("BodyFallbackX");
            this.bodyFallbackY = tag.getDouble("BodyFallbackY");
            this.bodyFallbackZ = tag.getDouble("BodyFallbackZ");
            this.bodyFallbackYaw = tag.getFloat("BodyFallbackYaw");
        } else {
            clearBodyFallbackLocation();
        }
        this.overload = tag.getDouble("Overload");
        this.outOfRangeTicks = tag.getInt("OutOfRangeTicks");
        this.projectionCooldownTicks = tag.getInt("ProjectionCooldown");
        this.bodyAttackAlertTicks = tag.getInt("BodyAttackAlert");
        this.creeperChargeTicks = tag.getInt("CreeperCharge");
        this.golemAttackCooldownTicks = tag.getInt("GolemCooldown");
        this.lastSignalRatio = tag.getDouble("SignalRatio");

        if (tag.contains("ActiveToolStack", NbtElement.COMPOUND_TYPE)) {
            this.activeToolStack = ItemStack.fromNbt(tag.getCompound("ActiveToolStack"));
        } else {
            this.activeToolStack = ItemStack.EMPTY;
        }
        this.activeToolEntityUuid = tag.containsUuid("ActiveToolUuid") ? tag.getUuid("ActiveToolUuid") : null;
    }

    @Override
    public void writeToNbt(NbtCompound tag) {
        if (!this.equippedInterface.isEmpty()) {
            tag.put("EquippedInterface", this.equippedInterface.writeNbt(new NbtCompound()));
        }

        tag.putBoolean("Projecting", this.projecting);
        tag.putBoolean("Stealthing", this.stealthing);
        tag.putInt("StealthTicksRemaining", this.stealthTicksRemaining);
        tag.putInt("StealthCooldown", this.stealthCooldownTicks);
        if (this.possessedEntityUuid != null) {
            tag.putUuid("PossessedUuid", this.possessedEntityUuid);
        }
        if (this.bodyEntityUuid != null) {
            tag.putUuid("BodyUuid", this.bodyEntityUuid);
        }
        if (this.hasBodyFallbackPos && this.bodyDimensionId != null && !this.bodyDimensionId.isBlank()) {
            tag.putString("BodyDimensionId", this.bodyDimensionId);
            tag.putBoolean("HasBodyFallbackPos", true);
            tag.putDouble("BodyFallbackX", this.bodyFallbackX);
            tag.putDouble("BodyFallbackY", this.bodyFallbackY);
            tag.putDouble("BodyFallbackZ", this.bodyFallbackZ);
            tag.putFloat("BodyFallbackYaw", this.bodyFallbackYaw);
        }
        tag.putDouble("Overload", this.overload);
        tag.putInt("OutOfRangeTicks", this.outOfRangeTicks);
        tag.putInt("ProjectionCooldown", this.projectionCooldownTicks);
        tag.putInt("BodyAttackAlert", this.bodyAttackAlertTicks);
        tag.putInt("CreeperCharge", this.creeperChargeTicks);
        tag.putInt("GolemCooldown", this.golemAttackCooldownTicks);
        tag.putDouble("SignalRatio", this.lastSignalRatio);

        if (!this.activeToolStack.isEmpty()) {
            tag.put("ActiveToolStack", this.activeToolStack.writeNbt(new NbtCompound()));
        }
        if (this.activeToolEntityUuid != null) {
            tag.putUuid("ActiveToolUuid", this.activeToolEntityUuid);
        }
    }
}
