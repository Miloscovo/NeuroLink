package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.telekinesis.TelekineticActionExecutor;
import com.neurolink.logic.telekinesis.TelekineticTargetResolver;
import com.neurolink.logic.telekinesis.ToolSession;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModSounds;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Facade managing remote single-target telekinetic tool lifecycle, event registration,
 * telemetry throttling, hazard/overload fuses, and idempotent anti-dupe recall.
 */
public final class TelekineticOperationManager {
    private record CachedOperationTelemetry(TelemetryThrottle.OperationTelemetrySnapshot snapshot, int sentTick) {
    }

    private static final Map<UUID, ToolSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, CachedOperationTelemetry> OPERATION_TELEMETRY_CACHE = new ConcurrentHashMap<>();

    private static final TelekineticActionExecutor.ActionHost ACTION_HOST = new TelekineticActionExecutor.ActionHost() {
        @Override
        public void recallTool(ServerPlayerEntity player, boolean dropIfFull, String messageKey) {
            TelekineticOperationManager.recallTool(player, dropIfFull, messageKey);
        }

        @Override
        public void damageTool(ServerPlayerEntity player, PlayerNeuralComponent comp,
                               TelekineticToolEntity toolEntity, ItemStack toolStack, int amount) {
            TelekineticOperationManager.damageTool(player, comp, toolEntity, toolStack, amount);
        }

        @Override
        public boolean addActionOverload(ServerPlayerEntity player, PlayerNeuralComponent comp) {
            return TelekineticOperationManager.addActionOverload(player, comp);
        }

        @Override
        public boolean consumeActionEnergy(ServerPlayerEntity player, PlayerNeuralComponent comp) {
            return NeuralInterfaceItem.tryConsumeEnergy(player, comp, TelekineticOperationConstants.getActionEnergyCost());
        }
    };

    private TelekineticOperationManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(TelekineticOperationManager::tickServer);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            if (ModComponents.PLAYER_NEURAL.get(handler.player).hasActiveTool()) {
                recallTool(handler.player, true, null);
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
                recallTool(player, true, null));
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
                    if (owner != null && toolEntity.getUuid().equals(ModComponents.PLAYER_NEURAL.get(owner).getActiveToolEntityUuid())) {
                        recallTool(owner, true, null);
                    }
                });
            }
        });
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.hasActiveTool() && !NeuralInterfaceItem.hasChip(comp.getEquippedInterface(), NeuralChipType.REMOTE_WORK)) {
            recallTool(player, true, null);
        }
    }

    public static void toggleTool(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isConsciousnessDetached()) {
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
        TelekineticTargetResolver.assignTargetFromLook(player, world, hostedStack, maxRange, session);

        Vec3d spawnPos = TelekineticTargetResolver.computeInitialSpawnPos(player, world, session);
        Vec3d initialDesired = session.lockedWorkPos != null ? session.lockedWorkPos : spawnPos;
        toolEntity.refreshPositionAndAngles(spawnPos.x, spawnPos.y, spawnPos.z, player.getYaw(), 0.0f);
        toolEntity.setOwnerUuid(player.getUuid());
        toolEntity.setToolStack(hostedStack);
        toolEntity.setTargetPos(session.targetBlockPos);
        toolEntity.setDesiredPosition(initialDesired);
        world.spawnEntity(toolEntity);

        comp.setActiveTool(hostedStack, toolEntity.getUuid());
        ACTIVE_SESSIONS.put(player.getUuid(), session);
        world.playSound(null, player.getBlockPos(), ModSounds.TELEKINESIS_TOOL_DEPLOY,
                SoundCategory.PLAYERS, 0.85f, 1.3f);
        player.sendMessage(Text.translatable("message.neurolink.op_deployed", hostedStack.getName()), true);
    }

    public static void retargetTool(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isConsciousnessDetached() || !comp.hasActiveTool() || player.isSpectator()) {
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
        TelekineticActionExecutor.clearCrack(world, toolEntity.getId(), session);
        session.breakProgress = 0.0f;

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        TelekineticTargetResolver.assignTargetFromLook(player, world, comp.getActiveToolStack(), maxRange, session);
        toolEntity.setTargetPos(session.targetBlockPos);
        boolean hasTarget = session.targetBlockPos != null || session.targetEntityUuid != null;
        boolean immediateWork = session.targetBlockPos != null
                && toolEntity.getPos().distanceTo(Vec3d.ofCenter(session.targetBlockPos)) <= 2.25;
        toolEntity.setWorking(immediateWork);
        toolEntity.setReturning(!hasTarget && !immediateWork);
        world.playSound(null, player.getBlockPos(), ModSounds.TELEKINESIS_TOOL_RETARGET,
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
            discardToolEntityOnly(server, popped.entityUuid(), session);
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

        OPERATION_TELEMETRY_CACHE.remove(player.getUuid());
        if (!player.isDisconnected() && player.isAlive()) {
            player.getWorld().playSound(null, player.getBlockPos(), ModSounds.TELEKINESIS_TOOL_RECALL,
                    SoundCategory.PLAYERS, 0.7f, 0.9f);
            if (messageKey != null) {
                player.sendMessage(Text.translatable(messageKey), true);
            }
            NeuralProjectionManager.clearOperationTelemetryCache(player.getUuid());
            ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
        }
    }

    private static void handlePlayerDeath(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.hasActiveTool()) {
            ACTIVE_SESSIONS.remove(player.getUuid());
            return;
        }
        ToolSession session = ACTIVE_SESSIONS.remove(player.getUuid());
        if (player.getWorld().getGameRules().getBoolean(GameRules.KEEP_INVENTORY)) {
            discardToolEntityOnly(player.getServer(), comp.getActiveToolEntityUuid(), session);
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
                    TelekineticActionExecutor.clearCrack(sw, toolEntity.getId(), session);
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
        if (!player.isAlive() || player.isDisconnected() || player.isSpectator() || comp.isConsciousnessDetached()) {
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
                    comp.getOverload() + TelekineticOperationConstants.HAZARD_OVERLOAD_GAIN);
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

        TelekineticActionExecutor.driveToolAction(ACTION_HOST, player, comp, world, toolEntity, session, toolStack, maxRange);
        if (comp.hasActiveTool()) {
            sendOperationTelemetryThrottled(player, (float) comp.getOverload());
        }
    }

    private static void sendOperationTelemetryThrottled(ServerPlayerEntity player, float overload) {
        MinecraftServer server = player.getServer();
        int currentTick = server != null ? server.getTicks() : 0;
        UUID playerUuid = player.getUuid();
        TelemetryThrottle.OperationTelemetrySnapshot next = new TelemetryThrottle.OperationTelemetrySnapshot(overload);
        CachedOperationTelemetry prev = OPERATION_TELEMETRY_CACHE.get(playerUuid);
        if (TelemetryThrottle.shouldSendOperation(
                prev != null ? prev.snapshot() : null, prev != null ? prev.sentTick() : 0, next, currentTick)) {
            OPERATION_TELEMETRY_CACHE.put(playerUuid, new CachedOperationTelemetry(next, currentTick));
            ModNetworking.sendOperationTelemetry(player, overload);
        }
    }

    private static void damageTool(ServerPlayerEntity player, PlayerNeuralComponent comp,
                                   TelekineticToolEntity toolEntity, ItemStack toolStack, int amount) {
        if (player.isCreative() || !toolStack.isDamageable()) {
            return;
        }
        if (toolStack.damage(amount, player.getRandom(), player)) {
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
            player.getWorld().playSound(null, player.getBlockPos(), ModSounds.TELEKINESIS_OVERLOAD_FUSE,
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
