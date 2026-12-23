package com.neurolink.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.mixin.LivingEntityRendererInvoker;
import com.neurolink.logic.ConsciousnessStealthRules;
import com.neurolink.logic.ConsciousnessStealthRules.GhostSnapshot;
import com.neurolink.logic.ConsciousnessStealthRules.Point3D;
import com.neurolink.logic.ConsciousnessStealthRules.TrailPoint;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Renders the consciousness stealth AR memory echo in world space:
 * - Seamless AR-cyan (#2CE6D8) Catmull-Rom smoothed miter-joined TRIANGLE_STRIP ribbon trail
 * - Translucent posed hologram ghost afterimages along the scouted path after stealth completes
 */
public final class StealthEchoRenderer {
    private static final double TRAIL_Y_OFFSET = 0.35;
    private static final double TRAIL_HALF_WIDTH = 0.04; // 0.08-block continuous ribbon
    private static final int TRAIL_SUBDIVISIONS = 3;
    private static final float TRAIL_R = 0.173f; // ArDrawHelper.COLOR_CYAN #2CE6D8
    private static final float TRAIL_G = 0.902f;
    private static final float TRAIL_B = 0.847f;

    private StealthEchoRenderer() {
    }

    public static void render(WorldRenderContext context) {
        if (context.world() == null || context.camera() == null || context.matrixStack() == null) {
            return;
        }
        float alpha = ClientStealthState.getEchoAlpha();
        if (alpha <= 0.01f) {
            return;
        }
        boolean activelyScouting = ClientStealthState.isStealthing();
        boolean showGhosts = !ClientStealthState.isStealthingOrPlayingBack();
        float trailAlpha = (activelyScouting ? 0.55f : 0.78f) * alpha;

        List<TrailPoint> trail = ClientStealthState.getTrailSnapshot();
        List<GhostSnapshot> ghosts = showGhosts ? ClientStealthState.getGhostsSnapshot() : List.of();
        if (trail.size() < 2 && ghosts.isEmpty()) {
            return;
        }

        Vec3d cam = context.camera().getPos();
        MatrixStack matrices = context.matrixStack();

        // 1. Posed hologram ghost afterimages (shown only after 450ms stealth finishes)
        if (!ghosts.isEmpty() && context.consumers() != null) {
            drawGhosts(context, cam, matrices, ghosts, alpha);
        }

        // 2. Seamless cyan miter-joined continuous ribbon trail
        if (trail.size() >= 2) {
            List<Point3D> smoothed = ConsciousnessStealthRules.smoothTrailPoints(trail, TRAIL_Y_OFFSET, TRAIL_SUBDIVISIONS);
            if (smoothed.size() >= 2) {
                matrices.push();
                matrices.translate(-cam.x, -cam.y, -cam.z);
                Matrix4f mat = matrices.peek().getPositionMatrix();

                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableCull();
                RenderSystem.depthMask(false);
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                try {
                    RenderSystem.enableDepthTest();
                    drawContinuousTrail(mat, smoothed, cam, trailAlpha);
                } finally {
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(true);
                    RenderSystem.enableCull();
                    RenderSystem.disableBlend();
                    matrices.pop();
                }
            }
        }
    }

    private static void drawContinuousTrail(Matrix4f mat, List<Point3D> points, Vec3d cam, float alpha) {
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buf = tessellator.getBuffer();
        buf.begin(VertexFormat.DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);
        int count = points.size();
        for (int i = 0; i < count; i++) {
            Point3D prev = i > 0 ? points.get(i - 1) : null;
            Point3D curr = points.get(i);
            Point3D next = i < count - 1 ? points.get(i + 1) : null;
            Point3D side = ConsciousnessStealthRules.computeMiterSideVector(
                    prev, curr, next,
                    cam.x, cam.y, cam.z,
                    TRAIL_HALF_WIDTH
            );
            buf.vertex(mat, (float) (curr.x() + side.x()), (float) (curr.y() + side.y()), (float) (curr.z() + side.z()))
                    .color(TRAIL_R, TRAIL_G, TRAIL_B, alpha).next();
            buf.vertex(mat, (float) (curr.x() - side.x()), (float) (curr.y() - side.y()), (float) (curr.z() - side.z()))
                    .color(TRAIL_R, TRAIL_G, TRAIL_B, alpha).next();
        }
        tessellator.draw();
    }

    private static void drawGhosts(
            WorldRenderContext context,
            Vec3d cam,
            MatrixStack matrices,
            List<GhostSnapshot> ghosts,
            float echoAlpha
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return;
        }
        AbstractClientPlayerEntity player = client.player;
        EntityRenderer<? super AbstractClientPlayerEntity> rawRenderer =
                client.getEntityRenderDispatcher().getRenderer(player);
        if (!(rawRenderer instanceof PlayerEntityRenderer playerRenderer)) {
            return;
        }
        LivingEntityRendererInvoker invoker = (LivingEntityRendererInvoker) playerRenderer;
        VertexConsumerProvider consumers = context.consumers();
        float tickDelta = context.tickDelta();
        int count = ghosts.size();

        for (int i = 0; i < count; i++) {
            GhostSnapshot ghost = ghosts.get(i);
            float ghostAlpha = ConsciousnessStealthRules.computeGhostAlpha(i, count, echoAlpha);
            if (ghostAlpha <= 0.01f) {
                continue;
            }
            float colorMix = count == 1 ? 0.5f : (float) i / (float) (count - 1);
            matrices.push();
            matrices.translate(ghost.x() - cam.x, ghost.y() - cam.y, ghost.z() - cam.z);
            PlayerHologramRenderer.renderGhost(
                    player,
                    playerRenderer.getModel(),
                    invoker,
                    ghost,
                    ghostAlpha,
                    colorMix,
                    tickDelta,
                    matrices,
                    consumers
            );
            matrices.pop();
        }
        if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw();
        }
    }
}
