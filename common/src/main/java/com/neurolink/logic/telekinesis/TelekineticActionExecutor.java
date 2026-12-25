package com.neurolink.logic.telekinesis;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.logic.TelekineticOperationConstants;
import com.neurolink.logic.TelekineticStandbyPlacement;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Executes single-target mining, hoeing, shearing, and flint-and-steel ignition actions,
 * including Mending experience-orb repair and crack-progress state clearing.
 */
public final class TelekineticActionExecutor {
    public interface ActionHost {
        void recallTool(ServerPlayer player, boolean dropIfFull, String messageKey);

        void damageTool(
                ServerPlayer player,
                PlayerNeuralComponent comp,
                TelekineticToolEntity toolEntity,
                ItemStack toolStack,
                int amount
        );

        boolean addActionOverload(ServerPlayer player, PlayerNeuralComponent comp);

        boolean consumeActionEnergy(ServerPlayer player, PlayerNeuralComponent comp);
    }

    private TelekineticActionExecutor() {
    }

    public static void driveToolAction(
            ActionHost host,
            ServerPlayer player,
            PlayerNeuralComponent comp,
            ServerLevel world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            double maxRange
    ) {
        if (session.targetEntityUuid != null && toolStack.getItem() instanceof ShearsItem) {
            Entity target = world.getEntity(session.targetEntityUuid);
            if (!(target instanceof Sheep sheep) || !sheep.isAlive() || !sheep.readyForShearing()) {
                session.targetEntityUuid = null;
                toolEntity.setWorking(false);
                toolEntity.setReturning(true);
                return;
            }
            Vec3 sheepPos = sheep.position().add(0.0, 0.8, 0.0);
            toolEntity.setDesiredPosition(sheepPos);
            toolEntity.setWorking(true);
            toolEntity.setReturning(false);
            if (toolEntity.position().distanceTo(sheepPos) <= 1.6) {
                if (!host.consumeActionEnergy(player, comp)) {
                    host.recallTool(player, true, "message.neurolink.op_no_energy");
                    return;
                }
                sheep.shear(SoundSource.PLAYERS);
                host.damageTool(player, comp, toolEntity, toolStack, 1);
                session.targetEntityUuid = null;
                toolEntity.setWorking(false);
                toolEntity.setReturning(true);
                host.addActionOverload(player, comp);
            }
            return;
        }

        if (session.targetBlockPos == null) {
            TelekineticStandbyPlacement.StandbyDecision decision = TelekineticStandbyPlacement.resolveStandbyPosition(
                    player.getEyePosition(),
                    player.getViewVector(1.0f),
                    player.getYRot(),
                    session.standbySlotIndex,
                    session.standbyRecoveryTicks,
                    TelekineticStandbyPlacement.createWorldClearanceProbe(world, toolEntity)
            );
            session.standbySlotIndex = decision.slotIndex();
            session.standbyRecoveryTicks = decision.recoveryTicks();
            toolEntity.setDesiredPosition(decision.position());
            toolEntity.setWorking(false);
            toolEntity.setTargetPos(null);
            if (toolEntity.isReturning() && toolEntity.position().distanceToSqr(decision.position()) <= 1.5625) {
                toolEntity.setReturning(false);
            }
            return;
        }

        BlockPos pos = session.targetBlockPos;
        if (Vec3.atCenterOf(pos).distanceTo(player.getEyePosition()) > maxRange + 1.0) {
            clearTarget(world, toolEntity, session);
            return;
        }

        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            clearTarget(world, toolEntity, session);
            return;
        }
        if (!TelekineticOperationConstants.canToolModifyBlock(
                world, player, player.gameMode.getGameModeForPlayer(), pos, state, toolStack)) {
            clearTarget(world, toolEntity, session);
            return;
        }

        if (session.lockedWorkPos == null) {
            session.lockedWorkPos = TelekineticTargetResolver.computeStandoffPos(player.getEyePosition(), pos);
        }
        toolEntity.setDesiredPosition(session.lockedWorkPos);
        toolEntity.setTargetPos(pos);
        toolEntity.setReturning(false);

        if (toolEntity.position().distanceTo(Vec3.atCenterOf(pos)) > 2.25) {
            toolEntity.setWorking(false);
            return;
        }

        toolEntity.setWorking(true);
        Item item = toolStack.getItem();

        if (item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem) {
            executeMiningTick(host, player, comp, world, toolEntity, session, toolStack, pos, state);
        } else if (item instanceof HoeItem) {
            executeHoeAction(host, player, comp, world, toolEntity, session, toolStack, pos, state);
        } else if (item instanceof ShearsItem) {
            executeShearsBlockAction(host, player, comp, world, toolEntity, session, toolStack, pos, state);
        } else if (item instanceof FlintAndSteelItem) {
            executeFlintAndSteelAction(host, player, comp, world, toolEntity, session, toolStack, pos, state);
        }
    }

    private static void executeMiningTick(
            ActionHost host,
            ServerPlayer player,
            PlayerNeuralComponent comp,
            ServerLevel world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            BlockPos pos,
            BlockState state
    ) {
        float hardness = state.getDestroySpeed(world, pos);
        if (hardness < 0.0f) {
            clearTarget(world, toolEntity, session);
            player.displayClientMessage(Component.translatable("message.neurolink.op_unbreakable"), true);
            return;
        }

        float delta = computeBlockBreakDelta(world, pos, state, toolStack);
        session.breakProgress += delta;

        int stage = Math.min(9, Math.max(0, (int) (session.breakProgress * 10.0f)));
        world.destroyBlockProgress(toolEntity.getId(), pos, stage);
        session.activeCrackPos = pos;

        if (toolEntity.tickCount % 4 == 0) {
            world.playSound(null, pos, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.35f, 1.0f);
            Vec3 c = Vec3.atCenterOf(pos);
            world.sendParticles(ParticleTypes.SCULK_CHARGE_POP, c.x, c.y, c.z, 1, 0.25, 0.25, 0.25, 0.01);
        }

        if (session.breakProgress < 1.0f) {
            return;
        }

        if (!TelekineticTargetResolver.canBreakBlockViaEvents(world, player, pos, state)) {
            clearTarget(world, toolEntity, session);
            player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
            return;
        }

        if (!host.consumeActionEnergy(player, comp)) {
            host.recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        clearCrack(world, toolEntity.getId(), session);
        session.breakProgress = 0.0f;

        boolean canHarvest = !state.requiresCorrectToolForDrops() || toolStack.isCorrectToolForDrops(state);
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (canHarvest) {
            Block.dropResources(state, world, pos, blockEntity, player, toolStack);
        }
        dropStacksXpWithMending(world, pos, state, toolStack, canHarvest, comp, toolEntity);
        world.destroyBlock(pos, false, player);

        if (hardness > 0.0f) {
            host.damageTool(player, comp, toolEntity, toolStack, 1);
        }

        if (!comp.hasActiveTool()) {
            return;
        }

        if (host.addActionOverload(player, comp)) {
            return;
        }

        if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
            host.recallTool(player, true, "message.neurolink.op_durability_fuse");
            return;
        }

        // Single-block operation: clear target and hover idle after breaking 1 block
        clearTarget(world, toolEntity, session);
    }

    private static void executeHoeAction(
            ActionHost host,
            ServerPlayer player,
            PlayerNeuralComponent comp,
            ServerLevel world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            BlockPos pos,
            BlockState state
    ) {
        if (session.hoeCropMode) {
            if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) {
                clearTarget(world, toolEntity, session);
                return;
            }
            if (!TelekineticTargetResolver.canBreakBlockViaEvents(world, player, pos, state)) {
                clearTarget(world, toolEntity, session);
                player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
                return;
            }
            if (!host.consumeActionEnergy(player, comp)) {
                host.recallTool(player, true, "message.neurolink.op_no_energy");
                return;
            }
            Block.dropResources(state, world, pos, world.getBlockEntity(pos), player, toolStack);
            world.destroyBlock(pos, false, player);
            host.damageTool(player, comp, toolEntity, toolStack, 1);
            if (!comp.hasActiveTool() || host.addActionOverload(player, comp)) {
                return;
            }
            if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
                host.recallTool(player, true, "message.neurolink.op_durability_fuse");
                return;
            }
            clearTarget(world, toolEntity, session);
            return;
        }

        if (!TelekineticOperationConstants.isTillableBlock(world, pos, state)) {
            clearTarget(world, toolEntity, session);
            return;
        }
        if (!host.consumeActionEnergy(player, comp)) {
            host.recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        boolean succeeded = false;
        int prevDmg = toolStack.getDamageValue();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        InteractionResult res = toolStack.useOn(new UseOnContext(world, player, InteractionHand.MAIN_HAND, toolStack, hit) {
        });
        if (res.consumesAction()) {
            if (player.isCreative()) {
                toolStack.setDamageValue(prevDmg);
            }
            comp.updateActiveToolStack(toolStack);
            toolEntity.setToolStack(toolStack);
            succeeded = true;
        }

        if (!succeeded) {
            clearTarget(world, toolEntity, session);
            return;
        }
        if (!comp.hasActiveTool() || host.addActionOverload(player, comp)) {
            return;
        }
        if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
            host.recallTool(player, true, "message.neurolink.op_durability_fuse");
            return;
        }

        clearTarget(world, toolEntity, session);
    }

    private static void executeShearsBlockAction(
            ActionHost host,
            ServerPlayer player,
            PlayerNeuralComponent comp,
            ServerLevel world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            BlockPos pos,
            BlockState state
    ) {
        if (!TelekineticOperationConstants.isShearableBlock(state, toolStack)) {
            clearTarget(world, toolEntity, session);
            return;
        }
        if (!TelekineticTargetResolver.canBreakBlockViaEvents(world, player, pos, state)) {
            clearTarget(world, toolEntity, session);
            player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
            return;
        }
        if (!host.consumeActionEnergy(player, comp)) {
            host.recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        Block.dropResources(state, world, pos, world.getBlockEntity(pos), player, toolStack);
        world.destroyBlock(pos, false, player);
        host.damageTool(player, comp, toolEntity, toolStack, 1);

        if (!comp.hasActiveTool() || host.addActionOverload(player, comp)) {
            return;
        }
        if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
            host.recallTool(player, true, "message.neurolink.op_durability_fuse");
            return;
        }

        clearTarget(world, toolEntity, session);
    }

    private static void executeFlintAndSteelAction(
            ActionHost host,
            ServerPlayer player,
            PlayerNeuralComponent comp,
            ServerLevel world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            BlockPos pos,
            BlockState state
    ) {
        if (state.getBlock() instanceof TntBlock && !TelekineticTargetResolver.canBreakBlockViaEvents(world, player, pos, state)) {
            host.recallTool(player, true, "message.neurolink.action_protected");
            return;
        }
        if (!host.consumeActionEnergy(player, comp)) {
            host.recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        boolean ignited = false;
        if (state.getBlock() instanceof TntBlock) {
            TntBlock.explode(world, pos);
            world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_IMMEDIATE);
            host.damageTool(player, comp, toolEntity, toolStack, 1);
            ignited = true;
        } else {
            int prevDmg = toolStack.getDamageValue();
            Direction side = session.targetSide != null ? session.targetSide : Direction.UP;
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.getNormal()).scale(0.5)), side, pos, false);
            InteractionResult res = toolStack.useOn(new UseOnContext(world, player, InteractionHand.MAIN_HAND, toolStack, hit) {
        });
            if (res.consumesAction()) {
                if (player.isCreative()) {
                    toolStack.setDamageValue(prevDmg);
                }
                comp.updateActiveToolStack(toolStack);
                toolEntity.setToolStack(toolStack);
                ignited = true;
            }
        }

        if (ignited && host.addActionOverload(player, comp)) {
            return;
        }
        host.recallTool(player, true, ignited ? "message.neurolink.op_flint_recalled" : null);
    }

    private static void dropStacksXpWithMending(
            ServerLevel world,
            BlockPos pos,
            BlockState state,
            ItemStack toolStack,
            boolean canHarvest,
            PlayerNeuralComponent comp,
            TelekineticToolEntity toolEntity
    ) {
        boolean hasMending = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.MENDING, toolStack) > 0 && toolStack.isDamaged();
        Set<UUID> existingOrbs = new HashSet<>();
        AABB orbBox = new AABB(pos).inflate(2.0);
        if (hasMending) {
            for (ExperienceOrb orb : world.getEntitiesOfClass(ExperienceOrb.class, orbBox, Entity::isAlive)) {
                existingOrbs.add(orb.getUUID());
            }
        }

        state.spawnAfterBreak(world, pos, toolStack, canHarvest);

        if (hasMending) {
            for (ExperienceOrb orb : world.getEntitiesOfClass(ExperienceOrb.class, orbBox, Entity::isAlive)) {
                if (existingOrbs.contains(orb.getUUID()) || !toolStack.isDamaged()) {
                    continue;
                }
                int orbXp = orb.getValue();
                int repair = Math.min(orbXp * 2, toolStack.getDamageValue());
                if (repair > 0) {
                    toolStack.setDamageValue(toolStack.getDamageValue() - repair);
                    int usedXp = (repair + 1) / 2;
                    int remainingXp = orbXp - usedXp;
                    Vec3 orbPos = orb.position();
                    orb.discard();
                    if (remainingXp > 0) {
                        ExperienceOrb.award(world, orbPos, remainingXp);
                    }
                    comp.updateActiveToolStack(toolStack);
                    toolEntity.setToolStack(toolStack);
                }
            }
        }
    }

    private static float computeBlockBreakDelta(ServerLevel world, BlockPos pos, BlockState state, ItemStack toolStack) {
        float hardness = state.getDestroySpeed(world, pos);
        if (hardness < 0.0f) {
            return 0.0f;
        }
        if (hardness == 0.0f) {
            return 1.0f;
        }
        boolean canHarvest = !state.requiresCorrectToolForDrops() || toolStack.isCorrectToolForDrops(state);
        float speed = toolStack.getDestroySpeed(state);
        if (speed > 1.0f) {
            int eff = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_EFFICIENCY, toolStack);
            if (eff > 0) {
                speed += (float) (eff * eff + 1);
            }
        }
        return speed / hardness / (canHarvest ? 30.0f : 100.0f);
    }

    public static void clearTarget(ServerLevel world, TelekineticToolEntity toolEntity, ToolSession session) {
        clearCrack(world, toolEntity.getId(), session);
        boolean wasActiveOrTargeted = toolEntity.isWorking()
                || toolEntity.getTargetPos().isPresent()
                || session.targetEntityUuid != null;
        session.targetBlockPos = null;
        session.lockedWorkPos = null;
        session.targetEntityUuid = null;
        session.breakProgress = 0.0f;
        toolEntity.setTargetPos(null);
        toolEntity.setWorking(false);
        if (wasActiveOrTargeted) {
            toolEntity.setReturning(true);
        }
    }

    public static void clearCrack(ServerLevel world, int entityId, ToolSession session) {
        if (session.activeCrackPos != null) {
            world.destroyBlockProgress(entityId, session.activeCrackPos, -1);
            session.activeCrackPos = null;
        }
    }
}
