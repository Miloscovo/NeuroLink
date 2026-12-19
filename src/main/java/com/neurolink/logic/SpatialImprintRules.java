package com.neurolink.logic;

import com.neurolink.item.NeuralInterfaceItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.io.ByteArrayOutputStream;
import java.util.Set;

/**
 * Pure selection bounds, energy calculation, palette RLE compression/decompression,
 * and virtual-space centering geometry for Spatial Imprint.
 */
public final class SpatialImprintRules {
    public static final double MAX_SELECTION_RANGE = 24.0;
    public static final double DEFAULT_AIR_SELECTION_DISTANCE = 6.0;
    public static final double MIN_AIR_SELECTION_DISTANCE = 0.5;
    public static final double AIR_SELECTION_STEP = 0.25;
    public static final double MIN_FREE_AIR_SELECTION_DISTANCE = 1.0;
    public static final double MAX_FREE_AIR_SELECTION_DISTANCE = MAX_SELECTION_RANGE;
    public static final double FREE_AIR_SCROLL_STEP = 1.0;
    public static final int T2_MAX_EDGE = 16;
    public static final int T2_MAX_VOLUME = 4096;
    public static final int T3_MAX_EDGE = 24;
    public static final int T3_MAX_VOLUME = 13824;

    public static final int BASE_IMPRINT_ENERGY = 50;
    public static final int BLOCKS_PER_ENERGY_STEP = 64;
    public static final int ENERGY_PER_STEP = 5;

    public static final String NBT_IMPRINT_WIDTH = "ImprintWidth";
    public static final String NBT_IMPRINT_HEIGHT = "ImprintHeight";
    public static final String NBT_IMPRINT_DEPTH = "ImprintDepth";
    public static final String NBT_IMPRINT_BLOCKS = "ImprintBlocks";
    public static final String NBT_IMPRINT_DIM = "ImprintDim";
    public static final String NBT_IMPRINT_VERSION = "ImprintVersion";

    private static final Set<String> EXCLUDED_BLOCK_IDS = Set.of(
            "minecraft:bedrock",
            "minecraft:barrier",
            "minecraft:structure_void",
            "minecraft:structure_block",
            "minecraft:jigsaw",
            "minecraft:command_block",
            "minecraft:chain_command_block",
            "minecraft:repeating_command_block",
            "minecraft:nether_portal",
            "minecraft:end_portal",
            "minecraft:end_gateway",
            "minecraft:end_portal_frame",
            "minecraft:spawner",
            "minecraft:moving_piston"
    );

    public record SelectionBox(BlockPos min, BlockPos max) {
        public SelectionBox {
            if (min == null || max == null) {
                throw new IllegalArgumentException("Selection corners cannot be null");
            }
            BlockPos lo = new BlockPos(
                    Math.min(min.getX(), max.getX()),
                    Math.min(min.getY(), max.getY()),
                    Math.min(min.getZ(), max.getZ())
            );
            BlockPos hi = new BlockPos(
                    Math.max(min.getX(), max.getX()),
                    Math.max(min.getY(), max.getY()),
                    Math.max(min.getZ(), max.getZ())
            );
            min = lo;
            max = hi;
        }

        public static SelectionBox fromCorners(BlockPos p1, BlockPos p2) {
            return new SelectionBox(p1, p2);
        }

        public int width() {
            return max.getX() - min.getX() + 1;
        }

        public int height() {
            return max.getY() - min.getY() + 1;
        }

        public int depth() {
            return max.getZ() - min.getZ() + 1;
        }

        public int maxEdge() {
            return Math.max(width(), Math.max(height(), depth()));
        }

        public int volume() {
            long vol = (long) width() * height() * depth();
            return (int) Math.min(Integer.MAX_VALUE, vol);
        }
    }

    public enum SelectionCheck {
        VALID,
        MISSING_INTERFACE_OR_TIER,
        MISSING_CHIP,
        INCOMPLETE_BOUNDS,
        CROSS_DIMENSION,
        EDGE_TOO_LONG,
        VOLUME_TOO_LARGE
    }

    public enum ScannerCheck {
        NOT_HOLDING_SCANNER,
        UNAVAILABLE,
        MISSING_INTERFACE_OR_TIER,
        MISSING_CHIP,
        READY
    }

    public enum ScannerAction {
        PASS,
        SET_P1,
        NEED_P1_TARGET,
        NEED_P1_FOR_RIGHT_CLICK,
        SET_P2,
        NEED_P2_BEFORE_IMPRINT,
        CONFIRM_IMPRINT,
        UNLOCK_P2,
        CANCEL_SELECTION
    }

    public record PlacementFootprint(
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth,
            int borderMinX,
            int borderMaxX,
            int borderMinZ,
            int borderMaxZ
    ) {
    }

    private SpatialImprintRules() {
    }

    public static int maxEdgeForTier(int tier) {
        if (tier >= 3) {
            return T3_MAX_EDGE;
        }
        return tier >= 2 ? T2_MAX_EDGE : 0;
    }

    public static int maxVolumeForTier(int tier) {
        if (tier >= 3) {
            return T3_MAX_VOLUME;
        }
        return tier >= 2 ? T2_MAX_VOLUME : 0;
    }

    public static SelectionCheck validateSelection(
            ItemStack equipped,
            BlockPos p1,
            BlockPos p2,
            String dim1,
            String dim2
    ) {
        if (equipped == null || equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface)) {
            return validateSelection(0, false, p1, p2, dim1, dim2);
        }
        return validateSelection(
                iface.getTier(),
                NeuralInterfaceItem.hasChip(equipped, NeuralChipType.SPATIAL_IMPRINT),
                p1,
                p2,
                dim1,
                dim2
        );
    }

    public static SelectionCheck validateSelection(
            int interfaceTier,
            boolean hasImprintChip,
            BlockPos p1,
            BlockPos p2,
            String dim1,
            String dim2
    ) {
        if (interfaceTier < 2) {
            return SelectionCheck.MISSING_INTERFACE_OR_TIER;
        }
        if (!hasImprintChip) {
            return SelectionCheck.MISSING_CHIP;
        }
        if (p1 == null || p2 == null) {
            return SelectionCheck.INCOMPLETE_BOUNDS;
        }
        if (dim1 != null && dim2 != null && !dim1.equals(dim2)) {
            return SelectionCheck.CROSS_DIMENSION;
        }
        SelectionBox box = SelectionBox.fromCorners(p1, p2);
        int maxEdge = maxEdgeForTier(interfaceTier);
        if (box.maxEdge() > maxEdge) {
            return SelectionCheck.EDGE_TOO_LONG;
        }
        long volLong = (long) box.width() * box.height() * box.depth();
        if (volLong > maxVolumeForTier(interfaceTier)) {
            return SelectionCheck.VOLUME_TOO_LARGE;
        }
        return SelectionCheck.VALID;
    }

    /**
     * Resolves an airborne second corner P2 along the player's look ray starting from {@code airDistance},
     * stepping smoothly inward toward the player if needed so the resulting selection stays within
     * tier edge and volume limits whenever a valid point exists along the ray.
     */
    public static BlockPos resolveAirSecondCorner(
            int interfaceTier,
            boolean hasImprintChip,
            BlockPos p1,
            Vec3d eyePos,
            Vec3d lookDir,
            double airDistance,
            int minBuildY,
            int maxBuildY
    ) {
        if (p1 == null || eyePos == null || lookDir == null) {
            return null;
        }
        double len = lookDir.length();
        if (len < 1e-6) {
            return clampBlockY(BlockPos.ofFloored(eyePos), minBuildY, maxBuildY);
        }
        double dx = lookDir.x / len;
        double dy = lookDir.y / len;
        double dz = lookDir.z / len;
        double maxDist = Math.max(MIN_AIR_SELECTION_DISTANCE, airDistance);

        BlockPos fallback = clampedAirPos(eyePos, dx, dy, dz, maxDist, minBuildY, maxBuildY);
        if (!hasImprintChip || interfaceTier < 2) {
            return fallback;
        }

        BlockPos lastChecked = null;
        int steps = (int) Math.floor((maxDist - MIN_AIR_SELECTION_DISTANCE) / AIR_SELECTION_STEP);
        for (int i = 0; i <= steps; i++) {
            double t = Math.max(MIN_AIR_SELECTION_DISTANCE, maxDist - i * AIR_SELECTION_STEP);
            BlockPos candidate = clampedAirPos(eyePos, dx, dy, dz, t, minBuildY, maxBuildY);
            if (!candidate.equals(lastChecked)) {
                if (validateSelection(interfaceTier, true, p1, candidate, "", "") == SelectionCheck.VALID) {
                    return candidate;
                }
                lastChecked = candidate;
            }
        }
        BlockPos minCandidate = clampedAirPos(eyePos, dx, dy, dz, MIN_AIR_SELECTION_DISTANCE, minBuildY, maxBuildY);
        if (!minCandidate.equals(lastChecked)
                && validateSelection(interfaceTier, true, p1, minCandidate, "", "") == SelectionCheck.VALID) {
            return minCandidate;
        }
        return fallback;
    }

    /**
     * Resolves an airborne second corner P2 along the player's look ray at the requested distance
     * (clamped to {@link #MIN_FREE_AIR_SELECTION_DISTANCE}..{@link #MAX_FREE_AIR_SELECTION_DISTANCE})
     * without pulling back automatically when out of tier bounds so the caller can show red warnings.
     */
    public static BlockPos resolveFreeAirSecondCorner(
            Vec3d eyePos,
            Vec3d lookDir,
            double airDistance,
            int minBuildY,
            int maxBuildY
    ) {
        if (eyePos == null || lookDir == null) {
            return null;
        }
        double len = lookDir.length();
        if (len < 1e-6) {
            return clampBlockY(BlockPos.ofFloored(eyePos), minBuildY, maxBuildY);
        }
        double clampedDist = clampFreeAirDistance(airDistance);
        return clampedAirPos(
                eyePos,
                lookDir.x / len,
                lookDir.y / len,
                lookDir.z / len,
                clampedDist,
                minBuildY,
                maxBuildY
        );
    }

    /**
     * Steps airborne P2 selection distance by discrete 1-block increments (+ forward/farther, - pull closer).
     */
    public static double adjustAirSelectionDistance(double currentDistance, int scrollSteps) {
        double base = Double.isFinite(currentDistance)
                ? clampFreeAirDistance(currentDistance)
                : DEFAULT_AIR_SELECTION_DISTANCE;
        long roundedBase = Math.round(base);
        double next = roundedBase + scrollSteps * FREE_AIR_SCROLL_STEP;
        return clampFreeAirDistance(next);
    }

    /**
     * Inherits an integer air selection distance matching the previous locked P2 corner relative to eye position.
     */
    public static double inheritAirSelectionDistance(Vec3d eyePos, BlockPos previousCorner) {
        if (eyePos == null || previousCorner == null) {
            return DEFAULT_AIR_SELECTION_DISTANCE;
        }
        double dist = computeSelectionDistanceMeters(eyePos, previousCorner);
        return clampFreeAirDistance(Math.round(dist));
    }

    public static double computeSelectionDistanceMeters(Vec3d eyePos, BlockPos targetPos) {
        if (eyePos == null || targetPos == null) {
            return 0.0;
        }
        double dx = (targetPos.getX() + 0.5) - eyePos.x;
        double dy = (targetPos.getY() + 0.5) - eyePos.y;
        double dz = (targetPos.getZ() + 0.5) - eyePos.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static double clampFreeAirDistance(double airDistance) {
        if (!Double.isFinite(airDistance)) {
            return DEFAULT_AIR_SELECTION_DISTANCE;
        }
        return Math.max(MIN_FREE_AIR_SELECTION_DISTANCE, Math.min(MAX_FREE_AIR_SELECTION_DISTANCE, airDistance));
    }

    public static ScannerCheck evaluateScannerContext(
            boolean holdingScannerInMainHand,
            boolean projecting,
            boolean spectator,
            boolean inVirtualSpace,
            int interfaceTier,
            boolean hasImprintChip
    ) {
        if (!holdingScannerInMainHand) {
            return ScannerCheck.NOT_HOLDING_SCANNER;
        }
        if (projecting || spectator || inVirtualSpace) {
            return ScannerCheck.UNAVAILABLE;
        }
        if (interfaceTier < 2) {
            return ScannerCheck.MISSING_INTERFACE_OR_TIER;
        }
        if (!hasImprintChip) {
            return ScannerCheck.MISSING_CHIP;
        }
        return ScannerCheck.READY;
    }

    public static ScannerAction resolveScannerClick(
            boolean rightClick,
            boolean sneaking,
            boolean hasP1,
            boolean hasP2,
            boolean hasHitBlock
    ) {
        if (!rightClick) {
            if (sneaking) {
                if (hasP2) {
                    return ScannerAction.UNLOCK_P2;
                }
                return hasP1 ? ScannerAction.CANCEL_SELECTION : ScannerAction.PASS;
            }
            return hasHitBlock ? ScannerAction.SET_P1 : ScannerAction.NEED_P1_TARGET;
        }

        if (sneaking) {
            if (!hasP1) {
                return ScannerAction.NEED_P1_FOR_RIGHT_CLICK;
            }
            return hasP2 ? ScannerAction.CONFIRM_IMPRINT : ScannerAction.NEED_P2_BEFORE_IMPRINT;
        }

        return hasP1 ? ScannerAction.SET_P2 : ScannerAction.NEED_P1_FOR_RIGHT_CLICK;
    }

    private static BlockPos clampedAirPos(
            Vec3d eyePos,
            double dx, double dy, double dz,
            double distance,
            int minBuildY,
            int maxBuildY
    ) {
        BlockPos floored = BlockPos.ofFloored(
                eyePos.x + dx * distance,
                eyePos.y + dy * distance,
                eyePos.z + dz * distance
        );
        return clampBlockY(floored, minBuildY, maxBuildY);
    }

    private static BlockPos clampBlockY(BlockPos pos, int minBuildY, int maxBuildY) {
        int safeMin = Math.min(minBuildY, maxBuildY);
        int safeMax = Math.max(minBuildY, maxBuildY);
        int y = Math.max(safeMin, Math.min(safeMax, pos.getY()));
        return y == pos.getY() ? pos : new BlockPos(pos.getX(), y, pos.getZ());
    }

    public static int computeImprintEnergyCost(int nonAirCount) {
        if (nonAirCount <= 0) {
            return 0;
        }
        int steps = (nonAirCount + BLOCKS_PER_ENERGY_STEP - 1) / BLOCKS_PER_ENERGY_STEP;
        return BASE_IMPRINT_ENERGY + steps * ENERGY_PER_STEP;
    }

    public static boolean isExcludedBlockId(Identifier id) {
        return id != null && EXCLUDED_BLOCK_IDS.contains(id.toString());
    }

    /**
     * Computes centered building placement above the slot's surface center and a 1-block glowing border perimeter.
     */
    public static PlacementFootprint computeCenteredPlacement(
            BlockPos slotSurfaceCenter,
            int width,
            int height,
            int depth
    ) {
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        int safeD = Math.max(1, depth);
        int originX = slotSurfaceCenter.getX() - (safeW / 2);
        int originY = slotSurfaceCenter.getY() + 1;
        int originZ = slotSurfaceCenter.getZ() - (safeD / 2);
        return new PlacementFootprint(
                originX,
                originY,
                originZ,
                safeW,
                safeH,
                safeD,
                originX - 1,
                originX + safeW,
                originZ - 1,
                originZ + safeD
        );
    }

    /**
     * Computes comfortable viewing gap in blocks in front of the player's virtual spawn (+Z)
     * before the imprint footprint starts, scaling gently with footprint size.
     */
    public static int computeForwardViewDistance(int width, int depth) {
        int maxFootprint = Math.max(Math.max(1, width), Math.max(1, depth));
        return Math.max(6, Math.min(10, 5 + maxFootprint / 4));
    }

    /**
     * Converts a horizontal yaw angle in degrees to 90-degree clockwise steps matching Mojang BlockRotation:
     * 0 = South (+Z), 1 = West (-X), 2 = North (-Z), 3 = East (+X).
     */
    public static int rotationStepsFromYaw(float yawDegrees) {
        return Math.floorMod(Math.round(yawDegrees / 90.0f), 4);
    }

    public static int rotatedWidth(int width, int depth, int rotationSteps) {
        return (Math.floorMod(rotationSteps, 4) & 1) == 1 ? Math.max(1, depth) : Math.max(1, width);
    }

    public static int rotatedDepth(int width, int depth, int rotationSteps) {
        return (Math.floorMod(rotationSteps, 4) & 1) == 1 ? Math.max(1, width) : Math.max(1, depth);
    }

    /**
     * Rotates local (dx, dz) coordinates within a (width x depth) box by {@code rotationSteps} * 90° clockwise.
     */
    public static int[] rotateLocalXZ(int dx, int dz, int width, int depth, int rotationSteps) {
        int steps = Math.floorMod(rotationSteps, 4);
        return switch (steps) {
            case 1 -> new int[]{depth - 1 - dz, dx};
            case 2 -> new int[]{width - 1 - dx, depth - 1 - dz};
            case 3 -> new int[]{dz, width - 1 - dx};
            default -> new int[]{dx, dz};
        };
    }

    /**
     * Places the reproduced imprint directly ahead (+Z) of the player's spawn at slotSurfaceCenter,
     * centered on X and framed by a 1-block glowing border ring.
     */
    public static PlacementFootprint computeForwardPlacement(
            BlockPos slotSurfaceCenter,
            int width,
            int height,
            int depth
    ) {
        return computeDirectionalForwardPlacement(slotSurfaceCenter, width, height, depth, 0);
    }

    /**
     * Places the rotated imprint directly ahead of the player along their cardinal horizontal direction
     * (0=+Z South, 1=-X West, 2=-Z North, 3=+X East), keeping viewing gap consistent across all orientations.
     */
    public static PlacementFootprint computeDirectionalForwardPlacement(
            BlockPos slotSurfaceCenter,
            int width,
            int height,
            int depth,
            int rotationSteps
    ) {
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        int safeD = Math.max(1, depth);
        int steps = Math.floorMod(rotationSteps, 4);
        int rotW = rotatedWidth(safeW, safeD, steps);
        int rotD = rotatedDepth(safeW, safeD, steps);
        int gap = computeForwardViewDistance(safeW, safeD);

        int cx = slotSurfaceCenter.getX();
        int cy = slotSurfaceCenter.getY();
        int cz = slotSurfaceCenter.getZ();

        int originX;
        int originZ;
        switch (steps) {
            case 1 -> { // West (-X)
                originX = cx - gap - rotW + 1;
                originZ = cz - (rotD / 2);
            }
            case 2 -> { // North (-Z)
                originX = cx - (rotW / 2);
                originZ = cz - gap - rotD + 1;
            }
            case 3 -> { // East (+X)
                originX = cx + gap;
                originZ = cz - (rotD / 2);
            }
            default -> { // South (+Z)
                originX = cx - (rotW / 2);
                originZ = cz + gap;
            }
        }

        return new PlacementFootprint(
                originX,
                cy + 1,
                originZ,
                rotW,
                safeH,
                rotD,
                originX - 1,
                originX + rotW,
                originZ - 1,
                originZ + rotD
        );
    }

    /**
     * Places the reproduced imprint ahead of an arbitrary horizontal anchor (e.g., player's current position)
     * locked to {@code slotSurfaceCenter.getY() + 1}, clamping the build and its 1-block border ring strictly
     * inside {@code slotSurfaceCenter ± personalRadius}.
     */
    public static PlacementFootprint computeClampedForwardPlacement(
            BlockPos slotSurfaceCenter,
            BlockPos anchorPos,
            int width,
            int height,
            int depth,
            int rotationSteps,
            int personalRadius
    ) {
        BlockPos effectiveAnchor = new BlockPos(
                anchorPos != null ? anchorPos.getX() : slotSurfaceCenter.getX(),
                slotSurfaceCenter.getY(),
                anchorPos != null ? anchorPos.getZ() : slotSurfaceCenter.getZ()
        );
        PlacementFootprint raw = computeDirectionalForwardPlacement(
                effectiveAnchor, width, height, depth, rotationSteps
        );
        int safeRadius = Math.max(1, personalRadius);
        int minOriginX = slotSurfaceCenter.getX() - safeRadius + 1;
        int maxOriginX = slotSurfaceCenter.getX() + safeRadius - raw.width();
        int minOriginZ = slotSurfaceCenter.getZ() - safeRadius + 1;
        int maxOriginZ = slotSurfaceCenter.getZ() + safeRadius - raw.depth();

        int clampedX = maxOriginX >= minOriginX
                ? Math.max(minOriginX, Math.min(maxOriginX, raw.originX()))
                : slotSurfaceCenter.getX() - (raw.width() / 2);
        int clampedZ = maxOriginZ >= minOriginZ
                ? Math.max(minOriginZ, Math.min(maxOriginZ, raw.originZ()))
                : slotSurfaceCenter.getZ() - (raw.depth() / 2);

        return new PlacementFootprint(
                clampedX,
                raw.originY(),
                clampedZ,
                raw.width(),
                raw.height(),
                raw.depth(),
                clampedX - 1,
                clampedX + raw.width(),
                clampedZ - 1,
                clampedZ + raw.depth()
        );
    }

    /**
     * Encodes palette indices into a compact VarInt Run-Length byte stream: (runLength - 1, paletteIndex)*.
     */
    public static byte[] encodePaletteIndices(int[] indices) {
        if (indices == null || indices.length == 0) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(indices.length, 4096));
        int i = 0;
        while (i < indices.length) {
            int val = Math.max(0, indices[i]);
            int run = 1;
            while (i + run < indices.length && indices[i + run] == val) {
                run++;
            }
            writeVarInt(out, run - 1);
            writeVarInt(out, val);
            i += run;
        }
        return out.toByteArray();
    }

    /**
     * Decodes a VarInt RLE stream back into the exact flat palette-index array of length {@code expectedVolume}.
     */
    public static int[] decodePaletteIndices(byte[] encoded, int expectedVolume) {
        if (expectedVolume <= 0) {
            return new int[0];
        }
        int[] result = new int[expectedVolume];
        if (encoded == null || encoded.length == 0) {
            return result;
        }
        int[] cursor = {0};
        int outPos = 0;
        while (cursor[0] < encoded.length && outPos < expectedVolume) {
            int runMinusOne = readVarInt(encoded, cursor);
            int val = readVarInt(encoded, cursor);
            if (runMinusOne < 0 || val < 0) {
                break;
            }
            int count = Math.min(expectedVolume - outPos, runMinusOne + 1);
            for (int k = 0; k < count; k++) {
                result[outPos++] = val;
            }
        }
        return result;
    }

    private static void writeVarInt(ByteArrayOutputStream out, int value) {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v & 0x7F);
    }

    private static int readVarInt(byte[] data, int[] cursor) {
        int value = 0;
        int shift = 0;
        while (cursor[0] < data.length) {
            int b = data[cursor[0]++] & 0xFF;
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return value;
            }
            shift += 7;
            if (shift >= 35) {
                return -1;
            }
        }
        return -1;
    }
}
