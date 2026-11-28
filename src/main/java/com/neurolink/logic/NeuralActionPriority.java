package com.neurolink.logic;

/**
 * Resolves unified [R] key dispatch priority and crosshair HUD card suppression while outside
 * consciousness projection.
 */
public final class NeuralActionPriority {
    public enum ActionTarget {
        NONE,
        DEPLOY_OR_RECALL_TOOL,
        PROJECT_MOB,
        RETARGET_TOOL,
        PULL_ENTITY,
        TRIGGER_REDSTONE
    }

    private NeuralActionPriority() {
    }

    /**
     * Determines which single action triggers on a unified [R] key press outside projection.
     * Sneak + [R] claims floating tool deploy/recall when the operation chip is installed;
     * otherwise hijacking an aimed controllable mob takes highest priority.
     */
    public static ActionTarget resolveKeyAction(
            boolean isSneaking,
            boolean hasOperationChip,
            boolean hasActiveTool,
            boolean hasAimedHijackableMob,
            boolean hasAimedPullTarget,
            boolean hasAimedRedstoneTarget
    ) {
        if (isSneaking && hasOperationChip) {
            return ActionTarget.DEPLOY_OR_RECALL_TOOL;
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
        if (hasAimedRedstoneTarget) {
            return ActionTarget.TRIGGER_REDSTONE;
        }
        return ActionTarget.NONE;
    }

    /**
     * Suppresses lower-right secondary [R] action cards whenever pressing [R] will immediately
     * enter consciousness projection on the aimed mob.
     */
    public static boolean shouldSuppressSecondaryActionCard(
            boolean isSneaking,
            boolean hasOperationChip,
            boolean hasAimedHijackableMob
    ) {
        return hasAimedHijackableMob && !(isSneaking && hasOperationChip);
    }
}
