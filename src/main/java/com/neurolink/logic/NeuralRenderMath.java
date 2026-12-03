package com.neurolink.logic;

import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Pure rendering math for 3D neural interface headgear scaling, tendril sway, pulse alpha,
 * and telekinetic floating tool trajectory, banking, idle hover, and classic working swing.
 */
public final class NeuralRenderMath {
    public static final float HELMET_EXPANSION_SCALE = 1.14f;
    public static final float HEAD_CENTER_Y_BLOCKS = -4.0f / 16.0f;
    public static final int MIN_TOOL_BLOCK_LIGHT = 11;

    public static final double MAX_TOOL_TRANSIT_SPEED = 1.25;
    public static final double TOOL_TRANSIT_LERP = 0.34;
    public static final double MAX_TOOL_ARC_LIFT = 1.35;
    public static final float MAX_TOOL_YAW_STEP_DEG = 28.0f;

    private NeuralRenderMath() {
    }

    public static int applyMinimumBlockLight(int currentBlockLight, int minBlockLight) {
        int clampedCurrent = Math.max(0, Math.min(15, currentBlockLight));
        int clampedMin = Math.max(0, Math.min(15, minBlockLight));
        return Math.max(clampedCurrent, clampedMin);
    }

    public static float resolveHeadScale(boolean hasHeadEquipment) {
        return hasHeadEquipment ? HELMET_EXPANSION_SCALE : 1.0f;
    }

    public static float computeProjectionPulseAlpha(float animationProgress) {
        float raw = 0.72f + 0.28f * (float) Math.sin(animationProgress * 0.18f);
        return Math.max(0.0f, Math.min(1.0f, raw));
    }

    public static TendrilPose computeTendrilPose(float animationProgress, boolean powered, boolean projectingBody) {
        if (!powered) {
            return TendrilPose.ZERO;
        }
        float speed = projectingBody ? 0.22f : 0.13f;
        float pitchAmp = projectingBody ? 0.11f : 0.06f;
        float rollAmp = projectingBody ? 0.09f : 0.05f;
        float phase = animationProgress * speed;
        float leftPitch = (float) Math.sin(phase) * pitchAmp;
        float leftRoll = (float) Math.cos(phase * 0.85f) * rollAmp;
        float rightPitch = (float) Math.sin(phase + 0.35f) * pitchAmp;
        float rightRoll = -leftRoll;
        return new TendrilPose(leftPitch, leftRoll, rightPitch, rightRoll);
    }

    public record TendrilPose(float leftPitch, float leftRoll, float rightPitch, float rightRoll) {
        public static final TendrilPose ZERO = new TendrilPose(0.0f, 0.0f, 0.0f, 0.0f);
    }

    public record ToolIdleMotion(float bobY, float driftX, float pitchDeg, float rollDeg) {
    }

    /**
     * Computes a speed-capped eased transit step toward {@code desiredPos} with a subtle reactive
     * parabolic upward arc over long distances that naturally decays to zero near arrival.
     */
    public static Vec3d computeSmoothTransitStep(
            Vec3d currentPos,
            Vec3d desiredPos,
            double maxSpeed,
            double lerpFactor,
            double maxArcLift
    ) {
        if (currentPos == null || desiredPos == null) {
            return desiredPos != null ? desiredPos : Vec3d.ZERO;
        }
        Vec3d diff = desiredPos.subtract(currentPos);
        double dist = diff.length();
        if (dist < 1.0E-4) {
            return desiredPos;
        }
        double safeMaxSpeed = Math.max(0.05, maxSpeed);
        double desiredStep = Math.max(0.08, dist * Math.max(0.05, lerpFactor));
        double stepDist = Math.min(dist, Math.min(safeMaxSpeed, desiredStep));
        Vec3d step = diff.multiply(stepDist / dist);

        double arcWeight = MathHelper.clamp((dist - 1.6) / 12.0, 0.0, 1.0);
        double speedFactor = stepDist / safeMaxSpeed;
        double arcLift = maxArcLift * 0.14 * arcWeight * speedFactor;
        return currentPos.add(step.x, step.y + arcLift, step.z);
    }

    /**
     * Advances {@code currentYaw} toward {@code targetYaw} along the shortest angular arc,
     * capped at {@code maxStepDeg} degrees per tick.
     */
    public static float stepYawSmoothly(float currentYaw, float targetYaw, float maxStepDeg) {
        if (!Float.isFinite(currentYaw) || !Float.isFinite(targetYaw)) {
            return Float.isFinite(targetYaw) ? targetYaw : 0.0f;
        }
        float maxStep = Math.max(0.0f, maxStepDeg);
        float delta = MathHelper.wrapDegrees(targetYaw - currentYaw);
        float clamped = MathHelper.clamp(delta, -maxStep, maxStep);
        return MathHelper.wrapDegrees(currentYaw + clamped);
    }

    /**
     * Dual-frequency figure-8 Lissajous hover motion used while the floating tool rests at standby.
     */
    public static ToolIdleMotion computeToolIdleMotion(float timeTicks) {
        float bobY = MathHelper.sin(timeTicks * 0.14f) * 0.075f + MathHelper.sin(timeTicks * 0.065f) * 0.025f;
        float driftX = MathHelper.cos(timeTicks * 0.095f) * 0.045f;
        float pitchDeg = MathHelper.sin(timeTicks * 0.11f) * 3.5f;
        float rollDeg = -14.0f + MathHelper.cos(timeTicks * 0.13f) * 5.0f;
        return new ToolIdleMotion(bobY, driftX, pitchDeg, rollDeg);
    }

    /**
     * Computes forward pitch tilt (degrees) proportional to flight speed.
     */
    public static float computeToolFlightPitchDeg(float speedBlocksPerTick) {
        if (!Float.isFinite(speedBlocksPerTick) || speedBlocksPerTick <= 0.0f) {
            return 0.0f;
        }
        float ratio = MathHelper.clamp(speedBlocksPerTick / (float) MAX_TOOL_TRANSIT_SPEED, 0.0f, 1.0f);
        return -28.0f * ratio;
    }

    /**
     * Computes turn-banking roll angle (degrees) proportional to angular yaw velocity and speed.
     */
    public static float computeToolBankRollDeg(float yawDeltaDegPerTick, float speedBlocksPerTick) {
        if (!Float.isFinite(yawDeltaDegPerTick) || !Float.isFinite(speedBlocksPerTick)) {
            return 0.0f;
        }
        float speedWeight = 0.25f + 0.75f * MathHelper.clamp(
                speedBlocksPerTick / (float) MAX_TOOL_TRANSIT_SPEED, 0.0f, 1.0f
        );
        float turnNorm = MathHelper.clamp(yawDeltaDegPerTick / MAX_TOOL_YAW_STEP_DEG, -1.0f, 1.0f);
        return 24.0f * turnNorm * speedWeight;
    }

    /**
     * Classic gentle vertical hover bobbing used while the floating tool is actively working.
     */
    public static float computeClassicWorkBobY(float timeTicks) {
        if (!Float.isFinite(timeTicks)) {
            return 0.0f;
        }
        return MathHelper.sin(timeTicks * 0.14f) * 0.08f;
    }

    /**
     * Classic symmetric sinusoidal chopping swing (degrees) around the horizontal axis while working.
     */
    public static float computeClassicWorkSwingDeg(float timeTicks) {
        if (!Float.isFinite(timeTicks)) {
            return 0.0f;
        }
        return MathHelper.sin(timeTicks * 0.85f) * 40.0f;
    }

    public static float approachValue(float current, float target, float factor) {
        float clamped = MathHelper.clamp(factor, 0.0f, 1.0f);
        return current + (target - current) * clamped;
    }

    /**
     * Hover vertical offset, slow orbit yaw, and emissive pulse alpha for a Neural Interface docked
     * atop the Neural Charger pedestal.
     */
    public static DockedHeadsetPose computeDockedHeadsetPose(float timeTicks, boolean charging) {
        if (!Float.isFinite(timeTicks)) {
            return new DockedHeadsetPose(0.0f, 0.0f, charging ? 0.72f : 1.0f);
        }
        float bobY = charging
                ? MathHelper.sin(timeTicks * 0.14f) * 0.022f
                : MathHelper.sin(timeTicks * 0.07f) * 0.010f;
        float spinRateDegPerTick = charging ? 1.8f : 0.7f;
        float yawDeg = (timeTicks * spinRateDegPerTick) % 360.0f;
        if (yawDeg < 0.0f) {
            yawDeg += 360.0f;
        }
        float emissiveAlpha = charging ? computeProjectionPulseAlpha(timeTicks) : 1.0f;
        return new DockedHeadsetPose(bobY, yawDeg, emissiveAlpha);
    }

    /**
     * Rotates a 0..16 block-pixel axis-aligned cuboid [minX, minY, minZ, maxX, maxY, maxZ]
     * authored for horizontal {@code Direction.NORTH} (-Z front) onto the target horizontal facing.
     */
    public static double[] rotateBlockBoxFromNorth(Direction dir, double[] box) {
        if (box == null || box.length < 6) {
            throw new IllegalArgumentException("Box array must have 6 coordinates");
        }
        return switch (dir) {
            case EAST -> new double[]{16.0 - box[5], box[1], box[0], 16.0 - box[2], box[4], box[3]};
            case SOUTH -> new double[]{16.0 - box[3], box[1], 16.0 - box[5], 16.0 - box[0], box[4], 16.0 - box[2]};
            case WEST -> new double[]{box[2], box[1], 16.0 - box[3], box[5], box[4], 16.0 - box[0]};
            default -> new double[]{box[0], box[1], box[2], box[3], box[4], box[5]};
        };
    }

    public record DockedHeadsetPose(float bobY, float yawDeg, float emissiveAlpha) {
    }
}
