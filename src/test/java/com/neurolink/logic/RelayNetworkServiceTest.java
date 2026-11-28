package com.neurolink.logic;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RelayNetworkServiceTest {
    @Test
    void evaluatesDirectBodyRangeWithoutRelays() {
        Vec3d body = new Vec3d(0, 64, 0);
        Vec3d mobNear = new Vec3d(32, 64, 0);
        RelayNetworkService.SignalResult res = RelayNetworkService.evaluateSignal(body, mobNear, List.of());
        assertEquals(0.5, res.minRatio(), 1e-6);
        assertNull(res.activeBridgePos());
    }

    @Test
    void extendsRangeUpToFourRelayHopsAndBlocksFifthHop() {
        Vec3d body = new Vec3d(0, 64, 0);
        BlockPos r1 = new BlockPos(60, 64, 0);   // 60.5 from body (<= 64, hop 1)
        BlockPos r2 = new BlockPos(106, 64, 0);  // 46 from r1 (<= 48, hop 2)
        BlockPos r3 = new BlockPos(152, 64, 0);  // 46 from r2 (<= 48, hop 3)
        BlockPos r4 = new BlockPos(198, 64, 0);  // 46 from r3 (<= 48, hop 4)
        BlockPos r5 = new BlockPos(244, 64, 0);  // 46 from r4 (hop 5 -> excluded!)

        Vec3d mobNearR4 = new Vec3d(220.5, 64.5, 0.5); // 22m from r4 -> ratio ~0.458
        RelayNetworkService.SignalResult res = RelayNetworkService.evaluateSignal(
                body, mobNearR4, List.of(r1, r2, r3, r4, r5)
        );
        assertEquals(4, res.reachableRelays().size());
        assertFalse(res.reachableRelays().contains(r5));
        assertEquals(r4, res.activeBridgePos());
        assertTrue(res.minRatio() < 0.5);

        // Mob standing near r5 (244.5, 64.5, 0.5) is 46m from r4 -> ratio < 1.0,
        // while mob at 260m (62m from r4, 15.5m from unreachable r5) exceeds r4's 48m sphere!
        Vec3d mobBeyondR4 = new Vec3d(260.5, 64.5, 0.5);
        RelayNetworkService.SignalResult beyond = RelayNetworkService.evaluateSignal(
                body, mobBeyondR4, List.of(r1, r2, r3, r4, r5)
        );
        assertTrue(beyond.minRatio() > 1.0);
    }

    @Test
    void tierBodyRadiusDistinguishesIntermediate48AndAdvanced80Ranges() {
        Vec3d body = new Vec3d(0, 64, 0);
        Vec3d mobAt60 = new Vec3d(60, 64, 0);

        RelayNetworkService.SignalResult t2Signal = RelayNetworkService.evaluateSignal(body, mobAt60, List.of(), 48.0);
        RelayNetworkService.SignalResult t3Signal = RelayNetworkService.evaluateSignal(body, mobAt60, List.of(), 80.0);

        assertEquals(60.0 / 48.0, t2Signal.minRatio(), 1e-6);
        assertTrue(t2Signal.minRatio() > 1.0, "60m exceeds T2 48m base signal radius");
        assertEquals(60.0 / 80.0, t3Signal.minRatio(), 1e-6);
        assertTrue(t3Signal.minRatio() < 1.0, "60m fits inside T3 80m base signal radius");
    }
}
