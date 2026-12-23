package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.render.MobFirstPersonHandRenderer;
import com.neurolink.client.render.PlayerHologramRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts first-person hand rendering at {@link HeldItemRenderer#renderItem} instead of
 * redirecting inside {@code GameRenderer.renderHand}, avoiding {@code @Redirect} conflicts with
 * shader/rendering mods such as Iris while remaining active under both vanilla and shader passes.
 */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Inject(
            method = "renderItem(FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider$Immediate;Lnet/minecraft/client/network/ClientPlayerEntity;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void neurolink$renderMobHandWhileProjecting(
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider.Immediate vertexConsumers,
            ClientPlayerEntity player,
            int light,
            CallbackInfo ci
    ) {
        if (ClientStealthState.isStealthing()) {
            PlayerHologramRenderer.renderFirstPersonArm(this.client, player, tickDelta, matrices, vertexConsumers);
            if (vertexConsumers != null) {
                vertexConsumers.draw();
            }
            ci.cancel();
            return;
        }
        if (ClientStealthState.isPlayingBack()) {
            if (vertexConsumers != null) {
                vertexConsumers.draw();
            }
            ci.cancel();
            return;
        }
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        MobFirstPersonHandRenderer.render(this.client, matrices, vertexConsumers, tickDelta, light);
        // Match vanilla HeldItemRenderer#renderItem buffer flush before returning early.
        if (vertexConsumers != null) {
            vertexConsumers.draw();
        }
        ci.cancel();
    }
}
