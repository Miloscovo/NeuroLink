package com.neurolink.client.render;

import com.neurolink.client.ClientProjectileTrackingHandler;
import com.neurolink.client.ClientProjectileTrackingHandler.ReticleScreenAnchor;
import com.neurolink.logic.ProjectileTrackingHudMath;
import com.neurolink.logic.ProjectileTrackingHudMath.ProjectedPoint;
import com.neurolink.logic.ProjectileTrackingRules;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Renders a crisp 3D billboarded sci-fi targeting reticle directly in front of the
 * currently locked living entity while wielding a trackable projectile weapon.
 */
public final class ProjectileTrackingReticleRenderer {
    private static final int AMBER_LOW_ENERGY_COLOR = 0xF5B041;

    private ProjectileTrackingReticleRenderer() {
    }

    public static void render(WorldRenderContext context) {
        if (!ClientProjectileTrackingHandler.isHoldingTrackableWeapon() || context.world() == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }
        LivingEntity target = ClientProjectileTrackingHandler.getLockedTarget();
        if (target == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }

        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        Camera camera = context.camera();
        if (matrices == null || consumers == null || camera == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }

        float tickDelta = context.tickDelta();
        double tx = MathHelper.lerp(tickDelta, target.prevX, target.getX());
        double ty = MathHelper.lerp(tickDelta, target.prevY, target.getY()) + target.getHeight() * 0.54;
        double tz = MathHelper.lerp(tickDelta, target.prevZ, target.getZ());

        Vec3d camPos = camera.getPos();
        Vec3d targetCenter = new Vec3d(tx, ty, tz);
        Vec3d toCamera = camPos.subtract(targetCenter);
        double dist = toCamera.length();
        if (dist < 0.2) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }

        // Offset slightly toward camera so the reticle sits cleanly in front of the target's body
        // while still being occluded normally by foreground blocks.
        double forwardOffset = Math.min(dist * 0.45, Math.max(0.45, target.getWidth() * 0.72));
        Vec3d renderPos = targetCenter.add(toCamera.multiply(forwardOffset / dist));

        boolean powered = ClientProjectileTrackingHandler.hasEnoughPower();
        boolean pinned = ClientProjectileTrackingHandler.isPinned();
        float pulse = ClientProjectileTrackingHandler.getLockPulseStrength();

        int baseHex = powered ? ProjectileTrackingRules.OUTLINE_COLOR : AMBER_LOW_ENERGY_COLOR;
        float r = ((baseHex >> 16) & 0xFF) / 255.0f;
        float g = ((baseHex >> 8) & 0xFF) / 255.0f;
        float b = (baseHex & 0xFF) / 255.0f;
        // Blend slightly toward warm white during switch pulse
        r = MathHelper.lerp(pulse * 0.55f, r, 1.0f);
        g = MathHelper.lerp(pulse * 0.55f, g, 0.96f);
        b = MathHelper.lerp(pulse * 0.55f, b, 0.88f);
        float alpha = powered ? 0.95f : 0.78f;

        float entitySizeFactor = MathHelper.clamp(Math.max(target.getWidth(), target.getHeight() * 0.6f), 0.7f, 2.4f);
        float distanceScale = MathHelper.clamp((float) dist * 0.045f, 0.34f, 1.85f);
        float size = entitySizeFactor * (0.42f + distanceScale * 0.38f) * (1.0f + pulse * 0.28f);
        float half = size * 0.5f;

        updateProjectedAnchor(context, matrices, camera, renderPos, camPos, target, targetCenter, half, dist);

        matrices.push();
        matrices.translate(renderPos.x - camPos.x, renderPos.y - camPos.y, renderPos.z - camPos.z);
        matrices.multiply(camera.getRotation());

        Matrix4f posMat = matrices.peek().getPositionMatrix();
        Matrix3f normMat = matrices.peek().getNormalMatrix();

        float arm = size * (pinned ? 0.34f : 0.26f);
        float thickness = size * (pinned ? 0.085f : 0.06f);

        VertexConsumer quads = consumers.getBuffer(RenderLayer.getDebugQuads());
        // Four sharp L-brackets
        drawCornerBracket(posMat, quads, -half, half, 1.0f, -1.0f, arm, thickness, r, g, b, alpha);
        drawCornerBracket(posMat, quads, half, half, -1.0f, -1.0f, arm, thickness, r, g, b, alpha);
        drawCornerBracket(posMat, quads, -half, -half, 1.0f, 1.0f, arm, thickness, r, g, b, alpha);
        drawCornerBracket(posMat, quads, half, -half, -1.0f, 1.0f, arm, thickness, r, g, b, alpha);

        // Central target pip when powered; split ticks when low power
        if (powered) {
            float pip = size * (pinned ? 0.095f : 0.065f);
            drawDiamond(posMat, quads, pip, 1.0f, 0.95f, 0.85f, alpha);
        }

        // Crisp outer hairline frame + pinned secondary diamond ring
        VertexConsumer lines = consumers.getBuffer(RenderLayer.getLines());
        drawCornerBracketLines(posMat, normMat, lines, half * 1.04f, arm * 0.95f, r, g, b, alpha);
        if (pinned && powered) {
            float diamond = size * 0.28f;
            drawLineSegment(posMat, normMat, lines, 0.0f, diamond, diamond, 0.0f, 1.0f, 0.9f, 0.72f, 0.95f);
            drawLineSegment(posMat, normMat, lines, diamond, 0.0f, 0.0f, -diamond, 1.0f, 0.9f, 0.72f, 0.95f);
            drawLineSegment(posMat, normMat, lines, 0.0f, -diamond, -diamond, 0.0f, 1.0f, 0.9f, 0.72f, 0.95f);
            drawLineSegment(posMat, normMat, lines, -diamond, 0.0f, 0.0f, diamond, 1.0f, 0.9f, 0.72f, 0.95f);
        }

        matrices.pop();
    }

    private static void drawCornerBracket(
            Matrix4f mat,
            VertexConsumer quads,
            float cx,
            float cy,
            float sx,
            float sy,
            float arm,
            float t,
            float r,
            float g,
            float b,
            float a
    ) {
        // Horizontal leg
        float hx1 = cx;
        float hx2 = cx + sx * arm;
        float hy1 = cy;
        float hy2 = cy + sy * t;
        drawRectDoubleSided(mat, quads, Math.min(hx1, hx2), Math.min(hy1, hy2), Math.max(hx1, hx2), Math.max(hy1, hy2), r, g, b, a);

        // Vertical leg
        float vx1 = cx;
        float vx2 = cx + sx * t;
        float vy1 = cy;
        float vy2 = cy + sy * arm;
        drawRectDoubleSided(mat, quads, Math.min(vx1, vx2), Math.min(vy1, vy2), Math.max(vx1, vx2), Math.max(vy1, vy2), r, g, b, a);
    }

    private static void drawDiamond(Matrix4f mat, VertexConsumer quads, float radius, float r, float g, float b, float a) {
        quads.vertex(mat, 0.0f, radius, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, -radius, 0.0f, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, 0.0f, -radius, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, radius, 0.0f, 0.0f).color(r, g, b, a).next();

        quads.vertex(mat, radius, 0.0f, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, 0.0f, -radius, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, -radius, 0.0f, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, 0.0f, radius, 0.0f).color(r, g, b, a).next();
    }

    private static void drawRectDoubleSided(
            Matrix4f mat,
            VertexConsumer quads,
            float minX,
            float minY,
            float maxX,
            float maxY,
            float r,
            float g,
            float b,
            float a
    ) {
        quads.vertex(mat, minX, maxY, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, minX, minY, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, maxX, minY, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, maxX, maxY, 0.0f).color(r, g, b, a).next();

        quads.vertex(mat, maxX, maxY, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, maxX, minY, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, minX, minY, 0.0f).color(r, g, b, a).next();
        quads.vertex(mat, minX, maxY, 0.0f).color(r, g, b, a).next();
    }

    private static void drawCornerBracketLines(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            float half,
            float arm,
            float r,
            float g,
            float b,
            float a
    ) {
        // Top-left
        drawLineSegment(posMat, normMat, lines, -half, half, -half + arm, half, r, g, b, a);
        drawLineSegment(posMat, normMat, lines, -half, half, -half, half - arm, r, g, b, a);
        // Top-right
        drawLineSegment(posMat, normMat, lines, half, half, half - arm, half, r, g, b, a);
        drawLineSegment(posMat, normMat, lines, half, half, half, half - arm, r, g, b, a);
        // Bottom-left
        drawLineSegment(posMat, normMat, lines, -half, -half, -half + arm, -half, r, g, b, a);
        drawLineSegment(posMat, normMat, lines, -half, -half, -half, -half + arm, r, g, b, a);
        // Bottom-right
        drawLineSegment(posMat, normMat, lines, half, -half, half - arm, -half, r, g, b, a);
        drawLineSegment(posMat, normMat, lines, half, -half, half, -half + arm, r, g, b, a);
    }

    private static void drawLineSegment(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            float x1,
            float y1,
            float x2,
            float y2,
            float r,
            float g,
            float b,
            float a
    ) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = MathHelper.sqrt(dx * dx + dy * dy);
        float nx = len > 1.0E-5f ? dx / len : 1.0f;
        float ny = len > 1.0E-5f ? dy / len : 0.0f;
        lines.vertex(posMat, x1, y1, 0.0f).color(r, g, b, a).normal(normMat, nx, ny, 0.0f).next();
        lines.vertex(posMat, x2, y2, 0.0f).color(r, g, b, a).normal(normMat, nx, ny, 0.0f).next();
    }

    private static void updateProjectedAnchor(
            WorldRenderContext context,
            MatrixStack matrices,
            Camera camera,
            Vec3d renderPos,
            Vec3d camPos,
            LivingEntity target,
            Vec3d targetCenter,
            float reticleHalf,
            double fallbackDist
    ) {
        Matrix4f projection = context.projectionMatrix();
        if (projection == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int scaledW = client.getWindow().getScaledWidth();
        int scaledH = client.getWindow().getScaledHeight();

        Matrix4f viewMat = matrices.peek().getPositionMatrix();
        float rx = (float) (renderPos.x - camPos.x);
        float ry = (float) (renderPos.y - camPos.y);
        float rz = (float) (renderPos.z - camPos.z);

        Vector4f centerClip = new Vector4f(rx, ry, rz, 1.0f).mul(viewMat).mul(projection);
        ProjectedPoint centerPt = ProjectileTrackingHudMath.projectClipToScreen(
                centerClip.x, centerClip.y, centerClip.w, scaledW, scaledH
        );
        if (!centerPt.visible()) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }

        Vector3f camRight = new Vector3f(1.0f, 0.0f, 0.0f).rotate(camera.getRotation());
        Vector4f edgeClip = new Vector4f(
                rx + camRight.x * reticleHalf,
                ry + camRight.y * reticleHalf,
                rz + camRight.z * reticleHalf,
                1.0f
        ).mul(viewMat).mul(projection);
        ProjectedPoint edgePt = ProjectileTrackingHudMath.projectClipToScreen(
                edgeClip.x, edgeClip.y, edgeClip.w, scaledW, scaledH
        );

        float radiusPx = edgePt.visible()
                ? MathHelper.clamp((float) MathHelper.hypot(edgePt.screenX() - centerPt.screenX(), edgePt.screenY() - centerPt.screenY()), 7.0f, 28.0f)
                : 11.0f;
        double distMeters = client.player != null ? client.player.getEyePos().distanceTo(targetCenter) : fallbackDist;
        ClientProjectileTrackingHandler.setReticleScreenAnchor(
                new ReticleScreenAnchor(target.getId(), centerPt.screenX(), centerPt.screenY(), radiusPx, distMeters)
        );
    }
}
