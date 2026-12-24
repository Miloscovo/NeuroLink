package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents flying anti-cheat kicks, movement desync, and direct body interactions
 * while a player is projecting consciousness into a mob.
 */
@Mixin(ServerPlayNetworkHandler.class)
public abstract class ServerPlayNetworkHandlerMixin {
    @Shadow
    public ServerPlayerEntity player;

    @Shadow
    private boolean floating;

    @Shadow
    private int floatingTicks;

    @Shadow
    public abstract void syncWithPlayerPosition();

    private boolean neurolink$isProjecting() {
        return player != null && ModComponents.PLAYER_NEURAL.get(player).isProjecting();
    }

    private boolean neurolink$isDetached() {
        return player != null && ModComponents.PLAYER_NEURAL.get(player).isConsciousnessDetached();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void neurolink$resetFloatingTicks(CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            this.floating = false;
            this.floatingTicks = 0;
        }
    }

    @Inject(method = "onPlayerMove", at = @At("HEAD"), cancellable = true)
    private void neurolink$ignoreCompanionMovePackets(PlayerMoveC2SPacket packet, CallbackInfo ci) {
        // Never intercept onPlayerMove while stealthing so normal walking/jumping physics stay intact.
        if (neurolink$isProjecting()) {
            this.floating = false;
            this.floatingTicks = 0;
            this.syncWithPlayerPosition();
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerAction", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockPlayerAction(PlayerActionC2SPacket packet, CallbackInfo ci) {
        if (!neurolink$isDetached()) {
            return;
        }
        PlayerActionC2SPacket.Action action = packet.getAction();
        if (action == PlayerActionC2SPacket.Action.START_DESTROY_BLOCK
                || action == PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK
                || action == PlayerActionC2SPacket.Action.ABORT_DESTROY_BLOCK) {
            BlockPos pos = packet.getPos().toImmutable();
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> {
                    if (player.isDisconnected()) {
                        return;
                    }
                    ServerWorld world = player.getServerWorld();
                    if (player.getBlockPos().getSquaredDistance(pos) <= 100.0 && world.isChunkLoaded(pos)) {
                        player.networkHandler.sendPacket(new BlockUpdateS2CPacket(world, pos));
                    }
                });
            }
        }
        ci.cancel();
    }

    @Inject(method = "onUpdateSelectedSlot", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockHotbarSwitch(UpdateSelectedSlotC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerInteractBlock", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockBlockInteract(PlayerInteractBlockC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerInteractItem", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockItemInteract(PlayerInteractItemC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerInteractEntity", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockEntityInteract(PlayerInteractEntityC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "onClickSlot", at = @At("HEAD"), cancellable = true)
    private void neurolink$restrictInventoryClicks(ClickSlotC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isDetached()) {
            ci.cancel();
        }
    }
}
