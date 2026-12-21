package com.neurolink.logic;

import java.util.Set;

/**
 * Pure deterministic constants, interpolation curves, metadata codecs, and safe tag policies
 * for synchronizing live surrounding entities during exit transitions from Neural Network Space.
 */
public final class VirtualSpaceExitSyncRules {
    public static final int MAX_SYNC_ENTITIES = 64;
    public static final int SYNC_INTERVAL_TICKS = 2;
    public static final long INTERPOLATION_WINDOW_MS = SYNC_INTERVAL_TICKS * 50L;
    public static final double SYNC_RADIUS_BLOCKS = VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS;

    public static final byte APPEARANCE_GENERIC = 0;
    public static final byte APPEARANCE_SHEEP = 1;
    public static final byte APPEARANCE_SLIME = 2;
    public static final byte APPEARANCE_PHANTOM = 3;
    public static final byte APPEARANCE_WOLF = 4;
    public static final byte APPEARANCE_VILLAGER = 5;
    public static final byte APPEARANCE_ARMOR_STAND = 6;
    public static final byte APPEARANCE_ITEM = 7;
    public static final byte APPEARANCE_PLAYER = 8;

    public static final int MAX_SAFE_ENCHANT_LIST_SIZE = 8;
    public static final Set<String> SAFE_VISUAL_ITEM_NBT_KEYS = Set.of(
            "display",
            "Trim",
            "CustomModelData",
            "Potion",
            "CustomPotionColor",
            "Enchantments"
    );

    private VirtualSpaceExitSyncRules() {
    }

    public static float computeInterpolationAlpha(long elapsedSinceUpdateMs, long windowMs) {
        if (windowMs <= 0L) {
            return 1.0f;
        }
        return VirtualSpaceTransitionMath.clamp01((float) Math.max(0L, elapsedSinceUpdateMs) / (float) windowMs);
    }

    public static double lerpCoord(double prev, double target, float alpha) {
        float t = VirtualSpaceTransitionMath.clamp01(alpha);
        return prev + t * (target - prev);
    }

    /**
     * Shortest-arc angular interpolation around +-180 degrees to avoid wrap-around spin glitches.
     */
    public static float lerpAngleDegrees(float prevDeg, float targetDeg, float alpha) {
        float t = VirtualSpaceTransitionMath.clamp01(alpha);
        float delta = ((targetDeg - prevDeg) % 360.0f + 540.0f) % 360.0f - 180.0f;
        return prevDeg + t * delta;
    }

    public static float computeSafeScaleY(float heightScale) {
        return Math.max(0.04f, VirtualSpaceTransitionMath.clamp01(heightScale));
    }

    public static double computeProxyLiftRelY(double relY, float heightScale) {
        return Math.max(0.0, relY) * VirtualSpaceTransitionMath.clamp01(heightScale);
    }

    public static int packSheepMeta(int woolColorId, boolean sheared) {
        return ((Math.max(0, woolColorId) & 0xF) << 1) | (sheared ? 1 : 0);
    }

    public static int unpackSheepWoolId(int packed) {
        return (packed >>> 1) & 0xF;
    }

    public static boolean unpackSheepSheared(int packed) {
        return (packed & 1) != 0;
    }

    public static int packVillagerMeta(int typeId, int professionId, int level) {
        int safeType = Math.max(0, typeId) & 0xFF;
        int safeProf = Math.max(0, professionId) & 0xFF;
        int safeLevel = Math.max(1, level) & 0xFF;
        return (safeType << 16) | (safeProf << 8) | safeLevel;
    }

    public static int unpackVillagerTypeId(int packed) {
        return (packed >>> 16) & 0xFF;
    }

    public static int unpackVillagerProfId(int packed) {
        return (packed >>> 8) & 0xFF;
    }

    public static int unpackVillagerLevel(int packed) {
        return Math.max(1, packed & 0xFF);
    }

    public static boolean isWithinSyncRadius(double dx, double dz) {
        return dx * dx + dz * dz <= SYNC_RADIUS_BLOCKS * SYNC_RADIUS_BLOCKS;
    }

    public static int[] selectNearestIndices(double[] squaredDistances, int maxCount) {
        if (squaredDistances == null || squaredDistances.length == 0 || maxCount <= 0) {
            return new int[0];
        }
        int limit = Math.min(maxCount, squaredDistances.length);
        Integer[] indices = new Integer[squaredDistances.length];
        for (int i = 0; i < squaredDistances.length; i++) {
            indices[i] = i;
        }
        java.util.Arrays.sort(indices, (a, b) -> Double.compare(squaredDistances[a], squaredDistances[b]));
        int[] out = new int[limit];
        for (int i = 0; i < limit; i++) {
            out[i] = indices[i];
        }
        return out;
    }
}
