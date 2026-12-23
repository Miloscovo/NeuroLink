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
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.world.RaycastContext;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages consciousness projection lifecycle: body proxy spawning, 1x1 chunk loading tickets,
 * soul-companion state synchronization, energy maintenance, overload accumulation, and idempotent cleanup.
 */
public final class NeuralProjectionManager {
    public static final ChunkTicketType<ChunkPos> BODY_TICKET = ChunkTicketType.create(
            "neurolink_body",
            Comparator.comparingLong(ChunkPos::toLong)
    );
    public static final int BACKLASH_COOLDOWN_TICKS = 300; // 15s
    public static final int OUT_OF_RANGE_MAX_TICKS = 60;   // 3s

    private record BodyTicketRecord(RegistryKey<World> worldKey, ChunkPos chunkPos, Vec3d fallbackPos, float yaw, boolean fromStealth) {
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

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(NeuralProjectionManager::tickAllPlayers);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            ServerPlayerEntity player = handler.player;
            if (player.isDisconnected()) {
                return;
            }
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            if (comp.isStealthing()) {
                ConsciousnessStealthManager.stopStealth(player, false);
            } else if (comp.isProjecting() || comp.getBodyEntityUuid() != null) {
                disconnectProjection(player, false);
            }
        }));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID playerUuid = handler.player.getUuid();
            PROJECTION_TELEMETRY_CACHE.remove(playerUuid);
            OPERATION_TELEMETRY_CACHE.remove(playerUuid);
            disconnectProjection(handler.player, false);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
                disconnectProjection(player, false);
            }
            ACTIVE_TICKETS.clear();
            PROJECTION_TELEMETRY_CACHE.clear();
            OPERATION_TELEMETRY_CACHE.clear();
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                disconnectProjection(player, false)
        );

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayerEntity player) {
                disconnectProjection(player, false);
                handlePlayerDeathDrop(player);
            } else if (entity instanceof NeuralBodyEntity body && body.getWorld() instanceof ServerWorld sw) {
                body.getOwnerUuid().ifPresent(uuid -> {
                    ServerPlayerEntity owner = sw.getServer().getPlayerManager().getPlayer(uuid);
                    if (owner != null) {
                        disconnectProjection(owner, false);
                    }
                });
            } else if (entity instanceof MobEntity mob && mob.getWorld() instanceof ServerWorld sw) {
                MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
                if (mobComp.isControlledByPlayer() && mobComp.getOwnerUuid() != null) {
                    ServerPlayerEntity owner = sw.getServer().getPlayerManager().getPlayer(mobComp.getOwnerUuid());
                    if (owner != null) {
                        PlayerNeuralComponent pComp = ModComponents.PLAYER_NEURAL.get(owner);
                        if (pComp.isProjecting() && mob.getUuid().equals(pComp.getPossessedEntityUuid())) {
                            disconnectProjection(owner, true);
                        }
                    }
                }
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof MobEntity mob) {
                MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
                if (mobComp.isControlledByPlayer() && mobComp.getOwnerUuid() != null) {
                    ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(mobComp.getOwnerUuid());
                    if (owner != null) {
                        boolean died = !mob.isAlive() || mob.getRemovalReason() == Entity.RemovalReason.KILLED;
                        disconnectProjection(owner, died);
                    }
                }
            }
        });
    }

    private static void handlePlayerDeathDrop(ServerPlayerEntity player) {
        if (player.getWorld().getGameRules().getBoolean(GameRules.KEEP_INVENTORY)) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!equipped.isEmpty()) {
            player.dropStack(equipped.copy());
            comp.setEquippedInterface(ItemStack.EMPTY);
        }
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        TelekineticOperationManager.onEquipmentChanged(player);
        ProjectileTrackingManager.onEquipmentChanged(player);
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.isProjecting()) {
            return;
        }
        if (!isEquipmentValidForCurrentProjection(player, comp)) {
            disconnectProjection(player, false);
        }
    }

    private static boolean isEquipmentValidForCurrentProjection(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface) || !iface.supportsProjection()) {
            return false;
        }
        UUID mobUuid = comp.getPossessedEntityUuid();
        if (mobUuid == null) {
            return false;
        }
        Entity target = player.getServerWorld().getEntity(mobUuid);
        if (!(target instanceof MobEntity mob) || !mob.isAlive()) {
            return false;
        }
        NeuralChipType needed = NeuralProjectionRules.requiredChipForMob(mob);
        return needed != null && NeuralInterfaceItem.hasChip(equipped, needed);
    }

    public static void startRemoteProjection(ServerPlayerEntity player, int targetEntityId) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting()) {
            return;
        }
        boolean fromStealth = comp.isStealthing();
        ConsciousnessStealthManager.HandoffBody stealthAnchor = null;
        if (fromStealth) {
            stealthAnchor = ConsciousnessStealthManager.peekSessionAnchor(player);
            if (stealthAnchor == null || !player.getServerWorld().getRegistryKey().equals(stealthAnchor.worldKey())) {
                player.sendMessage(Text.translatable("message.neurolink.proj_blocked_stealthing"), true);
                return;
            }
            Entity existingBody = player.getServerWorld().getEntity(stealthAnchor.bodyUuid());
            if (!(existingBody instanceof NeuralBodyEntity) || !existingBody.isAlive()) {
                player.sendMessage(Text.translatable("message.neurolink.proj_blocked_stealthing"), true);
                return;
            }
        }

        if (comp.getProjectionCooldownTicks() > 0) {
            int sec = Math.max(1, (comp.getProjectionCooldownTicks() + 19) / 20);
            player.sendMessage(Text.translatable("message.neurolink.proj_on_cooldown", sec), true);
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface) || !iface.supportsProjection()) {
            player.sendMessage(Text.translatable("message.neurolink.proj_need_t2"), true);
            return;
        }

        if (!player.isCreative() && NeuralInterfaceItem.getEnergy(equipped) <= 0) {
            player.sendMessage(Text.translatable("message.neurolink.proj_no_energy"), true);
            return;
        }

        ServerWorld world = player.getServerWorld();
        MobEntity mob = resolveRemoteTargetMob(player, world, targetEntityId);
        if (mob == null) {
            player.sendMessage(Text.translatable("message.neurolink.proj_no_target"), true);
            return;
        }

        MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
        NeuralProjectionRules.TargetCheckResult check = NeuralProjectionRules.evaluateMobTarget(
                equipped,
                mob,
                player.getUuid(),
                mobComp.isControlledByPlayer(),
                mobComp.getOwnerUuid()
        );
        switch (check) {
            case NOT_SUPPORTED -> {
                player.sendMessage(Text.translatable("message.neurolink.proj_unsupported_mob"), true);
                return;
            }
            case NO_INTERFACE_OR_POWER -> {
                player.sendMessage(Text.translatable("message.neurolink.proj_no_energy"), true);
                return;
            }
            case NEED_HIGHER_TIER -> {
                NeuralChipType needed = NeuralProjectionRules.requiredChipForMob(mob);
                player.sendMessage(Text.translatable("message.neurolink.need_chip_tier", needed != null ? needed.tier() : 3), true);
                return;
            }
            case MISSING_CHIP -> {
                NeuralChipType needed = NeuralProjectionRules.requiredChipForMob(mob);
                player.sendMessage(Text.translatable("message.neurolink.proj_missing_chip",
                        Text.translatable("item.neurolink." + (needed != null ? needed.id() : NeuralChipType.LIGHT_LINK.id()))), true);
                return;
            }
            case ALREADY_CONTROLLED -> {
                player.sendMessage(Text.translatable("message.neurolink.proj_owned_by_other"), true);
                return;
            }
            case VALID -> {
            }
        }

        Vec3d anchorPos = fromStealth ? stealthAnchor.originPos() : player.getPos();
        double signalRatio = OverloadCalculator.computeDirectSignalRatio(
                anchorPos.distanceTo(mob.getPos()),
                iface.getBaseRange()
        );
        if (signalRatio > OverloadCalculator.OVERLOAD_DISCONNECT_RATIO) {
            player.sendMessage(Text.translatable("message.neurolink.proj_out_of_range"), true);
            return;
        }

        Vec3d bodyPos;
        float bodyYaw;
        UUID bodyUuid;
        if (fromStealth) {
            ConsciousnessStealthManager.HandoffBody handoff = ConsciousnessStealthManager.consumeSessionForProjection(player);
            if (handoff == null) {
                player.sendMessage(Text.translatable("message.neurolink.proj_blocked_stealthing"), true);
                return;
            }
            bodyPos = handoff.originPos();
            bodyYaw = handoff.originYaw();
            bodyUuid = handoff.bodyUuid();
            ACTIVE_TICKETS.put(player.getUuid(), new BodyTicketRecord(handoff.worldKey(), handoff.chunkPos(), bodyPos, bodyYaw, true));
        } else {
            // 0. Ensure any floating telekinetic tool is safely recalled before projecting
            if (comp.hasActiveTool()) {
                TelekineticOperationManager.recallTool(player, true, null);
            }

            // 1. Spawn physical body proxy + register 1x1 entity-ticking chunk ticket
            bodyPos = player.getPos();
            bodyYaw = player.getYaw();
            NeuralBodyEntity body = new NeuralBodyEntity(ModEntities.NEURAL_BODY, world);
            body.refreshPositionAndAngles(bodyPos.x, bodyPos.y, bodyPos.z, bodyYaw, 32.0f);
            body.setBodyYaw(bodyYaw);
            body.setHeadYaw(bodyYaw);
            body.copyPlayerAppearance(player);
            world.spawnEntity(body);
            bodyUuid = body.getUuid();

            ChunkPos bodyChunk = new ChunkPos(BlockPos.ofFloored(bodyPos));
            world.getChunkManager().addTicket(BODY_TICKET, bodyChunk, 2, bodyChunk);
            ACTIVE_TICKETS.put(player.getUuid(), new BodyTicketRecord(world.getRegistryKey(), bodyChunk, bodyPos, bodyYaw, false));
        }

        // 2. Take over mob AI
        mobComp.beginControl(player.getUuid());
        MobControlExecutor.onStartControl(mob);

        // 3. Configure player Soul-Companion state
        comp.setProjecting(true);
        comp.setPossessedEntityUuid(mob.getUuid());
        comp.setBodyEntityUuid(bodyUuid);
        comp.setBodyFallbackLocation(world.getRegistryKey().getValue().toString(), bodyPos, bodyYaw);
        comp.setOutOfRangeTicks(0);
        comp.setCreeperChargeTicks(0);
        comp.setGolemAttackCooldownTicks(0);
        comp.setLastSignalRatio(signalRatio);
        PROJECTION_TELEMETRY_CACHE.remove(player.getUuid());
        OPERATION_TELEMETRY_CACHE.remove(player.getUuid());
        comp.sync();

        player.closeHandledScreen();
        player.setInvisible(true);
        player.setNoGravity(true);
        player.setSilent(true);
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;
        player.teleport(world, mob.getX(), mob.getY(), mob.getZ(), mob.getHeadYaw(), mob.getPitch());

        world.playSound(null, BlockPos.ofFloored(bodyPos), ModSounds.PROJECTION_CONNECT,
                SoundCategory.PLAYERS, 0.45f, 1.4f);
        ModNetworking.sendProjectionState(player, true, mob.getId(), bodyPos, false);
        player.sendMessage(Text.translatable("message.neurolink.proj_started", mob.getDisplayName()), true);
    }

    private static MobEntity resolveRemoteTargetMob(ServerPlayerEntity player, ServerWorld world, int targetEntityId) {
        Vec3d start = player.getEyePos();
        double maxDist = NeuralProjectionRules.LOCK_ON_RANGE + NeuralProjectionRules.SERVER_RANGE_TOLERANCE;
        if (targetEntityId >= 0) {
            Entity candidate = world.getEntityById(targetEntityId);
            if (candidate instanceof MobEntity mob
                    && mob.isAlive()
                    && !mob.isSpectator()
                    && start.squaredDistanceTo(mob.getBoundingBox().getCenter()) <= maxDist * maxDist
                    && hasLineOfSight(player, world, start, mob)) {
                return mob;
            }
            return null;
        }

        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(NeuralProjectionRules.LOCK_ON_RANGE));
        BlockHitResult blockHit = world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player
        ));
        double maxDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.squaredDistanceTo(blockHit.getPos())
                : NeuralProjectionRules.LOCK_ON_RANGE * NeuralProjectionRules.LOCK_ON_RANGE;
        Vec3d clampedEnd = start.add(look.multiply(Math.sqrt(maxDistSq)));
        Box box = player.getBoundingBox().stretch(look.multiply(NeuralProjectionRules.LOCK_ON_RANGE)).expand(1.0);
        EntityHitResult hit = ProjectileUtil.raycast(
                player,
                start,
                clampedEnd,
                box,
                e -> e instanceof MobEntity && e.isAlive() && !e.isSpectator(),
                maxDistSq
        );
        return hit != null && hit.getEntity() instanceof MobEntity mob ? mob : null;
    }

    private static boolean hasLineOfSight(ServerPlayerEntity player, ServerWorld world, Vec3d start, MobEntity mob) {
        Vec3d center = mob.getBoundingBox().getCenter();
        BlockHitResult centerHit = world.raycast(new RaycastContext(
                start, center, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player
        ));
        if (centerHit.getType() == HitResult.Type.MISS) {
            return true;
        }
        Vec3d eyeTarget = mob.getEyePos();
        BlockHitResult eyeHit = world.raycast(new RaycastContext(
                start, eyeTarget, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player
        ));
        return eyeHit.getType() == HitResult.Type.MISS;
    }

    /**
     * Idempotent cleanup returning the player to their body, releasing chunk tickets,
     * restoring mob AI, and applying heavy neural backlash when isForced is true.
     */
    public static void disconnectProjection(ServerPlayerEntity player, boolean isForced) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        BodyTicketRecord ticket = ACTIVE_TICKETS.remove(player.getUuid());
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
        PROJECTION_TELEMETRY_CACHE.remove(player.getUuid());
        OPERATION_TELEMETRY_CACHE.remove(player.getUuid());
        MobControlExecutor.clearInput(player.getUuid());

        MinecraftServer server = player.getServer();

        // Release mob AI
        if (mobUuid != null && server != null) {
            for (ServerWorld sw : server.getWorlds()) {
                Entity entity = sw.getEntity(mobUuid);
                if (entity instanceof MobEntity mob) {
                    MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
                    mobComp.endControl();
                    MobControlExecutor.onEndControl(mob);
                    break;
                }
            }
        }

        // Locate return position (active ticket > persisted NBT fallback > current player pos)
        NeuralProjectionRules.ReturnLocation anchor = NeuralProjectionRules.resolveReturnLocation(
                ticket != null,
                ticket != null ? ticket.worldKey().getValue().toString() : null,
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
                player.getServerWorld().getRegistryKey().getValue().toString(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYaw()
        );

        ServerWorld returnWorld = player.getServerWorld();
        Vec3d returnPos = new Vec3d(anchor.x(), anchor.y(), anchor.z());
        float returnYaw = anchor.yaw();

        if (ticket != null && server != null) {
            ServerWorld ticketWorld = server.getWorld(ticket.worldKey());
            if (ticketWorld != null) {
                returnWorld = ticketWorld;
                ticketWorld.getChunkManager().removeTicket(BODY_TICKET, ticket.chunkPos(), 2, ticket.chunkPos());
            }
        } else if (anchor.source() == NeuralProjectionRules.ReturnSource.PERSISTED_NBT && server != null) {
            Identifier dimId = Identifier.tryParse(anchor.dimensionId());
            ServerWorld fallbackWorld = dimId != null
                    ? server.getWorld(RegistryKey.of(RegistryKeys.WORLD, dimId))
                    : null;
            if (fallbackWorld != null) {
                returnWorld = fallbackWorld;
            } else {
                returnPos = player.getPos();
                returnYaw = player.getYaw();
            }
        }

        // Discard body proxy; if absent from loaded entities, load the fallback chunk once and retry
        if (bodyUuid != null && server != null) {
            boolean discardedBody = false;
            for (ServerWorld sw : server.getWorlds()) {
                Entity bodyEntity = sw.getEntity(bodyUuid);
                if (bodyEntity instanceof NeuralBodyEntity body) {
                    returnWorld = sw;
                    returnPos = body.getPos();
                    returnYaw = body.getYaw();
                    body.discard();
                    discardedBody = true;
                    break;
                }
            }
            if (!discardedBody) {
                BlockPos bodyBlockPos = BlockPos.ofFloored(returnPos);
                returnWorld.getChunk(bodyBlockPos);
                Entity bodyEntity = returnWorld.getEntity(bodyUuid);
                if (bodyEntity instanceof NeuralBodyEntity body) {
                    returnPos = body.getPos();
                    returnYaw = body.getYaw();
                    body.discard();
                }
            }
        }

        // Restore player visibility, physics, and position
        player.setInvisible(false);
        player.setNoGravity(false);
        player.setSilent(false);
        player.extinguish();
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;

        if (!player.isDisconnected() && player.isAlive()) {
            player.teleport(returnWorld, returnPos.x, returnPos.y, returnPos.z, returnYaw, 0.0f);
        } else {
            player.refreshPositionAndAngles(returnPos.x, returnPos.y, returnPos.z, returnYaw, 0.0f);
        }

        if (ticket != null && ticket.fromStealth()) {
            int baseStealthCooldown = NeuroLinkConfigManager.getActive().abilities().stealthCooldownTicks();
            comp.setStealthCooldownTicks(isForced ? baseStealthCooldown * 2 : baseStealthCooldown);
        }

        if (isForced) {
            comp.setOverload(0.0);
            comp.setProjectionCooldownTicks(NeuroLinkConfigManager.getActive().overload().backlashCooldownTicks());
            if (player.isAlive() && !player.isDisconnected()) {
                float nonLethalDamage = Math.min(4.0f, Math.max(0.0f, player.getHealth() - 1.0f));
                if (nonLethalDamage > 0.0f) {
                    player.damage(player.getDamageSources().magic(), nonLethalDamage);
                }
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 100, 0, false, false, true));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 100, 0, false, false, true));
                returnWorld.playSound(null, player.getBlockPos(), ModSounds.PROJECTION_BACKLASH,
                        SoundCategory.PLAYERS, 0.9f, 0.6f);
                player.sendMessage(Text.translatable("message.neurolink.proj_backlash"), true);
            }
        } else if (!player.isDisconnected()) {
            returnWorld.playSound(null, player.getBlockPos(), ModSounds.PROJECTION_DISCONNECT,
                    SoundCategory.PLAYERS, 0.7f, 0.9f);
            player.sendMessage(Text.translatable("message.neurolink.proj_disconnected"), true);
        }

        comp.sync();
        if (!player.isDisconnected()) {
            ModNetworking.sendProjectionState(player, false, -1, returnPos, isForced);
            ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
        }
    }

    private static void tickAllPlayers(MinecraftServer server) {
        for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
            tickPlayer(player);
        }
    }

    private static void tickPlayer(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);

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
                        OPERATION_TELEMETRY_CACHE.remove(player.getUuid());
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

        ServerWorld world = player.getServerWorld();
        Entity mobEntity = comp.getPossessedEntityUuid() != null ? world.getEntity(comp.getPossessedEntityUuid()) : null;
        if (!(mobEntity instanceof MobEntity mob) || !mob.isAlive()) {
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
        player.extinguish();
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;
        player.updatePosition(mob.getX(), mob.getY(), mob.getZ());
        world.getChunkManager().updatePosition(player);

        // Execute mob controls from client input
        MobControlExecutor.tickMobControl(player, comp, mob);
        if (!comp.isProjecting()) {
            return; // e.g., creeper detonated
        }

        // Energy drain per mob class
        int energyCost = getTickEnergyCost(mob, player.age);
        if (energyCost > 0 && !NeuralInterfaceItem.tryConsumeEnergy(player, comp, energyCost)) {
            player.sendMessage(Text.translatable("message.neurolink.proj_energy_depleted"), true);
            disconnectProjection(player, false);
            return;
        }

        double signalRadius = comp.getEquippedInterface().getItem() instanceof NeuralInterfaceItem iface
                ? iface.getBaseRange()
                : OverloadCalculator.BODY_SIGNAL_RADIUS;
        double signalRatio = OverloadCalculator.computeDirectSignalRatio(
                body.getPos().distanceTo(mob.getPos()),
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
            ServerPlayerEntity player,
            float overload,
            int creeperChargeTicks,
            int golemCooldownTicks,
            float signalRatio
    ) {
        MinecraftServer server = player.getServer();
        int currentTick = server != null ? server.getTicks() : 0;
        UUID playerUuid = player.getUuid();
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

    private static int getTickEnergyCost(MobEntity mob, int playerAge) {
        if (playerAge % NeuralEnergyRules.PROJECTION_COST_INTERVAL_TICKS != 0) {
            return 0;
        }
        return ProjectionMobRegistry.getEnergyCostPerSecond(mob);
    }

    /**
     * Adds overload spike when a controlled mob takes damage.
     */
    public static void onControlledMobDamaged(MobEntity mob, float amount) {
        if (mob.getWorld().isClient || !(mob.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
        if (!mobComp.isControlledByPlayer() || mobComp.getOwnerUuid() == null) {
            return;
        }
        ServerPlayerEntity owner = sw.getServer().getPlayerManager().getPlayer(mobComp.getOwnerUuid());
        if (owner == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(owner);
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
