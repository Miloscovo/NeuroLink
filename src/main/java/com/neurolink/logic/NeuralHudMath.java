package com.neurolink.logic;

import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Pure, testable calculation helpers for the NeuroLink tactical AR HUD:
 * boot easing, relative body bearing, segmented gauges, signal tiering, and crosshair routing.
 */
public final class NeuralHudMath {
    public static final long BOOT_ANIMATION_DURATION_MS = 400L;
    public static final long CROSSHAIR_LOCK_DURATION_MS = 250L;
    public static final long CROSSHAIR_RELEASE_DURATION_MS = 150L;
    public static final long CROSSHAIR_SWITCH_PULSE_MS = 120L;
    public static final long CROSSHAIR_ACTION_PULSE_MS = 180L;
    public static final long VITAL_DAMAGE_FLASH_MS = 220L;
    public static final float VISOR_CORNER_BASE_SPAN = 83.0f;
    public static final float VISOR_CORNER_BASE_HEIGHT = 34.0f;
    public static final float VANILLA_HOTBAR_CLEARANCE_HALF_WIDTH = 99.0f;
    public static final double SIGNAL_WARNING_RATIO = OverloadCalculator.OVERLOAD_WARNING_RATIO;
    public static final double SIGNAL_CRITICAL_RATIO = OverloadCalculator.OVERLOAD_DISCONNECT_RATIO;

    public record PolylineTip(boolean pastElbow, float tipX, float tipY) {
    }

    public enum SignalQuality {
        NORMAL,
        WARNING,
        CRITICAL
    }

    public enum CrosshairActionKind {
        NONE,
        TELEKINETIC_PULL,
        TELEKINETIC_RETARGET,
        TELEKINETIC_DEPLOY,
        REMOTE_INTERACT
    }

    private NeuralHudMath() {
    }

    /**
     * Cubic ease-out animation progress in [0.0, 1.0].
     */
    public static float computeBootProgress(long elapsedMs, long durationMs) {
        if (durationMs <= 0L) {
            return 1.0f;
        }
        if (elapsedMs <= 0L) {
            return 0.0f;
        }
        if (elapsedMs >= durationMs) {
            return 1.0f;
        }
        float t = elapsedMs / (float) durationMs;
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    public static float easeOutCubic(float t) {
        float clamped = MathHelper.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - clamped;
        return 1.0f - inv * inv * inv;
    }

    /**
     * Advances or retracts a normalized [0, 1] AR channel progress using separate open/close durations.
     */
    public static float stepChannelProgress(
            float current,
            boolean active,
            float deltaMs,
            long openDurationMs,
            long closeDurationMs
    ) {
        float clamped = MathHelper.clamp(current, 0.0f, 1.0f);
        if (deltaMs <= 0.0f) {
            return clamped;
        }
        if (active) {
            if (openDurationMs <= 0L) {
                return 1.0f;
            }
            return Math.min(1.0f, clamped + deltaMs / (float) openDurationMs);
        }
        if (closeDurationMs <= 0L) {
            return 0.0f;
        }
        return Math.max(0.0f, clamped - deltaMs / (float) closeDurationMs);
    }

    /**
     * Stage 1 of the crosshair lock-on choreography: brackets close over [0.00, 0.30].
     */
    public static float computeBracketRevealProgress(float openProgress) {
        return easeOutCubic(MathHelper.clamp(openProgress / 0.30f, 0.0f, 1.0f));
    }

    /**
     * Stage 2 of the crosshair lock-on choreography: leader polyline extends over [0.20, 0.65].
     */
    public static float computeLeaderRevealProgress(float openProgress) {
        return easeOutCubic(MathHelper.clamp((openProgress - 0.20f) / 0.45f, 0.0f, 1.0f));
    }

    /**
     * Stage 3 of the crosshair lock-on choreography: card unfolds from leader tip over [0.52, 1.00].
     */
    public static float computeCardRevealProgress(float openProgress) {
        return easeOutCubic(MathHelper.clamp((openProgress - 0.52f) / 0.48f, 0.0f, 1.0f));
    }

    public static float computeCardAlpha(float cardProgress) {
        return MathHelper.clamp(cardProgress * 1.4f, 0.0f, 1.0f);
    }

    /**
     * Quadratic decay pulse strength in [0.0, 1.0] for target switches and action key feedback.
     */
    public static float computePulseStrength(long elapsedMs, long durationMs) {
        if (durationMs <= 0L || elapsedMs < 0L || elapsedMs >= durationMs) {
            return 0.0f;
        }
        float remaining = 1.0f - (elapsedMs / (float) durationMs);
        return remaining * remaining;
    }

    /**
     * Evaluates the animated tip along a 2-segment leader polyline (x0,y0) -> (x1,y1) -> (x2,y2).
     */
    public static PolylineTip computeLeaderTip(
            float x0,
            float y0,
            float x1,
            float y1,
            float x2,
            float y2,
            float progress
    ) {
        float clamped = MathHelper.clamp(progress, 0.0f, 1.0f);
        float len1 = (float) Math.hypot(x1 - x0, y1 - y0);
        float len2 = (float) Math.hypot(x2 - x1, y2 - y1);
        float total = len1 + len2;
        if (total <= 1.0E-4f || clamped <= 0.0f) {
            return new PolylineTip(false, x0, y0);
        }
        float dist = total * clamped;
        if (dist <= len1) {
            float u = len1 > 1.0E-4f ? dist / len1 : 1.0f;
            return new PolylineTip(false, MathHelper.lerp(u, x0, x1), MathHelper.lerp(u, y0, y1));
        }
        float u = len2 > 1.0E-4f ? (dist - len1) / len2 : 1.0f;
        return new PolylineTip(true, MathHelper.lerp(u, x1, x2), MathHelper.lerp(u, y1, y2));
    }

    /**
     * Computes signed horizontal bearing from the possessed entity's facing yaw to the player's physical body,
     * wrapped into [-180, +180] degrees (0 = ahead, +90 = right, -90 = left, +/-180 = behind).
     */
    public static double computeRelativeBearingDegrees(Vec3d currentPos, float currentYawDeg, Vec3d targetPos) {
        if (currentPos == null || targetPos == null) {
            return 0.0;
        }
        double dx = targetPos.x - currentPos.x;
        double dz = targetPos.z - currentPos.z;
        if (dx * dx + dz * dz < 1.0E-6) {
            return 0.0;
        }
        double targetYawDeg = Math.toDegrees(Math.atan2(-dx, dz));
        return MathHelper.wrapDegrees(targetYawDeg - currentYawDeg);
    }

    /**
     * Maps relative bearing [-180, +180] into a compact [-1.0, +1.0] compass bar offset
     * clamped to [-90, +90] degrees FOV, alongside whether the body is behind the camera.
     */
    public static float computeCompassOffset(double relativeBearingDeg) {
        return MathHelper.clamp((float) (relativeBearingDeg / 90.0), -1.0f, 1.0f);
    }

    /**
     * Computes how many discrete bar segments are lit for a normalized ratio in [0, 1].
     */
    public static int computeActiveSegments(float ratio, int totalSegments) {
        if (totalSegments <= 0 || Float.isNaN(ratio) || ratio <= 0.0f) {
            return 0;
        }
        if (ratio >= 1.0f) {
            return totalSegments;
        }
        return Math.max(1, Math.min(totalSegments, Math.round(ratio * totalSegments)));
    }

    public static SignalQuality classifySignalQuality(double signalRatio) {
        if (Double.isNaN(signalRatio) || signalRatio <= SIGNAL_WARNING_RATIO) {
            return SignalQuality.NORMAL;
        }
        if (signalRatio <= SIGNAL_CRITICAL_RATIO) {
            return SignalQuality.WARNING;
        }
        return SignalQuality.CRITICAL;
    }

    /**
     * Converts normalized distance ratio into an intuitive [0, 100] signal link percentage.
     * Drops to 0% once signalRatio exceeds 1.0 (beyond interface signal coverage).
     */
    public static int computeSignalStrengthPercent(double signalRatio) {
        if (Double.isNaN(signalRatio) || signalRatio <= 0.0) {
            return 100;
        }
        if (signalRatio > SIGNAL_CRITICAL_RATIO) {
            return 0;
        }
        return MathHelper.clamp((int) Math.round((1.0 - signalRatio * 0.9) * 100.0), 10, 100);
    }

    /**
     * Maps normalized distance ratio to [0, 5] discrete signal meter bars.
     */
    public static int computeSignalBarCount(double signalRatio) {
        SignalQuality quality = classifySignalQuality(signalRatio);
        return switch (quality) {
            case CRITICAL -> 0;
            case WARNING -> signalRatio > 0.88 ? 1 : 2;
            case NORMAL -> MathHelper.clamp(5 - (int) Math.round(Math.max(0.0, signalRatio) * 3.0), 3, 5);
        };
    }

    /**
     * Selects the single highest-priority crosshair action card under the mutually-exclusive HUD rule:
     * - While a telekinetic tool is deployed, telekinetic item pull is suppressed; retargeting takes precedence over remote interaction.
     * - While no tool is deployed, item pull > remote interact > tool deploy hint (matching R vs Shift+R key routing).
     */
    public static CrosshairActionKind selectCrosshairAction(
            boolean hasActiveTool,
            boolean hasPullTarget,
            boolean hasRetargetTarget,
            boolean hasDeployTarget,
            boolean hasInteractTarget
    ) {
        if (hasActiveTool) {
            if (hasRetargetTarget) {
                return CrosshairActionKind.TELEKINETIC_RETARGET;
            }
            return hasInteractTarget ? CrosshairActionKind.REMOTE_INTERACT : CrosshairActionKind.NONE;
        }
        if (hasPullTarget) {
            return CrosshairActionKind.TELEKINETIC_PULL;
        }
        if (hasInteractTarget) {
            return CrosshairActionKind.REMOTE_INTERACT;
        }
        if (hasDeployTarget) {
            return CrosshairActionKind.TELEKINETIC_DEPLOY;
        }
        return CrosshairActionKind.NONE;
    }

    /**
     * Computes responsive corner bracket scale in [0.55, 1.0] so all four 45-degree circuit
     * brackets preserve clean clearance from the centered vanilla hotbar on narrow screens.
     */
    public static float computeVisorCornerScale(int screenWidth, int screenHeight) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            return 0.55f;
        }
        float maxSideWidth = Math.max(0.0f, screenWidth * 0.5f - VANILLA_HOTBAR_CLEARANCE_HALF_WIDTH);
        float widthScale = maxSideWidth / VISOR_CORNER_BASE_SPAN;
        float heightScale = screenHeight / 220.0f;
        return MathHelper.clamp(Math.min(widthScale, heightScale), 0.55f, 1.0f);
    }

    /**
     * Smooth breathing/alert luminous intensity multiplier for the corner circuit traces.
     */
    public static float computeVisorPulseMultiplier(long timeMs, boolean projecting, boolean alert) {
        double phase = timeMs / (alert ? 150.0 : (projecting ? 420.0 : 820.0));
        float wave = 0.5f + 0.5f * (float) Math.sin(phase);
        if (alert) {
            return 0.55f + 0.45f * wave;
        }
        if (projecting) {
            return 0.78f + 0.22f * wave;
        }
        return 0.85f + 0.15f * wave;
    }

    /**
     * Sweeping edge reveal during boot/connect animations along a normalized arm distance in [0, 1].
     */
    public static float computeCornerSweepReveal(float bootProgress, float armFraction) {
        float clampedBoot = MathHelper.clamp(bootProgress, 0.0f, 1.0f);
        if (clampedBoot >= 0.999f) {
            return 1.0f;
        }
        float frac = MathHelper.clamp(armFraction, 0.0f, 1.0f);
        float threshold = frac * 0.65f;
        return MathHelper.clamp((clampedBoot - threshold) / 0.35f, 0.0f, 1.0f);
    }
}
