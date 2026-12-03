package com.neurolink.block;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralRenderMath;
import com.neurolink.registry.ModBlocks;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Precision Docking Station block converting redstone/amethyst fuel into NeuroLink energy
 * to recharge docked Neural Interfaces, supporting GUI access, Shift+Right-Click quick dock/retrieve,
 * hopper automation, and comparator readouts.
 */
public class NeuralChargerBlock extends BlockWithEntity {
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public static final BooleanProperty CHARGING = BooleanProperty.of("charging");

    private static final double[][] NORTH_BOXES = {
            {1.0, 0.0, 1.0, 15.0, 2.0, 15.0},     // Pedestal base foot
            {1.5, 2.0, 1.3, 14.5, 6.8, 14.6},     // Main body, corner pillars, front bezel, rear heatsink, deck bevel
            {4.0, 6.8, 4.0, 12.0, 7.6, 12.0},     // Magnetic pad well & induction core
            {1.0, 2.0, 6.0, 3.0, 9.5, 10.0},      // Left coil mount
            {13.0, 2.0, 6.0, 15.0, 9.5, 10.0},    // Right coil mount
            {1.4, 9.5, 6.6, 4.2, 13.8, 9.4},      // Left arc probe & emitter tip
            {11.8, 9.5, 6.6, 14.6, 13.8, 9.4}     // Right arc probe & emitter tip
    };

    private static final Map<Direction, VoxelShape> SHAPES_BY_FACING = buildShapesByFacing();

    public NeuralChargerBlock(Settings settings) {
        super(settings);
        setDefaultState(getStateManager().getDefaultState()
                .with(FACING, Direction.NORTH)
                .with(CHARGING, false));
    }

    public static void registerEvents() {
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (player.isSpectator() || !player.isSneaking()) {
                return ActionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            if (!(world.getBlockState(pos).getBlock() instanceof NeuralChargerBlock)) {
                return ActionResult.PASS;
            }
            return tryQuickDockOrRetrieve(world, pos, player, hand);
        });
    }

    public static ActionResult tryQuickDockOrRetrieve(World world, BlockPos pos, PlayerEntity player, Hand hand) {
        if (!(world.getBlockEntity(pos) instanceof NeuralChargerBlockEntity charger)) {
            return ActionResult.PASS;
        }
        ItemStack docked = charger.getStack(NeuralChargerBlockEntity.SLOT_INTERFACE);
        ItemStack held = player.getStackInHand(hand);

        if (docked.isEmpty() && held.getItem() instanceof NeuralInterfaceItem) {
            if (!world.isClient) {
                ItemStack placed = held.copy();
                placed.setCount(1);
                charger.setStack(NeuralChargerBlockEntity.SLOT_INTERFACE, placed);
                if (!player.getAbilities().creativeMode) {
                    held.decrement(1);
                }
                world.playSound(null, pos, SoundEvents.ITEM_ARMOR_EQUIP_NETHERITE,
                        SoundCategory.BLOCKS, 0.7f, 1.25f);
            }
            return ActionResult.SUCCESS;
        }

        if (!docked.isEmpty() && held.getItem() instanceof NeuralInterfaceItem) {
            return ActionResult.FAIL;
        }

        if (!docked.isEmpty() && held.isEmpty() && hand == Hand.MAIN_HAND) {
            if (!world.isClient) {
                ItemStack removed = charger.removeStack(NeuralChargerBlockEntity.SLOT_INTERFACE);
                player.setStackInHand(hand, removed);
                world.playSound(null, pos, SoundEvents.ENTITY_ITEM_PICKUP,
                        SoundCategory.BLOCKS, 0.55f, 1.15f);
            }
            return ActionResult.SUCCESS;
        }

        return ActionResult.PASS;
    }

    private static Map<Direction, VoxelShape> buildShapesByFacing() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        for (Direction dir : Direction.Type.HORIZONTAL) {
            VoxelShape combined = VoxelShapes.empty();
            for (double[] box : NORTH_BOXES) {
                double[] rotated = NeuralRenderMath.rotateBlockBoxFromNorth(dir, box);
                combined = VoxelShapes.union(
                        combined,
                        Block.createCuboidShape(rotated[0], rotated[1], rotated[2], rotated[3], rotated[4], rotated[5])
                );
            }
            map.put(dir, combined.simplify());
        }
        return Map.copyOf(map);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPES_BY_FACING.getOrDefault(state.get(FACING), SHAPES_BY_FACING.get(Direction.NORTH));
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return getOutlineShape(state, world, pos, context);
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, CHARGING);
    }

    @Nullable
    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState()
                .with(FACING, ctx.getHorizontalPlayerFacing().getOpposite())
                .with(CHARGING, false);
    }

    @Override
    public BlockState rotate(BlockState state, BlockRotation rotation) {
        return state.with(FACING, rotation.rotate(state.get(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, BlockMirror mirror) {
        return state.rotate(mirror.getRotation(state.get(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new NeuralChargerBlockEntity(pos, state);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (world.isClient) {
            return ActionResult.SUCCESS;
        }
        NamedScreenHandlerFactory factory = state.createScreenHandlerFactory(world, pos);
        if (factory != null) {
            player.openHandledScreen(factory);
        }
        return ActionResult.CONSUME;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock())) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof NeuralChargerBlockEntity charger) {
                ItemScatterer.spawn(world, pos, charger);
                world.updateComparators(pos, this);
            }
            super.onStateReplaced(state, world, pos, newState, moved);
        }
    }

    @Override
    public boolean hasComparatorOutput(BlockState state) {
        return true;
    }

    @Override
    public int getComparatorOutput(BlockState state, World world, BlockPos pos) {
        if (world.getBlockEntity(pos) instanceof NeuralChargerBlockEntity charger) {
            return charger.getComparatorOutput();
        }
        return 0;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        return world.isClient ? null : checkType(type, ModBlocks.CHARGER_BLOCK_ENTITY, NeuralChargerBlockEntity::tick);
    }
}
