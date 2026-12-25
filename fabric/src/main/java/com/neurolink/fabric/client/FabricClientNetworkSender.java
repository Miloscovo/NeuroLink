package com.neurolink.fabric.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

/**
 * Isolated client-only sender so dedicated servers never load {@link ClientPlayNetworking}.
 */
public final class FabricClientNetworkSender {
    private FabricClientNetworkSender() {
    }

    public static void send(ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        writer.accept(buf);
        ClientPlayNetworking.send(id, buf);
    }
}
