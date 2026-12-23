package com.neurolink.logic;

import java.util.List;

/**
 * Pure simulation rules for the Consciousness Stealth Chip:
 * silent path sampling & compaction for 450ms reverse camera playback,
 * virtual danger evaluation, overload progression, and hostile outline fade.
 */
public final class ConsciousnessStealthRules {
    public static final long PLAYBACK_DURATION_MS = 450L;
    public static final long ENEMY_OUTLINE_DURATION_MS = 7_000L;
    public static final int MAX_TRAIL_POINTS = 640;
    public static final double MIN_SAMPLE_DIST_SQ = 0.04; // 0.2 blocks
    public static final float MIN_SAMPLE_ANGLE_DELTA = 3.0f;
    public static final double MAX_STEP_TELEPORT_DIST_SQ = 64.0; // > 8 blocks in one tick = server teleport

    public static final double FATAL_FALL_BLOCKS = 12.0;
    public static final double VOID_MARGIN_BELOW_BOTTOM = 2.0;

    public static final int DEFAULT_MAX_DURATION_TICKS = 600; // 30s
    public static final double TARGET_FULL_DURATION_OVERLOAD = 80.0;
    public static final double BASE_OVERLOAD_PER_SECOND = TARGET_FULL_DURATION_OVERLOAD / (DEFAULT_MAX_DURATION_TICKS / 20.0);
    public static final double MAX_OVER_RANGE_BONUS_PER_SECOND = 60.0;
    public static final double BASE_OVER_RANGE_BONUS_PER_SECOND = 20.0;

    public static final double HOSTILE_MARK_DISTANCE = 2.5;
    public static final double HOSTILE_LETHAL_DISTANCE = 1.5;
    public static final double WARDEN_MARK_DISTANCE = 5.0;
    public static final double WARDEN_LETHAL_DISTANCE = 3.0;
    public static final double HAZARD_DEDUP_DIST_SQ = 4.0; // 2.0 blocks

    public static final double SELF_BODY_HIDE_DIST = 0.9;
    public static final double SELF_BODY_HIDE_DIST_SQ = SELF_BODY_HIDE_DIST * SELF_BODY_HIDE_DIST;

    public enum HazardKind {
        LAVA,
        FALL,
        HOSTILE,
        WARDEN_SCULK,
        VOID
    }

    public record TrailPoint(double x, double y, double z, float yaw, float pitch) {
    }

    public record HazardMarker(double x, double y, double z, HazardKind kind) {
    }

    public record PlaybackSample(double x, double y, double z, float yaw, float pitch, float progress) {
    }

    public record HazardCheckResult(HazardKind markKind, boolean lethal) {
        public static final HazardCheckResult NONE = new HazardCheckResult(null, false);

        public boolean hasHazard() {
            return markKind != null;
        }
    }

    private ConsciousnessStealthRules() {
    }

    public static boolean isTeleportJump(TrailPoint last, TrailPoint candidate) {
        if (last == null || candidate == null) {
            return false;
        }
        double dx = candidate.x() - last.x();
        double dy = candidate.y() - last.y();
        double dz = candidate.z() - last.z();
        return dx * dx + dy * dy + dz * dz > MAX_STEP_TELEPORT_DIST_SQ;
    }

    public static boolean shouldRecordPoint(TrailPoint last, TrailPoint candidate) {
        if (candidate == null) {
            return false;
        }
        if (last == null) {
            return true;
        }
        double dx = candidate.x() - last.x();
        double dy = candidate.y() - last.y();
        double dz = candidate.z() - last.z();
        if (dx * dx + dy * dy + dz * dz >= MIN_SAMPLE_DIST_SQ) {
            return true;
        }
        float yawDelta = Math.abs(wrapDegrees(candidate.yaw() - last.yaw()));
        float pitchDelta = Math.abs(candidate.pitch() - last.pitch());
        return yawDelta >= MIN_SAMPLE_ANGLE_DELTA || pitchDelta >= MIN_SAMPLE_ANGLE_DELTA;
    }

    /**
     * Appends candidate when movement/look exceeds threshold, preserving index 0 (body origin)
     * and compacting older intermediate frames whenever the list exceeds {@code maxPoints}.
     */
    public static boolean recordPoint(List<TrailPoint> trail, TrailPoint candidate, int maxPoints) {
        if (trail == null || candidate == null || maxPoints < 2) {
            return false;
        }
        TrailPoint last = trail.isEmpty() ? null : trail.get(trail.size() - 1);
        if (!shouldRecordPoint(last, candidate)) {
            return false;
        }
        trail.add(candidate);
        while (trail.size() > maxPoints && trail.size() > 2) {
            trail.remove(1);
        }
        return true;
    }

    public static boolean shouldAddHazardMarker(List<HazardMarker> existing, HazardMarker candidate) {
        if (existing == null || candidate == null || candidate.kind() == null) {
            return false;
        }
        for (HazardMarker prev : existing) {
            if (prev.kind() != candidate.kind()) {
                continue;
            }
            double dx = prev.x() - candidate.x();
            double dy = prev.y() - candidate.y();
            double dz = prev.z() - candidate.z();
            if (dx * dx + dy * dy + dz * dz < HAZARD_DEDUP_DIST_SQ) {
                return false;
            }
        }
        return true;
    }

    /**
     * Samples reverse playback along {@code trail}: progress 0.0 is the furthest/final scout point,
     * and progress 1.0 returns cleanly to index 0 (the body origin).
     */
    public static PlaybackSample samplePlayback(List<TrailPoint> trail, long elapsedMs, long totalDurationMs) {
        if (trail == null || trail.isEmpty()) {
            return new PlaybackSample(0.0, 0.0, 0.0, 0.0f, 0.0f, 1.0f);
        }
        float rawProgress = totalDurationMs <= 0L
                ? 1.0f
                : clamp01((float) elapsedMs / (float) totalDurationMs);
        if (trail.size() == 1 || rawProgress >= 1.0f) {
            TrailPoint origin = trail.get(0);
            return new PlaybackSample(origin.x(), origin.y(), origin.z(), origin.yaw(), origin.pitch(), rawProgress);
        }
        if (rawProgress <= 0.0f) {
            TrailPoint end = trail.get(trail.size() - 1);
            return new PlaybackSample(end.x(), end.y(), end.z(), end.yaw(), end.pitch(), 0.0f);
        }

        float eased = easeInOutCubic(rawProgress);
        float maxIndex = trail.size() - 1;
        float pos = maxIndex * (1.0f - eased);
        int lowIdx = (int) Math.floor(pos);
        int highIdx = Math.min(trail.size() - 1, lowIdx + 1);
        float frac = pos - lowIdx;

        TrailPoint a = trail.get(lowIdx);
        TrailPoint b = trail.get(highIdx);
        return new PlaybackSample(
                lerp(a.x(), b.x(), frac),
                lerp(a.y(), b.y(), frac),
                lerp(a.z(), b.z(), frac),
                lerpAngleDegrees(a.yaw(), b.yaw(), frac),
                lerp(a.pitch(), b.pitch(), frac),
                rawProgress
        );
    }

    public static HazardKind evaluateEnvironmentHazard(
            boolean inLava,
            double playerY,
            int worldBottomY,
            double fallDistance,
            boolean landed
    ) {
        if (inLava) {
            return HazardKind.LAVA;
        }
        if (playerY < worldBottomY - VOID_MARGIN_BELOW_BOTTOM) {
            return HazardKind.VOID;
        }
        if (landed && fallDistance >= FATAL_FALL_BLOCKS) {
            return HazardKind.FALL;
        }
        return null;
    }

    public static HazardCheckResult evaluateMobProximity(boolean isWarden, double distance) {
        if (!Double.isFinite(distance) || distance < 0.0) {
            return HazardCheckResult.NONE;
        }
        if (isWarden) {
            if (distance <= WARDEN_MARK_DISTANCE) {
                return new HazardCheckResult(HazardKind.WARDEN_SCULK, false);
            }
            return HazardCheckResult.NONE;
        }
        if (distance <= HOSTILE_MARK_DISTANCE) {
            return new HazardCheckResult(HazardKind.HOSTILE, false);
        }
        return HazardCheckResult.NONE;
    }

    /**
     * Advances stealth overload with a baseline rate scaled to {@code maxDurationTicks}
     * (so a full normal run reaches ~80% regardless of configured duration),
     * accelerating sharply when exceeding {@code maxRange}.
     */
    public static double stepStealthOverload(double currentOverload, double distance, double maxRange, double deltaSeconds) {
        return stepStealthOverload(currentOverload, distance, maxRange, DEFAULT_MAX_DURATION_TICKS, deltaSeconds);
    }

    public static double stepStealthOverload(
            double currentOverload,
            double distance,
            double maxRange,
            int maxDurationTicks,
            double deltaSeconds
    ) {
        if (deltaSeconds <= 0.0) {
            return OverloadCalculator.clampOverload(currentOverload);
        }
        int safeDurationTicks = maxDurationTicks > 0 ? maxDurationTicks : DEFAULT_MAX_DURATION_TICKS;
        double durationSeconds = safeDurationTicks / 20.0;
        double rate = TARGET_FULL_DURATION_OVERLOAD / durationSeconds;
        double safeRange = Double.isFinite(maxRange) && maxRange > 0.0 ? maxRange : 64.0;
        if (Double.isFinite(distance) && distance > safeRange) {
            double excessRatio = (distance - safeRange) / safeRange;
            double overRangeRate = Math.min(
                    MAX_OVER_RANGE_BONUS_PER_SECOND,
                    BASE_OVER_RANGE_BONUS_PER_SECOND + excessRatio * MAX_OVER_RANGE_BONUS_PER_SECOND
            );
            rate += overRangeRate;
        }
        return OverloadCalculator.clampOverload(currentOverload + rate * deltaSeconds);
    }

    public static double computeSignalRatio(double distance, double maxRange) {
        double safeRange = Double.isFinite(maxRange) && maxRange > 0.0 ? maxRange : 64.0;
        if (!Double.isFinite(distance) || distance <= 0.0) {
            return 0.0;
        }
        return distance / safeRange;
    }

    public static float computeOutlineFade(long remainingMs, long totalDurationMs) {
        if (remainingMs <= 0L || totalDurationMs <= 0L) {
            return 0.0f;
        }
        if (remainingMs >= totalDurationMs) {
            return 1.0f;
        }
        return clamp01((float) remainingMs / (float) totalDurationMs);
    }

    public static float computePlaybackFovOffset(float progress) {
        float t = clamp01(progress);
        return -14.0f * (float) Math.sin(t * Math.PI);
    }

    /**
     * Breathing opacity for the self-only third-person consciousness hologram (~0.42..0.58).
     */
    public static float computeHologramAlpha(long timeMs) {
        float wave = (float) Math.sin(timeMs * 0.0055);
        float flicker = (float) Math.sin(timeMs * 0.031) * 0.02f;
        return Math.max(0.36f, Math.min(0.64f, 0.50f + 0.08f * wave + flicker));
    }

    /**
     * Smooth blend factor [0, 1] between neural cyan (#5CE1E6) and violet (#B388FF) for hologram tinting.
     */
    public static float computeHologramColorMix(long timeMs) {
        return 0.5f + 0.5f * (float) Math.sin(timeMs * 0.0028);
    }

    public static boolean shouldHideOwnBody(double minDistSq) {
        return Double.isFinite(minDistSq) && minDistSq < SELF_BODY_HIDE_DIST_SQ;
    }

    public static float lerpAngleDegrees(float start, float end, float t) {
        return wrapDegrees(start + wrapDegrees(end - start) * t);
    }

    public static float wrapDegrees(float value) {
        float wrapped = value % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        }
        if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }

    private static float easeInOutCubic(float t) {
        return t < 0.5f
                ? 4.0f * t * t * t
                : 1.0f - (float) Math.pow(-2.0f * t + 2.0f, 3.0) / 2.0f;
    }

    private static double lerp(double a, double b, float t) {
        return a + (b - a) * t;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || value <= 0.0f) {
            return 0.0f;
        }
        return Math.min(1.0f, value);
    }
}
