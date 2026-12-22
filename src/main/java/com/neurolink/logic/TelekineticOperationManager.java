package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModEntities;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages remote single-target telekinetic tool deployment, mining/farming/shearing/ignition
 * execution, durability fuses, hazard overload triggers, and idempotent anti-dupe recall.
 */
public final class TelekineticOperationManager {
    private static final class ToolSession {
        final RegistryKey<World> dimensionKey;
        BlockPos targetBlockPos;
        Vec3d lockedWorkPos;
        Direction targetSide = Direction.UP;
        UUID targetEntityUuid;
        boolean hoeCropMode;
        float breakProgress;
        int hoverTicks;
        BlockPos activeCrackPos;
        int standbySlotIndex;
        int standbyRecoveryTicks;

        ToolSession(RegistryKey<World> dimensionKey) {
            this.dimensionKey = dimensionKey;
        }
    }

    private record CachedOperationTelemetry(
            TelemetryThrottle.OperationTelemetrySnapshot snapshot,
            int sentTick
    ) {
    }

    private static final Map<UUID, ToolSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, CachedOperationTelemetry> OPERATION_TELEMETRY_CACHE = new ConcurrentHashMap<>();

    private TelekineticOperationManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(TelekineticOperationManager::tickServer);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            ServerPlayerEntity player = handler.player;
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            if (comp.hasActiveTool()) {
                recallTool(player, true, null);
            }
        }));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            OPERATION_TELEMETRY_CACHE.remove(handler.player.getUuid());
            recallTool(handler.player, true, null);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
                recallTool(player, true, null);
            }
            ACTIVE_SESSIONS.clear();
            OPERATION_TELEMETRY_CACHE.clear();
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                recallTool(player, true, null)
        );

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) {
                handlePlayerDeath(player);
            }
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(newPlayer);
            if (comp.hasActiveTool()) {
                PlayerNeuralComponent.PoppedTool popped = comp.popActiveTool();
                if (popped != null && !popped.stack().isEmpty()) {
                    newPlayer.getInventory().offerOrDrop(popped.stack());
                }
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof TelekineticToolEntity toolEntity) {
                toolEntity.getOwnerUuid().ifPresent(ownerId -> {
                    ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(ownerId);
                    if (owner != null) {
                        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(owner);
                        if (toolEntity.getUuid().equals(comp.getActiveToolEntityUuid())) {
                            recallTool(owner, true, null);
                        }
                    }
                });
            }
        });
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.hasActiveTool()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            recallTool(player, true, null);
        }
    }

    public static void toggleTool(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting()) {
            return;
        }

        if (comp.hasActiveTool() || ACTIVE_SESSIONS.containsKey(player.getUuid())) {
            recallTool(player, true, "message.neurolink.op_recalled");
            return;
        }
        if (player.isSpectator()) {
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            return;
        }

        if (comp.getProjectionCooldownTicks() > 0) {
            int sec = Math.max(1, (comp.getProjectionCooldownTicks() + 19) / 20);
            player.sendMessage(Text.translatable("message.neurolink.proj_on_cooldown", sec), true);
            return;
        }

        ItemStack mainHand = player.getMainHandStack();
        if (!TelekineticOperationConstants.isSupportedTool(mainHand)) {
            player.sendMessage(Text.translatable("message.neurolink.op_unsupported_tool"), true);
            return;
        }
        if (TelekineticOperationConstants.isDurabilityCritical(mainHand)) {
            player.sendMessage(Text.translatable("message.neurolink.op_durability_fuse"), true);
            return;
        }

        if (!player.isCreative() && !NeuralInterfaceItem.hasEnergy(equipped, TelekineticOperationConstants.getHoverEnergyCost())) {
            player.sendMessage(Text.translatable("message.neurolink.op_no_energy"), true);
            return;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());

        ServerWorld world = player.getServerWorld();
        ItemStack hostedStack = mainHand.copy();
        hostedStack.setCount(1);
        mainHand.decrement(1);

        TelekineticToolEntity toolEntity = new TelekineticToolEntity(ModEntities.TELEKINETIC_TOOL, world);
        ToolSession session = new ToolSession(world.getRegistryKey());

        assignTargetFromLook(player, world, hostedStack, maxRange, session);

        Vec3d spawnPos = computeInitialSpawnPos(player, world, session);
        Vec3d initialDesired = session.lockedWorkPos != null ? session.lockedWorkPos : spawnPos;
        toolEntity.refreshPositionAndAngles(spawnPos.x, spawnPos.y, spawnPos.z, player.getYaw(), 0.0f);
        toolEntity.setOwnerUuid(player.getUuid());
        toolEntity.setToolStack(hostedStack);
        toolEntity.setTargetPos(session.targetBlockPos);
        toolEntity.setDesiredPosition(initialDesired);
        world.spawnEntity(toolEntity);

        comp.setActiveTool(hostedStack, toolEntity.getUuid());
        ACTIVE_SESSIONS.put(player.getUuid(), session);

        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE,
                SoundCategory.PLAYERS, 0.85f, 1.3f);
        player.sendMessage(Text.translatable("message.neurolink.op_deployed", hostedStack.getName()), true);
    }

    public static void retargetTool(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || !comp.hasActiveTool() || player.isSpectator()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            return;
        }

        ToolSession session = ACTIVE_SESSIONS.get(player.getUuid());
        ServerWorld world = player.getServerWorld();
        if (session == null || !session.dimensionKey.equals(world.getRegistryKey())) {
            return;
        }

        TelekineticToolEntity toolEntity = findToolEntity(player.getServer(), world.getRegistryKey(), comp.getActiveToolEntityUuid());
        if (toolEntity == null) {
            return;
        }

        clearCrack(world, toolEntity.getId(), session);
        session.breakProgress = 0.0f;

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        assignTargetFromLook(player, world, comp.getActiveToolStack(), maxRange, session);
        toolEntity.setTargetPos(session.targetBlockPos);
        boolean hasTarget = session.targetBlockPos != null || session.targetEntityUuid != null;
        boolean immediateWork = session.targetBlockPos != null
                && toolEntity.getPos().distanceTo(Vec3d.ofCenter(session.targetBlockPos)) <= 2.25;
        toolEntity.setWorking(immediateWork);
        toolEntity.setReturning(!hasTarget && !immediateWork);

        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 0.55f, 1.55f);
    }

    /**
     * Absolutely idempotent recall: atomically pops and clears CCA state before returning the tool
     * and discarding the world entity, guaranteeing zero item duplication.
     */
    public static void recallTool(ServerPlayerEntity player, boolean dropIfFull, String messageKey) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        PlayerNeuralComponent.PoppedTool popped = comp.popActiveTool();
        ToolSession session = ACTIVE_SESSIONS.remove(player.getUuid());

        if (popped == null && session == null) {
            return;
        }

        MinecraftServer server = player.getServer();
        if (server != null && popped != null && popped.entityUuid() != null) {
            for (ServerWorld sw : server.getWorlds()) {
                Entity found = sw.getEntity(popped.entityUuid());
                if (found instanceof TelekineticToolEntity toolEntity) {
                    if (session != null) {
                        clearCrack(sw, toolEntity.getId(), session);
                    }
                    toolEntity.discard();
                    break;
                }
            }
        } else if (server != null && session != null) {
            ServerWorld sw = server.getWorld(session.dimensionKey);
            if (sw != null && session.activeCrackPos != null) {
                sw.setBlockBreakingInfo(-1, session.activeCrackPos, -1);
                session.activeCrackPos = null;
            }
        }

        if (popped != null && !popped.stack().isEmpty()) {
            returnStackToPlayer(player, popped.stack(), dropIfFull);
        }

        if (!player.isDisconnected() && player.isAlive()) {
            player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.PLAYERS, 0.7f, 0.9f);
            if (messageKey != null) {
                player.sendMessage(Text.translatable(messageKey), true);
            }
            OPERATION_TELEMETRY_CACHE.remove(player.getUuid());
            NeuralProjectionManager.clearOperationTelemetryCache(player.getUuid());
            ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
        } else {
            OPERATION_TELEMETRY_CACHE.remove(player.getUuid());
        }
    }

    private static void handlePlayerDeath(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.hasActiveTool()) {
            ACTIVE_SESSIONS.remove(player.getUuid());
            return;
        }
        ToolSession session = ACTIVE_SESSIONS.remove(player.getUuid());
        boolean keepInventory = player.getWorld().getGameRules().getBoolean(GameRules.KEEP_INVENTORY);

        if (keepInventory) {
            UUID entityId = comp.getActiveToolEntityUuid();
            discardToolEntityOnly(player.getServer(), entityId, session);
            ItemStack stack = comp.getActiveToolStack().copy();
            if (!stack.isEmpty() && player.getInventory().insertStack(stack)) {
                comp.popActiveTool();
            } else {
                comp.setActiveTool(comp.getActiveToolStack(), null);
            }
        } else {
            PlayerNeuralComponent.PoppedTool popped = comp.popActiveTool();
            if (popped != null) {
                discardToolEntityOnly(player.getServer(), popped.entityUuid(), session);
                if (!popped.stack().isEmpty()) {
                    player.dropStack(popped.stack());
                }
            }
        }
    }

    private static void discardToolEntityOnly(MinecraftServer server, UUID entityId, ToolSession session) {
        if (server == null || entityId == null) {
            return;
        }
        for (ServerWorld sw : server.getWorlds()) {
            Entity found = sw.getEntity(entityId);
            if (found instanceof TelekineticToolEntity toolEntity) {
                if (session != null) {
                    clearCrack(sw, toolEntity.getId(), session);
                }
                toolEntity.discard();
                break;
            }
        }
    }

    private static void returnStackToPlayer(ServerPlayerEntity player, ItemStack stack, boolean dropIfFull) {
        if (stack.isEmpty()) {
            return;
        }
        if (player.getMainHandStack().isEmpty()) {
            player.setStackInHand(Hand.MAIN_HAND, stack);
            return;
        }
        if (player.getInventory().insertStack(stack)) {
            return;
        }
        if (dropIfFull) {
            player.getInventory().offerOrDrop(stack);
        } else {
            player.dropStack(stack);
        }
    }

    private static void tickServer(MinecraftServer server) {
        for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
            tickPlayerTool(server, player);
        }
    }

    private static void tickPlayerTool(MinecraftServer server, ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.hasActiveTool()) {
            ACTIVE_SESSIONS.remove(player.getUuid());
            return;
        }

        if (!player.isAlive() || player.isDisconnected() || player.isSpectator() || comp.isProjecting()) {
            recallTool(player, true, null);
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            recallTool(player, true, null);
            return;
        }

        ToolSession session = ACTIVE_SESSIONS.get(player.getUuid());
        ServerWorld world = player.getServerWorld();
        if (session == null || !session.dimensionKey.equals(world.getRegistryKey())) {
            recallTool(player, true, null);
            return;
        }

        TelekineticToolEntity toolEntity = findToolEntity(server, world.getRegistryKey(), comp.getActiveToolEntityUuid());
        if (toolEntity == null || !toolEntity.isAlive()) {
            recallTool(player, true, null);
            return;
        }

        ItemStack toolStack = comp.getActiveToolStack();
        if (toolStack.isEmpty() || !TelekineticOperationConstants.isSupportedTool(toolStack)) {
            recallTool(player, true, null);
            return;
        }

        if (TelekineticOperationConstants.isDurabilityCritical(toolStack)) {
            recallTool(player, true, "message.neurolink.op_durability_fuse");
            return;
        }

        if (toolEntity.consumeHazardTriggered()) {
            double nextOverload = OverloadCalculator.clampOverload(
                    comp.getOverload() + TelekineticOperationConstants.HAZARD_OVERLOAD_GAIN
            );
            comp.setOverload(nextOverload);
            world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_FIRE_EXTINGUISH,
                    SoundCategory.PLAYERS, 0.8f, 1.2f);
            if (nextOverload >= OverloadCalculator.MAX_OVERLOAD) {
                triggerOverloadFuse(player, comp);
            } else {
                recallTool(player, true, "message.neurolink.op_hazard_recall");
            }
            return;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        double distToOwner = toolEntity.getPos().distanceTo(player.getEyePos());
        if (distToOwner > maxRange + TelekineticOperationConstants.RECALL_OVER_RANGE_BUFFER) {
            recallTool(player, true, "message.neurolink.op_out_of_range");
            return;
        }

        double distRatio = Math.min(TelekineticOperationConstants.MAX_TOOL_OVERLOAD_DISTANCE_CLAMP, distToOwner / maxRange);
        double steppedOverload = OverloadCalculator.stepOverload(comp.getOverload(), distRatio, 0.05);
        comp.setOverload(steppedOverload);
        if (steppedOverload >= OverloadCalculator.MAX_OVERLOAD) {
            triggerOverloadFuse(player, comp);
            return;
        }

        session.hoverTicks++;
        if (session.hoverTicks % TelekineticOperationConstants.HOVER_ENERGY_INTERVAL_TICKS == 0
                && !NeuralInterfaceItem.tryConsumeEnergy(player, comp, TelekineticOperationConstants.getHoverEnergyCost())) {
            recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        driveToolAction(player, comp, world, toolEntity, session, toolStack, maxRange);

        if (comp.hasActiveTool()) {
            sendOperationTelemetryThrottled(player, (float) comp.getOverload());
        }
    }

    private static void sendOperationTelemetryThrottled(ServerPlayerEntity player, float overload) {
        MinecraftServer server = player.getServer();
        int currentTick = server != null ? server.getTicks() : 0;
        UUID playerUuid = player.getUuid();
        TelemetryThrottle.OperationTelemetrySnapshot next =
                new TelemetryThrottle.OperationTelemetrySnapshot(overload);
        CachedOperationTelemetry prev = OPERATION_TELEMETRY_CACHE.get(playerUuid);
        if (TelemetryThrottle.shouldSendOperation(
                prev != null ? prev.snapshot() : null,
                prev != null ? prev.sentTick() : 0,
                next,
                currentTick
        )) {
            OPERATION_TELEMETRY_CACHE.put(playerUuid, new CachedOperationTelemetry(next, currentTick));
            ModNetworking.sendOperationTelemetry(player, overload);
        }
    }

    private static void driveToolAction(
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
                if (!consumeActionEnergy(player, comp)) {
                    recallTool(player, true, "message.neurolink.op_no_energy");
                    return;
                }
                sheep.sheared(SoundCategory.PLAYERS);
                damageTool(player, comp, toolEntity, toolStack, 1);
                session.targetEntityUuid = null;
                toolEntity.setWorking(false);
                toolEntity.setReturning(true);
                addActionOverload(player, comp);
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
            session.lockedWorkPos = computeStandoffPos(player.getEyePos(), pos);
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
            executeMiningTick(player, comp, world, toolEntity, session, toolStack, pos, state);
        } else if (item instanceof HoeItem) {
            executeHoeAction(player, comp, world, toolEntity, session, toolStack, pos, state);
        } else if (item instanceof ShearsItem) {
            executeShearsBlockAction(player, comp, world, toolEntity, session, toolStack, pos, state);
        } else if (item instanceof FlintAndSteelItem) {
            executeFlintAndSteelAction(player, comp, world, toolEntity, session, toolStack, pos, state);
        }
    }

    private static void executeMiningTick(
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

        if (!canBreakBlockViaEvents(world, player, pos, state)) {
            clearTarget(world, toolEntity, session);
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return;
        }

        if (!consumeActionEnergy(player, comp)) {
            recallTool(player, true, "message.neurolink.op_no_energy");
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
            damageTool(player, comp, toolEntity, toolStack, 1);
        }

        if (!comp.hasActiveTool()) {
            return;
        }

        if (addActionOverload(player, comp)) {
            return;
        }

        if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
            recallTool(player, true, "message.neurolink.op_durability_fuse");
            return;
        }

        // Single-block operation: clear target and hover idle after breaking 1 block
        clearTarget(world, toolEntity, session);
    }

    private static void executeHoeAction(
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
            if (!canBreakBlockViaEvents(world, player, pos, state)) {
                clearTarget(world, toolEntity, session);
                player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
                return;
            }
            if (!consumeActionEnergy(player, comp)) {
                recallTool(player, true, "message.neurolink.op_no_energy");
                return;
            }
            Block.dropStacks(state, world, pos, world.getBlockEntity(pos), player, toolStack);
            world.breakBlock(pos, false, player);
            damageTool(player, comp, toolEntity, toolStack, 1);
            if (!comp.hasActiveTool() || addActionOverload(player, comp)) {
                return;
            }
            if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
                recallTool(player, true, "message.neurolink.op_durability_fuse");
                return;
            }
            clearTarget(world, toolEntity, session);
            return;
        }

        if (!TelekineticOperationConstants.isTillableBlock(world, pos, state)) {
            clearTarget(world, toolEntity, session);
            return;
        }
        if (!consumeActionEnergy(player, comp)) {
            recallTool(player, true, "message.neurolink.op_no_energy");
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
        if (!comp.hasActiveTool() || addActionOverload(player, comp)) {
            return;
        }
        if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
            recallTool(player, true, "message.neurolink.op_durability_fuse");
            return;
        }

        clearTarget(world, toolEntity, session);
    }

    private static void executeShearsBlockAction(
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
        if (!canBreakBlockViaEvents(world, player, pos, state)) {
            clearTarget(world, toolEntity, session);
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return;
        }
        if (!consumeActionEnergy(player, comp)) {
            recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        Block.dropStacks(state, world, pos, world.getBlockEntity(pos), player, toolStack);
        world.breakBlock(pos, false, player);
        damageTool(player, comp, toolEntity, toolStack, 1);

        if (!comp.hasActiveTool() || addActionOverload(player, comp)) {
            return;
        }
        if (TelekineticOperationConstants.isDurabilityCritical(comp.getActiveToolStack())) {
            recallTool(player, true, "message.neurolink.op_durability_fuse");
            return;
        }

        clearTarget(world, toolEntity, session);
    }

    private static void executeFlintAndSteelAction(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ServerWorld world,
            TelekineticToolEntity toolEntity,
            ToolSession session,
            ItemStack toolStack,
            BlockPos pos,
            BlockState state
    ) {
        if (state.getBlock() instanceof TntBlock && !canBreakBlockViaEvents(world, player, pos, state)) {
            recallTool(player, true, "message.neurolink.action_protected");
            return;
        }
        if (!consumeActionEnergy(player, comp)) {
            recallTool(player, true, "message.neurolink.op_no_energy");
            return;
        }

        boolean ignited = false;
        if (state.getBlock() instanceof TntBlock) {
            TntBlock.primeTnt(world, pos);
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.REDRAW_ON_MAIN_THREAD);
            damageTool(player, comp, toolEntity, toolStack, 1);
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

        if (ignited && addActionOverload(player, comp)) {
            return;
        }
        recallTool(player, true, ignited ? "message.neurolink.op_flint_recalled" : null);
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

    private static void assignTargetFromLook(
            ServerPlayerEntity player,
            ServerWorld world,
            ItemStack toolStack,
            double maxRange,
            ToolSession session
    ) {
        session.targetBlockPos = null;
        session.lockedWorkPos = null;
        session.targetEntityUuid = null;
        session.hoeCropMode = false;

        Vec3d start = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(maxRange));

        BlockHitResult blockHit = world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player
        ));
        double blockDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.squaredDistanceTo(blockHit.getPos())
                : maxRange * maxRange;

        if (toolStack.getItem() instanceof ShearsItem) {
            Vec3d clampedEnd = start.add(look.multiply(Math.sqrt(blockDistSq)));
            Box box = player.getBoundingBox().stretch(look.multiply(maxRange)).expand(1.0);
            EntityHitResult entityHit = ProjectileUtil.raycast(
                    player,
                    start,
                    clampedEnd,
                    box,
                    e -> e instanceof SheepEntity sheep && sheep.isAlive() && sheep.isShearable(),
                    blockDistSq
            );
            if (entityHit != null) {
                session.targetEntityUuid = entityHit.getEntity().getUuid();
                return;
            }
        }

        if (blockHit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = blockHit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!state.isAir()) {
                if (!TelekineticOperationConstants.canToolModifyBlock(
                        world, player, player.interactionManager.getGameMode(), pos, state, toolStack)) {
                    player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
                    return;
                }
                session.targetBlockPos = pos.toImmutable();
                session.lockedWorkPos = computeStandoffPos(player.getEyePos(), session.targetBlockPos);
                session.targetSide = blockHit.getSide();
                session.hoeCropMode = state.getBlock() instanceof CropBlock;
            }
        }
    }

    private static boolean canBreakBlockViaEvents(
            ServerWorld world,
            ServerPlayerEntity player,
            BlockPos pos,
            BlockState state
    ) {
        return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(
                world, player, pos, state, world.getBlockEntity(pos)
        );
    }

    private static Vec3d computeInitialSpawnPos(ServerPlayerEntity player, ServerWorld world, ToolSession session) {
        TelekineticStandbyPlacement.StandbyDecision decision = TelekineticStandbyPlacement.resolveStandbyPosition(
                player.getEyePos(),
                player.getRotationVec(1.0f),
                player.getYaw(),
                0,
                0,
                TelekineticStandbyPlacement.createWorldClearanceProbe(world, player)
        );
        session.standbySlotIndex = decision.slotIndex();
        session.standbyRecoveryTicks = decision.recoveryTicks();
        return decision.position();
    }

    private static Vec3d computeStandoffPos(Vec3d ownerEye, BlockPos targetPos) {
        Vec3d center = Vec3d.ofCenter(targetPos);
        Vec3d dir = ownerEye.subtract(center);
        if (dir.lengthSquared() < 1.0E-4) {
            return center.add(0.0, 1.0, 0.0);
        }
        return center.add(dir.normalize().multiply(TelekineticOperationConstants.WORKING_STANDOFF_DISTANCE));
    }

    private static void clearTarget(ServerWorld world, TelekineticToolEntity toolEntity, ToolSession session) {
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

    private static void clearCrack(ServerWorld world, int entityId, ToolSession session) {
        if (session.activeCrackPos != null) {
            world.setBlockBreakingInfo(entityId, session.activeCrackPos, -1);
            session.activeCrackPos = null;
        }
    }

    private static boolean consumeActionEnergy(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        return NeuralInterfaceItem.tryConsumeEnergy(player, comp, TelekineticOperationConstants.getActionEnergyCost());
    }

    private static void damageTool(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            TelekineticToolEntity toolEntity,
            ItemStack toolStack,
            int amount
    ) {
        if (player.isCreative() || !toolStack.isDamageable()) {
            return;
        }
        boolean broke = toolStack.damage(amount, player.getRandom(), player);
        if (broke) {
            comp.popActiveTool();
            ACTIVE_SESSIONS.remove(player.getUuid());
            toolEntity.discard();
            player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.ENTITY_ITEM_BREAK,
                    SoundCategory.PLAYERS, 0.8f, 1.0f);
            return;
        }
        comp.updateActiveToolStack(toolStack);
        toolEntity.setToolStack(toolStack);
    }

    private static boolean addActionOverload(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        double next = OverloadCalculator.clampOverload(comp.getOverload() + TelekineticOperationConstants.ACTION_OVERLOAD_GAIN);
        comp.setOverload(next);
        if (next >= OverloadCalculator.MAX_OVERLOAD) {
            triggerOverloadFuse(player, comp);
            return true;
        }
        return false;
    }

    private static void triggerOverloadFuse(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        recallTool(player, true, "message.neurolink.op_overload_fuse");
        comp.setOverload(0.0);
        if (player.isAlive() && !player.isDisconnected()) {
            float dmg = Math.min(TelekineticOperationConstants.OVERLOAD_BACKLASH_DAMAGE, Math.max(0.0f, player.getHealth() - 1.0f));
            if (dmg > 0.0f) {
                player.damage(player.getDamageSources().magic(), dmg);
            }
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 0, false, false, true));
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 60, 0, false, false, true));
            player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_SHRIEKER_SHRIEK,
                    SoundCategory.PLAYERS, 0.7f, 0.8f);
        }
        comp.sync();
        OPERATION_TELEMETRY_CACHE.remove(player.getUuid());
        NeuralProjectionManager.clearOperationTelemetryCache(player.getUuid());
        ModNetworking.sendOperationTelemetry(player, 0.0f);
    }

    private static TelekineticToolEntity findToolEntity(MinecraftServer server, RegistryKey<World> dim, UUID uuid) {
        if (server == null || uuid == null) {
            return null;
        }
        ServerWorld sw = server.getWorld(dim);
        if (sw == null) {
            return null;
        }
        Entity entity = sw.getEntity(uuid);
        return entity instanceof TelekineticToolEntity toolEntity ? toolEntity : null;
    }
}
