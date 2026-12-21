package com.neurolink.component;

import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;

import java.util.UUID;

/**
 * Tracks active remote player possession state for a possessed mob entity.
 */
public class MobNeuralComponent implements AutoSyncedComponent {
    private final MobEntity mob;
    private UUID ownerUuid;
    private boolean controlledByPlayer;

    public MobNeuralComponent(MobEntity mob) {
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
        this.mob.setPersistent();
        sync();
    }

    public void endControl() {
        this.ownerUuid = null;
        this.controlledByPlayer = false;
        sync();
    }

    public void sync() {
        if (!mob.getWorld().isClient) {
            ModComponents.MOB_NEURAL.sync(mob);
        }
    }

    @Override
    public void readFromNbt(NbtCompound tag) {
        controlledByPlayer = tag.getBoolean("ControlledByPlayer");
        ownerUuid = tag.containsUuid("OwnerUuid") ? tag.getUuid("OwnerUuid") : null;
    }

    @Override
    public void writeToNbt(NbtCompound tag) {
        tag.putBoolean("ControlledByPlayer", controlledByPlayer);
        if (ownerUuid != null) {
            tag.putUuid("OwnerUuid", ownerUuid);
        }
    }
}
