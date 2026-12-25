package com.neurolink.logic;

/**
 * Pure dirty-check, hysteresis, boundary, and heartbeat throttle rules for
 * server-to-client projection and telekinetic operation telemetry packets.
 */
public final class TelemetryThrottle {
    public static final float FLOAT_EPSILON = 0.005f;
    public static final int MIN_INTERVAL_TICKS = 2;
    public static final int PROJECTION_HEARTBEAT_TICKS = 10;

    public record ProjectionTelemetrySnapshot(
            float overload,
            int creeperChargeTicks,
            int golemCooldownTicks,
            float signalRatio
    ) {
    }

    public record OperationTelemetrySnapshot(float overload) {
    }

    private TelemetryThrottle() {
    }

    public static boolean shouldSendProjection(
            ProjectionTelemetrySnapshot lastSnapshot,
            int lastSentTick,
            ProjectionTelemetrySnapshot nextSnapshot,
            int currentTick
    ) {
        if (nextSnapshot == null) {
            return false;
        }
        if (lastSnapshot == null) {
            return true;
        }
        int elapsed = currentTick - lastSentTick;
        if (elapsed < 0) {
            return true;
        }
        if (lastSnapshot.creeperChargeTicks() != nextSnapshot.creeperChargeTicks()
                || lastSnapshot.golemCooldownTicks() != nextSnapshot.golemCooldownTicks()) {
            return true;
        }
        if (crossedOverloadBoundary(lastSnapshot.overload(), nextSnapshot.overload())
                || crossedSignalBoundary(lastSnapshot.signalRatio(), nextSnapshot.signalRatio())) {
            return true;
        }
        if (elapsed >= PROJECTION_HEARTBEAT_TICKS) {
            return true;
        }
        return elapsed >= MIN_INTERVAL_TICKS
                && (exceedsEpsilon(lastSnapshot.overload(), nextSnapshot.overload())
                        || exceedsEpsilon(lastSnapshot.signalRatio(), nextSnapshot.signalRatio()));
    }

    public static boolean shouldSendOperation(
            OperationTelemetrySnapshot lastSnapshot,
            int lastSentTick,
            OperationTelemetrySnapshot nextSnapshot,
            int currentTick
    ) {
        if (nextSnapshot == null) {
            return false;
        }
        if (lastSnapshot == null) {
            return true;
        }
        int elapsed = currentTick - lastSentTick;
        if (elapsed < 0) {
            return true;
        }
        if (crossedOverloadBoundary(lastSnapshot.overload(), nextSnapshot.overload())) {
            return true;
        }
        return elapsed >= MIN_INTERVAL_TICKS
                && exceedsEpsilon(lastSnapshot.overload(), nextSnapshot.overload());
    }

    private static boolean crossedOverloadBoundary(float prev, float next) {
        boolean prevZero = prev == 0.0f;
        boolean nextZero = next == 0.0f;
        if (prevZero != nextZero) {
            return true;
        }
        float max = (float) OverloadCalculator.MAX_OVERLOAD;
        return (prev >= max) != (next >= max);
    }

    private static boolean crossedSignalBoundary(float prev, float next) {
        float critical = (float) OverloadCalculator.OVERLOAD_DISCONNECT_RATIO;
        return (prev >= critical) != (next >= critical);
    }

    private static boolean exceedsEpsilon(float prev, float next) {
        if (!Float.isFinite(prev) || !Float.isFinite(next)) {
            return Float.compare(prev, next) != 0;
        }
        return Math.abs(next - prev) >= FLOAT_EPSILON;
    }
}
