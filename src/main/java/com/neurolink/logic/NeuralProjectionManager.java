package com.neurolink.logic;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.item.NeuralProbeItem;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModEntities;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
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

    private record BodyTicketRecord(RegistryKey<World> worldKey, ChunkPos chunkPos, Vec3d fallbackPos, float yaw) {
    }

    private static final Map<UUID, BodyTicketRecord> ACTIVE_TICKETS = new ConcurrentHashMap<>();

    private NeuralProjectionManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(NeuralProjectionManager::tickAllPlayers);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                disconnectProjection(handler.player, false)
        );

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
                disconnectProjection(player, false);
            }
            ACTIVE_TICKETS.clear();
            RelayNetworkService.clearAll();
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
                if (mobComp.isImplanted() && mobComp.getOwnerUuid() != null) {
                    ServerPlayerEntity owner = sw.getServer().getPlayerManager().getPlayer(mobComp.getOwnerUuid());
                    if (owner != null) {
                        PlayerNeuralComponent pComp = ModComponents.PLAYER_NEURAL.get(owner);
                        pComp.removeBoundMob(mob.getUuid());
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
        NeuralChipType needed = NeuralProbeItem.requiredChipForMob(mob);
        return needed != null && NeuralInterfaceItem.hasChip(equipped, needed);
    }

    public static void startProjection(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting()) {
            disconnectProjection(player, false);
            return;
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

        BoundMobEntry selected = comp.getSelectedBoundMob();
        if (selected == null) {
            player.sendMessage(Text.translatable("message.neurolink.probe_no_bound"), true);
            return;
        }

        if (!player.isCreative() && NeuralInterfaceItem.getEnergy(equipped) <= 0) {
            player.sendMessage(Text.translatable("message.neurolink.proj_no_energy"), true);
            return;
        }

        ServerWorld world = player.getServerWorld();
        if (!world.getRegistryKey().getValue().equals(selected.getDimensionId())) {
            player.sendMessage(Text.translatable("message.neurolink.proj_cross_dim"), true);
            return;
        }

        Entity target = world.getEntity(selected.getMobUuid());
        if (target == null) {
            BlockPos last = selected.getLastKnownPos();
            player.sendMessage(Text.translatable("message.neurolink.proj_target_unloaded",
                    last.getX(), last.getY(), last.getZ()), true);
            return;
        }
        if (!(target instanceof MobEntity mob) || !mob.isAlive()) {
            comp.removeBoundMob(selected.getMobUuid());
            player.sendMessage(Text.translatable("message.neurolink.proj_target_dead"), true);
            return;
        }

        MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
        if (!mobComp.isImplanted() || !player.getUuid().equals(mobComp.getOwnerUuid())) {
            comp.removeBoundMob(mob.getUuid());
            player.sendMessage(Text.translatable("message.neurolink.proj_target_dead"), true);
            return;
        }

        NeuralChipType neededChip = NeuralProbeItem.requiredChipForMob(mob);
        if (neededChip == null) {
            player.sendMessage(Text.translatable("message.neurolink.proj_missing_chip"), true);
            return;
        }
        if (neededChip.tier() > iface.getTier()) {
            player.sendMessage(Text.translatable("message.neurolink.need_chip_tier", neededChip.tier()), true);
            return;
        }
        if (!NeuralInterfaceItem.hasChip(equipped, neededChip)) {
            player.sendMessage(Text.translatable("message.neurolink.proj_missing_chip"), true);
            return;
        }

        RelayNetworkService.SignalResult signal = RelayNetworkService.evaluateSignal(
                player.getPos(), mob.getPos(), RelayNetworkService.getLoadedRelays(world.getRegistryKey()), iface.getBaseRange()
        );
        if (signal.minRatio() > OverloadCalculator.OVERLOAD_DISCONNECT_RATIO) {
            player.sendMessage(Text.translatable("message.neurolink.proj_out_of_range"), true);
            return;
        }

        // 0. Ensure any floating telekinetic tool is safely recalled before projecting
        if (comp.hasActiveTool()) {
            TelekineticOperationManager.recallTool(player, true, null);
        }

        // 1. Spawn physical body proxy + register 1x1 entity-ticking chunk ticket
        Vec3d bodyPos = player.getPos();
        float bodyYaw = player.getYaw();
        NeuralBodyEntity body = new NeuralBodyEntity(ModEntities.NEURAL_BODY, world);
        body.refreshPositionAndAngles(bodyPos.x, bodyPos.y, bodyPos.z, bodyYaw, 32.0f);
        body.setBodyYaw(bodyYaw);
        body.setHeadYaw(bodyYaw);
        body.copyPlayerAppearance(player);
        world.spawnEntity(body);

        ChunkPos bodyChunk = new ChunkPos(BlockPos.ofFloored(bodyPos));
        world.getChunkManager().addTicket(BODY_TICKET, bodyChunk, 2, bodyChunk);
        ACTIVE_TICKETS.put(player.getUuid(), new BodyTicketRecord(world.getRegistryKey(), bodyChunk, bodyPos, bodyYaw));

        // 2. Take over mob AI
        mobComp.setControlledByPlayer(true);
        mobComp.sync();

        // 3. Configure player Soul-Companion state
        comp.setProjecting(true);
        comp.setPossessedEntityUuid(mob.getUuid());
        comp.setBodyEntityUuid(body.getUuid());
        comp.setOutOfRangeTicks(0);
        comp.setCreeperChargeTicks(0);
        comp.setGolemAttackCooldownTicks(0);
        comp.setLastSignalRatio(signal.minRatio());
        comp.sync();

        player.closeHandledScreen();
        player.setInvisible(true);
        player.setNoGravity(true);
        player.setSilent(true);
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;
        player.teleport(world, mob.getX(), mob.getY(), mob.getZ(), mob.getYaw(), mob.getPitch());

        world.playSound(null, BlockPos.ofFloored(bodyPos), SoundEvents.BLOCK_SCULK_SHRIEKER_SHRIEK,
                SoundCategory.PLAYERS, 0.45f, 1.4f);
        ModNetworking.sendProjectionState(player, true, mob.getId(), bodyPos);
        player.sendMessage(Text.translatable("message.neurolink.proj_started", mob.getDisplayName()), true);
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

        UUID bodyUuid = comp.getBodyEntityUuid();
        UUID mobUuid = comp.getPossessedEntityUuid();
        comp.clearProjectionTransientState();
        MobControlExecutor.clearInput(player.getUuid());

        MinecraftServer server = player.getServer();

        // Release mob AI
        if (mobUuid != null && server != null) {
            for (ServerWorld sw : server.getWorlds()) {
                Entity entity = sw.getEntity(mobUuid);
                if (entity instanceof MobEntity mob) {
                    MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
                    mobComp.setControlledByPlayer(false);
                    mobComp.sync();
                    if (mob instanceof AllayEntity) {
                        mob.setNoGravity(false);
                    } else if (mob instanceof CreeperEntity creeper) {
                        creeper.setFuseSpeed(-1);
                    }
                    for (BoundMobEntry entry : comp.getBoundMobs()) {
                        if (entry.getMobUuid().equals(mobUuid)) {
                            entry.setLastKnownPos(mob.getBlockPos());
                            break;
                        }
                    }
                    break;
                }
            }
        }

        // Locate return position & discard body proxy + release 1x1 chunk ticket
        ServerWorld returnWorld = player.getServerWorld();
        Vec3d returnPos = player.getPos();
        float returnYaw = player.getYaw();

        if (ticket != null && server != null) {
            ServerWorld ticketWorld = server.getWorld(ticket.worldKey());
            if (ticketWorld != null) {
                returnWorld = ticketWorld;
                ticketWorld.getChunkManager().removeTicket(BODY_TICKET, ticket.chunkPos(), 2, ticket.chunkPos());
            }
            returnPos = ticket.fallbackPos();
            returnYaw = ticket.yaw();
        }

        if (bodyUuid != null && server != null) {
            for (ServerWorld sw : server.getWorlds()) {
                Entity bodyEntity = sw.getEntity(bodyUuid);
                if (bodyEntity instanceof NeuralBodyEntity body) {
                    returnWorld = sw;
                    returnPos = body.getPos();
                    returnYaw = body.getYaw();
                    body.discard();
                    break;
                }
            }
        }

        // Restore player visibility, physics, and position
        player.setInvisible(false);
        player.setNoGravity(false);
        player.setSilent(false);
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;

        if (!player.isDisconnected() && player.isAlive()) {
            player.teleport(returnWorld, returnPos.x, returnPos.y, returnPos.z, returnYaw, 0.0f);
        } else {
            player.refreshPositionAndAngles(returnPos.x, returnPos.y, returnPos.z, returnYaw, 0.0f);
        }

        if (isForced) {
            comp.setOverload(0.0);
            comp.setProjectionCooldownTicks(BACKLASH_COOLDOWN_TICKS);
            if (player.isAlive() && !player.isDisconnected()) {
                float nonLethalDamage = Math.min(4.0f, Math.max(0.0f, player.getHealth() - 1.0f));
                if (nonLethalDamage > 0.0f) {
                    player.damage(player.getDamageSources().magic(), nonLethalDamage);
                }
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 100, 0));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 100, 0));
                returnWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_SHRIEKER_SHRIEK,
                        SoundCategory.PLAYERS, 0.9f, 0.6f);
                player.sendMessage(Text.translatable("message.neurolink.proj_backlash"), true);
            }
        } else if (!player.isDisconnected()) {
            returnWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE,
                    SoundCategory.PLAYERS, 0.7f, 0.9f);
            player.sendMessage(Text.translatable("message.neurolink.proj_disconnected"), true);
        }

        comp.sync();
        if (!player.isDisconnected()) {
            ModNetworking.sendProjectionState(player, false, -1, returnPos);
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
            if (!comp.hasActiveTool() && comp.getOverload() > 0.0) {
                comp.setOverload(OverloadCalculator.stepOverload(comp.getOverload(), 0.0, 0.05));
                ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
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
        // Evaluate signal graph through Copper-Amethyst Relays
        RelayNetworkService.SignalResult signal = RelayNetworkService.evaluateSignal(
                body.getPos(), mob.getPos(), RelayNetworkService.getLoadedRelays(world.getRegistryKey()), signalRadius
        );
        comp.setLastSignalRatio(signal.minRatio());

        if (signal.activeBridgePos() != null && player.age % 10 == 0) {
            Vec3d rc = Vec3d.ofCenter(signal.activeBridgePos());
            world.spawnParticles(ParticleTypes.SCULK_SOUL, rc.x, rc.y + 0.65, rc.z,
                    2, 0.25, 0.25, 0.25, 0.01);
        }

        if (signal.minRatio() > OverloadCalculator.OVERLOAD_DISCONNECT_RATIO) {
            comp.setOutOfRangeTicks(comp.getOutOfRangeTicks() + 1);
            if (comp.getOutOfRangeTicks() >= OUT_OF_RANGE_MAX_TICKS) {
                disconnectProjection(player, false);
                return;
            }
        } else {
            comp.setOutOfRangeTicks(0);
        }

        double nextOverload = OverloadCalculator.stepOverload(comp.getOverload(), signal.minRatio(), 0.05);
        comp.setOverload(nextOverload);
        if (nextOverload >= OverloadCalculator.MAX_OVERLOAD) {
            disconnectProjection(player, true);
            return;
        }

        ModNetworking.sendProjectionTelemetry(
                player,
                (float) comp.getOverload(),
                comp.getCreeperChargeTicks(),
                comp.getGolemAttackCooldownTicks(),
                (float) comp.getLastSignalRatio()
        );
    }

    private static int getTickEnergyCost(MobEntity mob, int playerAge) {
        if (playerAge % NeuralEnergyRules.PROJECTION_COST_INTERVAL_TICKS != 0) {
            return 0;
        }
        if (mob instanceof AllayEntity) {
            return NeuralEnergyRules.PROJECTION_ALLAY_COST;
        }
        if (mob instanceof IronGolemEntity) {
            return NeuralEnergyRules.PROJECTION_GOLEM_COST;
        }
        if (mob instanceof CreeperEntity) {
            return NeuralEnergyRules.PROJECTION_CREEPER_COST;
        }
        return 0;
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
