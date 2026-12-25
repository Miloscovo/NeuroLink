package com.neurolink.forge.client;

import com.neurolink.client.ClientNetworking;
import com.neurolink.forge.capability.ForgeNeuralCapabilities;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.Map;

/**
 * Isolated client-only dispatcher invoked through {@code DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)}.
 */
public final class ForgeClientPacketDispatcher {
    private static final Map<ResourceLocation, ClientNetworking.ClientPacketHandler> CLIENT_HANDLERS =
            ClientNetworking.buildClientHandlers();

    private ForgeClientPacketDispatcher() {
    }

    public static void handleRawS2C(ResourceLocation id, byte[] data) {
        Minecraft client = Minecraft.getInstance();
        ClientNetworking.ClientPacketHandler handler = CLIENT_HANDLERS.get(id);
        if (client == null || handler == null) {
            return;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        try {
            handler.handle(client, buf);
        } finally {
            buf.release();
        }
    }

    public static void handlePlayerNeuralSync(int entityId, byte[] data) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) {
            return;
        }
        Entity entity = client.level.getEntity(entityId);
        if (!(entity instanceof Player player)) {
            return;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        try {
            ForgeNeuralCapabilities.getPlayerNeural(player).applySyncPacket(buf);
        } finally {
            buf.release();
        }
    }

    public static void handleMobNeuralSync(int entityId, CompoundTag tag) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) {
            return;
        }
        Entity entity = client.level.getEntity(entityId);
        if (entity instanceof Mob mob) {
            ForgeNeuralCapabilities.getMobNeural(mob).readFromNbt(tag);
        }
    }
}
