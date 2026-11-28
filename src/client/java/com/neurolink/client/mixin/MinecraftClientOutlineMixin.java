package com.neurolink.client.mixin;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientTelekinesisHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables local-only entity outline rendering for targeted Pull items and floating Operation tools.
 */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientOutlineMixin {
    @Inject(method = "hasOutline", at = @At("HEAD"), cancellable = true)
    private void neurolink$outlineAimedItem(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (ClientTelekinesisHandler.isAimedEntity(entity) || ClientOperationHandler.isHighlightedTool(entity)) {
            cir.setReturnValue(true);
        }
    }
}
