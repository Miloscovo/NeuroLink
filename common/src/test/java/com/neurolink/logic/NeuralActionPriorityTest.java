package com.neurolink.logic;

import com.neurolink.logic.NeuralActionPriority.ActionTarget;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NeuralActionPriorityTest {
    @Test
    void sneakPriorityProjectsHijackableMobFirstAndFallsBackToToolDeploy() {
        assertEquals(
                ActionTarget.PROJECT_MOB,
                NeuralActionPriority.resolveKeyAction(true, true, true, false, true, true, true)
        );
        assertEquals(
                ActionTarget.PROJECT_MOB,
                NeuralActionPriority.resolveKeyAction(true, true, true, true, true, true, true)
        );
        assertEquals(
                ActionTarget.PROJECT_MOB,
                NeuralActionPriority.resolveKeyAction(true, false, false, false, true, true, true)
        );
        assertEquals(
                ActionTarget.DEPLOY_OR_RECALL_TOOL,
                NeuralActionPriority.resolveKeyAction(true, true, true, true, false, true, true)
        );
    }

    @Test
    void standingPressSkipsProjectionAndPrioritizesTrackingSwitchThenFallsThrough() {
        assertEquals(
                ActionTarget.SWITCH_TRACKING_TARGET,
                NeuralActionPriority.resolveKeyAction(false, true, true, true, true, true, true)
        );
        assertEquals(
                ActionTarget.RETARGET_TOOL,
                NeuralActionPriority.resolveKeyAction(false, true, false, true, true, true, true)
        );
        assertEquals(
                ActionTarget.PULL_ENTITY,
                NeuralActionPriority.resolveKeyAction(false, true, false, false, true, true, true)
        );
        assertEquals(
                ActionTarget.REMOTE_INTERACT,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, true, false, true, true)
        );
        assertEquals(
                ActionTarget.VITAL_SCAN,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, true, false, false, true)
        );
    }

    @Test
    void fallsThroughFromToolRetargetToPullToRemoteInteract() {
        assertEquals(
                ActionTarget.RETARGET_TOOL,
                NeuralActionPriority.resolveKeyAction(false, true, false, true, false, true, true)
        );
        assertEquals(
                ActionTarget.PULL_ENTITY,
                NeuralActionPriority.resolveKeyAction(false, true, false, false, false, true, true)
        );
        assertEquals(
                ActionTarget.REMOTE_INTERACT,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, false, false, true, true)
        );
        assertEquals(
                ActionTarget.VITAL_SCAN,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, false, false, false, true)
        );
        assertEquals(
                ActionTarget.NONE,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, false, false, false, false)
        );
    }

    @Test
    void dangerPulseScanIsLowestPriorityFallbackAndNeverPreemptsExistingActions() {
        assertEquals(
                ActionTarget.PROJECT_MOB,
                NeuralActionPriority.resolveKeyAction(true, true, true, true, true, true, true, true, true)
        );
        assertEquals(
                ActionTarget.DEPLOY_OR_RECALL_TOOL,
                NeuralActionPriority.resolveKeyAction(true, true, true, true, false, true, true, true, true)
        );
        assertEquals(
                ActionTarget.SWITCH_TRACKING_TARGET,
                NeuralActionPriority.resolveKeyAction(false, true, true, true, true, true, true, true, true)
        );
        assertEquals(
                ActionTarget.RETARGET_TOOL,
                NeuralActionPriority.resolveKeyAction(false, true, false, true, true, true, true, true, true)
        );
        assertEquals(
                ActionTarget.PULL_ENTITY,
                NeuralActionPriority.resolveKeyAction(false, true, false, false, true, true, true, true, true)
        );
        assertEquals(
                ActionTarget.REMOTE_INTERACT,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, true, false, true, true, true)
        );
        assertEquals(
                ActionTarget.VITAL_SCAN,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, true, false, false, true, true)
        );
        assertEquals(
                ActionTarget.DANGER_PULSE_SCAN,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, false, false, false, false, true)
        );
        assertEquals(
                ActionTarget.DANGER_PULSE_SCAN,
                NeuralActionPriority.resolveKeyAction(true, false, false, false, false, false, false, false, true)
        );
        assertEquals(
                ActionTarget.NONE,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, false, false, false, false, false)
        );
    }

    @Test
    void secondaryActionCardSuppressedOnlyForTrackingSwitchOrShiftProjection() {
        assertTrue(NeuralActionPriority.shouldSuppressSecondaryActionCard(false, true, true, false));
        assertFalse(NeuralActionPriority.shouldSuppressSecondaryActionCard(false, true, false, true));
        assertTrue(NeuralActionPriority.shouldSuppressSecondaryActionCard(true, false, false, true));
        assertTrue(NeuralActionPriority.shouldSuppressSecondaryActionCard(true, true, false, true));
        assertFalse(NeuralActionPriority.shouldSuppressSecondaryActionCard(true, true, true, false));
        assertFalse(NeuralActionPriority.shouldSuppressSecondaryActionCard(false, true, false, false));
    }
}
