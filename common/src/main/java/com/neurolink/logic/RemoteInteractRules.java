package com.neurolink.logic;

import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.mixin.TrapdoorBlockAccessor;
import com.neurolink.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pure block classification, reach, and energy rules for the Tier-2 Remote Interact Chip
 * (combining remote containers/workstations/functional blocks with redstone switches).
 */
public final class RemoteInteractRules {
    public static final double MAX_INTERACT_RANGE = 24.0;
    public static final double MAX_INTERACT_RANGE_SQ = MAX_INTERACT_RANGE * MAX_INTERACT_RANGE;
    public static final int INTERACT_ENERGY_COST = NeuralEnergyRules.REMOTE_INTERACT_COST;

    public enum ConnectorAction {
        PASS_NOT_SNEAKING,
        FAIL_UNAVAILABLE,
        FAIL_MISSING_CHIP,
        FAIL_INVALID_BLOCK,
        BIND_OR_UNBIND
    }

    private RemoteInteractRules() {
    }

    public static double getMaxInteractRange() {
        return NeuroLinkConfigManager.getActive().abilities().remoteInteractMaxRange();
    }

    public static int getInteractEnergyCost() {
        return NeuralEnergyRules.getRemoteInteractCost();
    }

    public static ConnectorAction evaluateConnectorUse(
            boolean sneaking,
            boolean projecting,
            boolean spectator,
            boolean hasRemoteInteractChip,
            boolean bindableBlock
    ) {
        if (!sneaking) {
            return ConnectorAction.PASS_NOT_SNEAKING;
        }
        if (projecting || spectator) {
            return ConnectorAction.FAIL_UNAVAILABLE;
        }
        if (!hasRemoteInteractChip) {
            return ConnectorAction.FAIL_MISSING_CHIP;
        }
        if (!bindableBlock) {
            return ConnectorAction.FAIL_INVALID_BLOCK;
        }
        return ConnectorAction.BIND_OR_UNBIND;
    }

    public static boolean isWithinInteractRangeSq(double squaredDistance) {
        return isWithinRangeSq(squaredDistance, getMaxInteractRange());
    }

    public static boolean isWithinRangeSq(double squaredDistance, double maxRange) {
        return Double.isFinite(squaredDistance)
                && Double.isFinite(maxRange)
                && maxRange > 0.0
                && squaredDistance >= 0.0
                && squaredDistance <= maxRange * maxRange;
    }

    public static boolean isInteractableRedstoneBlock(BlockState state) {
        if (state == null) {
            return false;
        }
        Block block = state.getBlock();
        if (block instanceof LeverBlock || block instanceof ButtonBlock || block instanceof FenceGateBlock) {
            return true;
        }
        if (block instanceof DoorBlock door) {
            return door.type().canOpenByHand();
        }
        if (block instanceof TrapDoorBlock trapdoor) {
            return ((TrapdoorBlockAccessor) trapdoor).neurolink$getBlockSetType().canOpenByHand();
        }
        return false;
    }

    public static boolean isExcludedHazardOrBedBlock(BlockState state) {
        if (state == null) {
            return true;
        }
        Block block = state.getBlock();
        return block instanceof BedBlock
                || block instanceof RespawnAnchorBlock
                || block instanceof DragonEggBlock;
    }

    /**
     * Pure category rule matching whether a block can be targeted remotely.
     */
    public static boolean isTargetCategoryAllowed(
            boolean excludedBlock,
            boolean isRedstoneSwitch,
            boolean poweredButton,
            boolean hasScreenFactory,
            boolean isSpecialGuiBlock,
            boolean isLosslessUtilityBlock,
            boolean isLecternWithBook
    ) {
        if (excludedBlock) {
            return false;
        }
        if (isRedstoneSwitch) {
            return !poweredButton;
        }
        return hasScreenFactory || isSpecialGuiBlock || isLosslessUtilityBlock || isLecternWithBook;
    }

    /**
     * Pure energy deduction rule: GUI blocks only consume NL when a handled screen actually opened;
     * non-GUI blocks consume NL when BlockState.onUse returns an accepted result.
     */
    public static boolean shouldConsumeEnergy(boolean expectsGui, boolean screenOpened, boolean actionAccepted) {
        return expectsGui ? screenOpened : actionAccepted;
    }

    public static boolean isGuiInteractBlock(Level world, BlockPos pos, BlockState state) {
        if (world == null || pos == null || state == null) {
            return false;
        }
        Block block = state.getBlock();
        if (block instanceof EnderChestBlock) {
            return true;
        }
        if (block instanceof LecternBlock) {
            return state.getValue(LecternBlock.HAS_BOOK);
        }
        return state.getMenuProvider(world, pos) != null;
    }

    /**
     * Pure tag-aware evaluation for sight [R] interaction:
     * Blacklist overrides all; extra tag overrides non-blacklisted blocks cleanly.
     */
    public static boolean isSightInteractAllowed(
            boolean blacklistedByTag,
            boolean extraByTag,
            boolean defaultAllowed
    ) {
        return !blacklistedByTag && (extraByTag || defaultAllowed);
    }

    /**
     * Pure tag-aware evaluation for Connector binding:
     * Blacklist always blocks; otherwise GUI-capable blocks remain bindable.
     */
    public static boolean isBindableAllowed(
            boolean blacklistedByTag,
            boolean extraByTag,
            boolean excludedHazardOrBed,
            boolean isRedstoneSwitch,
            boolean isGuiInteract
    ) {
        if (blacklistedByTag) {
            return false;
        }
        if (isRedstoneSwitch) {
            return false;
        }
        if (excludedHazardOrBed) {
            return extraByTag && isGuiInteract;
        }
        return isGuiInteract;
    }

    public static boolean isBindableGuiBlock(Level world, BlockPos pos, BlockState state) {
        if (world == null || pos == null || state == null || state.isAir()) {
            return false;
        }
        boolean blacklisted = state.is(ModTags.Blocks.REMOTE_INTERACT_BLACKLIST);
        boolean extra = state.is(ModTags.Blocks.REMOTE_INTERACT_EXTRA);
        return isBindableAllowed(
                blacklisted,
                extra,
                isExcludedHazardOrBedBlock(state),
                isInteractableRedstoneBlock(state),
                isGuiInteractBlock(world, pos, state)
        );
    }

    public static boolean isRemoteInteractableBlock(Level world, BlockPos pos, BlockState state) {
        if (world == null || pos == null || state == null || state.isAir()) {
            return false;
        }
        boolean blacklisted = state.is(ModTags.Blocks.REMOTE_INTERACT_BLACKLIST);
        if (blacklisted) {
            return false;
        }
        boolean extra = state.is(ModTags.Blocks.REMOTE_INTERACT_EXTRA);
        if (extra) {
            return true;
        }
        Block block = state.getBlock();
        boolean excluded = isExcludedHazardOrBedBlock(state);
        boolean redstone = isInteractableRedstoneBlock(state);
        boolean poweredButton = block instanceof ButtonBlock && state.getValue(ButtonBlock.POWERED);
        boolean specialGui = block instanceof EnderChestBlock;
        boolean lecternWithBook = block instanceof LecternBlock && state.getValue(LecternBlock.HAS_BOOK);
        boolean utility = block instanceof NoteBlock || block instanceof BellBlock;
        boolean hasFactory = !(block instanceof LecternBlock) && state.getMenuProvider(world, pos) != null;

        boolean defaultAllowed = isTargetCategoryAllowed(
                excluded,
                redstone,
                poweredButton,
                hasFactory,
                specialGui,
                utility,
                lecternWithBook
        );
        return isSightInteractAllowed(false, false, defaultAllowed);
    }
}
