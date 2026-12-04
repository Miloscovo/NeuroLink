package com.neurolink.logic;

import com.neurolink.item.NeuralInterfaceItem;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;

import java.util.UUID;

/**
 * Shared client/server targeting rules for direct remote consciousness projection.
 */
public final class NeuralProjectionRules {
    public static final double LOCK_ON_RANGE = 24.0;
    public static final double SERVER_RANGE_TOLERANCE = 2.5;
    public static final int HIJACK_OUTLINE_COLOR = 0xC594F5;

    public enum TargetCheckResult {
        NOT_SUPPORTED,
        NO_INTERFACE_OR_POWER,
        NEED_HIGHER_TIER,
        MISSING_CHIP,
        ALREADY_CONTROLLED,
        VALID
    }

    private NeuralProjectionRules() {
    }

    public static NeuralChipType requiredChipForMob(MobEntity mob) {
        return ProjectionMobRegistry.findProfile(mob)
                .map(ProjectionMobRegistry.MobProfile::requiredChip)
                .orElse(null);
    }

    /**
     * Creative/Spectator/invulnerable owners shield their physical body proxy from mob targeting.
     */
    public static boolean shouldOwnerHaveImmunity(
            boolean isCreative,
            boolean isSpectator,
            boolean abilitiesInvulnerable
    ) {
        return isCreative || isSpectator || abilitiesInvulnerable;
    }

    /**
     * Protected bodies ignore mob/environmental damage while preserving void, /kill, and Creative cleanup.
     */
    public static boolean shouldAllowBodyDamage(
            boolean ownerProtected,
            boolean bypassesInvulnerability,
            boolean creativeAttacker
    ) {
        if (!ownerProtected) {
            return true;
        }
        return bypassesInvulnerability || creativeAttacker;
    }

    public static TargetCheckResult evaluateEligibility(
            boolean hasPoweredProjectableInterface,
            int interfaceTier,
            int requiredChipTier,
            boolean hasRequiredChip,
            boolean alreadyControlled
    ) {
        if (!hasPoweredProjectableInterface) {
            return TargetCheckResult.NO_INTERFACE_OR_POWER;
        }
        if (requiredChipTier > interfaceTier) {
            return TargetCheckResult.NEED_HIGHER_TIER;
        }
        if (!hasRequiredChip) {
            return TargetCheckResult.MISSING_CHIP;
        }
        if (alreadyControlled) {
            return TargetCheckResult.ALREADY_CONTROLLED;
        }
        return TargetCheckResult.VALID;
    }

    public static TargetCheckResult evaluateMobTarget(
            ItemStack equippedInterface,
            Entity entity,
            UUID viewerUuid,
            boolean controlledByPlayer,
            UUID controllerUuid
    ) {
        if (!(entity instanceof MobEntity mob) || !mob.isAlive()) {
            return TargetCheckResult.NOT_SUPPORTED;
        }
        NeuralChipType requiredChip = requiredChipForMob(mob);
        if (requiredChip == null) {
            return TargetCheckResult.NOT_SUPPORTED;
        }
        boolean hasPoweredProjectableInterface = !equippedInterface.isEmpty()
                && equippedInterface.getItem() instanceof NeuralInterfaceItem iface
                && iface.supportsProjection()
                && NeuralInterfaceItem.getEnergy(equippedInterface) > 0;
        int tier = hasPoweredProjectableInterface ? ((NeuralInterfaceItem) equippedInterface.getItem()).getTier() : 0;
        boolean hasChip = hasPoweredProjectableInterface && NeuralInterfaceItem.hasChip(equippedInterface, requiredChip);
        return evaluateEligibility(
                hasPoweredProjectableInterface,
                tier,
                requiredChip.tier(),
                hasChip,
                controlledByPlayer
        );
    }
}
