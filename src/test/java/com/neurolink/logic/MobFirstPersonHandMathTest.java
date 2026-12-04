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
        assertEquals(FirstPersonHandMode.NONE, MobFirstPersonHandMath.classifyHandMode(false, false, false, false));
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
}
