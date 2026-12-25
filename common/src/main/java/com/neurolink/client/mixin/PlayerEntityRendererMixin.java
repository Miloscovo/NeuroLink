package com.neurolink.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.render.PlayerHologramRenderer;
import com.neurolink.component.ModComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides detached soul-companion/stealthing players from all other observers, while rendering
 * the local player as a translucent cyan-violet hologram in third-person (F5) during stealth.
 */
@Mixin(PlayerRenderer.class)
public abstract class PlayerEntityRendererMixin extends LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    protected PlayerEntityRendererMixin(EntityRendererProvider.Context ctx, PlayerModel<AbstractClientPlayer> model, float shadowRadius) {
        super(ctx, model, shadowRadius);
    }

    @Inject(
            method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void neurolink$handleDetachedPlayerRender(
            AbstractClientPlayer player,
            float f,
            float tickDelta,
            PoseStack matrices,
            MultiBufferSource vertexConsumers,
            int light,
            CallbackInfo ci
    ) {
        Minecraft client = Minecraft.getInstance();
        boolean isSelfStealthing = client != null && player == client.player && ClientStealthState.isStealthing();
        if (isSelfStealthing) {
            PlayerHologramRenderer.render(
                    player,
                    this.getModel(),
                    (LivingEntityRendererInvoker) this,
                    tickDelta,
                    matrices,
                    vertexConsumers
            );
            ci.cancel();
            return;
        }
        if (ModComponents.getPlayerNeural(player).isConsciousnessDetached()) {
            ci.cancel();
        }
    }
}
