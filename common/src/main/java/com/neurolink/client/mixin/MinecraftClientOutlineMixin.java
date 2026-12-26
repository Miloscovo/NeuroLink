package com.neurolink.client.mixin;

import com.neurolink.client.ClientDangerScanState;
import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientProjectionTargetHandler;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.ClientTelekinesisHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables local-only entity outline rendering for Pull targets, floating Operation tools, and hijackable mobs.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftClientOutlineMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void neurolink$outlineAimedItem(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (ClientTelekinesisHandler.isAimedEntity(entity)
                || ClientOperationHandler.isHighlightedTool(entity)
                || ClientProjectionTargetHandler.isHighlightedTarget(entity)
                || ClientStealthState.isSpottedHostileOutlined(entity)
                || ClientDangerScanState.isScannedHostileOutlined(entity)) {
            cir.setReturnValue(true);
        }
    }
}
