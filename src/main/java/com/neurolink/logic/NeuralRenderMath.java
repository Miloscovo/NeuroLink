package com.neurolink.logic;

/**
 * Pure rendering math for 3D neural interface headgear scaling, tendril sway, and pulse alpha.
 */
public final class NeuralRenderMath {
    public static final float HELMET_EXPANSION_SCALE = 1.14f;
    public static final float HEAD_CENTER_Y_BLOCKS = -4.0f / 16.0f;
    public static final int MIN_TOOL_BLOCK_LIGHT = 11;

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
}
