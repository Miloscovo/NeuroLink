package com.neurolink.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.neurolink.client.ClientVirtualSpaceTransition;
import com.neurolink.client.VirtualSpaceDimensionEffects;
import com.neurolink.logic.VirtualSpaceTransitionMath;
import com.neurolink.registry.ModDimensions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blends horizon fog color & distance continuously across the reality <-> Virtual Space boundary
 * so distant geometry fades seamlessly into matching Sculk Cyber mist with zero dark/bright flash.
 */
@Mixin(BackgroundRenderer.class)
public abstract class BackgroundRendererMixin {
    @Shadow
    private static float red;

    @Shadow
    private static float green;

    @Shadow
    private static float blue;

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clearColor(FFFF)V"
            )
    )
    private static void neurolink$crossFadeFogColor(
            Camera camera,
            float tickDelta,
            ClientWorld world,
            int viewDistance,
            float skyDarkness,
            CallbackInfo ci
    ) {
        if (world != null && world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            return;
        }
        float blend = ClientVirtualSpaceTransition.getRealityCyberBlend();
        if (blend > 0.001f) {
            red = MathHelper.lerp(blend, red, (float) VirtualSpaceDimensionEffects.CYBER_FOG_COLOR.x);
            green = MathHelper.lerp(blend, green, (float) VirtualSpaceDimensionEffects.CYBER_FOG_COLOR.y);
            blue = MathHelper.lerp(blend, blue, (float) VirtualSpaceDimensionEffects.CYBER_FOG_COLOR.z);
        }
    }

    @Inject(method = "applyFog", at = @At("TAIL"))
    private static void neurolink$crossFadeFogDistance(
            Camera camera,
            BackgroundRenderer.FogType fogType,
            float viewDistance,
            boolean thickFog,
            float tickDelta,
            CallbackInfo ci
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return;
        }
        if (client.world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            if (ClientVirtualSpaceTransition.isPreExiting()) {
                long terrainElapsed = ClientVirtualSpaceTransition.getPreExitTerrainElapsedMs();
                if (terrainElapsed <= 0L) {
                    return;
                }
                long terrainDuration = ClientVirtualSpaceTransition.getPreExitTerrainDurationMs();
                float origStart = RenderSystem.getShaderFogStart();
                float origEnd = RenderSystem.getShaderFogEnd();
                float targetStart = Math.min(origStart, 26.0f);
                long lockMs = Math.max(1L, (long) (terrainDuration * 0.90f));
                float p = VirtualSpaceTransitionMath.smoothstep((float) terrainElapsed / (float) lockMs);
                RenderSystem.setShaderFogStart(VirtualSpaceTransitionMath.lerp(p, origStart, targetStart));
                RenderSystem.setShaderFogEnd(
                        VirtualSpaceTransitionMath.computePreExitFogEnd(origEnd, terrainElapsed, terrainDuration)
                );
                return;
            }
            long flattenElapsed = ClientVirtualSpaceTransition.getVirtualEntryFogElapsedMs();
            if (flattenElapsed >= 0L && flattenElapsed < 750L) {
                float origStart = RenderSystem.getShaderFogStart();
                float origEnd = RenderSystem.getShaderFogEnd();
                float targetStart = Math.min(origStart, 26.0f);
                float p = VirtualSpaceTransitionMath.smoothstep((float) flattenElapsed / 750.0f);
                RenderSystem.setShaderFogStart(VirtualSpaceTransitionMath.lerp(p, targetStart, origStart));
                RenderSystem.setShaderFogEnd(VirtualSpaceTransitionMath.computeVirtualEntryFogEnd(origEnd, flattenElapsed));
            }
            return;
        }

        float blend = ClientVirtualSpaceTransition.getRealityCyberBlend();
        if (blend > 0.001f) {
            float origStart = RenderSystem.getShaderFogStart();
            float origEnd = RenderSystem.getShaderFogEnd();
            float targetStart = Math.min(origStart, 26.0f);
            RenderSystem.setShaderFogStart(VirtualSpaceTransitionMath.lerp(blend, origStart, targetStart));
            RenderSystem.setShaderFogEnd(VirtualSpaceTransitionMath.computeBlendedHorizonFogEnd(origEnd, blend));
        }
    }
}
