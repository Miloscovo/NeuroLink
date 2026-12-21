package com.neurolink.logic;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.Set;

/**
 * Pure, testable rules for sandbox block interaction, placement, breaking,
 * and anti-dupe container/GUI blocking inside Neural Network Space.
 */
public final class VirtualSpaceInteractionRules {
    public static final String NBT_BLOCK_ENTITY_TAG = "BlockEntityTag";
    public static final String NBT_ENTITY_TAG = "EntityTag";

    private static final Set<String> EXTRA_DISALLOWED_PLACEMENT_IDS = Set.of(
            "neurolink:sculk_grid_block",
            "neurolink:sculk_grid_border",
            "minecraft:tnt"
    );

    private static final Set<String> BLOCKED_INTERACTION_IDS = Set.of(
            "neurolink:neural_charger",
            "minecraft:chiseled_bookshelf",
            "minecraft:jukebox",
            "minecraft:decorated_pot",
            "minecraft:campfire",
            "minecraft:soul_campfire",
            "minecraft:composter",
            "minecraft:flower_pot",
            "minecraft:cauldron",
            "minecraft:water_cauldron",
            "minecraft:lava_cauldron",
            "minecraft:powder_snow_cauldron",
            "minecraft:cake",
            "minecraft:beehive",
            "minecraft:bee_nest",
            "minecraft:dragon_egg",
            "minecraft:respawn_anchor",
            "minecraft:ender_chest",
            "minecraft:lectern",
            "minecraft:crafting_table",
            "minecraft:anvil",
            "minecraft:chipped_anvil",
            "minecraft:damaged_anvil",
            "minecraft:enchanting_table",
            "minecraft:grindstone",
            "minecraft:stonecutter",
            "minecraft:loom",
            "minecraft:cartography_table",
            "minecraft:smithing_table",
            "minecraft:fletching_table",
            "minecraft:beacon",
            "minecraft:command_block",
            "minecraft:chain_command_block",
            "minecraft:repeating_command_block",
            "minecraft:structure_block",
            "minecraft:jigsaw"
    );

    public enum RightClickIntent {
        BLOCK_SCANNER,
        BLOCK_CONTAINER_OR_GUI,
        ALLOW_USE_THEN_SANDBOX_PLACE,
        SANDBOX_PLACE_ONLY
    }

    public enum PlacementCheck {
        EMPTY_PASS,
        ALLOW,
        NOT_BLOCK_ITEM,
        DISALLOWED_BLOCK,
        OUT_OF_BOUNDS
    }

    public enum EntryBuildAction {
        KEEP_EXISTING,
        KEEP_CLEARED,
        REPRODUCE_NEW_VERSION
    }

    public enum ResizeFace {
        NORTH("north"),
        SOUTH("south"),
        WEST("west"),
        EAST("east"),
        TOP("top");

        private final String langKeySuffix;

        ResizeFace(String langKeySuffix) {
            this.langKeySuffix = langKeySuffix;
        }

        public String langKeySuffix() {
            return langKeySuffix;
        }
    }

    public record BuildBounds(int originX, int originY, int originZ, int width, int height, int depth) {
        public BuildBounds {
            width = Math.max(1, width);
            height = Math.max(1, height);
            depth = Math.max(1, depth);
        }

        public int maxX() {
            return originX + width - 1;
        }

        public int maxY() {
            return originY + height - 1;
        }

        public int maxZ() {
            return originZ + depth - 1;
        }

        public int borderMinX() {
            return originX - 1;
        }

        public int borderMaxX() {
            return originX + width;
        }

        public int borderMinZ() {
            return originZ - 1;
        }

        public int borderMaxZ() {
            return originZ + depth;
        }

        public boolean contains(BlockPos pos) {
            return pos != null && contains(pos.getX(), pos.getY(), pos.getZ());
        }

        public boolean contains(int x, int y, int z) {
            return x >= originX && x <= maxX()
                    && y >= originY && y <= maxY()
                    && z >= originZ && z <= maxZ();
        }
    }

    public static final float TOP_FACE_PITCH_THRESHOLD = -45.0f;

    private VirtualSpaceInteractionRules() {
    }

    public static boolean isDisallowedPlacementBlockId(Identifier id) {
        if (id == null) {
            return true;
        }
        return SpatialImprintRules.isExcludedBlockId(id)
                || EXTRA_DISALLOWED_PLACEMENT_IDS.contains(id.toString());
    }

    public static boolean isBlockedInteractionBlockId(Identifier id) {
        return id != null && BLOCKED_INTERACTION_IDS.contains(id.toString());
    }

    public static boolean isWithinBuildBounds(BlockPos pos, int slotIndex) {
        return pos != null && isWithinBuildBounds(pos.getX(), pos.getY(), pos.getZ(), slotIndex);
    }

    public static boolean isWithinBuildBounds(int x, int y, int z, int slotIndex) {
        return y >= VirtualSpaceRules.SPAWN_Y
                && y <= VirtualSpaceRules.MAX_ALLOWED_Y
                && VirtualSpaceRules.isWithinPersonalBounds(x + 0.5, z + 0.5, slotIndex);
    }

    public static boolean isWithinActiveBuildBounds(BuildBounds activeBounds, BlockPos pos, int slotIndex) {
        return activeBounds != null
                && pos != null
                && activeBounds.contains(pos)
                && isWithinBuildBounds(pos, slotIndex);
    }

    public static boolean isValidResizedBounds(BuildBounds bounds, int slotIndex) {
        if (bounds == null || bounds.width() < 1 || bounds.height() < 1 || bounds.depth() < 1) {
            return false;
        }
        return isWithinBuildBounds(bounds.originX(), bounds.originY(), bounds.originZ(), slotIndex)
                && isWithinBuildBounds(bounds.maxX(), bounds.maxY(), bounds.maxZ(), slotIndex);
    }

    public static EntryBuildAction resolveEntryBuildAction(
            boolean hasImprint,
            int imprintVersion,
            boolean hasActiveRecord,
            boolean activePresent,
            int activeRenderedVersion
    ) {
        if (!hasImprint) {
            return activePresent ? EntryBuildAction.KEEP_EXISTING : EntryBuildAction.KEEP_CLEARED;
        }
        if (!hasActiveRecord || activeRenderedVersion != imprintVersion) {
            return EntryBuildAction.REPRODUCE_NEW_VERSION;
        }
        return activePresent ? EntryBuildAction.KEEP_EXISTING : EntryBuildAction.KEEP_CLEARED;
    }

    public static ResizeFace resolveResizeFace(float yawDegrees, float pitchDegrees) {
        if (pitchDegrees <= TOP_FACE_PITCH_THRESHOLD) {
            return ResizeFace.TOP;
        }
        return switch (SpatialImprintRules.rotationStepsFromYaw(yawDegrees)) {
            case 1 -> ResizeFace.WEST;
            case 2 -> ResizeFace.NORTH;
            case 3 -> ResizeFace.EAST;
            default -> ResizeFace.SOUTH;
        };
    }

    /**
     * Expands ({@code delta > 0}) or shrinks ({@code delta < 0}) a single face of the reproduction zone,
     * clamping to min 1x1x1 and strictly inside the player's personal slot bounds and y=64..250.
     */
    public static BuildBounds resizeSingleFace(BuildBounds current, ResizeFace face, int delta, int slotIndex) {
        if (current == null || face == null || delta == 0) {
            return current;
        }
        BlockPos slotCenter = VirtualSpaceRules.computeSlotCenter(slotIndex);
        int radius = (int) Math.floor(VirtualSpaceRules.personalRadius());
        int minAllowedX = slotCenter.getX() - radius;
        int maxAllowedX = slotCenter.getX() + radius;
        int minAllowedZ = slotCenter.getZ() - radius;
        int maxAllowedZ = slotCenter.getZ() + radius;
        int maxAllowedY = (int) Math.floor(VirtualSpaceRules.MAX_ALLOWED_Y);

        int minX = current.originX();
        int maxX = current.maxX();
        int minY = current.originY();
        int maxY = current.maxY();
        int minZ = current.originZ();
        int maxZ = current.maxZ();

        switch (face) {
            case EAST -> maxX = clampInt(maxX + delta, minX, maxAllowedX);
            case WEST -> minX = clampInt(minX - delta, minAllowedX, maxX);
            case SOUTH -> maxZ = clampInt(maxZ + delta, minZ, maxAllowedZ);
            case NORTH -> minZ = clampInt(minZ - delta, minAllowedZ, maxZ);
            case TOP -> maxY = clampInt(maxY + delta, minY, maxAllowedY);
        }

        return new BuildBounds(
                minX,
                minY,
                minZ,
                maxX - minX + 1,
                maxY - minY + 1,
                maxZ - minZ + 1
        );
    }

    private static int clampInt(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    public static RightClickIntent resolveRightClickIntent(
            boolean holdingScannerInMainHand,
            boolean blockedTarget,
            boolean shouldCancelInteraction,
            boolean hasAnyHeldItem
    ) {
        if (holdingScannerInMainHand) {
            return RightClickIntent.BLOCK_SCANNER;
        }
        boolean bypassBlockUse = shouldCancelInteraction && hasAnyHeldItem;
        if (bypassBlockUse) {
            return RightClickIntent.SANDBOX_PLACE_ONLY;
        }
        if (blockedTarget) {
            return RightClickIntent.BLOCK_CONTAINER_OR_GUI;
        }
        return RightClickIntent.ALLOW_USE_THEN_SANDBOX_PLACE;
    }

    public static PlacementCheck evaluatePlacement(
            boolean isEmptyStack,
            boolean isBlockItem,
            boolean isFluidModificationItem,
            boolean disallowedBlock,
            boolean insideBounds
    ) {
        if (isEmptyStack) {
            return PlacementCheck.EMPTY_PASS;
        }
        if (!isBlockItem || isFluidModificationItem) {
            return PlacementCheck.NOT_BLOCK_ITEM;
        }
        if (disallowedBlock) {
            return PlacementCheck.DISALLOWED_BLOCK;
        }
        if (!insideBounds) {
            return PlacementCheck.OUT_OF_BOUNDS;
        }
        return PlacementCheck.ALLOW;
    }

    /**
     * Returns a sanitized copy of a placed BlockItem's NBT with container/entity payloads stripped,
     * or {@code null} if nothing remains.
     */
    public static NbtCompound stripUnsafePlacementNbt(NbtCompound source) {
        if (source == null || source.isEmpty()) {
            return null;
        }
        NbtCompound copy = source.copy();
        copy.remove(NBT_BLOCK_ENTITY_TAG);
        copy.remove(NBT_ENTITY_TAG);
        return copy.isEmpty() ? null : copy;
    }
}
