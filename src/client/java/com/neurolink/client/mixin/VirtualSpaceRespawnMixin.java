package com.neurolink.client.mixin;

import com.neurolink.client.ClientVirtualSpaceTransition;
import com.neurolink.logic.VirtualSpaceRules;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coordinates seamless in-world dimension swaps into and out of Virtual Space
 * without popping vanilla ProgressScreen or DownloadingTerrainScreen overlays.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class VirtualSpaceRespawnMixin {
    @Inject(method = "onPlayerRespawn", at = @At("HEAD"))
    private void neurolink$beginSeamlessDimensionTransition(PlayerRespawnS2CPacket packet, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.player.getWorld() == null || packet == null) {
            return;
        }
        Identifier fromId = mc.player.getWorld().getRegistryKey().getValue();
        Identifier toId = packet.getDimension().getValue();
        boolean enteringVirtual = VirtualSpaceRules.isVirtualSpaceDimension(toId);
        boolean leavingVirtual = VirtualSpaceRules.isVirtualSpaceDimension(fromId);
        if ((enteringVirtual || leavingVirtual) && !fromId.equals(toId)) {
            ClientVirtualSpaceTransition.onRespawnPacketHead(enteringVirtual);
        }
    }

    @Inject(method = "onPlayerRespawn", at = @At("RETURN"))
    private void neurolink$finishSeamlessDimensionTransition(PlayerRespawnS2CPacket packet, CallbackInfo ci) {
        ClientVirtualSpaceTransition.onRespawnPacketEnd();
    }
}
