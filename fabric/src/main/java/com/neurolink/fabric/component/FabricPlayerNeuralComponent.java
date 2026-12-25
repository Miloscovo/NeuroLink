package com.neurolink.fabric.component;

import com.neurolink.component.PlayerNeuralComponent;
import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class FabricPlayerNeuralComponent implements AutoSyncedComponent {
    private final PlayerNeuralComponent inner;

    public FabricPlayerNeuralComponent(Player player) {
        this.inner = new PlayerNeuralComponent(player);
    }

    public PlayerNeuralComponent inner() {
        return inner;
    }

    @Override
    public boolean shouldSyncWith(ServerPlayer recipient) {
        return inner.shouldSyncWith(recipient);
    }

    @Override
    public void writeSyncPacket(FriendlyByteBuf buf, ServerPlayer recipient) {
        inner.writeSyncPacket(buf, recipient);
    }

    @Override
    public void applySyncPacket(FriendlyByteBuf buf) {
        inner.applySyncPacket(buf);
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
