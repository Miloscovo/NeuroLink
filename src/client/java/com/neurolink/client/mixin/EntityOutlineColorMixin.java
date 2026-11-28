package com.neurolink.client.mixin;

import com.neurolink.client.ClientTelekinesisHandler;
import com.neurolink.logic.TelekinesisConstants;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tints the local outline color of the telekinetically targeted ItemEntity to neural cyan (0x38D6C6).
 */
@Mixin(Entity.class)
public abstract class EntityOutlineColorMixin {
    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
    private void neurolink$tintTelekinesisOutline(CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof ItemEntity item && ClientTelekinesisHandler.isAimedEntity(item)) {
            cir.setReturnValue(TelekinesisConstants.OUTLINE_COLOR);
        }
    }
}
