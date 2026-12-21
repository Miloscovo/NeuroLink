package com.neurolink.logic;

import com.neurolink.config.NeuroLinkConfigManager;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.TntBlock;
import net.minecraft.block.pattern.CachedBlockPosition;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

/**
 * Centralized constants and pure validation helpers for the Telekinetic Operation Chip.
 */
public final class TelekineticOperationConstants {
    public static final int MAX_ACTIVE_TOOLS_PER_PLAYER = 1;
    public static final int MAX_BLOCKS_PER_COMMAND = 1;

    public static final double T1_MAX_RANGE = 16.0;
    public static final double T2_MAX_RANGE = 22.0;
    public static final double T3_MAX_RANGE = 28.0;

    public static final double RECALL_OVER_RANGE_BUFFER = 4.0;
    public static final double DEFAULT_HOVER_DISTANCE = 3.0;
    public static final double WORKING_STANDOFF_DISTANCE = 0.85;

    public static final int HOVER_ENERGY_INTERVAL_TICKS = NeuralEnergyRules.TELEKINETIC_HOVER_INTERVAL_TICKS;
    public static final int HOVER_ENERGY_COST = NeuralEnergyRules.TELEKINETIC_HOVER_COST;
    public static final int ACTION_ENERGY_COST = NeuralEnergyRules.TELEKINETIC_ACTION_COST;

    public static final double ACTION_OVERLOAD_GAIN = 2.0;
    public static final double HAZARD_OVERLOAD_GAIN = 25.0;
    public static final double OVERLOAD_THRESHOLD_RATIO = 0.75;
    public static final double MAX_TOOL_OVERLOAD_DISTANCE_CLAMP = 1.6;
    public static final float OVERLOAD_BACKLASH_DAMAGE = 2.0f;

    public static final int DURABILITY_FUSE_REMAINING = 2;

    public static final int HIGHLIGHT_OPTIMAL_COLOR = 0x38D6C6;
    public static final int HIGHLIGHT_WORKING_COLOR = 0x5FE89D;
    public static final int HIGHLIGHT_WARN_COLOR = 0xF5B041;
    public static final int HIGHLIGHT_CRITICAL_COLOR = 0xFF4D4D;

    public static final float OVERLOAD_WARN_THRESHOLD = (float) (OverloadCalculator.MAX_OVERLOAD * OVERLOAD_THRESHOLD_RATIO);
    public static final float OVERLOAD_CRITICAL_THRESHOLD = 90.0f;

    private TelekineticOperationConstants() {
    }

    /**
     * Resolves the client outline RGB color for a floating TelekineticToolEntity based on state and overload.
     */
    public static int resolveToolOutlineColor(boolean working, float overload) {
        if (overload >= OVERLOAD_CRITICAL_THRESHOLD) {
            return HIGHLIGHT_CRITICAL_COLOR;
        }
        if (overload >= OVERLOAD_WARN_THRESHOLD) {
            return HIGHLIGHT_WARN_COLOR;
        }
        return working ? HIGHLIGHT_WORKING_COLOR : HIGHLIGHT_OPTIMAL_COLOR;
    }

    public static double getMaxRange(int interfaceTier) {
        return NeuroLinkConfigManager.getActive().abilities().telekineticWorkRangeForTier(interfaceTier);
    }

    public static int getHoverEnergyCost() {
        return NeuralEnergyRules.getTelekineticHoverCost();
    }

    public static int getActionEnergyCost() {
        return NeuralEnergyRules.getTelekineticActionCost();
    }

    /**
     * Checks whether the given item is one of the 4 supported non-weapon tool classes.
     */
    public static boolean isSupportedTool(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return isSupportedToolClass(stack.getItem().getClass());
    }

    public static boolean isSupportedToolClass(Class<? extends Item> itemClass) {
        if (itemClass == null) {
            return false;
        }
        return PickaxeItem.class.isAssignableFrom(itemClass)
                || AxeItem.class.isAssignableFrom(itemClass)
                || ShovelItem.class.isAssignableFrom(itemClass)
                || HoeItem.class.isAssignableFrom(itemClass)
                || ShearsItem.class.isAssignableFrom(itemClass)
                || FlintAndSteelItem.class.isAssignableFrom(itemClass);
    }

    /**
     * Returns true when a damageable tool has reached the safety fuse threshold (remaining <= 2).
     */
    public static boolean isDurabilityCritical(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return isDurabilityCritical(stack.isDamageable(), stack.getMaxDamage(), stack.getDamage());
    }

    public static boolean isDurabilityCritical(boolean damageable, int maxDamage, int damage) {
        return damageable && (maxDamage - damage) <= DURABILITY_FUSE_REMAINING;
    }

    public static boolean isTillableBlock(BlockView world, BlockPos pos, BlockState state) {
        if (!world.getBlockState(pos.up()).isAir()) {
            return false;
        }
        Block block = state.getBlock();
        return block == Blocks.DIRT
                || block == Blocks.GRASS_BLOCK
                || block == Blocks.DIRT_PATH
                || block == Blocks.COARSE_DIRT
                || block == Blocks.ROOTED_DIRT;
    }

    public static boolean isShearableBlock(BlockState state, ItemStack shears) {
        return shears.isSuitableFor(state)
                || state.isIn(BlockTags.LEAVES)
                || state.isOf(Blocks.COBWEB)
                || state.isOf(Blocks.VINE)
                || state.isOf(Blocks.GLOW_LICHEN)
                || state.isOf(Blocks.GRASS)
                || state.isOf(Blocks.TALL_GRASS)
                || state.isOf(Blocks.FERN)
                || state.isOf(Blocks.LARGE_FERN)
                || state.isOf(Blocks.DEAD_BUSH)
                || state.isOf(Blocks.SEAGRASS);
    }

    /**
     * Checks whether a block is actionable for the given supported tool stack, shared by client HUD previews,
     * client retarget routing, and server action guards.
     */
    public static boolean isSupportedTargetBlock(World world, BlockPos pos, BlockState state, ItemStack toolStack) {
        if (world == null || pos == null || state == null || toolStack == null || toolStack.isEmpty()) {
            return false;
        }
        if (state.isAir() || state.getHardness(world, pos) < 0.0f) {
            return false;
        }
        Item item = toolStack.getItem();
        if (item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem) {
            return true;
        }
        if (item instanceof HoeItem) {
            return (state.getBlock() instanceof CropBlock crop && crop.isMature(state))
                    || isTillableBlock(world, pos, state);
        }
        if (item instanceof ShearsItem) {
            return isShearableBlock(state, toolStack);
        }
        return item instanceof FlintAndSteelItem;
    }

    public static boolean isBlockBreakAction(BlockState state, Item item) {
        if (item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem || item instanceof ShearsItem) {
            return true;
        }
        if (item instanceof HoeItem) {
            return state != null && state.getBlock() instanceof CropBlock;
        }
        if (item instanceof FlintAndSteelItem) {
            return state != null && state.getBlock() instanceof TntBlock;
        }
        return false;
    }

    /**
     * Pure game-mode permission rule used for both client preview filtering and server enforcement.
     */
    public static boolean isGameModeActionAllowed(
            boolean isSpectator,
            boolean restrictedMode,
            boolean allowModifyWorld,
            boolean isBreakAction,
            boolean hasCanDestroy,
            boolean hasCanPlaceOn
    ) {
        if (isSpectator) {
            return false;
        }
        if (!restrictedMode || allowModifyWorld) {
            return true;
        }
        return isBreakAction ? hasCanDestroy : hasCanPlaceOn;
    }

    /**
     * Enforces Spectator, world modification / spawn protection, and Adventure CanDestroy / CanPlaceOn rules
     * against the hosted tool stack rather than the player's current main hand.
     */
    public static boolean canToolModifyBlock(
            World world,
            PlayerEntity player,
            GameMode gameMode,
            BlockPos pos,
            BlockState state,
            ItemStack toolStack
    ) {
        if (world == null || player == null || gameMode == null || pos == null || state == null || toolStack == null || toolStack.isEmpty()) {
            return false;
        }
        if (player.isSpectator() || gameMode == GameMode.SPECTATOR || !world.canPlayerModifyAt(player, pos)) {
            return false;
        }
        if (!gameMode.isBlockBreakingRestricted() || player.canModifyBlocks()) {
            return true;
        }
        Registry<Block> blockRegistry = world.getRegistryManager().get(RegistryKeys.BLOCK);
        CachedBlockPosition cachedPos = new CachedBlockPosition(world, pos, false);
        boolean breakAction = isBlockBreakAction(state, toolStack.getItem());
        return isGameModeActionAllowed(
                false,
                true,
                false,
                breakAction,
                toolStack.canDestroy(blockRegistry, cachedPos),
                toolStack.canPlaceOn(blockRegistry, cachedPos)
        );
    }
}
