package com.neurolink.logic;

import java.util.List;

/**
 * Pure simulation rules for the Consciousness Stealth Chip:
 * trail sampling & compaction, 450ms reverse playback interpolation,
 * tiered virtual danger evaluation, overload progression, and echo opacity fade.
 */
public final class ConsciousnessStealthRules {
    public static final long PLAYBACK_DURATION_MS = 450L;
    public static final long ENEMY_OUTLINE_DURATION_MS = 7_000L;
    public static final int MAX_TRAIL_POINTS = 640;
    public static final double MIN_SAMPLE_DIST_SQ = 0.04; // 0.2 blocks
    public static final float MIN_SAMPLE_ANGLE_DELTA = 3.0f;
    public static final double MAX_STEP_TELEPORT_DIST_SQ = 64.0; // > 8 blocks in one tick = server teleport

    public static final double GHOST_SPACING_BLOCKS = 2.5;
    public static final double GHOST_SPACING_DIST_SQ = GHOST_SPACING_BLOCKS * GHOST_SPACING_BLOCKS;
    public static final int MAX_GHOST_SNAPSHOTS = 14;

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

    public enum HazardKind {
        LAVA,
        FALL,
        HOSTILE,
        WARDEN_SCULK,
        VOID
    }

    public record TrailPoint(double x, double y, double z, float yaw, float pitch) {
    }

    public record Point3D(double x, double y, double z) {
    }

    public record GhostSnapshot(
            double x,
            double y,
            double z,
            float bodyYaw,
            float headYaw,
            float pitch,
            boolean sneaking,
            float limbPos,
            float limbSpeed,
            float leaningPitch
    ) {
        public GhostSnapshot(
                double x,
                double y,
                double z,
                float bodyYaw,
                float headYaw,
                float pitch,
                boolean sneaking
        ) {
            this(x, y, z, bodyYaw, headYaw, pitch, sneaking, 0.0f, 0.0f, 0.0f);
        }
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
            // Preserve index 0 (origin) and the latest frame; drop oldest even-index interior frame for even spacing
            trail.remove(1);
        }
        return true;
    }

    /**
     * Records a standing hologram ghost snapshot when moved at least {@link #GHOST_SPACING_BLOCKS}
     * from {@code anchorPos} (last ghost or origin), capping the list at {@code maxGhosts}.
     */
    public static boolean shouldRecordGhost(
            double anchorX,
            double anchorY,
            double anchorZ,
            GhostSnapshot candidate
    ) {
        if (candidate == null) {
            return false;
        }
        double dx = candidate.x() - anchorX;
        double dy = candidate.y() - anchorY;
        double dz = candidate.z() - anchorZ;
        return dx * dx + dy * dy + dz * dz >= GHOST_SPACING_DIST_SQ;
    }

    public static void appendGhostSnapshot(List<GhostSnapshot> ghosts, GhostSnapshot candidate) {
        if (ghosts == null || candidate == null) {
            return;
        }
        ghosts.add(candidate);
    }

    public static void appendGhostSnapshot(List<GhostSnapshot> ghosts, GhostSnapshot candidate, int maxGhosts) {
        if (ghosts == null || candidate == null) {
            return;
        }
        ghosts.add(candidate);
        if (maxGhosts > 0) {
            while (ghosts.size() > maxGhosts) {
                ghosts.remove(0);
            }
        }
    }

    /**
     * Ramps ghost afterimage opacity brighter from origin (0.20) toward the final scout point (0.44),
     * scaled by the overall post-stealth {@code echoAlpha}.
     */
    public static float computeGhostAlpha(int index, int count, float echoAlpha) {
        if (count <= 0 || echoAlpha <= 0.0f) {
            return 0.0f;
        }
        float ratio = count == 1 ? 1.0f : clamp01((float) index / (float) (count - 1));
        float base = 0.20f + 0.24f * ratio;
        return clamp01(base * echoAlpha);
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

        // Reverse eased-out slightly feels snappy on exit yet lands gently on the body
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

    /**
     * Holds full visibility for the first 60% of the echo lifetime, then fades smoothly to 0.
     */
    public static float computeEchoAlpha(long remainingMs, long totalDurationMs) {
        if (remainingMs <= 0L || totalDurationMs <= 0L) {
            return 0.0f;
        }
        if (remainingMs >= totalDurationMs) {
            return 1.0f;
        }
        float lifeRatio = clamp01((float) remainingMs / (float) totalDurationMs);
        if (lifeRatio >= 0.4f) {
            return 1.0f;
        }
        float fade = lifeRatio / 0.4f;
        return fade * fade;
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
     * Produces a light Catmull-Rom smoothed 3D polyline preserving exact origin and end points.
     */
    public static List<Point3D> smoothTrailPoints(List<TrailPoint> raw, double yOffset, int subdivisions) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        int n = raw.size();
        if (n == 1) {
            TrailPoint p = raw.get(0);
            return List.of(new Point3D(p.x(), p.y() + yOffset, p.z()));
        }
        if (n == 2 || subdivisions <= 1) {
            java.util.ArrayList<Point3D> direct = new java.util.ArrayList<>(n);
            for (TrailPoint p : raw) {
                direct.add(new Point3D(p.x(), p.y() + yOffset, p.z()));
            }
            return direct;
        }
        int steps = Math.min(6, Math.max(2, subdivisions));
        java.util.ArrayList<Point3D> out = new java.util.ArrayList<>((n - 1) * steps + 1);
        for (int i = 0; i < n - 1; i++) {
            TrailPoint p0 = raw.get(Math.max(0, i - 1));
            TrailPoint p1 = raw.get(i);
            TrailPoint p2 = raw.get(i + 1);
            TrailPoint p3 = raw.get(Math.min(n - 1, i + 2));

            for (int s = 0; s < steps; s++) {
                double t = (double) s / (double) steps;
                Point3D sample = catmullRom(p0, p1, p2, p3, t, yOffset);
                if (out.isEmpty() || distSq(out.get(out.size() - 1), sample) >= 1.0E-6) {
                    out.add(sample);
                }
            }
        }
        TrailPoint last = raw.get(n - 1);
        Point3D endPt = new Point3D(last.x(), last.y() + yOffset, last.z());
        if (out.isEmpty() || distSq(out.get(out.size() - 1), endPt) >= 1.0E-8) {
            out.add(endPt);
        } else {
            out.set(out.size() - 1, endPt);
        }
        return out;
    }

    /**
     * Computes a camera-facing mitered ribbon half-width side vector at vertex {@code curr},
     * clamping miter elongation to {@code <= 2.2 * halfWidth} so sharp hairpins never spike.
     */
    public static Point3D computeMiterSideVector(
            Point3D prev,
            Point3D curr,
            Point3D next,
            double camX,
            double camY,
            double camZ,
            double halfWidth
    ) {
        if (curr == null || !Double.isFinite(halfWidth) || halfWidth <= 0.0) {
            return new Point3D(0.0, 0.0, 0.0);
        }
        Point3D tIn = prev != null ? normalizeOrZero(curr.x() - prev.x(), curr.y() - prev.y(), curr.z() - prev.z()) : null;
        Point3D tOut = next != null ? normalizeOrZero(next.x() - curr.x(), next.y() - curr.y(), next.z() - curr.z()) : null;
        if (tIn != null && lengthSq(tIn) < 1.0E-10) {
            tIn = null;
        }
        if (tOut != null && lengthSq(tOut) < 1.0E-10) {
            tOut = null;
        }
        Point3D primary = tIn != null ? tIn : tOut;
        if (primary == null) {
            return new Point3D(halfWidth, 0.0, 0.0);
        }

        double vx = camX - curr.x();
        double vy = camY - curr.y();
        double vz = camZ - curr.z();
        Point3D toCam = normalizeOrZero(vx, vy, vz);
        if (lengthSq(toCam) < 1.0E-10) {
            toCam = new Point3D(0.0, 1.0, 0.0);
        }

        Point3D sideIn = normalizeOrZero(cross(primary, toCam));
        if (lengthSq(sideIn) < 1.0E-10) {
            sideIn = normalizeOrZero(cross(primary, new Point3D(0.0, 1.0, 0.0)));
        }
        if (lengthSq(sideIn) < 1.0E-10) {
            return new Point3D(halfWidth, 0.0, 0.0);
        }

        if (tIn == null || tOut == null) {
            return scale(sideIn, halfWidth);
        }
        Point3D avgDir = normalizeOrZero(tIn.x() + tOut.x(), tIn.y() + tOut.y(), tIn.z() + tOut.z());
        if (lengthSq(avgDir) < 1.0E-10) {
            return scale(sideIn, halfWidth);
        }
        Point3D miterDir = normalizeOrZero(cross(avgDir, toCam));
        if (lengthSq(miterDir) < 1.0E-10) {
            return scale(sideIn, halfWidth);
        }
        double denom = Math.abs(dot(sideIn, miterDir));
        double miterScale = 1.0 / Math.max(0.4545, denom); // <= 2.2x halfWidth clamp
        return scale(miterDir, halfWidth * Math.min(2.2, miterScale));
    }

    private static Point3D catmullRom(TrailPoint p0, TrailPoint p1, TrailPoint p2, TrailPoint p3, double t, double yOffset) {
        double t2 = t * t;
        double t3 = t2 * t;
        double x = 0.5 * ((2.0 * p1.x())
                + (-p0.x() + p2.x()) * t
                + (2.0 * p0.x() - 5.0 * p1.x() + 4.0 * p2.x() - p3.x()) * t2
                + (-p0.x() + 3.0 * p1.x() - 3.0 * p2.x() + p3.x()) * t3);
        double y = 0.5 * ((2.0 * p1.y())
                + (-p0.y() + p2.y()) * t
                + (2.0 * p0.y() - 5.0 * p1.y() + 4.0 * p2.y() - p3.y()) * t2
                + (-p0.y() + 3.0 * p1.y() - 3.0 * p2.y() + p3.y()) * t3) + yOffset;
        double z = 0.5 * ((2.0 * p1.z())
                + (-p0.z() + p2.z()) * t
                + (2.0 * p0.z() - 5.0 * p1.z() + 4.0 * p2.z() - p3.z()) * t2
                + (-p0.z() + 3.0 * p1.z() - 3.0 * p2.z() + p3.z()) * t3);
        return new Point3D(x, y, z);
    }

    private static Point3D cross(Point3D a, Point3D b) {
        return new Point3D(
                a.y() * b.z() - a.z() * b.y(),
                a.z() * b.x() - a.x() * b.z(),
                a.x() * b.y() - a.y() * b.x()
        );
    }

    private static double dot(Point3D a, Point3D b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    private static double lengthSq(Point3D v) {
        return v.x() * v.x() + v.y() * v.y() + v.z() * v.z();
    }

    private static double distSq(Point3D a, Point3D b) {
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }

    private static Point3D scale(Point3D v, double s) {
        return new Point3D(v.x() * s, v.y() * s, v.z() * s);
    }

    private static Point3D normalizeOrZero(Point3D v) {
        return normalizeOrZero(v.x(), v.y(), v.z());
    }

    private static Point3D normalizeOrZero(double x, double y, double z) {
        double lenSq = x * x + y * y + z * z;
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-12) {
            return new Point3D(0.0, 0.0, 0.0);
        }
        double inv = 1.0 / Math.sqrt(lenSq);
        return new Point3D(x * inv, y * inv, z * inv);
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
