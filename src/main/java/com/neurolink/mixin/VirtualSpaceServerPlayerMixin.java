package com.neurolink.mixin;

import com.neurolink.logic.VirtualSpaceManager;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents placing or interacting with signs from opening the Sign Edit GUI inside Neural Network Space.
 */
@Mixin(ServerPlayerEntity.class)
public abstract class VirtualSpaceServerPlayerMixin {
    @Inject(method = "openEditSignScreen", at = @At("HEAD"), cancellable = true)
    private void neurolink$suppressSignEditGui(SignBlockEntity sign, boolean front, CallbackInfo ci) {
        if (VirtualSpaceManager.isInVirtualSpace((ServerPlayerEntity) (Object) this)) {
            ci.cancel();
        }
    }
}
