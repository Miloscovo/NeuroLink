package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents flying anti-cheat kicks, movement desync, and direct body interactions
 * while a player is projecting consciousness into a mob.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerPlayNetworkHandlerMixin {
    @Shadow
    public ServerPlayer player;

    @Shadow
    private boolean clientIsFloating;

    @Shadow
    private int aboveGroundTickCount;

    @Shadow
    public abstract void resetPosition();

    private boolean neurolink$isProjecting() {
        return player != null && ModComponents.getPlayerNeural(player).isProjecting();
    }

    private boolean neurolink$isDetached() {
        return player != null && ModComponents.getPlayerNeural(player).isConsciousnessDetached();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void neurolink$resetFloatingTicks(CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            this.clientIsFloating = false;
            this.aboveGroundTickCount = 0;
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void neurolink$ignoreCompanionMovePackets(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        // Never intercept onPlayerMove while stealthing so normal walking/jumping physics stay intact.
        if (neurolink$isProjecting()) {
            this.clientIsFloating = false;
            this.aboveGroundTickCount = 0;
            this.resetPosition();
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockPlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (!neurolink$isDetached()) {
            return;
        }
        ServerboundPlayerActionPacket.Action action = packet.getAction();
        if (action == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK
                || action == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK
                || action == ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK) {
            BlockPos pos = packet.getPos().immutable();
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> {
                    if (player.hasDisconnected()) {
                        return;
                    }
                    ServerLevel world = player.serverLevel();
                    if (player.blockPosition().distSqr(pos) <= 100.0 && world.hasChunkAt(pos)) {
                        player.connection.send(new ClientboundBlockUpdatePacket(world, pos));
                    }
                });
            }
        }
        ci.cancel();
    }

    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockHotbarSwitch(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockBlockInteract(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItem", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockItemInteract(ServerboundUseItemPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleInteract", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockEntityInteract(ServerboundInteractPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"), cancellable = true)
    private void neurolink$restrictInventoryClicks(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }
}
