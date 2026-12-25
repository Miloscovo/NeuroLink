package com.neurolink.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.render.MobFirstPersonHandRenderer;
import com.neurolink.client.render.PlayerHologramRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts first-person hand rendering at {@link ItemInHandRenderer#renderHandsWithItems} instead of
 * redirecting inside {@code GameRenderer.renderHand}, avoiding {@code @Redirect} conflicts with
 * shader/rendering mods such as Iris while remaining active under both vanilla and shader passes.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(
            method = "renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/player/LocalPlayer;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void neurolink$renderMobHandWhileProjecting(
            float tickDelta,
            PoseStack matrices,
            MultiBufferSource.BufferSource vertexConsumers,
            LocalPlayer player,
            int light,
            CallbackInfo ci
    ) {
        if (ClientStealthState.isStealthing()) {
            PlayerHologramRenderer.renderFirstPersonArm(this.minecraft, player, tickDelta, matrices, vertexConsumers);
            if (vertexConsumers != null) {
                vertexConsumers.endBatch();
            }
            ci.cancel();
            return;
        }
        if (ClientStealthState.isPlayingBack()) {
            if (vertexConsumers != null) {
                vertexConsumers.endBatch();
            }
            ci.cancel();
            return;
        }
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        MobFirstPersonHandRenderer.render(this.minecraft, matrices, vertexConsumers, tickDelta, light);
        // Match vanilla HeldItemRenderer#renderItem buffer flush before returning early.
        if (vertexConsumers != null) {
            vertexConsumers.endBatch();
        }
        ci.cancel();
    }
}
