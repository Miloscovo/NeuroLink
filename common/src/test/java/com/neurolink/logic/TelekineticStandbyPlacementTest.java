package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

class TelekineticStandbyPlacementTest {
    @Test
    void horizontalRightStaysUnitLengthWhenLookingVertically() {
        Vec3 rightAtZero = TelekineticStandbyPlacement.computeHorizontalRight(0.0f);
        assertEquals(1.0, rightAtZero.length(), 1e-6);
        assertEquals(-1.0, rightAtZero.x, 1e-6);
        assertEquals(0.0, rightAtZero.y, 1e-6);
        assertEquals(0.0, rightAtZero.z, 1e-6);

        // Default primary slot stays in the outer top-right viewport corner when looking horizontally
        Vec3 defaultTopRight = TelekineticStandbyPlacement.evaluateCandidate(
                new Vec3(0.5, 65.62, 0.5),
                new Vec3(0.0, 0.0, 1.0),
                0.0f,
                TelekineticStandbyPlacement.CANDIDATES.get(0)
        );
        assertTrue(defaultTopRight.x < 0.0);
        assertTrue(defaultTopRight.z > 0.5);
        assertTrue(defaultTopRight.y + TelekineticStandbyPlacement.RENDER_CENTER_Y_OFFSET > 65.62);

        // Looking straight down keeps primary slot in top-right of downward view without clipping floor at y=64
        Vec3 lookDownTopRight = TelekineticStandbyPlacement.evaluateCandidate(
                new Vec3(0.5, 65.62, 0.5),
                new Vec3(0.0, -1.0, 0.0),
                0.0f,
                TelekineticStandbyPlacement.CANDIDATES.get(0)
        );
        assertTrue(lookDownTopRight.x < 0.0);
        assertTrue(lookDownTopRight.z > 0.5);
        assertTrue(TelekineticStandbyPlacement.createCheckBox(lookDownTopRight).minY >= 64.0);

        // Horizontal fallback slot 8 ignores vertical look pitch and keeps side offset above waist
        Vec3 steepDownPos = TelekineticStandbyPlacement.evaluateCandidate(
                new Vec3(0.5, 65.62, 0.5),
                new Vec3(0.0, -1.0, 0.0),
                0.0f,
                TelekineticStandbyPlacement.CANDIDATES.get(8)
        );
        assertTrue(steepDownPos.z > 0.5);
        assertTrue(steepDownPos.x < 0.0);
        assertTrue(steepDownPos.y > 65.0);
    }

    @Test
    void corridorAndRightWallSelectExpectedFallbackSlotsWithHysteresis() {
        Vec3 eye = new Vec3(0.5, 65.62, 0.5);
        Vec3 look = new Vec3(0.0, 0.0, 1.0);

        // 1. Right wall blocking x <= 0.45 mirrors cleanly to outer top-left slot 2
        TelekineticStandbyPlacement.ClearanceProbe rightWallProbe = (o, cand) -> cand.x > 0.45;
        TelekineticStandbyPlacement.StandbyDecision rightBlocked = TelekineticStandbyPlacement.resolveStandbyPosition(
                eye, look, 0.0f, 0, 0, rightWallProbe
        );
        assertEquals(2, rightBlocked.slotIndex(), "Should mirror to top-left slot 2 when right side is walled");

        // 2. Hysteresis holds alternate slot for < 8 ticks even after primary reopens
        TelekineticStandbyPlacement.ClearanceProbe allClear = (o, cand) -> true;
        TelekineticStandbyPlacement.StandbyDecision tick1 = TelekineticStandbyPlacement.resolveStandbyPosition(
                eye, look, 0.0f, 2, 0, allClear
        );
        assertEquals(2, tick1.slotIndex());
        assertEquals(1, tick1.recoveryTicks());

        TelekineticStandbyPlacement.StandbyDecision tick8 = TelekineticStandbyPlacement.resolveStandbyPosition(
                eye, look, 0.0f, 2, TelekineticStandbyPlacement.PRIMARY_RECOVERY_TICKS - 1, allClear
        );
        assertEquals(0, tick8.slotIndex());
        assertEquals(0, tick8.recoveryTicks());

        // 3. 1x2 narrow tunnel (open only inside x in [0, 1] and y in [64, 66]): picks rear corridor slot 10 behind player
        TelekineticStandbyPlacement.ClearanceProbe tunnelProbe = (o, cand) -> {
            AABB box = TelekineticStandbyPlacement.createCheckBox(cand);
            return box.minX >= 0.0 && box.maxX <= 1.0 && box.minY >= 64.0 && box.maxY <= 66.0;
        };
        TelekineticStandbyPlacement.StandbyDecision tunnelDecision = TelekineticStandbyPlacement.resolveStandbyPosition(
                eye, look, 0.0f, 0, 0, tunnelProbe
        );
        assertEquals(10, tunnelDecision.slotIndex());
        assertTrue(tunnelDecision.position().z < eye.z, "1x2 tunnel standby should hover behind the player");
        AABB chosenBox = TelekineticStandbyPlacement.createCheckBox(tunnelDecision.position());
        assertTrue(chosenBox.minX >= 0.0 && chosenBox.maxX <= 1.0);
        assertTrue(chosenBox.minY >= 64.0 && chosenBox.maxY <= 66.0);
    }

    @Test
    void tightEnclosedSpaceFallsBackToPlayerColumnWithoutStopping() {
        Vec3 eye = new Vec3(0.5, 65.62, 0.5);
        Vec3 look = new Vec3(0.0, 0.0, 1.0);

        TelekineticStandbyPlacement.ClearanceProbe enclosedProbe = (o, cand) ->
                cand.distanceTo(new Vec3(0.5, 65.17, 0.5)) < 0.25;
        TelekineticStandbyPlacement.StandbyDecision trapped = TelekineticStandbyPlacement.resolveStandbyPosition(
                eye, look, 0.0f, 0, 0, enclosedProbe
        );
        assertEquals(TelekineticStandbyPlacement.CANDIDATES.size() - 1, trapped.slotIndex());
        assertTrue(trapped.position().distanceTo(new Vec3(0.5, 65.17, 0.5)) < 1e-6);
    }

    @Test
    void standbyStepSlidesAlongOpenAxisAndEscapesWhenTrapped() {
        Vec3 current = new Vec3(0.5, 65.0, 0.5);
        Vec3 desired = new Vec3(2.5, 65.0, 2.5);

        // Wall occupies x > 0.7 around z < 2.0, forcing slide along +Z first
        TelekineticStandbyPlacement.StepProbe wallOnX = new TelekineticStandbyPlacement.StepProbe() {
            @Override
            public boolean isSpotSafe(Vec3 pos) {
                return pos.x <= 0.7;
            }

            @Override
            public boolean isSegmentClear(Vec3 fromCenter, Vec3 toCenter) {
                return toCenter.x <= 0.7;
            }
        };

        Vec3 slid = TelekineticStandbyPlacement.computeStandbyStep(current, desired, wallOnX);
        assertEquals(current.x, slid.x, 1e-6);
        assertTrue(slid.z > current.z);

        // Far behind an impassable barrier (> 3.5 blocks) snaps cleanly to verified open desired position
        Vec3 farDesired = new Vec3(5.0, 65.0, 0.5);
        TelekineticStandbyPlacement.StepProbe barrierBetween = new TelekineticStandbyPlacement.StepProbe() {
            @Override
            public boolean isSpotSafe(Vec3 pos) {
                return Math.abs(pos.x - 2.5) > 0.8;
            }

            @Override
            public boolean isSegmentClear(Vec3 fromCenter, Vec3 toCenter) {
                return false;
            }
        };
        Vec3 escaped = TelekineticStandbyPlacement.computeStandbyStep(current, farDesired, barrierBetween);
        assertEquals(farDesired, escaped);
    }
}
