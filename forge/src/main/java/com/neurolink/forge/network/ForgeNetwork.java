package com.neurolink.forge.network;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.forge.capability.ForgeNeuralCapabilities;
import com.neurolink.forge.client.ForgeClientPacketDispatcher;
import com.neurolink.network.ModNetworking;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Single Forge SimpleChannel multiplexing all 25 common NeuroLink packets plus
 * 2 Forge-specific Capability sync packets (owner full / tracking lightweight).
 */
public final class ForgeNetwork {
    private static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(NeuroLinkMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static final Map<ResourceLocation, ModNetworking.ServerPacketHandler> SERVER_HANDLERS =
            ModNetworking.buildServerHandlers();
    private static boolean initialized = false;

    private ForgeNetwork() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        int id = 0;
        CHANNEL.registerMessage(
                id++,
                RawPayloadPacket.class,
                RawPayloadPacket::encode,
                RawPayloadPacket::decode,
                RawPayloadPacket::handle
        );
        CHANNEL.registerMessage(
                id++,
                PlayerNeuralSyncPacket.class,
                PlayerNeuralSyncPacket::encode,
                PlayerNeuralSyncPacket::decode,
                PlayerNeuralSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );
        CHANNEL.registerMessage(
                id++,
                MobNeuralSyncPacket.class,
                MobNeuralSyncPacket::encode,
                MobNeuralSyncPacket::decode,
                MobNeuralSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );
    }

    public static void syncPlayerNeural(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || serverPlayer.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ForgeNeuralCapabilities.getPlayerNeural(serverPlayer);
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> serverPlayer),
                encodePlayerSync(serverPlayer.getId(), comp, true)
        );
        CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY.with(() -> serverPlayer),
                encodePlayerSync(serverPlayer.getId(), comp, false)
        );
    }

    public static void sendPlayerNeuralTo(ServerPlayer targetPlayer, ServerPlayer recipient, boolean isOwner) {
        PlayerNeuralComponent comp = ForgeNeuralCapabilities.getPlayerNeural(targetPlayer);
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> recipient),
                encodePlayerSync(targetPlayer.getId(), comp, isOwner)
        );
    }

    public static void syncMobNeural(Mob mob) {
        if (mob == null || mob.level().isClientSide) {
            return;
        }
        MobNeuralComponent comp = ForgeNeuralCapabilities.getMobNeural(mob);
        CompoundTag tag = new CompoundTag();
        comp.writeToNbt(tag);
        CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new MobNeuralSyncPacket(mob.getId(), tag)
        );
    }

    public static void sendMobNeuralTo(Mob mob, ServerPlayer recipient) {
        MobNeuralComponent comp = ForgeNeuralCapabilities.getMobNeural(mob);
        CompoundTag tag = new CompoundTag();
        comp.writeToNbt(tag);
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> recipient),
                new MobNeuralSyncPacket(mob.getId(), tag)
        );
    }

    private static PlayerNeuralSyncPacket encodePlayerSync(int entityId, PlayerNeuralComponent comp, boolean isOwner) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            comp.writeSyncPacket(buf, isOwner);
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return new PlayerNeuralSyncPacket(entityId, bytes);
        } finally {
            buf.release();
        }
    }

    public record RawPayloadPacket(ResourceLocation id, byte[] data) {
        public static void encode(RawPayloadPacket msg, FriendlyByteBuf buf) {
            buf.writeResourceLocation(msg.id);
            buf.writeByteArray(msg.data);
        }

        public static RawPayloadPacket decode(FriendlyByteBuf buf) {
            ResourceLocation id = buf.readResourceLocation();
            byte[] data = buf.readByteArray(1_048_576);
            return new RawPayloadPacket(id, data);
        }

        public static void handle(RawPayloadPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                if (ctx.getDirection() == NetworkDirection.PLAY_TO_SERVER) {
                    ServerPlayer sender = ctx.getSender();
                    ModNetworking.ServerPacketHandler handler = SERVER_HANDLERS.get(msg.id);
                    if (sender != null && sender.getServer() != null && handler != null) {
                        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(msg.data));
                        try {
                            handler.handle(sender.getServer(), sender, buf);
                        } finally {
                            buf.release();
                        }
                    }
                } else {
                    DistExecutor.unsafeRunWhenOn(
                            Dist.CLIENT,
                            () -> () -> ForgeClientPacketDispatcher.handleRawS2C(msg.id, msg.data)
                    );
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record PlayerNeuralSyncPacket(int entityId, byte[] data) {
        public static void encode(PlayerNeuralSyncPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeByteArray(msg.data);
        }

        public static PlayerNeuralSyncPacket decode(FriendlyByteBuf buf) {
            return new PlayerNeuralSyncPacket(buf.readVarInt(), buf.readByteArray(262_144));
        }

        public static void handle(PlayerNeuralSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                    Dist.CLIENT,
                    () -> () -> ForgeClientPacketDispatcher.handlePlayerNeuralSync(msg.entityId, msg.data)
            ));
            ctx.setPacketHandled(true);
        }
    }

    public record MobNeuralSyncPacket(int entityId, CompoundTag tag) {
        public static void encode(MobNeuralSyncPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeNbt(msg.tag);
        }

        public static MobNeuralSyncPacket decode(FriendlyByteBuf buf) {
            int entityId = buf.readVarInt();
            CompoundTag tag = buf.readNbt();
            return new MobNeuralSyncPacket(entityId, tag != null ? tag : new CompoundTag());
        }

        public static void handle(MobNeuralSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                    Dist.CLIENT,
                    () -> () -> ForgeClientPacketDispatcher.handleMobNeuralSync(msg.entityId, msg.tag)
            ));
            ctx.setPacketHandled(true);
        }
    }
}
