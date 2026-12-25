package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.neurolink.client.ClientProjectileTrackingHandler;
import com.neurolink.client.ClientProjectileTrackingHandler.ReticleScreenAnchor;
import com.neurolink.logic.ProjectileTrackingHudMath;
import com.neurolink.logic.ProjectileTrackingHudMath.ProjectedPoint;
import com.neurolink.logic.ProjectileTrackingRules;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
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

    public static void render(ClientLevel level, PoseStack matrices, MultiBufferSource consumers, Camera camera, Matrix4f projectionMatrix, float tickDelta) {
        if (!ClientProjectileTrackingHandler.isHoldingTrackableWeapon() || level == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }
        LivingEntity target = ClientProjectileTrackingHandler.getLockedTarget();
        if (target == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }

        if (matrices == null || consumers == null || camera == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }
        double tx = Mth.lerp(tickDelta, target.xo, target.getX());
        double ty = Mth.lerp(tickDelta, target.yo, target.getY()) + target.getBbHeight() * 0.54;
        double tz = Mth.lerp(tickDelta, target.zo, target.getZ());

        Vec3 camPos = camera.getPosition();
        Vec3 targetCenter = new Vec3(tx, ty, tz);
        Vec3 toCamera = camPos.subtract(targetCenter);
        double dist = toCamera.length();
        if (dist < 0.2) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }

        // Offset slightly toward camera so the reticle sits cleanly in front of the target's body
        // while still being occluded normally by foreground blocks.
        double forwardOffset = Math.min(dist * 0.45, Math.max(0.45, target.getBbWidth() * 0.72));
        Vec3 renderPos = targetCenter.add(toCamera.scale(forwardOffset / dist));

        boolean powered = ClientProjectileTrackingHandler.hasEnoughPower();
        boolean pinned = ClientProjectileTrackingHandler.isPinned();
        float pulse = ClientProjectileTrackingHandler.getLockPulseStrength();

        int baseHex = powered ? ProjectileTrackingRules.OUTLINE_COLOR : AMBER_LOW_ENERGY_COLOR;
        float r = ((baseHex >> 16) & 0xFF) / 255.0f;
        float g = ((baseHex >> 8) & 0xFF) / 255.0f;
        float b = (baseHex & 0xFF) / 255.0f;
        // Blend slightly toward warm white during switch pulse
        r = Mth.lerp(pulse * 0.55f, r, 1.0f);
        g = Mth.lerp(pulse * 0.55f, g, 0.96f);
        b = Mth.lerp(pulse * 0.55f, b, 0.88f);
        float alpha = powered ? 0.95f : 0.78f;

        float entitySizeFactor = Mth.clamp(Math.max(target.getBbWidth(), target.getBbHeight() * 0.6f), 0.7f, 2.4f);
        float distanceScale = Mth.clamp((float) dist * 0.045f, 0.34f, 1.85f);
        float size = entitySizeFactor * (0.42f + distanceScale * 0.38f) * (1.0f + pulse * 0.28f);
        float half = size * 0.5f;

        updateProjectedAnchor(projectionMatrix, matrices, camera, renderPos, camPos, target, targetCenter, half, dist);

        matrices.pushPose();
        matrices.translate(renderPos.x - camPos.x, renderPos.y - camPos.y, renderPos.z - camPos.z);
        matrices.mulPose(camera.rotation());

        Matrix4f posMat = matrices.last().pose();
        Matrix3f normMat = matrices.last().normal();

        float arm = size * (pinned ? 0.34f : 0.26f);
        float thickness = size * (pinned ? 0.085f : 0.06f);

        VertexConsumer quads = consumers.getBuffer(RenderType.debugQuads());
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
        VertexConsumer lines = consumers.getBuffer(RenderType.lines());
        drawCornerBracketLines(posMat, normMat, lines, half * 1.04f, arm * 0.95f, r, g, b, alpha);
        if (pinned && powered) {
            float diamond = size * 0.28f;
            drawLineSegment(posMat, normMat, lines, 0.0f, diamond, diamond, 0.0f, 1.0f, 0.9f, 0.72f, 0.95f);
            drawLineSegment(posMat, normMat, lines, diamond, 0.0f, 0.0f, -diamond, 1.0f, 0.9f, 0.72f, 0.95f);
            drawLineSegment(posMat, normMat, lines, 0.0f, -diamond, -diamond, 0.0f, 1.0f, 0.9f, 0.72f, 0.95f);
            drawLineSegment(posMat, normMat, lines, -diamond, 0.0f, 0.0f, diamond, 1.0f, 0.9f, 0.72f, 0.95f);
        }

        matrices.popPose();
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
        quads.vertex(mat, 0.0f, radius, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, -radius, 0.0f, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, 0.0f, -radius, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, radius, 0.0f, 0.0f).color(r, g, b, a).endVertex();

        quads.vertex(mat, radius, 0.0f, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, 0.0f, -radius, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, -radius, 0.0f, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, 0.0f, radius, 0.0f).color(r, g, b, a).endVertex();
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
        quads.vertex(mat, minX, maxY, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, minX, minY, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, maxX, minY, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, maxX, maxY, 0.0f).color(r, g, b, a).endVertex();

        quads.vertex(mat, maxX, maxY, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, maxX, minY, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, minX, minY, 0.0f).color(r, g, b, a).endVertex();
        quads.vertex(mat, minX, maxY, 0.0f).color(r, g, b, a).endVertex();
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
        float len = Mth.sqrt(dx * dx + dy * dy);
        float nx = len > 1.0E-5f ? dx / len : 1.0f;
        float ny = len > 1.0E-5f ? dy / len : 0.0f;
        lines.vertex(posMat, x1, y1, 0.0f).color(r, g, b, a).normal(normMat, nx, ny, 0.0f).endVertex();
        lines.vertex(posMat, x2, y2, 0.0f).color(r, g, b, a).normal(normMat, nx, ny, 0.0f).endVertex();
    }

    private static void updateProjectedAnchor(
            Matrix4f projection,
            PoseStack matrices,
            Camera camera,
            Vec3 renderPos,
            Vec3 camPos,
            LivingEntity target,
            Vec3 targetCenter,
            float reticleHalf,
            double fallbackDist
    ) {
        if (projection == null) {
            ClientProjectileTrackingHandler.clearReticleScreenAnchor();
            return;
        }
        Minecraft client = Minecraft.getInstance();
        int scaledW = client.getWindow().getGuiScaledWidth();
        int scaledH = client.getWindow().getGuiScaledHeight();

        Matrix4f viewMat = matrices.last().pose();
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

        Vector3f camRight = new Vector3f(1.0f, 0.0f, 0.0f).rotate(camera.rotation());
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
                ? Mth.clamp((float) Mth.length(edgePt.screenX() - centerPt.screenX(), edgePt.screenY() - centerPt.screenY()), 7.0f, 28.0f)
                : 11.0f;
        double distMeters = client.player != null ? client.player.getEyePosition().distanceTo(targetCenter) : fallbackDist;
        ClientProjectileTrackingHandler.setReticleScreenAnchor(
                new ReticleScreenAnchor(target.getId(), centerPt.screenX(), centerPt.screenY(), radiusPx, distMeters)
        );
    }
}
