package com.neurolink.client.mixin;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientTelekinesisHandler;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.logic.TelekinesisConstants;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tints local outlines for telekinetic Pull targets (cyan) and floating Operation tools (state/overload color).
 */
@Mixin(Entity.class)
public abstract class EntityOutlineColorMixin {
    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
    private void neurolink$tintTelekinesisOutline(CallbackInfoReturnable<Integer> cir) {
        Entity self = (Entity) (Object) this;
        if (self instanceof ItemEntity item && ClientTelekinesisHandler.isAimedEntity(item)) {
            cir.setReturnValue(TelekinesisConstants.OUTLINE_COLOR);
        } else if (self instanceof TelekineticToolEntity tool && ClientOperationHandler.isHighlightedTool(tool)) {
            cir.setReturnValue(ClientOperationHandler.getToolOutlineColor(tool));
        }
    }
}
