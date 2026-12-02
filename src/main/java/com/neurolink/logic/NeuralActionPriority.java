package com.neurolink.logic;

/**
 * Resolves unified [R] key dispatch priority and crosshair HUD card suppression while outside
 * consciousness projection.
 */
public final class NeuralActionPriority {
    public enum ActionTarget {
        NONE,
        DEPLOY_OR_RECALL_TOOL,
        SWITCH_TRACKING_TARGET,
        PROJECT_MOB,
        RETARGET_TOOL,
        PULL_ENTITY,
        REMOTE_INTERACT,
        VITAL_SCAN
    }

    private NeuralActionPriority() {
    }

    public static ActionTarget resolveKeyAction(
            boolean isSneaking,
            boolean hasOperationChip,
            boolean hasTrackingSwitchCandidate,
            boolean hasActiveTool,
            boolean hasAimedHijackableMob,
            boolean hasAimedPullTarget,
            boolean hasAimedInteractTarget
    ) {
        return resolveKeyAction(
                isSneaking,
                hasOperationChip,
                hasTrackingSwitchCandidate,
                hasActiveTool,
                hasAimedHijackableMob,
                hasAimedPullTarget,
                hasAimedInteractTarget,
                false
        );
    }

    /**
     * Determines which single action triggers on a unified [R] key press outside projection.
     * Sneak + [R] claims floating tool deploy/recall when the operation chip is installed;
     * otherwise switching an active projectile tracking target takes priority over hijacking,
     * tool retargeting, telekinetic pull, remote block interaction, and built-in vital scan.
     */
    public static ActionTarget resolveKeyAction(
            boolean isSneaking,
            boolean hasOperationChip,
            boolean hasTrackingSwitchCandidate,
            boolean hasActiveTool,
            boolean hasAimedHijackableMob,
            boolean hasAimedPullTarget,
            boolean hasAimedInteractTarget,
            boolean hasVitalScanCandidate
    ) {
        if (isSneaking && hasOperationChip) {
            return ActionTarget.DEPLOY_OR_RECALL_TOOL;
        }
        if (hasTrackingSwitchCandidate) {
            return ActionTarget.SWITCH_TRACKING_TARGET;
        }
        if (hasAimedHijackableMob) {
            return ActionTarget.PROJECT_MOB;
        }
        if (hasActiveTool) {
            return ActionTarget.RETARGET_TOOL;
        }
        if (hasAimedPullTarget) {
            return ActionTarget.PULL_ENTITY;
        }
        if (hasAimedInteractTarget) {
            return ActionTarget.REMOTE_INTERACT;
        }
        if (hasVitalScanCandidate) {
            return ActionTarget.VITAL_SCAN;
        }
        return ActionTarget.NONE;
    }

    /**
     * Suppresses lower-right secondary [R] action cards whenever pressing [R] will immediately
     * switch projectile tracking targets or enter consciousness projection on an aimed mob.
     */
    public static boolean shouldSuppressSecondaryActionCard(
            boolean isSneaking,
            boolean hasOperationChip,
            boolean hasTrackingSwitchCandidate,
            boolean hasAimedHijackableMob
    ) {
        return !(isSneaking && hasOperationChip) && (hasTrackingSwitchCandidate || hasAimedHijackableMob);
    }
}
