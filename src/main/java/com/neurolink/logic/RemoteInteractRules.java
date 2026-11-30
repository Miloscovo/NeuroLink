package com.neurolink.logic;

import com.neurolink.mixin.TrapdoorBlockAccessor;
import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Pure block classification, reach, and energy rules for the Tier-2 Remote Interact Chip
 * (combining remote containers/workstations/functional blocks with redstone switches).
 */
public final class RemoteInteractRules {
    public static final double MAX_INTERACT_RANGE = 24.0;
    public static final double MAX_INTERACT_RANGE_SQ = MAX_INTERACT_RANGE * MAX_INTERACT_RANGE;
    public static final int INTERACT_ENERGY_COST = NeuralEnergyRules.REMOTE_INTERACT_COST;

    private RemoteInteractRules() {
    }

    public static boolean isWithinInteractRangeSq(double squaredDistance) {
        return Double.isFinite(squaredDistance) && squaredDistance >= 0.0 && squaredDistance <= MAX_INTERACT_RANGE_SQ;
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
            return door.getBlockSetType().canOpenByHand();
        }
        if (block instanceof TrapdoorBlock trapdoor) {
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

    public static boolean isGuiInteractBlock(World world, BlockPos pos, BlockState state) {
        if (world == null || pos == null || state == null) {
            return false;
        }
        Block block = state.getBlock();
        if (block instanceof EnderChestBlock) {
            return true;
        }
        if (block instanceof LecternBlock) {
            return state.get(LecternBlock.HAS_BOOK);
        }
        return state.createScreenHandlerFactory(world, pos) != null;
    }

    public static boolean isRemoteInteractableBlock(World world, BlockPos pos, BlockState state) {
        if (world == null || pos == null || state == null || state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        boolean excluded = isExcludedHazardOrBedBlock(state);
        boolean redstone = isInteractableRedstoneBlock(state);
        boolean poweredButton = block instanceof ButtonBlock && state.get(ButtonBlock.POWERED);
        boolean specialGui = block instanceof EnderChestBlock;
        boolean lecternWithBook = block instanceof LecternBlock && state.get(LecternBlock.HAS_BOOK);
        boolean utility = block instanceof NoteBlock || block instanceof BellBlock;
        boolean hasFactory = !(block instanceof LecternBlock) && state.createScreenHandlerFactory(world, pos) != null;

        return isTargetCategoryAllowed(
                excluded,
                redstone,
                poweredButton,
                hasFactory,
                specialGui,
                utility,
                lecternWithBook
        );
    }
}
