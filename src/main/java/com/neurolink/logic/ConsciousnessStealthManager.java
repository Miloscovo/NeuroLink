package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.ConsciousnessStealthRules.HazardCheckResult;
import com.neurolink.logic.ConsciousnessStealthRules.HazardKind;
import com.neurolink.logic.ConsciousnessStealthRules.HazardMarker;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModSounds;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the server-side lifecycle of the Consciousness Stealth mental sandbox:
 * leaves a NeuralBodyEntity proxy at origin, keeps normal physics/collisions while isolating
 * interactions/damage/aggro, detects simulated hazards, and idempotently restores the player.
 */
public final class ConsciousnessStealthManager {
    private static final double HOSTILE_SCAN_RANGE = 24.0;
    private static final double HOSTILE_SCAN_CLOSE_DIST_SQ = 64.0; // 8 blocks
    private static final double HOSTILE_SCAN_CONE_DOT = 0.35;
    private static final int MAX_SPOTTED_HOSTILES = 48;

    private static final class StealthSession {
        final RegistryKey<World> worldKey;
        final ChunkPos chunkPos;
        final Vec3d originPos;
        final float originYaw;
        final float originPitch;
        final double maxRange;
        final int maxDurationTicks;

        double peakFallDistance = 0.0;
        boolean wasOnGround = true;
        int tickCounter = 0;
        final List<HazardMarker> reportedHazards = new ArrayList<>();
        final Set<Integer> spottedHostileIds = new HashSet<>();
        float lastSentOverload = -1.0f;

        StealthSession(
                RegistryKey<World> worldKey,
                ChunkPos chunkPos,
                Vec3d originPos,
                float originYaw,
                float originPitch,
                double maxRange,
                int maxDurationTicks,
                boolean initialOnGround
        ) {
            this.worldKey = worldKey;
            this.chunkPos = chunkPos;
            this.originPos = originPos;
            this.originYaw = originYaw;
            this.originPitch = originPitch;
            this.maxRange = maxRange;
            this.maxDurationTicks = maxDurationTicks;
            this.wasOnGround = initialOnGround;
        }
    }

    public record HandoffBody(
            RegistryKey<World> worldKey,
            ChunkPos chunkPos,
            Vec3d originPos,
            float originYaw,
            float originPitch,
            UUID bodyUuid
    ) {
    }

    private static final Map<UUID, StealthSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();

    private ConsciousnessStealthManager() {
    }

    public static HandoffBody peekSessionAnchor(ServerPlayerEntity player) {
        if (player == null) {
            return null;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        StealthSession session = ACTIVE_SESSIONS.get(player.getUuid());
        UUID bodyUuid = comp.getBodyEntityUuid();
        if (!comp.isStealthing() || session == null || bodyUuid == null) {
            return null;
        }
        return new HandoffBody(
                session.worldKey,
                session.chunkPos,
                session.originPos,
                session.originYaw,
                session.originPitch,
                bodyUuid
        );
    }

    /**
     * Transfers ownership of the active stealth body proxy and chunk ticket directly into
     * NeuralProjectionManager without teleporting the player or discarding the body.
     */
    public static HandoffBody consumeSessionForProjection(ServerPlayerEntity player) {
        if (player == null) {
            return null;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        StealthSession session = ACTIVE_SESSIONS.remove(player.getUuid());
        UUID bodyUuid = comp.getBodyEntityUuid();
        if (!comp.isStealthing() || session == null || bodyUuid == null) {
            return null;
        }
        comp.setStealthing(false);
        comp.setStealthTicksRemaining(0);
        return new HandoffBody(
                session.worldKey,
                session.chunkPos,
                session.originPos,
                session.originYaw,
                session.originPitch,
                bodyUuid
        );
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(ConsciousnessStealthManager::tickAllPlayers);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                stopStealth(handler.player, false)
        );

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
                stopStealth(player, false);
            }
            ACTIVE_SESSIONS.clear();
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                stopStealth(player, false)
        );

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayerEntity player) {
                stopStealth(player, false);
            }
        });
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.isStealthing()) {
            return;
        }
        if (!hasValidStealthEquipment(comp)) {
            stopStealth(player, false);
        }
    }

    private static boolean hasValidStealthEquipment(PlayerNeuralComponent comp) {
        ItemStack equipped = comp.getEquippedInterface();
        return !equipped.isEmpty()
                && equipped.getItem() instanceof NeuralInterfaceItem iface
                && iface.getTier() >= NeuralChipType.CONSCIOUSNESS_STEALTH.tier()
                && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.CONSCIOUSNESS_STEALTH);
    }

    public static void toggleStealth(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isStealthing()) {
            stopStealth(player, false);
        } else {
            startStealth(player);
        }
    }

    public static void startStealth(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isDisconnected() || player.isSpectator()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isStealthing()) {
            stopStealth(player, false);
            return;
        }
        if (comp.isProjecting()) {
            player.sendMessage(Text.translatable("message.neurolink.stealth_blocked_projecting"), true);
            return;
        }
        if (comp.getStealthCooldownTicks() > 0) {
            int sec = Math.max(1, (comp.getStealthCooldownTicks() + 19) / 20);
            player.sendMessage(Text.translatable("message.neurolink.stealth_on_cooldown", sec), true);
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty()
                || !(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || iface.getTier() < NeuralChipType.CONSCIOUSNESS_STEALTH.tier()) {
            player.sendMessage(Text.translatable("message.neurolink.need_chip_tier", 3), true);
            return;
        }
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.CONSCIOUSNESS_STEALTH)) {
            player.sendMessage(Text.translatable("message.neurolink.proj_missing_chip",
                    Text.translatable("item.neurolink." + NeuralChipType.CONSCIOUSNESS_STEALTH.id())), true);
            return;
        }

        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        int startCost = NeuralEnergyRules.scaleEnergyCost(
                cfg.energy().stealthStartCost(),
                cfg.energy().energyCostMultiplier()
        );
        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, startCost)) {
            player.sendMessage(Text.translatable("message.neurolink.stealth_no_energy"), true);
            return;
        }

        if (comp.hasActiveTool()) {
            TelekineticOperationManager.recallTool(player, true, null);
        }

        ServerWorld world = player.getServerWorld();
        Vec3d originPos = player.getPos();
        float originYaw = player.getYaw();
        float originPitch = player.getPitch();

        NeuralBodyEntity body = new NeuralBodyEntity(ModEntities.NEURAL_BODY, world);
        body.refreshPositionAndAngles(originPos.x, originPos.y, originPos.z, originYaw, 32.0f);
        body.setBodyYaw(originYaw);
        body.setHeadYaw(originYaw);
        body.copyPlayerAppearance(player);
        world.spawnEntity(body);

        // Redirect any mobs currently locked onto the player away before entering detached mode
        clearMobAggroOnPlayer(world, player);

        ChunkPos chunkPos = new ChunkPos(BlockPos.ofFloored(originPos));
        world.getChunkManager().addTicket(NeuralProjectionManager.BODY_TICKET, chunkPos, 2, chunkPos);

        int maxDuration = cfg.abilities().stealthMaxDurationTicks();
        double maxRange = cfg.abilities().stealthMaxRange();

        ACTIVE_SESSIONS.put(player.getUuid(), new StealthSession(
                world.getRegistryKey(),
                chunkPos,
                originPos,
                originYaw,
                originPitch,
                maxRange,
                maxDuration,
                player.isOnGround()
        ));

        comp.setStealthing(true);
        comp.setStealthTicksRemaining(maxDuration);
        comp.setBodyEntityUuid(body.getUuid());
        comp.setBodyFallbackLocation(world.getRegistryKey().getValue().toString(), originPos, originYaw);
        comp.setOutOfRangeTicks(0);
        comp.sync();

        player.closeHandledScreen();
        player.setInvisible(true);
        player.setSilent(true);
        player.extinguish();
        player.fallDistance = 0.0f;

        world.playSound(null, BlockPos.ofFloored(originPos), ModSounds.STEALTH_START,
                SoundCategory.PLAYERS, 0.65f, 1.25f);
        ModNetworking.sendStealthState(player, true, originPos, originYaw, originPitch, false, maxDuration, maxRange);
        ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
        player.sendMessage(Text.translatable("message.neurolink.stealth_started"), true);
    }

    private static void clearMobAggroOnPlayer(ServerWorld world, ServerPlayerEntity player) {
        Box box = player.getBoundingBox().expand(48.0, 24.0, 48.0);
        for (MobEntity mob : world.getEntitiesByClass(MobEntity.class, box, m -> m.isAlive() && m.getTarget() == player)) {
            mob.setTarget(null);
            mob.setAttacking(false);
        }
    }

    public static void stopStealth(ServerPlayerEntity player, boolean isForced) {
        stopStealthInternal(player, isForced, null);
    }

    private static void stopStealthInternal(ServerPlayerEntity player, boolean isForced, HazardKind lethalHazard) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        StealthSession session = ACTIVE_SESSIONS.remove(player.getUuid());
        if (!comp.isStealthing() && session == null && (comp.isProjecting() || comp.getBodyEntityUuid() == null)) {
            return;
        }

        UUID bodyUuid = comp.getBodyEntityUuid();
        boolean hasNbtFallback = comp.hasBodyFallbackPos();
        String nbtDimId = comp.getBodyDimensionId();
        double nbtX = comp.getBodyFallbackX();
        double nbtY = comp.getBodyFallbackY();
        double nbtZ = comp.getBodyFallbackZ();
        float nbtYaw = comp.getBodyFallbackYaw();

        comp.clearStealthTransientState();

        MinecraftServer server = player.getServer();
        ServerWorld returnWorld = player.getServerWorld();
        Vec3d returnPos = session != null ? session.originPos : (hasNbtFallback ? new Vec3d(nbtX, nbtY, nbtZ) : player.getPos());
        float returnYaw = session != null ? session.originYaw : (hasNbtFallback ? nbtYaw : player.getYaw());
        float returnPitch = session != null ? session.originPitch : player.getPitch();

        if (session != null && server != null) {
            ServerWorld originWorld = server.getWorld(session.worldKey);
            if (originWorld != null) {
                returnWorld = originWorld;
                originWorld.getChunkManager().removeTicket(NeuralProjectionManager.BODY_TICKET, session.chunkPos, 2, session.chunkPos);
            }
        } else if (hasNbtFallback && nbtDimId != null && server != null) {
            Identifier dimId = Identifier.tryParse(nbtDimId);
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
                returnWorld.getChunk(BlockPos.ofFloored(returnPos));
                Entity bodyEntity = returnWorld.getEntity(bodyUuid);
                if (bodyEntity instanceof NeuralBodyEntity body) {
                    returnPos = body.getPos();
                    returnYaw = body.getYaw();
                    body.discard();
                }
            }
        }

        player.setInvisible(false);
        player.setSilent(false);
        player.extinguish();
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;

        if (!player.isDisconnected() && player.isAlive()) {
            player.teleport(returnWorld, returnPos.x, returnPos.y, returnPos.z, returnYaw, returnPitch);
        } else {
            player.refreshPositionAndAngles(returnPos.x, returnPos.y, returnPos.z, returnYaw, returnPitch);
        }

        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        int baseCooldown = cfg.abilities().stealthCooldownTicks();
        double maxRange = session != null ? session.maxRange : cfg.abilities().stealthMaxRange();

        if (isForced) {
            comp.setOverload(0.0);
            comp.setStealthCooldownTicks(baseCooldown * 2);
            if (player.isAlive() && !player.isDisconnected()) {
                float nonLethalDamage = Math.min(4.0f, Math.max(0.0f, player.getHealth() - 1.0f));
                if (nonLethalDamage > 0.0f) {
                    player.damage(player.getDamageSources().magic(), nonLethalDamage);
                }
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 100, 0, false, false, true));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 100, 0, false, false, true));
                returnWorld.playSound(null, player.getBlockPos(), ModSounds.STEALTH_BACKLASH,
                        SoundCategory.PLAYERS, 0.9f, 0.6f);
                player.sendMessage(Text.translatable("message.neurolink.stealth_backlash"), true);
            }
        } else {
            comp.setStealthCooldownTicks(baseCooldown);
            if (!player.isDisconnected()) {
                returnWorld.playSound(null, player.getBlockPos(), ModSounds.STEALTH_PLAYBACK,
                        SoundCategory.PLAYERS, 0.8f, 1.2f);
                if (lethalHazard != null) {
                    player.sendMessage(Text.translatable("message.neurolink.stealth_danger_abort",
                            Text.translatable("hud.neurolink.stealth_hazard." + lethalHazard.name().toLowerCase())), true);
                } else {
                    player.sendMessage(Text.translatable("message.neurolink.stealth_completed"), true);
                }
            }
        }

        comp.sync();
        if (!player.isDisconnected()) {
            ModNetworking.sendStealthState(player, false, returnPos, returnYaw, returnPitch, isForced, 0, maxRange);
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

        if (comp.getStealthCooldownTicks() > 0) {
            comp.setStealthCooldownTicks(comp.getStealthCooldownTicks() - 1);
            if (comp.getStealthCooldownTicks() == 0) {
                comp.sync();
            }
        }

        if (!comp.isStealthing()) {
            return;
        }

        StealthSession session = ACTIVE_SESSIONS.get(player.getUuid());
        if (session == null
                || !player.isAlive()
                || player.isDisconnected()
                || !hasValidStealthEquipment(comp)
                || !player.getServerWorld().getRegistryKey().equals(session.worldKey)) {
            stopStealth(player, false);
            return;
        }

        ServerWorld world = player.getServerWorld();
        Entity bodyEntity = comp.getBodyEntityUuid() != null ? world.getEntity(comp.getBodyEntityUuid()) : null;
        if (!(bodyEntity instanceof NeuralBodyEntity) || !bodyEntity.isAlive()) {
            stopStealth(player, false);
            return;
        }

        player.setInvisible(true);
        player.setSilent(true);
        player.extinguish();
        player.getHungerManager().setExhaustion(0.0f);

        session.tickCounter++;

        // 1. Track virtual fall height without applying real fall damage
        boolean onGround = player.isOnGround();
        boolean landed = !session.wasOnGround && onGround;
        if (player.fallDistance > session.peakFallDistance) {
            session.peakFallDistance = player.fallDistance;
        }

        boolean inLava = player.isInLava()
                || world.getBlockState(player.getBlockPos()).getFluidState().isIn(FluidTags.LAVA)
                || world.getBlockState(BlockPos.ofFloored(player.getX(), player.getY() + 0.1, player.getZ())).getFluidState().isIn(FluidTags.LAVA);
        HazardKind envHazard = ConsciousnessStealthRules.evaluateEnvironmentHazard(
                inLava,
                player.getY(),
                world.getBottomY(),
                session.peakFallDistance,
                landed
        );
        if (landed) {
            session.peakFallDistance = 0.0;
            player.fallDistance = 0.0f;
        }
        session.wasOnGround = onGround;

        if (envHazard != null) {
            List<HazardMarker> deltaHazards = new ArrayList<>();
            HazardMarker marker = new HazardMarker(player.getX(), player.getY() + 0.5, player.getZ(), envHazard);
            if (ConsciousnessStealthRules.shouldAddHazardMarker(session.reportedHazards, marker)) {
                session.reportedHazards.add(marker);
                deltaHazards.add(marker);
            }
            if (!deltaHazards.isEmpty()) {
                ModNetworking.sendStealthHazards(player, deltaHazards, List.of());
            }
            stopStealthInternal(player, false, envHazard);
            return;
        }

        // 2. Hostile proximity warning/lethal check & spotted mob memory outline scan
        List<HazardMarker> newHazards = new ArrayList<>();
        List<Integer> newHostileIds = new ArrayList<>();
        HazardKind lethalMobHazard = checkHostileHazardsAndScan(world, player, session, newHazards, newHostileIds);
        if (!newHazards.isEmpty() || !newHostileIds.isEmpty()) {
            ModNetworking.sendStealthHazards(player, newHazards, newHostileIds);
        }
        if (lethalMobHazard != null) {
            stopStealthInternal(player, false, lethalMobHazard);
            return;
        }

        // 3. Remaining duration & per-second battery drain
        int remaining = comp.getStealthTicksRemaining() - 1;
        comp.setStealthTicksRemaining(remaining);
        if (remaining <= 0) {
            stopStealth(player, false);
            return;
        }

        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        if (session.tickCounter % 20 == 0) {
            int perSecCost = NeuralEnergyRules.scaleEnergyCost(
                    cfg.energy().stealthCostPerSecond(),
                    cfg.energy().energyCostMultiplier()
            );
            if (perSecCost > 0 && !NeuralInterfaceItem.tryConsumeEnergy(player, comp, perSecCost)) {
                player.sendMessage(Text.translatable("message.neurolink.stealth_energy_depleted"), true);
                stopStealth(player, false);
                return;
            }
        }

        // 4. Overload progression (baseline scales to ~80% at full maxDuration, steep spike past maxRange)
        double distance = player.getPos().distanceTo(session.originPos);
        double nextOverload = ConsciousnessStealthRules.stepStealthOverload(
                comp.getOverload(),
                distance,
                session.maxRange,
                session.maxDurationTicks,
                0.05
        );
        comp.setOverload(nextOverload);
        if (nextOverload >= OverloadCalculator.MAX_OVERLOAD) {
            stopStealth(player, true);
            return;
        }

        float overloadFloat = (float) nextOverload;
        if (session.lastSentOverload < 0.0f
                || Math.abs(overloadFloat - session.lastSentOverload) >= 0.5f
                || session.tickCounter % 4 == 0) {
            session.lastSentOverload = overloadFloat;
            ModNetworking.sendOperationTelemetry(player, overloadFloat);
        }
    }

    private static HazardKind checkHostileHazardsAndScan(
            ServerWorld world,
            ServerPlayerEntity player,
            StealthSession session,
            List<HazardMarker> newHazards,
            List<Integer> newHostileIds
    ) {
        Vec3d playerPos = player.getPos();
        Box proxBox = player.getBoundingBox().expand(ConsciousnessStealthRules.WARDEN_MARK_DISTANCE + 0.5);
        for (MobEntity mob : world.getEntitiesByClass(MobEntity.class, proxBox,
                m -> m.isAlive() && (m instanceof Monster || m instanceof WardenEntity))) {
            boolean isWarden = mob instanceof WardenEntity;
            double dist = mob.getBoundingBox().getCenter().distanceTo(player.getBoundingBox().getCenter());
            HazardCheckResult result = ConsciousnessStealthRules.evaluateMobProximity(isWarden, dist);
            if (result.hasHazard()) {
                HazardMarker marker = new HazardMarker(mob.getX(), mob.getY() + mob.getHeight() * 0.5, mob.getZ(), result.markKind());
                if (ConsciousnessStealthRules.shouldAddHazardMarker(session.reportedHazards, marker)) {
                    session.reportedHazards.add(marker);
                    newHazards.add(marker);
                }
                if (session.spottedHostileIds.size() < MAX_SPOTTED_HOSTILES && session.spottedHostileIds.add(mob.getId())) {
                    newHostileIds.add(mob.getId());
                }
                if (result.lethal()) {
                    return result.markKind();
                }
            }
        }

        if (session.tickCounter % 4 == 0 && session.spottedHostileIds.size() < MAX_SPOTTED_HOSTILES) {
            Vec3d eyePos = player.getEyePos();
            Vec3d look = player.getRotationVec(1.0f).normalize();
            Box scanBox = player.getBoundingBox().expand(HOSTILE_SCAN_RANGE);
            for (MobEntity mob : world.getEntitiesByClass(MobEntity.class, scanBox,
                    m -> m.isAlive() && (m instanceof Monster || m instanceof WardenEntity))) {
                if (session.spottedHostileIds.contains(mob.getId())) {
                    continue;
                }
                Vec3d center = mob.getBoundingBox().getCenter();
                double distSq = center.squaredDistanceTo(eyePos);
                if (distSq > HOSTILE_SCAN_RANGE * HOSTILE_SCAN_RANGE) {
                    continue;
                }
                if (distSq > HOSTILE_SCAN_CLOSE_DIST_SQ) {
                    Vec3d toMob = center.subtract(eyePos).normalize();
                    if (look.dotProduct(toMob) < HOSTILE_SCAN_CONE_DOT) {
                        continue;
                    }
                }
                BlockHitResult hit = world.raycast(new RaycastContext(
                        eyePos, center, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player
                ));
                if (hit.getType() == HitResult.Type.MISS) {
                    if (session.spottedHostileIds.add(mob.getId())) {
                        newHostileIds.add(mob.getId());
                        if (session.spottedHostileIds.size() >= MAX_SPOTTED_HOSTILES) {
                            break;
                        }
                    }
                }
            }
        }
        return null;
    }
}
