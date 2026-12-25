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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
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
        public void recallTool(ServerPlayer player, boolean dropIfFull, String messageKey) {
            TelekineticOperationManager.recallTool(player, dropIfFull, messageKey);
        }

        @Override
        public void damageTool(ServerPlayer player, PlayerNeuralComponent comp,
                               TelekineticToolEntity toolEntity, ItemStack toolStack, int amount) {
            TelekineticOperationManager.damageTool(player, comp, toolEntity, toolStack, amount);
        }

        @Override
        public boolean addActionOverload(ServerPlayer player, PlayerNeuralComponent comp) {
            return TelekineticOperationManager.addActionOverload(player, comp);
        }

        @Override
        public boolean consumeActionEnergy(ServerPlayer player, PlayerNeuralComponent comp) {
            return NeuralInterfaceItem.tryConsumeEnergy(player, comp, TelekineticOperationConstants.getActionEnergyCost());
        }
    };

    private TelekineticOperationManager() {
    }

    public static void onServerTickEnd(MinecraftServer server) {
        tickServer(server);
    }

    public static void onPlayerJoin(ServerPlayer player) {
        if (ModComponents.getPlayerNeural(player).hasActiveTool()) {
            recallTool(player, true, null);
        }
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        OPERATION_TELEMETRY_CACHE.remove(player.getUUID());
        recallTool(player, true, null);
    }

    public static void onServerStopping(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            recallTool(player, true, null);
        }
        ACTIVE_SESSIONS.clear();
        OPERATION_TELEMETRY_CACHE.clear();
    }

    public static void onPlayerChangedDimension(ServerPlayer player) {
        recallTool(player, true, null);
    }

    public static void onLivingDeath(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            handlePlayerDeath(player);
        }
    }

    public static void onPlayerRespawn(ServerPlayer newPlayer) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(newPlayer);
        if (comp.hasActiveTool()) {
            PlayerNeuralComponent.PoppedTool popped = comp.popActiveTool();
            if (popped != null && !popped.stack().isEmpty()) {
                newPlayer.getInventory().placeItemBackInInventory(popped.stack());
            }
        }
    }

    public static void onEntityUnload(Entity entity, ServerLevel world) {
        if (entity instanceof TelekineticToolEntity toolEntity) {
            toolEntity.getOwnerUuid().ifPresent(ownerId -> {
                ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
                if (owner != null && toolEntity.getUUID().equals(ModComponents.getPlayerNeural(owner).getActiveToolEntityUuid())) {
                    recallTool(owner, true, null);
                }
            });
        }
    }

    public static void onEquipmentChanged(ServerPlayer player) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.hasActiveTool() && !NeuralInterfaceItem.hasChip(comp.getEquippedInterface(), NeuralChipType.REMOTE_WORK)) {
            recallTool(player, true, null);
        }
    }

    public static void toggleTool(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isConsciousnessDetached()) {
            return;
        }
        if (comp.hasActiveTool() || ACTIVE_SESSIONS.containsKey(player.getUUID())) {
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
            player.displayClientMessage(Component.translatable("message.neurolink.proj_on_cooldown", sec), true);
            return;
        }
        ItemStack mainHand = player.getMainHandItem();
        if (!TelekineticOperationConstants.isSupportedTool(mainHand)) {
            player.displayClientMessage(Component.translatable("message.neurolink.op_unsupported_tool"), true);
            return;
        }
        if (TelekineticOperationConstants.isDurabilityCritical(mainHand)) {
            player.displayClientMessage(Component.translatable("message.neurolink.op_durability_fuse"), true);
            return;
        }
        if (!player.isCreative() && !NeuralInterfaceItem.hasEnergy(equipped, TelekineticOperationConstants.getHoverEnergyCost())) {
            player.displayClientMessage(Component.translatable("message.neurolink.op_no_energy"), true);
            return;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        ServerLevel world = player.serverLevel();
        ItemStack hostedStack = mainHand.copy();
        hostedStack.setCount(1);
        mainHand.shrink(1);

        TelekineticToolEntity toolEntity = new TelekineticToolEntity(ModEntities.TELEKINETIC_TOOL.get(), world);
        ToolSession session = new ToolSession(world.dimension());
        TelekineticTargetResolver.assignTargetFromLook(player, world, hostedStack, maxRange, session);

        Vec3 spawnPos = TelekineticTargetResolver.computeInitialSpawnPos(player, world, session);
        Vec3 initialDesired = session.lockedWorkPos != null ? session.lockedWorkPos : spawnPos;
        toolEntity.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, player.getYRot(), 0.0f);
        toolEntity.setOwnerUuid(player.getUUID());
        toolEntity.setToolStack(hostedStack);
        toolEntity.setTargetPos(session.targetBlockPos);
        toolEntity.setDesiredPosition(initialDesired);
        world.addFreshEntity(toolEntity);

        comp.setActiveTool(hostedStack, toolEntity.getUUID());
        ACTIVE_SESSIONS.put(player.getUUID(), session);
        world.playSound(null, player.blockPosition(), ModSounds.TELEKINESIS_TOOL_DEPLOY.get(),
                SoundSource.PLAYERS, 0.85f, 1.3f);
        player.displayClientMessage(Component.translatable("message.neurolink.op_deployed", hostedStack.getHoverName()), true);
    }

    public static void retargetTool(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isConsciousnessDetached() || !comp.hasActiveTool() || player.isSpectator()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            return;
        }
        ToolSession session = ACTIVE_SESSIONS.get(player.getUUID());
        ServerLevel world = player.serverLevel();
        if (session == null || !session.dimensionKey.equals(world.dimension())) {
            return;
        }
        TelekineticToolEntity toolEntity = findToolEntity(player.getServer(), world.dimension(), comp.getActiveToolEntityUuid());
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
                && toolEntity.position().distanceTo(Vec3.atCenterOf(session.targetBlockPos)) <= 2.25;
        toolEntity.setWorking(immediateWork);
        toolEntity.setReturning(!hasTarget && !immediateWork);
        world.playSound(null, player.blockPosition(), ModSounds.TELEKINESIS_TOOL_RETARGET.get(),
                SoundSource.PLAYERS, 0.55f, 1.55f);
    }

    /**
     * Absolutely idempotent recall: atomically pops and clears CCA state before returning the tool
     * and discarding the world entity, guaranteeing zero item duplication.
     */
    public static void recallTool(ServerPlayer player, boolean dropIfFull, String messageKey) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        PlayerNeuralComponent.PoppedTool popped = comp.popActiveTool();
        ToolSession session = ACTIVE_SESSIONS.remove(player.getUUID());
        if (popped == null && session == null) {
            return;
        }

        MinecraftServer server = player.getServer();
        if (server != null && popped != null && popped.entityUuid() != null) {
            discardToolEntityOnly(server, popped.entityUuid(), session);
        } else if (server != null && session != null) {
            ServerLevel sw = server.getLevel(session.dimensionKey);
            if (sw != null && session.activeCrackPos != null) {
                sw.destroyBlockProgress(-1, session.activeCrackPos, -1);
                session.activeCrackPos = null;
            }
        }
        if (popped != null && !popped.stack().isEmpty()) {
            returnStackToPlayer(player, popped.stack(), dropIfFull);
        }

        OPERATION_TELEMETRY_CACHE.remove(player.getUUID());
        if (!player.hasDisconnected() && player.isAlive()) {
            player.level().playSound(null, player.blockPosition(), ModSounds.TELEKINESIS_TOOL_RECALL.get(),
                    SoundSource.PLAYERS, 0.7f, 0.9f);
            if (messageKey != null) {
                player.displayClientMessage(Component.translatable(messageKey), true);
            }
            NeuralProjectionManager.clearOperationTelemetryCache(player.getUUID());
            ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
        }
    }

    private static void handlePlayerDeath(ServerPlayer player) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (!comp.hasActiveTool()) {
            ACTIVE_SESSIONS.remove(player.getUUID());
            return;
        }
        ToolSession session = ACTIVE_SESSIONS.remove(player.getUUID());
        if (player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            discardToolEntityOnly(player.getServer(), comp.getActiveToolEntityUuid(), session);
            ItemStack stack = comp.getActiveToolStack().copy();
            if (!stack.isEmpty() && player.getInventory().add(stack)) {
                comp.popActiveTool();
            } else {
                comp.setActiveTool(comp.getActiveToolStack(), null);
            }
        } else {
            PlayerNeuralComponent.PoppedTool popped = comp.popActiveTool();
            if (popped != null) {
                discardToolEntityOnly(player.getServer(), popped.entityUuid(), session);
                if (!popped.stack().isEmpty()) {
                    player.spawnAtLocation(popped.stack());
                }
            }
        }
    }

    private static void discardToolEntityOnly(MinecraftServer server, UUID entityId, ToolSession session) {
        if (server == null || entityId == null) {
            return;
        }
        for (ServerLevel sw : server.getAllLevels()) {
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

    private static void returnStackToPlayer(ServerPlayer player, ItemStack stack, boolean dropIfFull) {
        if (stack.isEmpty()) {
            return;
        }
        if (player.getMainHandItem().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            return;
        }
        if (player.getInventory().add(stack)) {
            return;
        }
        if (dropIfFull) {
            player.getInventory().placeItemBackInInventory(stack);
        } else {
            player.spawnAtLocation(stack);
        }
    }

    private static void tickServer(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            tickPlayerTool(server, player);
        }
    }

    private static void tickPlayerTool(MinecraftServer server, ServerPlayer player) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (!comp.hasActiveTool()) {
            ACTIVE_SESSIONS.remove(player.getUUID());
            return;
        }
        if (!player.isAlive() || player.hasDisconnected() || player.isSpectator() || comp.isConsciousnessDetached()) {
            recallTool(player, true, null);
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            recallTool(player, true, null);
            return;
        }
        ToolSession session = ACTIVE_SESSIONS.get(player.getUUID());
        ServerLevel world = player.serverLevel();
        if (session == null || !session.dimensionKey.equals(world.dimension())) {
            recallTool(player, true, null);
            return;
        }
        TelekineticToolEntity toolEntity = findToolEntity(server, world.dimension(), comp.getActiveToolEntityUuid());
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
            world.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS, 0.8f, 1.2f);
            if (nextOverload >= OverloadCalculator.MAX_OVERLOAD) {
                triggerOverloadFuse(player, comp);
            } else {
                recallTool(player, true, "message.neurolink.op_hazard_recall");
            }
            return;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        double distToOwner = toolEntity.position().distanceTo(player.getEyePosition());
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

    private static void sendOperationTelemetryThrottled(ServerPlayer player, float overload) {
        MinecraftServer server = player.getServer();
        int currentTick = server != null ? server.getTickCount() : 0;
        UUID playerUuid = player.getUUID();
        TelemetryThrottle.OperationTelemetrySnapshot next = new TelemetryThrottle.OperationTelemetrySnapshot(overload);
        CachedOperationTelemetry prev = OPERATION_TELEMETRY_CACHE.get(playerUuid);
        if (TelemetryThrottle.shouldSendOperation(
                prev != null ? prev.snapshot() : null, prev != null ? prev.sentTick() : 0, next, currentTick)) {
            OPERATION_TELEMETRY_CACHE.put(playerUuid, new CachedOperationTelemetry(next, currentTick));
            ModNetworking.sendOperationTelemetry(player, overload);
        }
    }

    private static void damageTool(ServerPlayer player, PlayerNeuralComponent comp,
                                   TelekineticToolEntity toolEntity, ItemStack toolStack, int amount) {
        if (player.isCreative() || !toolStack.isDamageableItem()) {
            return;
        }
        if (toolStack.hurt(amount, player.getRandom(), player)) {
            comp.popActiveTool();
            ACTIVE_SESSIONS.remove(player.getUUID());
            toolEntity.discard();
            player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_BREAK,
                    SoundSource.PLAYERS, 0.8f, 1.0f);
            return;
        }
        comp.updateActiveToolStack(toolStack);
        toolEntity.setToolStack(toolStack);
    }

    private static boolean addActionOverload(ServerPlayer player, PlayerNeuralComponent comp) {
        double next = OverloadCalculator.clampOverload(comp.getOverload() + TelekineticOperationConstants.ACTION_OVERLOAD_GAIN);
        comp.setOverload(next);
        if (next >= OverloadCalculator.MAX_OVERLOAD) {
            triggerOverloadFuse(player, comp);
            return true;
        }
        return false;
    }

    private static void triggerOverloadFuse(ServerPlayer player, PlayerNeuralComponent comp) {
        recallTool(player, true, "message.neurolink.op_overload_fuse");
        comp.setOverload(0.0);
        if (player.isAlive() && !player.hasDisconnected()) {
            float dmg = Math.min(TelekineticOperationConstants.OVERLOAD_BACKLASH_DAMAGE, Math.max(0.0f, player.getHealth() - 1.0f));
            if (dmg > 0.0f) {
                player.hurt(player.damageSources().magic(), dmg);
            }
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, false, true));
            player.level().playSound(null, player.blockPosition(), ModSounds.TELEKINESIS_OVERLOAD_FUSE.get(),
                    SoundSource.PLAYERS, 0.7f, 0.8f);
        }
        comp.sync();
        OPERATION_TELEMETRY_CACHE.remove(player.getUUID());
        NeuralProjectionManager.clearOperationTelemetryCache(player.getUUID());
        ModNetworking.sendOperationTelemetry(player, 0.0f);
    }

    private static TelekineticToolEntity findToolEntity(MinecraftServer server, ResourceKey<Level> dim, UUID uuid) {
        if (server == null || uuid == null) {
            return null;
        }
        ServerLevel sw = server.getLevel(dim);
        if (sw == null) {
            return null;
        }
        Entity entity = sw.getEntity(uuid);
        return entity instanceof TelekineticToolEntity toolEntity ? toolEntity : null;
    }
}
