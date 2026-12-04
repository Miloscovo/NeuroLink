package com.neurolink.logic;

import com.neurolink.logic.MobFirstPersonHandMath.FirstPersonHandMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MobFirstPersonHandMathTest {
    @Test
    void classifiesRequestedMobHandModesCleanly() {
        assertEquals(FirstPersonHandMode.DROWNED_REACH, MobFirstPersonHandMath.classifyHandMode(true, true, false, false));
        assertEquals(FirstPersonHandMode.ZOMBIE_REACH, MobFirstPersonHandMath.classifyHandMode(false, true, false, false));
        assertEquals(FirstPersonHandMode.ENDERMAN_REACH, MobFirstPersonHandMath.classifyHandMode(false, false, true, false));
        assertEquals(FirstPersonHandMode.SKELETON_BOW, MobFirstPersonHandMath.classifyHandMode(false, false, false, true));
        assertEquals(FirstPersonHandMode.PIGLIN_CROSSBOW,
                MobFirstPersonHandMath.classifyHandMode(false, false, false, false, true, false));
        assertEquals(FirstPersonHandMode.NETHER_MELEE,
                MobFirstPersonHandMath.classifyHandMode(false, false, false, false, false, true));
        assertEquals(FirstPersonHandMode.PLAYER_HELD_ITEMS,
                MobFirstPersonHandMath.classifyHandMode(true, true, false, false, false, false, true));
        assertEquals(FirstPersonHandMode.PLAYER_HELD_ITEMS,
                MobFirstPersonHandMath.classifyHandMode(false, false, false, false, false, true, true));
        assertEquals(FirstPersonHandMode.NONE, MobFirstPersonHandMath.classifyHandMode(false, false, false, false));

        // Attack/cast-only arm mobs remain hidden when idle and appear during attack/cast or held-item views
        assertEquals(FirstPersonHandMode.NONE, MobFirstPersonHandMath.classifyHandMode(
                false, false, false, false, false, false,
                true, false, false, false, false, false, false));
        assertEquals(FirstPersonHandMode.IRON_GOLEM_ATTACK, MobFirstPersonHandMath.classifyHandMode(
                false, false, false, false, false, false,
                true, false, false, false, false, false, true));
        assertEquals(FirstPersonHandMode.WARDEN_ATTACK, MobFirstPersonHandMath.classifyHandMode(
                false, false, false, false, false, false,
                false, true, false, false, false, false, true));
        assertEquals(FirstPersonHandMode.EVOKER_CAST, MobFirstPersonHandMath.classifyHandMode(
                false, false, false, false, false, false,
                false, false, true, false, false, false, true));
        assertEquals(FirstPersonHandMode.ILLAGER_MELEE, MobFirstPersonHandMath.classifyHandMode(
                false, false, false, false, false, false,
                false, false, false, true, false, false, true));
        assertEquals(FirstPersonHandMode.SNOW_GOLEM_THROW, MobFirstPersonHandMath.classifyHandMode(
                false, false, false, false, false, false,
                false, false, false, false, true, false, true));
        assertEquals(FirstPersonHandMode.PLAYER_HELD_ITEMS, MobFirstPersonHandMath.classifyHandMode(
                false, false, false, false, false, false,
                false, false, false, true, false, true, true));
    }

    @Test
    void ironGolemAndWardenAttackCurvesStayBounded() {
        assertEquals(0.0f, MobFirstPersonHandMath.computeIronGolemSlamProgress(0, 0.5f), 1e-6f);
        assertEquals(0.0f, MobFirstPersonHandMath.computeIronGolemSlamLift(0.0f), 1e-6f);
        assertEquals(0.0f, MobFirstPersonHandMath.computeIronGolemSlamLift(1.0f), 1e-6f);

        float midGolemProg = MobFirstPersonHandMath.computeIronGolemSlamProgress(5, 0.0f);
        assertEquals(0.5f, midGolemProg, 1e-6f);
        assertTrue(MobFirstPersonHandMath.computeIronGolemSlamLift(midGolemProg) > 0.7f);

        assertEquals(0.0f, MobFirstPersonHandMath.computeWardenSonicChargeProgress(0, 0.0f), 1e-6f);
        assertEquals(0.0f, MobFirstPersonHandMath.computeWardenSonicRaiseFactor(0.0f), 1e-6f);
        float midCharge = MobFirstPersonHandMath.computeWardenSonicChargeProgress(11, 0.0f);
        assertEquals(0.5f, midCharge, 1e-6f);
        assertEquals(1.0f, MobFirstPersonHandMath.computeWardenSonicRaiseFactor(midCharge), 1e-6f);
    }

    @Test
    void bowPullProgressMatchesVanillaCurveAndFovZoom() {
        assertEquals(0.0f, MobFirstPersonHandMath.computeBowPullProgress(0, 0.0f), 1e-6f);
        float half = MobFirstPersonHandMath.computeBowPullProgress(10, 0.0f);
        float full = MobFirstPersonHandMath.computeBowPullProgress(20, 0.0f);
        float over = MobFirstPersonHandMath.computeBowPullProgress(45, 0.5f);

        assertTrue(half > MobFirstPersonHandMath.BOW_MIN_RELEASE_PROGRESS && half < 1.0f);
        assertEquals(1.0f, full, 1e-6f);
        assertEquals(1.0f, over, 1e-6f);

        assertEquals(1.0f, MobFirstPersonHandMath.computeBowArrowSpeed(0.0f), 1e-6f);
        assertEquals(3.0f, MobFirstPersonHandMath.computeBowArrowSpeed(1.0f), 1e-6f);
        assertEquals(2.0, MobFirstPersonHandMath.computeBowArrowDamage(0.0f), 1e-6);
        assertEquals(5.0, MobFirstPersonHandMath.computeBowArrowDamage(1.0f), 1e-6);

        assertEquals(0.0f, MobFirstPersonHandMath.computeBowDrawFovOffset(0.0f), 1e-6f);
        assertEquals(MobFirstPersonHandMath.BOW_MAX_FOV_ZOOM_OFFSET,
                MobFirstPersonHandMath.computeBowDrawFovOffset(1.0f), 1e-6f);
    }

    @Test
    void recoilAndBreathingCurvesStayBounded() {
        assertEquals(1.0f, MobFirstPersonHandMath.computeShotRecoilStrength(0L), 1e-6f);
        float midRecoil = MobFirstPersonHandMath.computeShotRecoilStrength(MobFirstPersonHandMath.SHOT_RECOIL_DURATION_MS / 2L);
        assertTrue(midRecoil > 0.0f && midRecoil < 1.0f);
        assertEquals(0.0f, MobFirstPersonHandMath.computeShotRecoilStrength(MobFirstPersonHandMath.SHOT_RECOIL_DURATION_MS), 1e-6f);

        for (long t = 0L; t <= 3200L; t += 400L) {
            float sway = MobFirstPersonHandMath.computeBreathingSwayY(t);
            assertTrue(Math.abs(sway) <= 0.012f);
        }
    }

    @Test
    void crossbowPullAndBallisticsStayWithinVanillaBounds() {
        assertEquals(0.0f, MobFirstPersonHandMath.computeCrossbowPullProgress(0, 0.0f, 25), 1e-6f);
        float half = MobFirstPersonHandMath.computeCrossbowPullProgress(13, 0.0f, 25);
        float full = MobFirstPersonHandMath.computeCrossbowPullProgress(25, 0.0f, 25);
        assertTrue(half > MobFirstPersonHandMath.CROSSBOW_MIN_RELEASE_PROGRESS && half < 1.0f);
        assertEquals(1.0f, full, 1e-6f);
        assertEquals(1.0f, MobFirstPersonHandMath.computeCrossbowPullProgress(40, 0.5f, 25), 1e-6f);

        assertEquals(1.6f, MobFirstPersonHandMath.computeCrossbowArrowSpeed(0.0f), 1e-6f);
        assertEquals(3.15f, MobFirstPersonHandMath.computeCrossbowArrowSpeed(1.0f), 1e-6f);
        assertEquals(4.5, MobFirstPersonHandMath.computeCrossbowArrowDamage(0.0f), 1e-6);
        assertEquals(9.0, MobFirstPersonHandMath.computeCrossbowArrowDamage(1.0f), 1e-6);
        assertEquals(MobFirstPersonHandMath.CROSSBOW_MAX_FOV_ZOOM_OFFSET,
                MobFirstPersonHandMath.computeCrossbowDrawFovOffset(1.0f), 1e-6f);
    }

    @Test
    void tridentPullCurveAndFovStayWithinBounds() {
        assertEquals(0.0f, MobFirstPersonHandMath.computeTridentPullProgress(0, 0.0f), 1e-6f);
        assertEquals(0.5f, MobFirstPersonHandMath.computeTridentPullProgress(5, 0.0f), 1e-6f);
        assertEquals(1.0f, MobFirstPersonHandMath.computeTridentPullProgress(MobFirstPersonHandMath.TRIDENT_FULL_CHARGE_TICKS, 0.0f), 1e-6f);
        assertEquals(1.0f, MobFirstPersonHandMath.computeTridentPullProgress(25, 0.5f), 1e-6f);
        assertEquals(0.0f, MobFirstPersonHandMath.computeTridentDrawFovOffset(0.0f), 1e-6f);
        assertEquals(MobFirstPersonHandMath.TRIDENT_MAX_FOV_ZOOM_OFFSET,
                MobFirstPersonHandMath.computeTridentDrawFovOffset(1.0f), 1e-6f);
    }
}
