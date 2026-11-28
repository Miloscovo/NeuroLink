package com.neurolink.logic;

import com.neurolink.logic.NeuralActionPriority.ActionTarget;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NeuralActionPriorityTest {
    @Test
    void sneakWithOperationChipAlwaysClaimsToolDeployOrRecall() {
        assertEquals(
                ActionTarget.DEPLOY_OR_RECALL_TOOL,
                NeuralActionPriority.resolveKeyAction(true, true, false, true, true, true)
        );
        assertEquals(
                ActionTarget.DEPLOY_OR_RECALL_TOOL,
                NeuralActionPriority.resolveKeyAction(true, true, true, true, true, true)
        );
    }

    @Test
    void standingPressPrioritizesProjectionOverToolPullAndRedstone() {
        assertEquals(
                ActionTarget.PROJECT_MOB,
                NeuralActionPriority.resolveKeyAction(false, true, true, true, true, true)
        );
        assertEquals(
                ActionTarget.PROJECT_MOB,
                NeuralActionPriority.resolveKeyAction(true, false, false, true, true, true)
        );
    }

    @Test
    void fallsThroughFromToolRetargetToPullToRedstone() {
        assertEquals(
                ActionTarget.RETARGET_TOOL,
                NeuralActionPriority.resolveKeyAction(false, true, true, false, true, true)
        );
        assertEquals(
                ActionTarget.PULL_ENTITY,
                NeuralActionPriority.resolveKeyAction(false, true, false, false, true, true)
        );
        assertEquals(
                ActionTarget.TRIGGER_REDSTONE,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, false, true)
        );
        assertEquals(
                ActionTarget.NONE,
                NeuralActionPriority.resolveKeyAction(false, false, false, false, false, false)
        );
    }

    @Test
    void secondaryActionCardSuppressedOnlyWhenProjectionWillTrigger() {
        assertTrue(NeuralActionPriority.shouldSuppressSecondaryActionCard(false, true, true));
        assertTrue(NeuralActionPriority.shouldSuppressSecondaryActionCard(true, false, true));
        assertFalse(NeuralActionPriority.shouldSuppressSecondaryActionCard(true, true, true));
        assertFalse(NeuralActionPriority.shouldSuppressSecondaryActionCard(false, true, false));
    }
}
