package com.neurolink.logic.telekinesis;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.logic.TelekineticOperationConstants;
import com.neurolink.logic.TelekineticStandbyPlacement;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.TntBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.FlintAndSteelItem;
import net.minecraft.item.HoeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.ShearsItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Executes single-target mining, hoeing, shearing, and flint-and-steel ignition actions,
 * including Mending experience-orb repair and crack-progress state clearing.
 */
public final class TelekineticActionExecutor {
    public interface ActionHost {
        void recallTool(ServerPlayerEntity player, boolean dropIfFull, String messageKey);

        void damageTool(
                ServerPlayerEntity player,
                PlayerNeuralComponent comp,
                TelekineticToolEntity toolEntity,
                ItemStack toolStack,
                int amount
        );

        boolean addActionOverload(ServerPlayerEntity player, PlayerNeuralComponent comp);

        boolean consumeActionEnergy(ServerPlayerEntity player, PlayerNeuralComponent comp);
    }

    private TelekineticActionExecutor() {
    }

    public static void driveToolAction(
            ActionHost host,
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ServerWorld world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            double maxRange
    ) {
        if (session.targetEntityUuid != null && toolStack.getItem() instanceof ShearsItem) {
            Entity target = world.getEntity(session.targetEntityUuid);
            if (!(target instanceof SheepEntity sheep) || !sheep.isAlive() || !sheep.isShearable()) {
                session.targetEntityUuid = null;
                toolEntity.setWorking(false);
                toolEntity.setReturning(true);
                return;
            }
            Vec3d sheepPos = sheep.getPos().add(0.0, 0.8, 0.0);
            toolEntity.setDesiredPosition(sheepPos);
            toolEntity.setWorking(true);
            toolEntity.setReturning(false);
            if (toolEntity.getPos().distanceTo(sheepPos) <= 1.6) {
                if (!host.consumeActionEnergy(player, comp)) {
                    host.recallTool(player, true, "message.neurolink.op_no_energy");
                    return;
                }
                sheep.sheared(SoundCategory.PLAYERS);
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
                    player.getEyePos(),
                    player.getRotationVec(1.0f),
                    player.getYaw(),
                    session.standbySlotIndex,
                    session.standbyRecoveryTicks,
                    TelekineticStandbyPlacement.createWorldClearanceProbe(world, toolEntity)
            );
            session.standbySlotIndex = decision.slotIndex();
            session.standbyRecoveryTicks = decision.recoveryTicks();
            toolEntity.setDesiredPosition(decision.position());
            toolEntity.setWorking(false);
            toolEntity.setTargetPos(null);
            if (toolEntity.isReturning() && toolEntity.getPos().squaredDistanceTo(decision.position()) <= 1.5625) {
                toolEntity.setReturning(false);
            }
            return;
        }

        BlockPos pos = session.targetBlockPos;
        if (Vec3d.ofCenter(pos).distanceTo(player.getEyePos()) > maxRange + 1.0) {
            clearTarget(world, toolEntity, session);
            return;
        }

        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            clearTarget(world, toolEntity, session);
            return;
        }
        if (!TelekineticOperationConstants.canToolModifyBlock(
                world, player, player.interactionManager.getGameMode(), pos, state, toolStack)) {
            clearTarget(world, toolEntity, session);
            return;
        }

        if (session.lockedWorkPos == null) {
            session.lockedWorkPos = TelekineticTargetResolver.computeStandoffPos(player.getEyePos(), pos);
        }
        toolEntity.setDesiredPosition(session.lockedWorkPos);
        toolEntity.setTargetPos(pos);
        toolEntity.setReturning(false);

        if (toolEntity.getPos().distanceTo(Vec3d.ofCenter(pos)) > 2.25) {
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
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ServerWorld world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            BlockPos pos,
            BlockState state
    ) {
        float hardness = state.getHardness(world, pos);
        if (hardness < 0.0f) {
            clearTarget(world, toolEntity, session);
            player.sendMessage(Text.translatable("message.neurolink.op_unbreakable"), true);
            return;
        }

        float delta = computeBlockBreakDelta(world, pos, state, toolStack);
        session.breakProgress += delta;

        int stage = Math.min(9, Math.max(0, (int) (session.breakProgress * 10.0f)));
        world.setBlockBreakingInfo(toolEntity.getId(), pos, stage);
        session.activeCrackPos = pos;

        if (toolEntity.age % 4 == 0) {
            world.playSound(null, pos, state.getSoundGroup().getHitSound(), SoundCategory.BLOCKS, 0.35f, 1.0f);
            Vec3d c = Vec3d.ofCenter(pos);
            world.spawnParticles(ParticleTypes.SCULK_CHARGE_POP, c.x, c.y, c.z, 1, 0.25, 0.25, 0.25, 0.01);
        }

        if (session.breakProgress < 1.0f) {
            return;
        }

        if (!TelekineticTargetResolver.canBreakBlockViaEvents(world, player, pos, state)) {
            clearTarget(world, toolEntity, session);
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return;
        }

        if (!host.consumeActionEnergy(player, comp)) {
            host.recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        clearCrack(world, toolEntity.getId(), session);
        session.breakProgress = 0.0f;

        boolean canHarvest = !state.isToolRequired() || toolStack.isSuitableFor(state);
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (canHarvest) {
            Block.dropStacks(state, world, pos, blockEntity, player, toolStack);
        }
        dropStacksXpWithMending(world, pos, state, toolStack, canHarvest, comp, toolEntity);
        world.breakBlock(pos, false, player);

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
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ServerWorld world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            BlockPos pos,
            BlockState state
    ) {
        if (session.hoeCropMode) {
            if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMature(state)) {
                clearTarget(world, toolEntity, session);
                return;
            }
            if (!TelekineticTargetResolver.canBreakBlockViaEvents(world, player, pos, state)) {
                clearTarget(world, toolEntity, session);
                player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
                return;
            }
            if (!host.consumeActionEnergy(player, comp)) {
                host.recallTool(player, true, "message.neurolink.op_no_energy");
                return;
            }
            Block.dropStacks(state, world, pos, world.getBlockEntity(pos), player, toolStack);
            world.breakBlock(pos, false, player);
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
        int prevDmg = toolStack.getDamage();
        BlockHitResult hit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false);
        ActionResult res = toolStack.useOnBlock(new ItemUsageContext(world, player, Hand.MAIN_HAND, toolStack, hit));
        if (res.isAccepted()) {
            if (player.isCreative()) {
                toolStack.setDamage(prevDmg);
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
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ServerWorld world,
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
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return;
        }
        if (!host.consumeActionEnergy(player, comp)) {
            host.recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        Block.dropStacks(state, world, pos, world.getBlockEntity(pos), player, toolStack);
        world.breakBlock(pos, false, player);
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
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ServerWorld world,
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
            TntBlock.primeTnt(world, pos);
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.REDRAW_ON_MAIN_THREAD);
            host.damageTool(player, comp, toolEntity, toolStack, 1);
            ignited = true;
        } else {
            int prevDmg = toolStack.getDamage();
            Direction side = session.targetSide != null ? session.targetSide : Direction.UP;
            BlockHitResult hit = new BlockHitResult(Vec3d.ofCenter(pos).add(Vec3d.of(side.getVector()).multiply(0.5)), side, pos, false);
            ActionResult res = toolStack.useOnBlock(new ItemUsageContext(world, player, Hand.MAIN_HAND, toolStack, hit));
            if (res.isAccepted()) {
                if (player.isCreative()) {
                    toolStack.setDamage(prevDmg);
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
            ServerWorld world,
            BlockPos pos,
            BlockState state,
            ItemStack toolStack,
            boolean canHarvest,
            PlayerNeuralComponent comp,
            TelekineticToolEntity toolEntity
    ) {
        boolean hasMending = EnchantmentHelper.getLevel(Enchantments.MENDING, toolStack) > 0 && toolStack.isDamaged();
        Set<UUID> existingOrbs = new HashSet<>();
        Box orbBox = new Box(pos).expand(2.0);
        if (hasMending) {
            for (ExperienceOrbEntity orb : world.getEntitiesByClass(ExperienceOrbEntity.class, orbBox, Entity::isAlive)) {
                existingOrbs.add(orb.getUuid());
            }
        }

        state.onStacksDropped(world, pos, toolStack, canHarvest);

        if (hasMending) {
            for (ExperienceOrbEntity orb : world.getEntitiesByClass(ExperienceOrbEntity.class, orbBox, Entity::isAlive)) {
                if (existingOrbs.contains(orb.getUuid()) || !toolStack.isDamaged()) {
                    continue;
                }
                int orbXp = orb.getExperienceAmount();
                int repair = Math.min(orbXp * 2, toolStack.getDamage());
                if (repair > 0) {
                    toolStack.setDamage(toolStack.getDamage() - repair);
                    int usedXp = (repair + 1) / 2;
                    int remainingXp = orbXp - usedXp;
                    Vec3d orbPos = orb.getPos();
                    orb.discard();
                    if (remainingXp > 0) {
                        ExperienceOrbEntity.spawn(world, orbPos, remainingXp);
                    }
                    comp.updateActiveToolStack(toolStack);
                    toolEntity.setToolStack(toolStack);
                }
            }
        }
    }

    private static float computeBlockBreakDelta(ServerWorld world, BlockPos pos, BlockState state, ItemStack toolStack) {
        float hardness = state.getHardness(world, pos);
        if (hardness < 0.0f) {
            return 0.0f;
        }
        if (hardness == 0.0f) {
            return 1.0f;
        }
        boolean canHarvest = !state.isToolRequired() || toolStack.isSuitableFor(state);
        float speed = toolStack.getMiningSpeedMultiplier(state);
        if (speed > 1.0f) {
            int eff = EnchantmentHelper.getLevel(Enchantments.EFFICIENCY, toolStack);
            if (eff > 0) {
                speed += (float) (eff * eff + 1);
            }
        }
        return speed / hardness / (canHarvest ? 30.0f : 100.0f);
    }

    public static void clearTarget(ServerWorld world, TelekineticToolEntity toolEntity, ToolSession session) {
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

    public static void clearCrack(ServerWorld world, int entityId, ToolSession session) {
        if (session.activeCrackPos != null) {
            world.setBlockBreakingInfo(entityId, session.activeCrackPos, -1);
            session.activeCrackPos = null;
        }
    }
}
