package com.neurolink.platform;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;

/**
 * Minimal platform SPI for sending raw {@link FriendlyByteBuf} payloads across
 * Fabric Networking and Forge SimpleChannel.
 */
public interface INetworkHelper {
    void sendToServer(ResourceLocation id, Consumer<FriendlyByteBuf> writer);

    void sendToPlayer(ServerPlayer player, ResourceLocation id, Consumer<FriendlyByteBuf> writer);

    void sendToAll(MinecraftServer server, ResourceLocation id, Consumer<FriendlyByteBuf> writer);
}
