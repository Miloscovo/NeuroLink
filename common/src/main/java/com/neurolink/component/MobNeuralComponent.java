package com.neurolink.component;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;

/**
 * Tracks active remote player possession state for a possessed mob entity.
 */
public class MobNeuralComponent {
    private final Mob mob;
    private UUID ownerUuid;
    private boolean controlledByPlayer;

    public MobNeuralComponent(Mob mob) {
        this.mob = mob;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public boolean isControlledByPlayer() {
        return controlledByPlayer;
    }

    public void setControlledByPlayer(boolean controlledByPlayer) {
        this.controlledByPlayer = controlledByPlayer;
    }

    public void beginControl(UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
        this.controlledByPlayer = true;
        this.mob.setPersistenceRequired();
        sync();
    }

    public void endControl() {
        this.ownerUuid = null;
        this.controlledByPlayer = false;
        sync();
    }

    public void sync() {
        if (!mob.level().isClientSide) {
            ModComponents.syncMobNeural(mob);
        }
    }

    public void readFromNbt(CompoundTag tag) {
        controlledByPlayer = tag.getBoolean("ControlledByPlayer");
        ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
    }

    public void writeToNbt(CompoundTag tag) {
        tag.putBoolean("ControlledByPlayer", controlledByPlayer);
        if (ownerUuid != null) {
            tag.putUUID("OwnerUuid", ownerUuid);
        }
    }
}
