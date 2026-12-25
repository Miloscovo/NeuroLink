package com.neurolink.fabric.component;

import com.neurolink.component.MobNeuralComponent;
import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;

public final class FabricMobNeuralComponent implements AutoSyncedComponent {
    private final MobNeuralComponent inner;

    public FabricMobNeuralComponent(Mob mob) {
        this.inner = new MobNeuralComponent(mob);
    }

    public MobNeuralComponent inner() {
        return inner;
    }

    @Override
    public void readFromNbt(CompoundTag tag) {
        inner.readFromNbt(tag);
    }

    @Override
    public void writeToNbt(CompoundTag tag) {
        inner.writeToNbt(tag);
    }
}
