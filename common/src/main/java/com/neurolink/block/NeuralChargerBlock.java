package com.neurolink.block;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralRenderMath;
import com.neurolink.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Precision Docking Station block converting redstone/amethyst fuel into NeuroLink energy
 * to recharge docked Neural Interfaces, supporting GUI access, Shift+Right-Click quick dock/retrieve,
 * hopper automation, and comparator readouts.
 */
public class NeuralChargerBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty CHARGING = BooleanProperty.create("charging");

    private static final double[][] NORTH_BOXES = {
            {1.0, 0.0, 1.0, 15.0, 2.0, 15.0},     // Pedestal base foot
            {1.5, 2.0, 1.3, 14.5, 6.8, 14.6},     // Main body, corner pillars, front bezel, rear heatsink, deck bevel
            {4.0, 6.8, 4.0, 12.0, 7.6, 12.0},     // Magnetic pad well & induction core
            {1.0, 2.0, 6.0, 3.0, 6.5, 10.0},      // Left flush terminal
            {13.0, 2.0, 6.0, 15.0, 6.5, 10.0}     // Right flush terminal
    };

    private static final Map<Direction, VoxelShape> SHAPES_BY_FACING = buildShapesByFacing();

    public NeuralChargerBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any()
                .setValue(FACING, Direction.NORTH)
                .setValue(CHARGING, false));
    }

    public static InteractionResult onUseBlock(Player player, Level world, InteractionHand hand, BlockHitResult hitResult) {
        if (player.isSpectator() || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        BlockPos pos = hitResult.getBlockPos();
        if (!(world.getBlockState(pos).getBlock() instanceof NeuralChargerBlock)) {
            return InteractionResult.PASS;
        }
        return tryQuickDockOrRetrieve(world, pos, player, hand);
    }

    public static InteractionResult tryQuickDockOrRetrieve(Level world, BlockPos pos, Player player, InteractionHand hand) {
        if (!(world.getBlockEntity(pos) instanceof NeuralChargerBlockEntity charger)) {
            return InteractionResult.PASS;
        }
        ItemStack docked = charger.getItem(NeuralChargerBlockEntity.SLOT_INTERFACE);
        ItemStack held = player.getItemInHand(hand);

        if (docked.isEmpty() && held.getItem() instanceof NeuralInterfaceItem) {
            if (!world.isClientSide) {
                ItemStack placed = held.copy();
                placed.setCount(1);
                charger.setItem(NeuralChargerBlockEntity.SLOT_INTERFACE, placed);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                world.playSound(null, pos, SoundEvents.ARMOR_EQUIP_NETHERITE,
                        SoundSource.BLOCKS, 0.7f, 1.25f);
            }
            return InteractionResult.SUCCESS;
        }

        if (!docked.isEmpty() && held.getItem() instanceof NeuralInterfaceItem) {
            return InteractionResult.FAIL;
        }

        if (!docked.isEmpty() && held.isEmpty() && hand == InteractionHand.MAIN_HAND) {
            if (!world.isClientSide) {
                ItemStack removed = charger.removeItemNoUpdate(NeuralChargerBlockEntity.SLOT_INTERFACE);
                player.setItemInHand(hand, removed);
                world.playSound(null, pos, SoundEvents.ITEM_PICKUP,
                        SoundSource.BLOCKS, 0.55f, 1.15f);
            }
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }

    private static Map<Direction, VoxelShape> buildShapesByFacing() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            VoxelShape combined = Shapes.empty();
            for (double[] box : NORTH_BOXES) {
                double[] rotated = NeuralRenderMath.rotateBlockBoxFromNorth(dir, box);
                combined = Shapes.or(
                        combined,
                        Block.box(rotated[0], rotated[1], rotated[2], rotated[3], rotated[4], rotated[5])
                );
            }
            map.put(dir, combined.optimize());
        }
        return Map.copyOf(map);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES_BY_FACING.getOrDefault(state.getValue(FACING), SHAPES_BY_FACING.get(Direction.NORTH));
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CHARGING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(CHARGING, false);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NeuralChargerBlockEntity(pos, state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (world.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        MenuProvider factory = state.getMenuProvider(world, pos);
        if (factory != null) {
            player.openMenu(factory);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof NeuralChargerBlockEntity charger) {
                Containers.dropContents(world, pos, charger);
                world.updateNeighbourForOutputSignal(pos, this);
            }
            super.onRemove(state, world, pos, newState, moved);
        }
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level world, BlockPos pos) {
        if (world.getBlockEntity(pos) instanceof NeuralChargerBlockEntity charger) {
            return charger.getComparatorOutput();
        }
        return 0;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        return world.isClientSide ? null : createTickerHelper(type, ModBlocks.CHARGER_BLOCK_ENTITY.get(), NeuralChargerBlockEntity::tick);
    }
}
