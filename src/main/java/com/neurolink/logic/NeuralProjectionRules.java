package com.neurolink.logic;

import com.neurolink.item.NeuralInterfaceItem;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.IronGolemEntity;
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
        CREEPER_NOT_WEAKENED,
        VALID
    }

    private NeuralProjectionRules() {
    }

    public static NeuralChipType requiredChipForMob(MobEntity mob) {
        if (mob instanceof AllayEntity) {
            return NeuralChipType.LIGHT_LINK;
        }
        if (mob instanceof IronGolemEntity || mob instanceof CreeperEntity) {
            return NeuralChipType.ASSAULT_HIJACK;
        }
        return null;
    }

    public static boolean canHijackCreeper(float hp, float maxHp, boolean hasWeaknessOrSlowness) {
        return maxHp > 0.0f && (hp <= maxHp * 0.5f || hasWeaknessOrSlowness);
    }

    public static boolean canHijackCreeper(CreeperEntity creeper, boolean syncedWeakenedFlag) {
        if (creeper == null) {
            return false;
        }
        boolean effectWeakened = syncedWeakenedFlag
                || creeper.hasStatusEffect(StatusEffects.WEAKNESS)
                || creeper.hasStatusEffect(StatusEffects.SLOWNESS);
        return canHijackCreeper(creeper.getHealth(), creeper.getMaxHealth(), effectWeakened);
    }

    public static TargetCheckResult evaluateEligibility(
            boolean hasPoweredProjectableInterface,
            int interfaceTier,
            int requiredChipTier,
            boolean hasRequiredChip,
            boolean alreadyControlled,
            boolean isCreeper,
            boolean creeperWeakenedOrHalfHp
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
        if (isCreeper && !creeperWeakenedOrHalfHp) {
            return TargetCheckResult.CREEPER_NOT_WEAKENED;
        }
        return TargetCheckResult.VALID;
    }

    public static TargetCheckResult evaluateMobTarget(
            ItemStack equippedInterface,
            Entity entity,
            UUID viewerUuid,
            boolean controlledByPlayer,
            UUID controllerUuid,
            boolean creeperWeakened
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
        boolean isCreeper = mob instanceof CreeperEntity;
        boolean creeperReady = !isCreeper || canHijackCreeper((CreeperEntity) mob, creeperWeakened);
        return evaluateEligibility(
                hasPoweredProjectableInterface,
                tier,
                requiredChip.tier(),
                hasChip,
                controlledByPlayer,
                isCreeper,
                creeperReady
        );
    }
}
