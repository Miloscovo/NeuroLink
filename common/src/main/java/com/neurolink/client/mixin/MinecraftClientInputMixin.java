package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientProjectionTargetHandler;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.ClientNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Isolates client hotkeys (inventory E, drop Q, swap offhand, hotbar 1-9) during projection
 * or consciousness stealth, and redirects left/right mouse clicks to mob abilities while projecting.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftClientInputMixin {
    @Shadow
    @Final
    public Options options;

    @Shadow
    @Nullable
    public MultiPlayerGameMode gameMode;

    @Shadow
    private int rightClickDelay;

    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void neurolink$drainBodyHotkeys(CallbackInfo ci) {
        if (!ClientProjectionState.isProjecting() && !ClientStealthState.isStealthingOrPlayingBack()) {
            return;
        }
        drainKey(options.keyInventory);
        drainKey(options.keyDrop);
        drainKey(options.keySwapOffhand);
        drainKey(options.keyPickItem);
        for (KeyMapping hotbarKey : options.keyHotbarSlots) {
            drainKey(hotbarKey);
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void neurolink$redirectAttack(CallbackInfoReturnable<Boolean> cir) {
        if (ClientProjectionState.isProjecting()) {
            ClientProjectionState.triggerAttackClick();
            cir.setReturnValue(false);
        } else if (ClientStealthState.isStealthingOrPlayingBack()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockContinuousMining(boolean breaking, CallbackInfo ci) {
        if (!ClientProjectionState.isProjecting() && !ClientStealthState.isStealthingOrPlayingBack()) {
            return;
        }
        if (this.gameMode != null && this.gameMode.isDestroying()) {
            this.gameMode.stopDestroyBlock();
        }
        ci.cancel();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void neurolink$handleOrBlockItemUse(CallbackInfo ci) {
        if (ClientStealthState.isStealthing() && !ClientStealthState.isPlayingBack()) {
            this.rightClickDelay = 4;
            Mob target = ClientProjectionTargetHandler.getAimedControllableMob();
            if (target != null) {
                while (this.options.keyUse.consumeClick()) {
                    // Consume buffered presses so a single click never fires twice.
                }
                ClientNetworking.sendToggleProjection(target.getId());
            }
            ci.cancel();
            return;
        }
        if (ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            ci.cancel();
        }
    }

    private static void drainKey(KeyMapping key) {
        while (key.consumeClick()) {
            // Consumed while projecting
        }
    }
}
