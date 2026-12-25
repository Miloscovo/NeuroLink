package com.neurolink.forge.platform;

import com.neurolink.forge.network.ForgeNetwork;
import com.neurolink.platform.INetworkHelper;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Consumer;

public final class ForgeNetworkHelper implements INetworkHelper {
    @Override
    public void sendToServer(ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        ForgeNetwork.CHANNEL.sendToServer(encode(id, writer));
    }

    @Override
    public void sendToPlayer(ServerPlayer player, ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        if (player == null) {
            return;
        }
        ForgeNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), encode(id, writer));
    }

    @Override
    public void sendToAll(MinecraftServer server, ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        if (server == null) {
            return;
        }
        ForgeNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), encode(id, writer));
    }

    private static ForgeNetwork.RawPayloadPacket encode(ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writer.accept(buf);
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return new ForgeNetwork.RawPayloadPacket(id, bytes);
        } finally {
            buf.release();
        }
    }
}
