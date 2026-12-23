package com.neurolink.client.mixin;

import com.neurolink.client.ClientStealthState;
import com.neurolink.client.render.PlayerHologramRenderer;
import com.neurolink.component.ModComponents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides detached soul-companion/stealthing players from all other observers, while rendering
 * the local player as a translucent cyan-violet hologram in third-person (F5) during stealth.
 */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin extends LivingEntityRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
    protected PlayerEntityRendererMixin(EntityRendererFactory.Context ctx, PlayerEntityModel<AbstractClientPlayerEntity> model, float shadowRadius) {
        super(ctx, model, shadowRadius);
    }

    @Inject(
            method = "render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void neurolink$handleDetachedPlayerRender(
            AbstractClientPlayerEntity player,
            float f,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            CallbackInfo ci
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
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
        if (ModComponents.PLAYER_NEURAL.get(player).isConsciousnessDetached()) {
            ci.cancel();
        }
    }
}
