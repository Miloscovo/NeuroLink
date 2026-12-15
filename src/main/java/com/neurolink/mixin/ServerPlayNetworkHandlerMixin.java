package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import com.neurolink.logic.VirtualSpaceManager;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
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

    private boolean neurolink$isInVirtualSpace() {
        return player != null && VirtualSpaceManager.isInVirtualSpace(player);
    }

    private boolean neurolink$isPendingExit() {
        return player != null && VirtualSpaceManager.isPendingExit(player.getUuid());
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void neurolink$resetFloatingTicks(CallbackInfo ci) {
        if (neurolink$isProjecting() || neurolink$isPendingExit()) {
            this.floating = false;
            this.floatingTicks = 0;
        }
    }

    @Inject(method = "onPlayerMove", at = @At("HEAD"), cancellable = true)
    private void neurolink$ignoreCompanionMovePackets(PlayerMoveC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            this.floating = false;
            this.floatingTicks = 0;
            this.syncWithPlayerPosition();
            ci.cancel();
            return;
        }
        if (neurolink$isPendingExit()) {
            if (packet.changesLook()) {
                player.setYaw(packet.getYaw(player.getYaw()));
                player.setPitch(packet.getPitch(player.getPitch()));
            }
            this.floating = false;
            this.floatingTicks = 0;
            this.syncWithPlayerPosition();
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerAction", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockPlayerAction(PlayerActionC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            ci.cancel();
            return;
        }
        if (neurolink$isInVirtualSpace()) {
            PlayerActionC2SPacket.Action action = packet.getAction();
            if (action == PlayerActionC2SPacket.Action.DROP_ITEM
                    || action == PlayerActionC2SPacket.Action.DROP_ALL_ITEMS) {
                player.currentScreenHandler.syncState();
                ci.cancel();
            } else if (action == PlayerActionC2SPacket.Action.START_DESTROY_BLOCK
                    || action == PlayerActionC2SPacket.Action.ABORT_DESTROY_BLOCK
                    || action == PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "onUpdateSelectedSlot", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockHotbarSwitch(UpdateSelectedSlotC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerInteractBlock", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockBlockInteract(PlayerInteractBlockC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerInteractItem", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockItemInteract(PlayerInteractItemC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "onPlayerInteractEntity", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockEntityInteract(PlayerInteractEntityC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "onClickSlot", at = @At("HEAD"), cancellable = true)
    private void neurolink$restrictInventoryClicks(ClickSlotC2SPacket packet, CallbackInfo ci) {
        if (neurolink$isProjecting()) {
            ci.cancel();
            return;
        }
        if (neurolink$isInVirtualSpace()
                && (packet.getActionType() == SlotActionType.THROW || packet.getSlot() == -999)) {
            player.currentScreenHandler.syncState();
            ci.cancel();
        }
    }
}
