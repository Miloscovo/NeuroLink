package com.neurolink.component;

import com.neurolink.logic.BoundMobEntry;
import com.neurolink.logic.NeuralInterfaceSpec;
import com.neurolink.logic.OverloadCalculator;
import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Stores the player's independent neural interface slot, bound mobs (max 3),
 * active projection state, overload level, and cooldowns.
 */
public class PlayerNeuralComponent implements AutoSyncedComponent {
    private final PlayerEntity player;

    private ItemStack equippedInterface = ItemStack.EMPTY;
    private final List<BoundMobEntry> boundMobs = new ArrayList<>();
    private int selectedMobIndex = 0;

    private boolean projecting = false;
    private UUID possessedEntityUuid = null;
    private UUID bodyEntityUuid = null;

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

    public List<BoundMobEntry> getBoundMobs() {
        return Collections.unmodifiableList(boundMobs);
    }

    public int getSelectedMobIndex() {
        if (boundMobs.isEmpty()) {
            return 0;
        }
        if (selectedMobIndex < 0 || selectedMobIndex >= boundMobs.size()) {
            selectedMobIndex = 0;
        }
        return selectedMobIndex;
    }

    public BoundMobEntry getSelectedBoundMob() {
        if (boundMobs.isEmpty()) {
            return null;
        }
        return boundMobs.get(getSelectedMobIndex());
    }

    /**
     * Adds or selects a bound mob, enforcing FIFO eviction beyond MAX_BOUND_MOBS (3).
     *
     * @return evicted UUID if capacity was exceeded, otherwise null
     */
    public UUID bindOrSelectMob(BoundMobEntry entry) {
        for (int i = 0; i < boundMobs.size(); i++) {
            if (boundMobs.get(i).getMobUuid().equals(entry.getMobUuid())) {
                boundMobs.set(i, entry);
                selectedMobIndex = i;
                sync();
                return null;
            }
        }
        UUID evicted = null;
        if (boundMobs.size() >= NeuralInterfaceSpec.MAX_BOUND_MOBS) {
            evicted = boundMobs.remove(0).getMobUuid();
        }
        boundMobs.add(entry);
        selectedMobIndex = boundMobs.size() - 1;
        sync();
        return evicted;
    }

    public BoundMobEntry cycleSelectedMob() {
        if (boundMobs.isEmpty()) {
            return null;
        }
        selectedMobIndex = (getSelectedMobIndex() + 1) % boundMobs.size();
        sync();
        return boundMobs.get(selectedMobIndex);
    }

    public boolean removeBoundMob(UUID mobUuid) {
        for (int i = 0; i < boundMobs.size(); i++) {
            if (boundMobs.get(i).getMobUuid().equals(mobUuid)) {
                boundMobs.remove(i);
                if (selectedMobIndex >= boundMobs.size()) {
                    selectedMobIndex = Math.max(0, boundMobs.size() - 1);
                }
                sync();
                return true;
            }
        }
        return false;
    }

    public boolean isProjecting() {
        return projecting;
    }

    public void setProjecting(boolean projecting) {
        this.projecting = projecting;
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
        this.outOfRangeTicks = 0;
        this.creeperChargeTicks = 0;
        this.golemAttackCooldownTicks = 0;
        this.lastSignalRatio = 0.0;
    }

    public void copyFromRespawn(PlayerNeuralComponent original, boolean lossless, boolean keepInventory) {
        this.boundMobs.clear();
        this.boundMobs.addAll(original.boundMobs);
        this.selectedMobIndex = original.selectedMobIndex;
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
        this.overload = 0.0;
        this.projectionCooldownTicks = 0;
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

        this.boundMobs.clear();
        NbtList list = tag.getList("BoundMobs", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            this.boundMobs.add(BoundMobEntry.fromNbt(list.getCompound(i)));
        }
        this.selectedMobIndex = tag.getInt("SelectedMobIndex");

        this.projecting = tag.getBoolean("Projecting");
        this.possessedEntityUuid = tag.containsUuid("PossessedUuid") ? tag.getUuid("PossessedUuid") : null;
        this.bodyEntityUuid = tag.containsUuid("BodyUuid") ? tag.getUuid("BodyUuid") : null;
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

        NbtList list = new NbtList();
        for (BoundMobEntry entry : this.boundMobs) {
            list.add(entry.toNbt());
        }
        tag.put("BoundMobs", list);
        tag.putInt("SelectedMobIndex", this.selectedMobIndex);

        tag.putBoolean("Projecting", this.projecting);
        if (this.possessedEntityUuid != null) {
            tag.putUuid("PossessedUuid", this.possessedEntityUuid);
        }
        if (this.bodyEntityUuid != null) {
            tag.putUuid("BodyUuid", this.bodyEntityUuid);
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
