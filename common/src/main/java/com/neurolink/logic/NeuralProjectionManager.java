package com.neurolink.logic;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages consciousness projection lifecycle: body proxy spawning, 1x1 chunk loading tickets,
 * soul-companion state synchronization, energy maintenance, overload accumulation, and idempotent cleanup.
 */
public final class NeuralProjectionManager {
    public static final TicketType<ChunkPos> BODY_TICKET = TicketType.create(
            "neurolink_body",
            Comparator.comparingLong(ChunkPos::toLong)
    );
    public static final int BACKLASH_COOLDOWN_TICKS = 300; // 15s
    public static final int OUT_OF_RANGE_MAX_TICKS = 60;   // 3s

    private record BodyTicketRecord(ResourceKey<Level> worldKey, ChunkPos chunkPos, Vec3 fallbackPos, float yaw, boolean fromStealth) {
    }

    private record CachedProjectionTelemetry(
            TelemetryThrottle.ProjectionTelemetrySnapshot snapshot,
            int sentTick
    ) {
    }

    private record CachedOperationTelemetry(
            TelemetryThrottle.OperationTelemetrySnapshot snapshot,
            int sentTick
    ) {
    }

    private static final Map<UUID, BodyTicketRecord> ACTIVE_TICKETS = new ConcurrentHashMap<>();
    private static final Map<UUID, CachedProjectionTelemetry> PROJECTION_TELEMETRY_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, CachedOperationTelemetry> OPERATION_TELEMETRY_CACHE = new ConcurrentHashMap<>();

    private NeuralProjectionManager() {
    }

    public static void clearOperationTelemetryCache(UUID playerUuid) {
        if (playerUuid != null) {
            OPERATION_TELEMETRY_CACHE.remove(playerUuid);
        }
    }

    public static void onServerTickEnd(MinecraftServer server) {
        tickAllPlayers(server);
    }

    public static void onPlayerJoin(ServerPlayer player) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isStealthing()) {
            ConsciousnessStealthManager.stopStealth(player, false);
        } else if (comp.isProjecting() || comp.getBodyEntityUuid() != null) {
            disconnectProjection(player, false);
        }
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        UUID playerUuid = player.getUUID();
        PROJECTION_TELEMETRY_CACHE.remove(playerUuid);
        OPERATION_TELEMETRY_CACHE.remove(playerUuid);
        disconnectProjection(player, false);
    }

    public static void onServerStopping(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            disconnectProjection(player, false);
        }
        ACTIVE_TICKETS.clear();
        PROJECTION_TELEMETRY_CACHE.clear();
        OPERATION_TELEMETRY_CACHE.clear();
    }

    public static void onPlayerChangedDimension(ServerPlayer player) {
        disconnectProjection(player, false);
    }

    public static void onLivingDeath(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            disconnectProjection(player, false);
            handlePlayerDeathDrop(player);
        } else if (entity instanceof NeuralBodyEntity body && body.level() instanceof ServerLevel sw) {
            body.getOwnerUuid().ifPresent(uuid -> {
                ServerPlayer owner = sw.getServer().getPlayerList().getPlayer(uuid);
                if (owner != null) {
                    disconnectProjection(owner, false);
                }
            });
        } else if (entity instanceof Mob mob && mob.level() instanceof ServerLevel sw) {
            MobNeuralComponent mobComp = ModComponents.getMobNeural(mob);
            if (mobComp.isControlledByPlayer() && mobComp.getOwnerUuid() != null) {
                ServerPlayer owner = sw.getServer().getPlayerList().getPlayer(mobComp.getOwnerUuid());
                if (owner != null) {
                    PlayerNeuralComponent pComp = ModComponents.getPlayerNeural(owner);
                    if (pComp.isProjecting() && mob.getUUID().equals(pComp.getPossessedEntityUuid())) {
                        disconnectProjection(owner, true);
                    }
                }
            }
        }
    }

    public static void onEntityUnload(Entity entity, ServerLevel world) {
        if (entity instanceof Mob mob) {
            MobNeuralComponent mobComp = ModComponents.getMobNeural(mob);
            if (mobComp.isControlledByPlayer() && mobComp.getOwnerUuid() != null) {
                ServerPlayer owner = world.getServer().getPlayerList().getPlayer(mobComp.getOwnerUuid());
                if (owner != null) {
                    boolean died = !mob.isAlive() || mob.getRemovalReason() == Entity.RemovalReason.KILLED;
                    disconnectProjection(owner, died);
                }
            }
        }
    }

    private static void handlePlayerDeathDrop(ServerPlayer player) {
        if (player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!equipped.isEmpty()) {
            player.spawnAtLocation(equipped.copy());
            comp.setEquippedInterface(ItemStack.EMPTY);
        }
    }

    public static void onEquipmentChanged(ServerPlayer player) {
        TelekineticOperationManager.onEquipmentChanged(player);
        ProjectileTrackingManager.onEquipmentChanged(player);
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (!comp.isProjecting()) {
            return;
        }
        if (!isEquipmentValidForCurrentProjection(player, comp)) {
            disconnectProjection(player, false);
        }
    }

    private static boolean isEquipmentValidForCurrentProjection(ServerPlayer player, PlayerNeuralComponent comp) {
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface) || !iface.supportsProjection()) {
            return false;
        }
        UUID mobUuid = comp.getPossessedEntityUuid();
        if (mobUuid == null) {
            return false;
        }
        Entity target = player.serverLevel().getEntity(mobUuid);
        if (!(target instanceof Mob mob) || !mob.isAlive()) {
            return false;
        }
        NeuralChipType needed = NeuralProjectionRules.requiredChipForMob(mob);
        return needed != null && NeuralInterfaceItem.hasChip(equipped, needed);
    }

    public static void startRemoteProjection(ServerPlayer player, int targetEntityId) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isProjecting()) {
            return;
        }
        boolean fromStealth = comp.isStealthing();
        ConsciousnessStealthManager.HandoffBody stealthAnchor = null;
        if (fromStealth) {
            stealthAnchor = ConsciousnessStealthManager.peekSessionAnchor(player);
            if (stealthAnchor == null || !player.serverLevel().dimension().equals(stealthAnchor.worldKey())) {
                player.displayClientMessage(Component.translatable("message.neurolink.proj_blocked_stealthing"), true);
                return;
            }
            Entity existingBody = player.serverLevel().getEntity(stealthAnchor.bodyUuid());
            if (!(existingBody instanceof NeuralBodyEntity) || !existingBody.isAlive()) {
                player.displayClientMessage(Component.translatable("message.neurolink.proj_blocked_stealthing"), true);
                return;
            }
        }

        if (comp.getProjectionCooldownTicks() > 0) {
            int sec = Math.max(1, (comp.getProjectionCooldownTicks() + 19) / 20);
            player.displayClientMessage(Component.translatable("message.neurolink.proj_on_cooldown", sec), true);
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface) || !iface.supportsProjection()) {
            player.displayClientMessage(Component.translatable("message.neurolink.proj_need_t2"), true);
            return;
        }

        if (!player.isCreative() && NeuralInterfaceItem.getEnergy(equipped) <= 0) {
            player.displayClientMessage(Component.translatable("message.neurolink.proj_no_energy"), true);
            return;
        }

        ServerLevel world = player.serverLevel();
        Mob mob = resolveRemoteTargetMob(player, world, targetEntityId);
        if (mob == null) {
            player.displayClientMessage(Component.translatable("message.neurolink.proj_no_target"), true);
            return;
        }

        MobNeuralComponent mobComp = ModComponents.getMobNeural(mob);
        NeuralProjectionRules.TargetCheckResult check = NeuralProjectionRules.evaluateMobTarget(
                equipped,
                mob,
                player.getUUID(),
                mobComp.isControlledByPlayer(),
                mobComp.getOwnerUuid()
        );
        switch (check) {
            case NOT_SUPPORTED -> {
                player.displayClientMessage(Component.translatable("message.neurolink.proj_unsupported_mob"), true);
                return;
            }
            case NO_INTERFACE_OR_POWER -> {
                player.displayClientMessage(Component.translatable("message.neurolink.proj_no_energy"), true);
                return;
            }
            case NEED_HIGHER_TIER -> {
                NeuralChipType needed = NeuralProjectionRules.requiredChipForMob(mob);
                player.displayClientMessage(Component.translatable("message.neurolink.need_chip_tier", needed != null ? needed.tier() : 3), true);
                return;
            }
            case MISSING_CHIP -> {
                NeuralChipType needed = NeuralProjectionRules.requiredChipForMob(mob);
                player.displayClientMessage(Component.translatable("message.neurolink.proj_missing_chip",
                        Component.translatable("item.neurolink." + (needed != null ? needed.id() : NeuralChipType.LIGHT_LINK.id()))), true);
                return;
            }
            case ALREADY_CONTROLLED -> {
                player.displayClientMessage(Component.translatable("message.neurolink.proj_owned_by_other"), true);
                return;
            }
            case VALID -> {
            }
        }

        Vec3 anchorPos = fromStealth ? stealthAnchor.originPos() : player.position();
        double signalRatio = OverloadCalculator.computeDirectSignalRatio(
                anchorPos.distanceTo(mob.position()),
                iface.getBaseRange()
        );
        if (signalRatio > OverloadCalculator.OVERLOAD_DISCONNECT_RATIO) {
            player.displayClientMessage(Component.translatable("message.neurolink.proj_out_of_range"), true);
            return;
        }

        Vec3 bodyPos;
        float bodyYaw;
        UUID bodyUuid;
        if (fromStealth) {
            ConsciousnessStealthManager.HandoffBody handoff = ConsciousnessStealthManager.consumeSessionForProjection(player);
            if (handoff == null) {
                player.displayClientMessage(Component.translatable("message.neurolink.proj_blocked_stealthing"), true);
                return;
            }
            bodyPos = handoff.originPos();
            bodyYaw = handoff.originYaw();
            bodyUuid = handoff.bodyUuid();
            ACTIVE_TICKETS.put(player.getUUID(), new BodyTicketRecord(handoff.worldKey(), handoff.chunkPos(), bodyPos, bodyYaw, true));
        } else {
            // 0. Ensure any floating telekinetic tool is safely recalled before projecting
            if (comp.hasActiveTool()) {
                TelekineticOperationManager.recallTool(player, true, null);
            }

            // 1. Spawn physical body proxy + register 1x1 entity-ticking chunk ticket
            bodyPos = player.position();
            bodyYaw = player.getYRot();
            NeuralBodyEntity body = new NeuralBodyEntity(ModEntities.NEURAL_BODY.get(), world);
            body.moveTo(bodyPos.x, bodyPos.y, bodyPos.z, bodyYaw, 32.0f);
            body.setYBodyRot(bodyYaw);
            body.setYHeadRot(bodyYaw);
            body.copyPlayerAppearance(player);
            world.addFreshEntity(body);
            bodyUuid = body.getUUID();

            ChunkPos bodyChunk = new ChunkPos(BlockPos.containing(bodyPos));
            world.getChunkSource().addRegionTicket(BODY_TICKET, bodyChunk, 2, bodyChunk);
            ACTIVE_TICKETS.put(player.getUUID(), new BodyTicketRecord(world.dimension(), bodyChunk, bodyPos, bodyYaw, false));
        }

        // 2. Take over mob AI
        mobComp.beginControl(player.getUUID());
        MobControlExecutor.onStartControl(mob);

        // 3. Configure player Soul-Companion state
        comp.setProjecting(true);
        comp.setPossessedEntityUuid(mob.getUUID());
        comp.setBodyEntityUuid(bodyUuid);
        comp.setBodyFallbackLocation(world.dimension().location().toString(), bodyPos, bodyYaw);
        comp.setOutOfRangeTicks(0);
        comp.setCreeperChargeTicks(0);
        comp.setGolemAttackCooldownTicks(0);
        comp.setLastSignalRatio(signalRatio);
        PROJECTION_TELEMETRY_CACHE.remove(player.getUUID());
        OPERATION_TELEMETRY_CACHE.remove(player.getUUID());
        comp.sync();

        player.closeContainer();
        player.setInvisible(true);
        player.setNoGravity(true);
        player.setSilent(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0f;
        player.teleportTo(world, mob.getX(), mob.getY(), mob.getZ(), mob.getYHeadRot(), mob.getXRot());

        world.playSound(null, BlockPos.containing(bodyPos), ModSounds.PROJECTION_CONNECT.get(),
                SoundSource.PLAYERS, 0.45f, 1.4f);
        ModNetworking.sendProjectionState(player, true, mob.getId(), bodyPos, false);
        player.displayClientMessage(Component.translatable("message.neurolink.proj_started", mob.getDisplayName()), true);
    }

    private static Mob resolveRemoteTargetMob(ServerPlayer player, ServerLevel world, int targetEntityId) {
        Vec3 start = player.getEyePosition();
        double maxDist = NeuralProjectionRules.LOCK_ON_RANGE + NeuralProjectionRules.SERVER_RANGE_TOLERANCE;
        if (targetEntityId >= 0) {
            Entity candidate = world.getEntity(targetEntityId);
            if (candidate instanceof Mob mob
                    && mob.isAlive()
                    && !mob.isSpectator()
                    && start.distanceToSqr(mob.getBoundingBox().getCenter()) <= maxDist * maxDist
                    && hasLineOfSight(player, world, start, mob)) {
                return mob;
            }
            return null;
        }

        Vec3 look = player.getViewVector(1.0f).normalize();
        Vec3 end = start.add(look.scale(NeuralProjectionRules.LOCK_ON_RANGE));
        BlockHitResult blockHit = world.clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        double maxDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.distanceToSqr(blockHit.getLocation())
                : NeuralProjectionRules.LOCK_ON_RANGE * NeuralProjectionRules.LOCK_ON_RANGE;
        Vec3 clampedEnd = start.add(look.scale(Math.sqrt(maxDistSq)));
        AABB box = player.getBoundingBox().expandTowards(look.scale(NeuralProjectionRules.LOCK_ON_RANGE)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                player,
                start,
                clampedEnd,
                box,
                e -> e instanceof Mob && e.isAlive() && !e.isSpectator(),
                maxDistSq
        );
        return hit != null && hit.getEntity() instanceof Mob mob ? mob : null;
    }

    private static boolean hasLineOfSight(ServerPlayer player, ServerLevel world, Vec3 start, Mob mob) {
        Vec3 center = mob.getBoundingBox().getCenter();
        BlockHitResult centerHit = world.clip(new ClipContext(
                start, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        if (centerHit.getType() == HitResult.Type.MISS) {
            return true;
        }
        Vec3 eyeTarget = mob.getEyePosition();
        BlockHitResult eyeHit = world.clip(new ClipContext(
                start, eyeTarget, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        return eyeHit.getType() == HitResult.Type.MISS;
    }

    /**
     * Idempotent cleanup returning the player to their body, releasing chunk tickets,
     * restoring mob AI, and applying heavy neural backlash when isForced is true.
     */
    public static void disconnectProjection(ServerPlayer player, boolean isForced) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        BodyTicketRecord ticket = ACTIVE_TICKETS.remove(player.getUUID());
        if (!comp.isProjecting() && comp.getBodyEntityUuid() == null && ticket == null) {
            return;
        }
        if (comp.isStealthing()) {
            return;
        }

        UUID bodyUuid = comp.getBodyEntityUuid();
        UUID mobUuid = comp.getPossessedEntityUuid();
        boolean hasNbtFallback = comp.hasBodyFallbackPos();
        String nbtDimId = comp.getBodyDimensionId();
        double nbtX = comp.getBodyFallbackX();
        double nbtY = comp.getBodyFallbackY();
        double nbtZ = comp.getBodyFallbackZ();
        float nbtYaw = comp.getBodyFallbackYaw();
        comp.clearProjectionTransientState();
        PROJECTION_TELEMETRY_CACHE.remove(player.getUUID());
        OPERATION_TELEMETRY_CACHE.remove(player.getUUID());
        MobControlExecutor.clearInput(player.getUUID());

        MinecraftServer server = player.getServer();

        // Release mob AI
        if (mobUuid != null && server != null) {
            for (ServerLevel sw : server.getAllLevels()) {
                Entity entity = sw.getEntity(mobUuid);
                if (entity instanceof Mob mob) {
                    MobNeuralComponent mobComp = ModComponents.getMobNeural(mob);
                    mobComp.endControl();
                    MobControlExecutor.onEndControl(mob);
                    break;
                }
            }
        }

        // Locate return position (active ticket > persisted NBT fallback > current player pos)
        NeuralProjectionRules.ReturnLocation anchor = NeuralProjectionRules.resolveReturnLocation(
                ticket != null,
                ticket != null ? ticket.worldKey().location().toString() : null,
                ticket != null ? ticket.fallbackPos().x : 0.0,
                ticket != null ? ticket.fallbackPos().y : 0.0,
                ticket != null ? ticket.fallbackPos().z : 0.0,
                ticket != null ? ticket.yaw() : 0.0f,
                hasNbtFallback,
                nbtDimId,
                nbtX,
                nbtY,
                nbtZ,
                nbtYaw,
                player.serverLevel().dimension().location().toString(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYRot()
        );

        ServerLevel returnWorld = player.serverLevel();
        Vec3 returnPos = new Vec3(anchor.x(), anchor.y(), anchor.z());
        float returnYaw = anchor.yaw();

        if (ticket != null && server != null) {
            ServerLevel ticketWorld = server.getLevel(ticket.worldKey());
            if (ticketWorld != null) {
                returnWorld = ticketWorld;
                ticketWorld.getChunkSource().removeRegionTicket(BODY_TICKET, ticket.chunkPos(), 2, ticket.chunkPos());
            }
        } else if (anchor.source() == NeuralProjectionRules.ReturnSource.PERSISTED_NBT && server != null) {
            ResourceLocation dimId = ResourceLocation.tryParse(anchor.dimensionId());
            ServerLevel fallbackWorld = dimId != null
                    ? server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId))
                    : null;
            if (fallbackWorld != null) {
                returnWorld = fallbackWorld;
            } else {
                returnPos = player.position();
                returnYaw = player.getYRot();
            }
        }

        // Discard body proxy; if absent from loaded entities, load the fallback chunk once and retry
        if (bodyUuid != null && server != null) {
            boolean discardedBody = false;
            for (ServerLevel sw : server.getAllLevels()) {
                Entity bodyEntity = sw.getEntity(bodyUuid);
                if (bodyEntity instanceof NeuralBodyEntity body) {
                    returnWorld = sw;
                    returnPos = body.position();
                    returnYaw = body.getYRot();
                    body.discard();
                    discardedBody = true;
                    break;
                }
            }
            if (!discardedBody) {
                BlockPos bodyBlockPos = BlockPos.containing(returnPos);
                returnWorld.getChunk(bodyBlockPos);
                Entity bodyEntity = returnWorld.getEntity(bodyUuid);
                if (bodyEntity instanceof NeuralBodyEntity body) {
                    returnPos = body.position();
                    returnYaw = body.getYRot();
                    body.discard();
                }
            }
        }

        // Restore player visibility, physics, and position
        player.setInvisible(false);
        player.setNoGravity(false);
        player.setSilent(false);
        player.clearFire();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0f;

        if (!player.hasDisconnected() && player.isAlive()) {
            player.teleportTo(returnWorld, returnPos.x, returnPos.y, returnPos.z, returnYaw, 0.0f);
        } else {
            player.moveTo(returnPos.x, returnPos.y, returnPos.z, returnYaw, 0.0f);
        }

        if (ticket != null && ticket.fromStealth()) {
            int baseStealthCooldown = NeuroLinkConfigManager.getActive().abilities().stealthCooldownTicks();
            comp.setStealthCooldownTicks(isForced ? baseStealthCooldown * 2 : baseStealthCooldown);
        }

        if (isForced) {
            comp.setOverload(0.0);
            comp.setProjectionCooldownTicks(NeuroLinkConfigManager.getActive().overload().backlashCooldownTicks());
            if (player.isAlive() && !player.hasDisconnected()) {
                float nonLethalDamage = Math.min(4.0f, Math.max(0.0f, player.getHealth() - 1.0f));
                if (nonLethalDamage > 0.0f) {
                    player.hurt(player.damageSources().magic(), nonLethalDamage);
                }
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0, false, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0, false, false, true));
                returnWorld.playSound(null, player.blockPosition(), ModSounds.PROJECTION_BACKLASH.get(),
                        SoundSource.PLAYERS, 0.9f, 0.6f);
                player.displayClientMessage(Component.translatable("message.neurolink.proj_backlash"), true);
            }
        } else if (!player.hasDisconnected()) {
            returnWorld.playSound(null, player.blockPosition(), ModSounds.PROJECTION_DISCONNECT.get(),
                    SoundSource.PLAYERS, 0.7f, 0.9f);
            player.displayClientMessage(Component.translatable("message.neurolink.proj_disconnected"), true);
        }

        comp.sync();
        if (!player.hasDisconnected()) {
            ModNetworking.sendProjectionState(player, false, -1, returnPos, isForced);
            ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
        }
    }

    private static void tickAllPlayers(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            tickPlayer(player);
        }
    }

    private static void tickPlayer(ServerPlayer player) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);

        if (comp.getProjectionCooldownTicks() > 0) {
            comp.setProjectionCooldownTicks(comp.getProjectionCooldownTicks() - 1);
            if (comp.getProjectionCooldownTicks() == 0) {
                comp.sync();
            }
        }
        if (comp.getBodyAttackAlertTicks() > 0) {
            comp.setBodyAttackAlertTicks(comp.getBodyAttackAlertTicks() - 1);
        }

        if (!comp.isProjecting()) {
            if (!comp.hasActiveTool() && !comp.isStealthing()) {
                double prevOverload = comp.getOverload();
                if (prevOverload > 0.0) {
                    double nextOverload = OverloadCalculator.stepOverload(prevOverload, 0.0, 0.05);
                    comp.setOverload(nextOverload);
                    sendOperationTelemetryThrottled(player, (float) nextOverload);
                    if (nextOverload == 0.0) {
                        OPERATION_TELEMETRY_CACHE.remove(player.getUUID());
                    }
                }
            }
            return;
        }

        // Verify valid equipment, body, and controlled mob
        if (!player.isAlive() || !isEquipmentValidForCurrentProjection(player, comp)) {
            disconnectProjection(player, false);
            return;
        }

        ServerLevel world = player.serverLevel();
        Entity mobEntity = comp.getPossessedEntityUuid() != null ? world.getEntity(comp.getPossessedEntityUuid()) : null;
        if (!(mobEntity instanceof Mob mob) || !mob.isAlive()) {
            disconnectProjection(player, true);
            return;
        }

        Entity bodyEntity = comp.getBodyEntityUuid() != null ? world.getEntity(comp.getBodyEntityUuid()) : null;
        if (!(bodyEntity instanceof NeuralBodyEntity body) || !body.isAlive()) {
            disconnectProjection(player, false);
            return;
        }

        // Keep soul companion synced silently to possessed mob + update chunk tracking
        player.setInvisible(true);
        player.setNoGravity(true);
        player.setSilent(true);
        player.clearFire();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0f;
        player.absMoveTo(mob.getX(), mob.getY(), mob.getZ());
        world.getChunkSource().move(player);

        // Execute mob controls from client input
        MobControlExecutor.tickMobControl(player, comp, mob);
        if (!comp.isProjecting()) {
            return; // e.g., creeper detonated
        }

        // Energy drain per mob class
        int energyCost = getTickEnergyCost(mob, player.tickCount);
        if (energyCost > 0 && !NeuralInterfaceItem.tryConsumeEnergy(player, comp, energyCost)) {
            player.displayClientMessage(Component.translatable("message.neurolink.proj_energy_depleted"), true);
            disconnectProjection(player, false);
            return;
        }

        double signalRadius = comp.getEquippedInterface().getItem() instanceof NeuralInterfaceItem iface
                ? iface.getBaseRange()
                : OverloadCalculator.BODY_SIGNAL_RADIUS;
        double signalRatio = OverloadCalculator.computeDirectSignalRatio(
                body.position().distanceTo(mob.position()),
                signalRadius
        );
        comp.setLastSignalRatio(signalRatio);

        if (signalRatio > OverloadCalculator.OVERLOAD_DISCONNECT_RATIO) {
            comp.setOutOfRangeTicks(comp.getOutOfRangeTicks() + 1);
            int maxOutOfRangeTicks = NeuroLinkConfigManager.getActive().overload().outOfRangeMaxTicks();
            if (comp.getOutOfRangeTicks() >= maxOutOfRangeTicks) {
                disconnectProjection(player, false);
                return;
            }
        } else {
            comp.setOutOfRangeTicks(0);
        }

        double nextOverload = OverloadCalculator.stepOverload(comp.getOverload(), signalRatio, 0.05);
        comp.setOverload(nextOverload);
        if (nextOverload >= OverloadCalculator.MAX_OVERLOAD) {
            disconnectProjection(player, true);
            return;
        }

        sendProjectionTelemetryThrottled(
                player,
                (float) comp.getOverload(),
                comp.getCreeperChargeTicks(),
                comp.getGolemAttackCooldownTicks(),
                (float) comp.getLastSignalRatio()
        );
    }

    private static void sendProjectionTelemetryThrottled(
            ServerPlayer player,
            float overload,
            int creeperChargeTicks,
            int golemCooldownTicks,
            float signalRatio
    ) {
        MinecraftServer server = player.getServer();
        int currentTick = server != null ? server.getTickCount() : 0;
        UUID playerUuid = player.getUUID();
        TelemetryThrottle.ProjectionTelemetrySnapshot next =
                new TelemetryThrottle.ProjectionTelemetrySnapshot(overload, creeperChargeTicks, golemCooldownTicks, signalRatio);
        CachedProjectionTelemetry prev = PROJECTION_TELEMETRY_CACHE.get(playerUuid);
        if (TelemetryThrottle.shouldSendProjection(
                prev != null ? prev.snapshot() : null,
                prev != null ? prev.sentTick() : 0,
                next,
                currentTick
        )) {
            PROJECTION_TELEMETRY_CACHE.put(playerUuid, new CachedProjectionTelemetry(next, currentTick));
            ModNetworking.sendProjectionTelemetry(player, overload, creeperChargeTicks, golemCooldownTicks, signalRatio);
        }
    }

    private static void sendOperationTelemetryThrottled(ServerPlayer player, float overload) {
        MinecraftServer server = player.getServer();
        int currentTick = server != null ? server.getTickCount() : 0;
        UUID playerUuid = player.getUUID();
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

    private static int getTickEnergyCost(Mob mob, int playerAge) {
        if (playerAge % NeuralEnergyRules.PROJECTION_COST_INTERVAL_TICKS != 0) {
            return 0;
        }
        return ProjectionMobRegistry.getEnergyCostPerSecond(mob);
    }

    /**
     * Adds overload spike when a controlled mob takes damage.
     */
    public static void onControlledMobDamaged(Mob mob, float amount) {
        if (mob.level().isClientSide || !(mob.level() instanceof ServerLevel sw)) {
            return;
        }
        MobNeuralComponent mobComp = ModComponents.getMobNeural(mob);
        if (!mobComp.isControlledByPlayer() || mobComp.getOwnerUuid() == null) {
            return;
        }
        ServerPlayer owner = sw.getServer().getPlayerList().getPlayer(mobComp.getOwnerUuid());
        if (owner == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(owner);
        if (!comp.isProjecting()) {
            return;
        }
        double updated = OverloadCalculator.applyDamageSpike(comp.getOverload(), amount);
        comp.setOverload(updated);
        if (updated >= OverloadCalculator.MAX_OVERLOAD) {
            disconnectProjection(owner, true);
        }
    }
}
