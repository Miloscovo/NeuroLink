package com.neurolink.client.mixin;

import com.neurolink.client.ClientDangerScanState;
import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientProjectionTargetHandler;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.ClientTelekinesisHandler;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.logic.NeuralProjectionRules;
import com.neurolink.logic.TelekinesisConstants;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tints local outlines for Pull items (cyan), floating Operation tools (state/overload), and hijackable mobs (amethyst).
 */
@Mixin(Entity.class)
public abstract class EntityOutlineColorMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void neurolink$tintTelekinesisOutline(CallbackInfoReturnable<Integer> cir) {
        Entity self = (Entity) (Object) this;
        if (self instanceof ItemEntity item && ClientTelekinesisHandler.isAimedEntity(item)) {
            cir.setReturnValue(TelekinesisConstants.OUTLINE_COLOR);
        } else if (self instanceof TelekineticToolEntity tool && ClientOperationHandler.isHighlightedTool(tool)) {
            cir.setReturnValue(ClientOperationHandler.getToolOutlineColor(tool));
        } else if (ClientProjectionTargetHandler.isHighlightedTarget(self)) {
            cir.setReturnValue(NeuralProjectionRules.HIJACK_OUTLINE_COLOR);
        } else if (ClientStealthState.isSpottedHostileOutlined(self)) {
            cir.setReturnValue(ClientStealthState.getSpottedHostileOutlineColor(self));
        } else if (ClientDangerScanState.isScannedHostileOutlined(self)) {
            cir.setReturnValue(ClientDangerScanState.getScannedHostileOutlineColor(self));
        }
    }
}
