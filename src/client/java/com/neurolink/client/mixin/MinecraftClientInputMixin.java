package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientProjectionTargetHandler;
import com.neurolink.client.ClientStealthState;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.network.PacketByteBuf;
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
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientInputMixin {
    @Shadow
    @Final
    public GameOptions options;

    @Shadow
    @Nullable
    public ClientPlayerInteractionManager interactionManager;

    @Shadow
    private int itemUseCooldown;

    @Inject(method = "handleInputEvents", at = @At("HEAD"))
    private void neurolink$drainBodyHotkeys(CallbackInfo ci) {
        if (!ClientProjectionState.isProjecting() && !ClientStealthState.isStealthingOrPlayingBack()) {
            return;
        }
        drainKey(options.inventoryKey);
        drainKey(options.dropKey);
        drainKey(options.swapHandsKey);
        drainKey(options.pickItemKey);
        for (KeyBinding hotbarKey : options.hotbarKeys) {
            drainKey(hotbarKey);
        }
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void neurolink$redirectAttack(CallbackInfoReturnable<Boolean> cir) {
        if (ClientProjectionState.isProjecting()) {
            ClientProjectionState.triggerAttackClick();
            cir.setReturnValue(false);
        } else if (ClientStealthState.isStealthingOrPlayingBack()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockContinuousMining(boolean breaking, CallbackInfo ci) {
        if (!ClientProjectionState.isProjecting() && !ClientStealthState.isStealthingOrPlayingBack()) {
            return;
        }
        if (this.interactionManager != null && this.interactionManager.isBreakingBlock()) {
            this.interactionManager.cancelBlockBreaking();
        }
        ci.cancel();
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void neurolink$handleOrBlockItemUse(CallbackInfo ci) {
        if (ClientStealthState.isStealthing() && !ClientStealthState.isPlayingBack()) {
            this.itemUseCooldown = 4;
            MobEntity target = ClientProjectionTargetHandler.getAimedControllableMob();
            if (target != null) {
                while (this.options.useKey.wasPressed()) {
                    // Consume buffered presses so a single click never fires twice.
                }
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeInt(target.getId());
                ClientPlayNetworking.send(ModNetworking.TOGGLE_PROJECTION_C2S, buf);
            }
            ci.cancel();
            return;
        }
        if (ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            ci.cancel();
        }
    }

    private static void drainKey(KeyBinding key) {
        while (key.wasPressed()) {
            // Consumed while projecting
        }
    }
}
