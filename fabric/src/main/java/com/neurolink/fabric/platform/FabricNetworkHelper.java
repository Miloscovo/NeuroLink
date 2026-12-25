package com.neurolink.fabric.platform;

import com.neurolink.fabric.client.FabricClientNetworkSender;
import com.neurolink.platform.INetworkHelper;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;

public final class FabricNetworkHelper implements INetworkHelper {
    @Override
    public void sendToServer(ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        FabricClientNetworkSender.send(id, writer);
    }

    @Override
    public void sendToPlayer(ServerPlayer player, ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        if (player == null) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        writer.accept(buf);
        ServerPlayNetworking.send(player, id, buf);
    }

    @Override
    public void sendToAll(MinecraftServer server, ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendToPlayer(player, id, writer);
        }
    }
}
