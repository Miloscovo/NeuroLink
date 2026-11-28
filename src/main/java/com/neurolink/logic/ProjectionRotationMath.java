package com.neurolink.logic;

/**
 * Pure angle normalization utilities ensuring client-side projection camera interpolation
 * never crosses +-180 degree discontinuities or accepts NaN/infinite rotation values.
 */
public final class ProjectionRotationMath {
    private ProjectionRotationMath() {
    }

    /**
     * Shifts {@code prevAngle} by integer multiples of 360 degrees so that it lies within
     * [-180, 180] degrees of {@code targetAngle}, preventing linear interpolation from spinning
     * across the full circle.
     */
    public static float normalizePrevAngleNearTarget(float prevAngle, float targetAngle) {
        if (!Float.isFinite(prevAngle) || !Float.isFinite(targetAngle)) {
            return Float.isFinite(targetAngle) ? targetAngle : 0.0f;
        }
        float adjusted = prevAngle;
        while (targetAngle - adjusted < -180.0f) {
            adjusted -= 360.0f;
        }
        while (targetAngle - adjusted >= 180.0f) {
            adjusted += 360.0f;
        }
        return adjusted;
    }

    /**
     * Clamps pitch angles to the valid Minecraft [-90, 90] vertical look bounds.
     */
    public static float clampPitch(float pitch) {
        if (!Float.isFinite(pitch)) {
            return 0.0f;
        }
        return Math.max(-90.0f, Math.min(90.0f, pitch));
    }
}
