package com.neurolink.logic;

import com.neurolink.item.NeuralInterfaceItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Pure, testable rules and coordinate geometry for the isolated Sculk Cyber-Grid Neural Network Space.
 */
public final class VirtualSpaceRules {
    public static final Identifier DIMENSION_ID = new Identifier("neurolink", "neural_network_space");
    public static final Identifier OVERWORLD_ID = new Identifier("minecraft", "overworld");
    public static final Identifier NETHER_ID = new Identifier("minecraft", "the_nether");
    public static final Identifier END_ID = new Identifier("minecraft", "the_end");

    public static final int SLOT_SPACING = 512;
    public static final int SURFACE_Y = 63;
    public static final int SPAWN_Y = SURFACE_Y + 1;
    public static final double PERSONAL_RADIUS = 96.0;
    public static int personalRadius() {
        return com.neurolink.config.NeuroLinkConfigManager.getActive().abilities().virtualSpaceRadius();
    }
    public static final double MAX_ALLOWED_Y = 250.0;
    public static final int DIVE_ENERGY_COST_PER_SECOND = 4;
    public static final int DIVE_ENERGY_INTERVAL_TICKS = 20;
    public static final float ENTRY_FACING_YAW = 0.0f;
    public static final float ENTRY_FACING_PITCH = 4.0f;

    public enum DiveEntryCheck {
        VALID,
        ALREADY_DIVING,
        PROJECTING_MOB,
        SPECTATOR,
        MISSING_INTERFACE_OR_TIER,
        NO_ENERGY,
        MISSING_CHIP,
        AIRBORNE
    }

    public record SpawnCoord(double x, double y, double z) {
    }

    private VirtualSpaceRules() {
    }

    /**
     * Computes the surface center BlockPos (y = SURFACE_Y) for a player's allocated virtual slot.
     */
    public static BlockPos computeSlotCenter(int slotIndex) {
        int safeSlot = Math.max(0, slotIndex);
        return new BlockPos(safeSlot * SLOT_SPACING, SURFACE_Y, 0);
    }

    /**
     * Computes the landing spawn coordinate atop the slot center grid.
     */
    public static SpawnCoord computeSpawnCoord(int slotIndex) {
        BlockPos center = computeSlotCenter(slotIndex);
        return new SpawnCoord(center.getX() + 0.5, SPAWN_Y, center.getZ() + 0.5);
    }

    /**
     * Aligns spawn position with the player's current sub-block fractional coordinates [0..1)
     * so the surrounding cyber-grid block lattice remains pixel-aligned across dimension transfer.
     */
    public static SpawnCoord computeAlignedSpawnCoord(int slotIndex, double originX, double originZ) {
        BlockPos center = computeSlotCenter(slotIndex);
        double fracX = originX - Math.floor(originX);
        double fracZ = originZ - Math.floor(originZ);
        return new SpawnCoord(center.getX() + fracX, SPAWN_Y, center.getZ() + fracZ);
    }

    /**
     * Aligns an arbitrary in-dimension horizontal position to the nearest voxel lattice point
     * sharing the sub-block fractional offset of the reality origin, keeping the player stationary.
     */
    public static SpawnCoord computeLocalAlignedAnchor(double localX, double localZ, double originX, double originZ) {
        double fracX = originX - Math.floor(originX);
        double fracZ = originZ - Math.floor(originZ);
        return new SpawnCoord(
                Math.round(localX - fracX) + fracX,
                SPAWN_Y,
                Math.round(localZ - fracZ) + fracZ
        );
    }

    public static boolean isAirborne(boolean onGround, boolean flying, boolean fallFlying) {
        return !onGround || flying || fallFlying;
    }

    public static DiveEntryCheck evaluateDiveEntry(
            ItemStack equipped,
            boolean isProjecting,
            boolean isSpectator,
            boolean alreadyInVirtualSpace,
            boolean ignoreEnergy
    ) {
        return evaluateDiveEntry(equipped, isProjecting, isSpectator, alreadyInVirtualSpace, ignoreEnergy, false);
    }

    public static DiveEntryCheck evaluateDiveEntry(
            ItemStack equipped,
            boolean isProjecting,
            boolean isSpectator,
            boolean alreadyInVirtualSpace,
            boolean ignoreEnergy,
            boolean airborne
    ) {
        if (equipped == null || equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface)) {
            return evaluateDiveEntry(0, false, 0, isProjecting, isSpectator, alreadyInVirtualSpace, ignoreEnergy, airborne);
        }
        return evaluateDiveEntry(
                iface.getTier(),
                NeuralInterfaceItem.hasChip(equipped, NeuralChipType.NEURAL_DIVE),
                NeuralInterfaceItem.getEnergy(equipped),
                isProjecting,
                isSpectator,
                alreadyInVirtualSpace,
                ignoreEnergy,
                airborne
        );
    }

    public static DiveEntryCheck evaluateDiveEntry(
            int interfaceTier,
            boolean hasDiveChip,
            int energy,
            boolean isProjecting,
            boolean isSpectator,
            boolean alreadyInVirtualSpace,
            boolean ignoreEnergy
    ) {
        return evaluateDiveEntry(interfaceTier, hasDiveChip, energy, isProjecting, isSpectator, alreadyInVirtualSpace, ignoreEnergy, false);
    }

    public static DiveEntryCheck evaluateDiveEntry(
            int interfaceTier,
            boolean hasDiveChip,
            int energy,
            boolean isProjecting,
            boolean isSpectator,
            boolean alreadyInVirtualSpace,
            boolean ignoreEnergy,
            boolean airborne
    ) {
        if (alreadyInVirtualSpace) {
            return DiveEntryCheck.ALREADY_DIVING;
        }
        if (isProjecting) {
            return DiveEntryCheck.PROJECTING_MOB;
        }
        if (isSpectator) {
            return DiveEntryCheck.SPECTATOR;
        }
        if (interfaceTier < 2) {
            return DiveEntryCheck.MISSING_INTERFACE_OR_TIER;
        }
        if (!ignoreEnergy && energy <= 0) {
            return DiveEntryCheck.NO_ENERGY;
        }
        if (!hasDiveChip) {
            return DiveEntryCheck.MISSING_CHIP;
        }
        if (airborne) {
            return DiveEntryCheck.AIRBORNE;
        }
        return DiveEntryCheck.VALID;
    }

    public static boolean isWithinPersonalBounds(double x, double z, int slotIndex) {
        BlockPos center = computeSlotCenter(slotIndex);
        double cx = center.getX() + 0.5;
        double cz = center.getZ() + 0.5;
        return Math.abs(x - cx) <= personalRadius() && Math.abs(z - cz) <= personalRadius();
    }

    public static boolean isWithinVerticalBounds(double y) {
        return y >= SPAWN_Y && y <= MAX_ALLOWED_Y;
    }

    /**
     * Softly clamps coordinates inside the player's isolated slot boundary (with 1.5-block inset).
     */
    public static Vec3d clampToPersonalBounds(double x, double y, double z, int slotIndex) {
        BlockPos center = computeSlotCenter(slotIndex);
        double cx = center.getX() + 0.5;
        double cz = center.getZ() + 0.5;
        double limit = Math.max(8.0, personalRadius() - 1.5);
        double clampedX = Math.max(cx - limit, Math.min(cx + limit, x));
        double clampedZ = Math.max(cz - limit, Math.min(cz + limit, z));
        double clampedY = Math.max(SPAWN_Y, Math.min(MAX_ALLOWED_Y, y));
        return new Vec3d(clampedX, clampedY, clampedZ);
    }

    /**
     * Determines whether DimensionOptionsRegistryHolder's base count-only lifecycle check
     * may initialize as stable when NeuroLink's built-in Virtual Space is present alongside
     * all three vanilla dimensions (per-entry getLifecycle still catches customized or third-party
     * experimental dimensions).
     */
    public static boolean isVirtualSpaceDimension(Identifier id) {
        return DIMENSION_ID.equals(id);
    }

    public static boolean shouldRelaxBaseLifecycle(
            boolean hasVirtualSpace,
            boolean hasOverworld,
            boolean hasNether,
            boolean hasEnd
    ) {
        return hasVirtualSpace && hasOverworld && hasNether && hasEnd;
    }
}
