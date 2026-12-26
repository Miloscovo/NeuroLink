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
        VITAL_SCAN,
        DANGER_PULSE_SCAN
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
        return resolveKeyAction(
                isSneaking,
                hasOperationChip,
                hasTrackingSwitchCandidate,
                hasActiveTool,
                hasAimedHijackableMob,
                hasAimedPullTarget,
                hasAimedInteractTarget,
                hasVitalScanCandidate,
                false
        );
    }

    /**
     * Determines which single action triggers on a unified [R] key press outside projection.
     * Shift+[R] enters consciousness projection when aiming at a hijackable mob (taking precedence
     * over tool deploy/recall even when the operation chip is installed) and otherwise deploys/recalls
     * the floating tool. Standalone [R] never enters projection; it switches projectile tracking targets,
     * retargets a deployed tool, pulls an aimed item, interacts remotely, runs vital scan, or triggers
     * the danger warning tactical pulse scan as lowest-priority fallback.
     */
    public static ActionTarget resolveKeyAction(
            boolean isSneaking,
            boolean hasOperationChip,
            boolean hasTrackingSwitchCandidate,
            boolean hasActiveTool,
            boolean hasAimedHijackableMob,
            boolean hasAimedPullTarget,
            boolean hasAimedInteractTarget,
            boolean hasVitalScanCandidate,
            boolean hasDangerWarningChip
    ) {
        if (isSneaking) {
            if (hasAimedHijackableMob) {
                return ActionTarget.PROJECT_MOB;
            }
            if (hasOperationChip) {
                return ActionTarget.DEPLOY_OR_RECALL_TOOL;
            }
        }
        if (hasTrackingSwitchCandidate) {
            return ActionTarget.SWITCH_TRACKING_TARGET;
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
        if (hasDangerWarningChip) {
            return ActionTarget.DANGER_PULSE_SCAN;
        }
        return ActionTarget.NONE;
    }

    /**
     * Suppresses lower-right secondary [R] action cards whenever current modifier state makes pressing [R]
     * switch projectile tracking targets or trigger Shift+[R] consciousness projection instead.
     */
    public static boolean shouldSuppressSecondaryActionCard(
            boolean isSneaking,
            boolean hasOperationChip,
            boolean hasTrackingSwitchCandidate,
            boolean hasAimedHijackableMob
    ) {
        if (isSneaking) {
            return hasAimedHijackableMob || (!hasOperationChip && hasTrackingSwitchCandidate);
        }
        return hasTrackingSwitchCandidate;
    }
}
