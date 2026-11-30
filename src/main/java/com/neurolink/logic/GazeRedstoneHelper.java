package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.mixin.TrapdoorBlockAccessor;
import net.minecraft.block.*;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Handles Gaze Redstone Chip remote toggling within 24 blocks along unobstructed line-of-sight.
 */
public final class GazeRedstoneHelper {
    public static final double MAX_GAZE_RANGE = 24.0;

    private GazeRedstoneHelper() {
    }

    public static void tryToggleGazedRedstone(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.GAZE_REDSTONE)) {
            return;
        }

        Vec3d start = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f);
        Vec3d end = start.add(look.multiply(MAX_GAZE_RANGE));

        BlockHitResult hit = player.getWorld().raycast(new RaycastContext(
                start,
                end,
                RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE,
                player
        ));
        if (hit.getType() != HitResult.Type.BLOCK) {
            player.sendMessage(Text.translatable("message.neurolink.gaze_redstone_no_target"), true);
            return;
        }

        BlockPos pos = hit.getBlockPos();
        ServerWorld world = player.getServerWorld();
        BlockState state = world.getBlockState(pos);
        if (!isInteractableRedstoneBlock(state)) {
            player.sendMessage(Text.translatable("message.neurolink.gaze_redstone_no_target"), true);
            return;
        }
        if (state.getBlock() instanceof ButtonBlock && state.get(ButtonBlock.POWERED)) {
            return;
        }
        if (!world.canPlayerModifyAt(player, pos)) {
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return;
        }

        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, NeuralEnergyRules.GAZE_REDSTONE_COST)) {
            player.sendMessage(Text.translatable("message.neurolink.gaze_redstone_no_energy",
                    NeuralEnergyRules.GAZE_REDSTONE_COST), true);
            return;
        }

        state.onUse(world, player, Hand.MAIN_HAND, hit);

        Vec3d center = Vec3d.ofCenter(pos);
        world.spawnParticles(ParticleTypes.SCULK_CHARGE_POP, center.x, center.y + 0.2, center.z,
                8, 0.25, 0.25, 0.25, 0.02);
        world.playSound(null, pos, SoundEvents.BLOCK_SCULK_SENSOR_CLICKING,
                SoundCategory.PLAYERS, 0.8f, 1.4f);
    }

    public static boolean isInteractableRedstoneBlock(BlockState state) {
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
}
