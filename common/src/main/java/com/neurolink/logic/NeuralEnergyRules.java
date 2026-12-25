package com.neurolink.logic;

import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;

/**
 * Pure energy math, capacities, operation costs, fuel conversions, and UI color helpers.
 */
public final class NeuralEnergyRules {
    public static final int T1_MAX_ENERGY = 1_000;
    public static final int T2_MAX_ENERGY = 2_500;
    public static final int T3_MAX_ENERGY = 6_000;

    public static final int REMOTE_INTERACT_COST = 10;
    public static final int TELEKINESIS_PULL_COST = 10;
    public static final int PROJECTILE_TRACKING_COST = 20;

    public static final int TELEKINETIC_HOVER_INTERVAL_TICKS = 40;
    public static final int TELEKINETIC_HOVER_COST = 4;
    public static final int TELEKINETIC_ACTION_COST = 8;

    public static final int PROJECTION_COST_INTERVAL_TICKS = 20;
    public static final int PROJECTION_ALLAY_COST = 5;
    public static final int PROJECTION_CREEPER_COST = 15;
    public static final int PROJECTION_GOLEM_COST = 25;

    public static final int CHARGER_MAX_BUFFER = 2_000;
    public static final int CHARGER_CHARGE_RATE_PER_TICK = 1;

    public static final int FUEL_REDSTONE_VALUE = 100;
    public static final int FUEL_AMETHYST_VALUE = 150;
    public static final int FUEL_REDSTONE_BLOCK_VALUE = 900;

    public static final float LOW_ENERGY_RATIO = 0.20f;
    public static final float CRITICAL_ENERGY_RATIO = 0.05f;

    public static final int COLOR_NORMAL = 0xFF2CE6D8;
    public static final int COLOR_LOW = 0xFFF5B041;
    public static final int COLOR_CRITICAL = 0xFFFF4D4D;

    private NeuralEnergyRules() {
    }

    public static int getMaxEnergyForTier(int tier) {
        return NeuroLinkConfigManager.getActive().interfaces().maxEnergyForTier(tier);
    }

    public static int getSignalRadiusForTier(int tier) {
        return NeuroLinkConfigManager.getActive().interfaces().signalRadiusForTier(tier);
    }

    public static int getChargerMaxBuffer() {
        return NeuroLinkConfigManager.getActive().interfaces().chargerMaxBuffer();
    }

    public static int getChargerRatePerTick() {
        return NeuroLinkConfigManager.getActive().interfaces().chargerRatePerTick();
    }

    public static int scaleEnergyCost(int baseCost, double multiplier) {
        if (baseCost <= 0 || !Double.isFinite(multiplier) || multiplier <= 0.0) {
            return 0;
        }
        return Math.max(1, (int) Math.round(baseCost * multiplier));
    }

    public static int scaleProjectionEnergyCost(int baseCost, double projectionMultiplier, double globalMultiplier) {
        double pMult = Double.isFinite(projectionMultiplier) && projectionMultiplier > 0.0 ? projectionMultiplier : 0.0;
        double gMult = Double.isFinite(globalMultiplier) && globalMultiplier > 0.0 ? globalMultiplier : 0.0;
        return scaleEnergyCost(baseCost, pMult * gMult);
    }

    public static int getRemotePullCost() {
        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        return scaleEnergyCost(cfg.energy().remotePullCost(), cfg.energy().energyCostMultiplier());
    }

    public static int getRemoteInteractCost() {
        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        return scaleEnergyCost(cfg.energy().remoteInteractCost(), cfg.energy().energyCostMultiplier());
    }

    public static int getProjectileTrackingCost() {
        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        return scaleEnergyCost(cfg.energy().projectileTrackingCost(), cfg.energy().energyCostMultiplier());
    }

    public static int getTelekineticHoverCost() {
        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        return scaleEnergyCost(cfg.energy().telekineticHoverCost(), cfg.energy().energyCostMultiplier());
    }

    public static int getTelekineticActionCost() {
        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        return scaleEnergyCost(cfg.energy().telekineticActionCost(), cfg.energy().energyCostMultiplier());
    }

    public static int getProjectionEnergyCost(int baseMobCost) {
        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        return scaleProjectionEnergyCost(
                baseMobCost,
                cfg.energy().projectionEnergyMultiplier(),
                cfg.energy().energyCostMultiplier()
        );
    }

    public static int clampEnergy(int energy, int maxEnergy) {
        if (maxEnergy <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(maxEnergy, energy));
    }

    public static float computeEnergyRatio(int energy, int maxEnergy) {
        if (maxEnergy <= 0) {
            return 0.0f;
        }
        return Mth.clamp(energy / (float) maxEnergy, 0.0f, 1.0f);
    }

    public static int computeItemBarStep(int energy, int maxEnergy) {
        int clamped = clampEnergy(energy, maxEnergy);
        if (clamped <= 0) {
            return 0;
        }
        return Math.max(1, Math.min(13, Math.round(13.0f * computeEnergyRatio(clamped, maxEnergy))));
    }

    public static int computeEnergyColorRgb(int energy, int maxEnergy) {
        float ratio = computeEnergyRatio(energy, maxEnergy);
        if (ratio < CRITICAL_ENERGY_RATIO) {
            return COLOR_CRITICAL & 0xFFFFFF;
        }
        if (ratio < LOW_ENERGY_RATIO) {
            return COLOR_LOW & 0xFFFFFF;
        }
        return COLOR_NORMAL & 0xFFFFFF;
    }

    public static int computeEnergyColorArgb(int energy, int maxEnergy) {
        return 0xFF000000 | computeEnergyColorRgb(energy, maxEnergy);
    }

    public static int getFuelEnergyValue(String itemId, Map<String, Integer> fuelMap) {
        if (itemId == null || itemId.isBlank() || fuelMap == null || fuelMap.isEmpty()) {
            return 0;
        }
        Integer value = fuelMap.get(itemId);
        return value != null && value > 0 ? value : 0;
    }

    public static int getFuelEnergyValue(Item item) {
        if (item == null) {
            return 0;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return getFuelEnergyValue(id.toString(), NeuroLinkConfigManager.getActive().energy().chargerFuels());
    }

    /**
     * Converts fuel only when it fits inside the charger buffer without wasting overflow.
     */
    public static boolean canAbsorbFuel(int currentBuffer, int maxBuffer, int fuelValue) {
        return fuelValue > 0 && currentBuffer >= 0 && currentBuffer + fuelValue <= maxBuffer;
    }

    /**
     * Computes vanilla 0..15 comparator strength prioritizing the slotted interface, or buffer when empty.
     */
    public static int computeComparatorOutput(
            boolean hasInterface,
            int interfaceEnergy,
            int interfaceMaxEnergy,
            int bufferEnergy,
            int maxBuffer
    ) {
        int current = hasInterface ? clampEnergy(interfaceEnergy, interfaceMaxEnergy) : clampEnergy(bufferEnergy, maxBuffer);
        int max = hasInterface ? interfaceMaxEnergy : maxBuffer;
        if (max <= 0 || current <= 0) {
            return 0;
        }
        return Mth.floor((current / (float) max) * 14.0f) + 1;
    }

    /**
     * Transfers stored charge from a lower-tier interface to an upgraded interface without inflating energy.
     */
    public static int computeUpgradedEnergy(int sourceEnergy, int sourceMaxEnergy, int targetMaxEnergy) {
        int clampedSource = clampEnergy(sourceEnergy, sourceMaxEnergy);
        return clampEnergy(clampedSource, targetMaxEnergy);
    }

    /**
     * Computes ticks required to charge {@code missingEnergy} at {@code chargeRatePerTick}.
     */
    public static int computeChargeDurationTicks(int missingEnergy, int chargeRatePerTick) {
        if (missingEnergy <= 0 || chargeRatePerTick <= 0) {
            return 0;
        }
        return (int) Math.ceil(missingEnergy / (double) chargeRatePerTick);
    }
}
