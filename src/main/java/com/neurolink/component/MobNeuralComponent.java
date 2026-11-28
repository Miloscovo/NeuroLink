package com.neurolink.component;

import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;

import java.util.UUID;

/**
 * Tracks active remote player possession and whether a Creeper carries weakening effects for client targeting.
 */
public class MobNeuralComponent implements AutoSyncedComponent {
    private final MobEntity mob;
    private UUID ownerUuid;
    private boolean controlledByPlayer;
    private boolean creeperWeakened;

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

    public boolean isCreeperWeakened() {
        return creeperWeakened;
    }

    public void updateCreeperWeakened(boolean weakened) {
        if (this.creeperWeakened != weakened) {
            this.creeperWeakened = weakened;
            sync();
        }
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
        creeperWeakened = tag.getBoolean("CreeperWeakened");
        ownerUuid = tag.containsUuid("OwnerUuid") ? tag.getUuid("OwnerUuid") : null;
    }

    @Override
    public void writeToNbt(NbtCompound tag) {
        tag.putBoolean("ControlledByPlayer", controlledByPlayer);
        tag.putBoolean("CreeperWeakened", creeperWeakened);
        if (ownerUuid != null) {
            tag.putUuid("OwnerUuid", ownerUuid);
        }
    }
}
