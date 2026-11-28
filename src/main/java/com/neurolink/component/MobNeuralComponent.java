package com.neurolink.component;

import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;

import java.util.UUID;

/**
 * Tracks whether a mob has been implanted by a Neural Probe and whether it is currently puppeteered.
 */
public class MobNeuralComponent implements AutoSyncedComponent {
    private final MobEntity mob;
    private UUID ownerUuid;
    private boolean implanted;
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

    public boolean isImplanted() {
        return implanted;
    }

    public void setImplanted(boolean implanted) {
        this.implanted = implanted;
    }

    public boolean isControlledByPlayer() {
        return controlledByPlayer;
    }

    public void setControlledByPlayer(boolean controlledByPlayer) {
        this.controlledByPlayer = controlledByPlayer;
    }

    public void implant(UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
        this.implanted = true;
        this.mob.setPersistent();
        sync();
    }

    public void clearImplant() {
        this.ownerUuid = null;
        this.implanted = false;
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
        implanted = tag.getBoolean("Implanted");
        controlledByPlayer = tag.getBoolean("ControlledByPlayer");
        ownerUuid = tag.containsUuid("OwnerUuid") ? tag.getUuid("OwnerUuid") : null;
    }

    @Override
    public void writeToNbt(NbtCompound tag) {
        tag.putBoolean("Implanted", implanted);
        tag.putBoolean("ControlledByPlayer", controlledByPlayer);
        if (ownerUuid != null) {
            tag.putUuid("OwnerUuid", ownerUuid);
        }
    }
}
