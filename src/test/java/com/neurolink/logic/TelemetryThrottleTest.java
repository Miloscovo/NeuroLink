package com.neurolink.logic;

import com.neurolink.logic.TelemetryThrottle.OperationTelemetrySnapshot;
import com.neurolink.logic.TelemetryThrottle.ProjectionTelemetrySnapshot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TelemetryThrottleTest {
    @Test
    void firstSnapshotAlwaysSendsForProjectionAndOperation() {
        assertTrue(TelemetryThrottle.shouldSendProjection(
                null, 0, new ProjectionTelemetrySnapshot(0.0f, 0, 0, 0.2f), 100
        ));
        assertTrue(TelemetryThrottle.shouldSendOperation(
                null, 0, new OperationTelemetrySnapshot(0.0f), 100
        ));
        assertFalse(TelemetryThrottle.shouldSendProjection(null, 0, null, 100));
        assertFalse(TelemetryThrottle.shouldSendOperation(null, 0, null, 100));
    }

    @Test
    void projectionSuppressesNoiseRespectsMinIntervalAndFlushesOnHeartbeat() {
        ProjectionTelemetrySnapshot base = new ProjectionTelemetrySnapshot(12.0f, 0, 0, 0.40f);

        // Micro fluctuation below 0.005f stays suppressed even past MIN_INTERVAL_TICKS
        ProjectionTelemetrySnapshot noise = new ProjectionTelemetrySnapshot(12.004f, 0, 0, 0.403f);
        assertFalse(TelemetryThrottle.shouldSendProjection(base, 10, noise, 11));
        assertFalse(TelemetryThrottle.shouldSendProjection(base, 10, noise, 15));

        // Significant delta suppressed before MIN_INTERVAL_TICKS, sent once interval reached
        ProjectionTelemetrySnapshot moved = new ProjectionTelemetrySnapshot(12.05f, 0, 0, 0.40f);
        assertFalse(TelemetryThrottle.shouldSendProjection(base, 10, moved, 11));
        assertTrue(TelemetryThrottle.shouldSendProjection(base, 10, moved, 12));

        // Identical values stay silent until PROJECTION_HEARTBEAT_TICKS (10 ticks)
        assertFalse(TelemetryThrottle.shouldSendProjection(base, 10, base, 19));
        assertTrue(TelemetryThrottle.shouldSendProjection(base, 10, base, 20));
    }

    @Test
    void discreteStateAndBoundaryTransitionsBypassMinIntervalImmediately() {
        ProjectionTelemetrySnapshot base = new ProjectionTelemetrySnapshot(5.0f, 0, 0, 0.80f);

        // Discrete integer changes send immediately on next tick
        assertTrue(TelemetryThrottle.shouldSendProjection(
                base, 10, new ProjectionTelemetrySnapshot(5.0f, 1, 0, 0.80f), 10
        ));
        assertTrue(TelemetryThrottle.shouldSendProjection(
                new ProjectionTelemetrySnapshot(5.0f, 0, 10, 0.80f),
                10,
                new ProjectionTelemetrySnapshot(5.0f, 0, 0, 0.80f),
                10
        ));

        // Overload reaching 0.0f or 100.0f sends immediately even with elapsed == 0
        assertTrue(TelemetryThrottle.shouldSendProjection(
                new ProjectionTelemetrySnapshot(0.002f, 0, 0, 0.50f),
                10,
                new ProjectionTelemetrySnapshot(0.0f, 0, 0, 0.50f),
                10
        ));
        assertTrue(TelemetryThrottle.shouldSendProjection(
                new ProjectionTelemetrySnapshot(99.998f, 0, 0, 0.90f),
                10,
                new ProjectionTelemetrySnapshot(100.0f, 0, 0, 0.90f),
                10
        ));

        // signalRatio crossing OVERLOAD_DISCONNECT_RATIO (1.0f) sends immediately
        assertTrue(TelemetryThrottle.shouldSendProjection(
                new ProjectionTelemetrySnapshot(10.0f, 0, 0, 0.999f),
                10,
                new ProjectionTelemetrySnapshot(10.0f, 0, 0, 1.001f),
                10
        ));
    }

    @Test
    void operationThrottleHandlesNoiseMinIntervalZeroAndMaxBoundariesAndTickReset() {
        OperationTelemetrySnapshot base = new OperationTelemetrySnapshot(15.0f);
        assertFalse(TelemetryThrottle.shouldSendOperation(base, 20, new OperationTelemetrySnapshot(15.002f), 25));
        assertFalse(TelemetryThrottle.shouldSendOperation(base, 20, new OperationTelemetrySnapshot(15.10f), 21));
        assertTrue(TelemetryThrottle.shouldSendOperation(base, 20, new OperationTelemetrySnapshot(15.10f), 22));

        // Steady value never triggers redundant operation packets (even past 10 ticks)
        assertFalse(TelemetryThrottle.shouldSendOperation(base, 20, base, 100));

        // Zero and MAX_OVERLOAD (100.0f) boundaries bypass min interval immediately
        assertTrue(TelemetryThrottle.shouldSendOperation(
                new OperationTelemetrySnapshot(0.001f), 20, new OperationTelemetrySnapshot(0.0f), 20
        ));
        assertTrue(TelemetryThrottle.shouldSendOperation(
                new OperationTelemetrySnapshot(99.999f), 20, new OperationTelemetrySnapshot(100.0f), 20
        ));

        // Tick rollback safely forces a resync
        assertTrue(TelemetryThrottle.shouldSendOperation(base, 20, base, 5));
    }
}
