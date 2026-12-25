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
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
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
        final ResourceKey<Level> worldKey;
        final ChunkPos chunkPos;
        final Vec3 originPos;
        final float originYaw;
        final float originPitch;
        final double maxRange;

        double peakFallDistance = 0.0;
        boolean wasOnGround = true;
        int tickCounter = 0;
        final List<HazardMarker> reportedHazards = new ArrayList<>();
        final Set<Integer> spottedHostileIds = new HashSet<>();
        float lastSentOverload = -1.0f;

        StealthSession(
                ResourceKey<Level> worldKey,
                ChunkPos chunkPos,
                Vec3 originPos,
                float originYaw,
                float originPitch,
                double maxRange,
                boolean initialOnGround
        ) {
            this.worldKey = worldKey;
            this.chunkPos = chunkPos;
            this.originPos = originPos;
            this.originYaw = originYaw;
            this.originPitch = originPitch;
            this.maxRange = maxRange;
            this.wasOnGround = initialOnGround;
        }
    }

    public record HandoffBody(
            ResourceKey<Level> worldKey,
            ChunkPos chunkPos,
            Vec3 originPos,
            float originYaw,
            float originPitch,
            UUID bodyUuid
    ) {
    }

    private static final Map<UUID, StealthSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();

    private ConsciousnessStealthManager() {
    }

    public static HandoffBody peekSessionAnchor(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        StealthSession session = ACTIVE_SESSIONS.get(player.getUUID());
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
    public static HandoffBody consumeSessionForProjection(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        StealthSession session = ACTIVE_SESSIONS.remove(player.getUUID());
        UUID bodyUuid = comp.getBodyEntityUuid();
        if (!comp.isStealthing() || session == null || bodyUuid == null) {
            return null;
        }
        comp.setStealthing(false);
        return new HandoffBody(
                session.worldKey,
                session.chunkPos,
                session.originPos,
                session.originYaw,
                session.originPitch,
                bodyUuid
        );
    }

    public static void onServerTickEnd(MinecraftServer server) {
        tickAllPlayers(server);
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        stopStealth(player, false);
    }

    public static void onServerStopping(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            stopStealth(player, false);
        }
        ACTIVE_SESSIONS.clear();
    }

    public static void onPlayerChangedDimension(ServerPlayer player) {
        stopStealth(player, false);
    }

    public static void onLivingDeath(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            stopStealth(player, false);
        }
    }

    public static boolean onBeforeBlockBreak(Player player) {
        return player == null || !ModComponents.getPlayerNeural(player).isConsciousnessDetached();
    }

    public static void onEquipmentChanged(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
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

    public static void toggleStealth(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isStealthing()) {
            stopStealth(player, false);
        } else {
            startStealth(player);
        }
    }

    public static void startStealth(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.hasDisconnected() || player.isSpectator()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isStealthing()) {
            stopStealth(player, false);
            return;
        }
        if (comp.isProjecting()) {
            player.displayClientMessage(Component.translatable("message.neurolink.stealth_blocked_projecting"), true);
            return;
        }
        if (comp.getStealthCooldownTicks() > 0) {
            int sec = Math.max(1, (comp.getStealthCooldownTicks() + 19) / 20);
            player.displayClientMessage(Component.translatable("message.neurolink.stealth_on_cooldown", sec), true);
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty()
                || !(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || iface.getTier() < NeuralChipType.CONSCIOUSNESS_STEALTH.tier()) {
            player.displayClientMessage(Component.translatable("message.neurolink.need_chip_tier", 3), true);
            return;
        }
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.CONSCIOUSNESS_STEALTH)) {
            player.displayClientMessage(Component.translatable("message.neurolink.proj_missing_chip",
                    Component.translatable("item.neurolink." + NeuralChipType.CONSCIOUSNESS_STEALTH.id())), true);
            return;
        }

        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        int startCost = NeuralEnergyRules.scaleEnergyCost(
                cfg.energy().stealthStartCost(),
                cfg.energy().energyCostMultiplier()
        );
        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, startCost)) {
            player.displayClientMessage(Component.translatable("message.neurolink.stealth_no_energy"), true);
            return;
        }

        if (comp.hasActiveTool()) {
            TelekineticOperationManager.recallTool(player, true, null);
        }

        ServerLevel world = player.serverLevel();
        Vec3 originPos = player.position();
        float originYaw = player.getYRot();
        float originPitch = player.getXRot();

        NeuralBodyEntity body = new NeuralBodyEntity(ModEntities.NEURAL_BODY.get(), world);
        body.moveTo(originPos.x, originPos.y, originPos.z, originYaw, 32.0f);
        body.setYBodyRot(originYaw);
        body.setYHeadRot(originYaw);
        body.copyPlayerAppearance(player);
        world.addFreshEntity(body);

        // Redirect any mobs currently locked onto the player away before entering detached mode
        clearMobAggroOnPlayer(world, player);

        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(originPos));
        world.getChunkSource().addRegionTicket(NeuralProjectionManager.BODY_TICKET, chunkPos, 2, chunkPos);

        double maxRange = cfg.abilities().stealthMaxRange();

        ACTIVE_SESSIONS.put(player.getUUID(), new StealthSession(
                world.dimension(),
                chunkPos,
                originPos,
                originYaw,
                originPitch,
                maxRange,
                player.onGround()
        ));

        comp.setStealthing(true);
        comp.setBodyEntityUuid(body.getUUID());
        comp.setBodyFallbackLocation(world.dimension().location().toString(), originPos, originYaw);
        comp.setOutOfRangeTicks(0);
        comp.sync();

        player.closeContainer();
        player.setInvisible(true);
        player.setSilent(true);
        player.clearFire();
        player.fallDistance = 0.0f;

        world.playSound(null, BlockPos.containing(originPos), ModSounds.STEALTH_START.get(),
                SoundSource.PLAYERS, 0.65f, 1.25f);
        ModNetworking.sendStealthState(player, true, originPos, originYaw, originPitch, false, maxRange);
        ModNetworking.sendOperationTelemetry(player, (float) comp.getOverload());
        player.displayClientMessage(Component.translatable("message.neurolink.stealth_started"), true);
    }

    private static void clearMobAggroOnPlayer(ServerLevel world, ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(48.0, 24.0, 48.0);
        for (Mob mob : world.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && m.getTarget() == player)) {
            mob.setTarget(null);
            mob.setAggressive(false);
        }
    }

    public static void stopStealth(ServerPlayer player, boolean isForced) {
        stopStealthInternal(player, isForced, null);
    }

    private static void stopStealthInternal(ServerPlayer player, boolean isForced, HazardKind lethalHazard) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        StealthSession session = ACTIVE_SESSIONS.remove(player.getUUID());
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
        ServerLevel returnWorld = player.serverLevel();
        Vec3 returnPos = session != null ? session.originPos : (hasNbtFallback ? new Vec3(nbtX, nbtY, nbtZ) : player.position());
        float returnYaw = session != null ? session.originYaw : (hasNbtFallback ? nbtYaw : player.getYRot());
        float returnPitch = session != null ? session.originPitch : player.getXRot();

        if (session != null && server != null) {
            ServerLevel originWorld = server.getLevel(session.worldKey);
            if (originWorld != null) {
                returnWorld = originWorld;
                originWorld.getChunkSource().removeRegionTicket(NeuralProjectionManager.BODY_TICKET, session.chunkPos, 2, session.chunkPos);
            }
        } else if (hasNbtFallback && nbtDimId != null && server != null) {
            ResourceLocation dimId = ResourceLocation.tryParse(nbtDimId);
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
                returnWorld.getChunk(BlockPos.containing(returnPos));
                Entity bodyEntity = returnWorld.getEntity(bodyUuid);
                if (bodyEntity instanceof NeuralBodyEntity body) {
                    returnPos = body.position();
                    returnYaw = body.getYRot();
                    body.discard();
                }
            }
        }

        player.setInvisible(false);
        player.setSilent(false);
        player.clearFire();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0f;

        if (!player.hasDisconnected() && player.isAlive()) {
            player.teleportTo(returnWorld, returnPos.x, returnPos.y, returnPos.z, returnYaw, returnPitch);
        } else {
            player.moveTo(returnPos.x, returnPos.y, returnPos.z, returnYaw, returnPitch);
        }

        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        int baseCooldown = cfg.abilities().stealthCooldownTicks();
        double maxRange = session != null ? session.maxRange : cfg.abilities().stealthMaxRange();

        if (isForced) {
            comp.setOverload(0.0);
            comp.setStealthCooldownTicks(baseCooldown * 2);
            if (player.isAlive() && !player.hasDisconnected()) {
                float nonLethalDamage = Math.min(4.0f, Math.max(0.0f, player.getHealth() - 1.0f));
                if (nonLethalDamage > 0.0f) {
                    player.hurt(player.damageSources().magic(), nonLethalDamage);
                }
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0, false, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0, false, false, true));
                returnWorld.playSound(null, player.blockPosition(), ModSounds.STEALTH_BACKLASH.get(),
                        SoundSource.PLAYERS, 0.9f, 0.6f);
                player.displayClientMessage(Component.translatable("message.neurolink.stealth_backlash"), true);
            }
        } else {
            comp.setStealthCooldownTicks(baseCooldown);
            if (!player.hasDisconnected()) {
                returnWorld.playSound(null, player.blockPosition(), ModSounds.STEALTH_PLAYBACK.get(),
                        SoundSource.PLAYERS, 0.8f, 1.2f);
                if (lethalHazard != null) {
                    player.displayClientMessage(Component.translatable("message.neurolink.stealth_danger_abort",
                            Component.translatable("hud.neurolink.stealth_hazard." + lethalHazard.name().toLowerCase())), true);
                } else {
                    player.displayClientMessage(Component.translatable("message.neurolink.stealth_completed"), true);
                }
            }
        }

        comp.sync();
        if (!player.hasDisconnected()) {
            ModNetworking.sendStealthState(player, false, returnPos, returnYaw, returnPitch, isForced, maxRange);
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

        if (comp.getStealthCooldownTicks() > 0) {
            comp.setStealthCooldownTicks(comp.getStealthCooldownTicks() - 1);
            if (comp.getStealthCooldownTicks() == 0) {
                comp.sync();
            }
        }

        if (!comp.isStealthing()) {
            return;
        }

        StealthSession session = ACTIVE_SESSIONS.get(player.getUUID());
        if (session == null
                || !player.isAlive()
                || player.hasDisconnected()
                || !hasValidStealthEquipment(comp)
                || !player.serverLevel().dimension().equals(session.worldKey)) {
            stopStealth(player, false);
            return;
        }

        ServerLevel world = player.serverLevel();
        Entity bodyEntity = comp.getBodyEntityUuid() != null ? world.getEntity(comp.getBodyEntityUuid()) : null;
        if (!(bodyEntity instanceof NeuralBodyEntity) || !bodyEntity.isAlive()) {
            stopStealth(player, false);
            return;
        }

        player.setInvisible(true);
        player.setSilent(true);
        player.clearFire();
        player.getFoodData().setExhaustion(0.0f);

        session.tickCounter++;

        // 1. Track virtual fall height without applying real fall damage
        boolean onGround = player.onGround();
        boolean landed = !session.wasOnGround && onGround;
        if (player.fallDistance > session.peakFallDistance) {
            session.peakFallDistance = player.fallDistance;
        }

        boolean inLava = player.isInLava()
                || world.getBlockState(player.blockPosition()).getFluidState().is(FluidTags.LAVA)
                || world.getBlockState(BlockPos.containing(player.getX(), player.getY() + 0.1, player.getZ())).getFluidState().is(FluidTags.LAVA);
        HazardKind envHazard = ConsciousnessStealthRules.evaluateEnvironmentHazard(
                inLava,
                player.getY(),
                world.getMinBuildHeight(),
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

        // 3. Per-second battery drain (no hard duration limit)
        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        if (session.tickCounter % 20 == 0) {
            int perSecCost = NeuralEnergyRules.scaleEnergyCost(
                    cfg.energy().stealthCostPerSecond(),
                    cfg.energy().energyCostMultiplier()
            );
            if (perSecCost > 0 && !NeuralInterfaceItem.tryConsumeEnergy(player, comp, perSecCost)) {
                player.displayClientMessage(Component.translatable("message.neurolink.stealth_energy_depleted"), true);
                stopStealth(player, false);
                return;
            }
        }

        // 4. Overload progression (decays gently inside maxRange, steep spike past maxRange)
        double distance = player.position().distanceTo(session.originPos);
        double nextOverload = ConsciousnessStealthRules.stepStealthOverload(
                comp.getOverload(),
                distance,
                session.maxRange,
                cfg.overload().naturalDecayPerSecond(),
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
            ServerLevel world,
            ServerPlayer player,
            StealthSession session,
            List<HazardMarker> newHazards,
            List<Integer> newHostileIds
    ) {
        Vec3 playerPos = player.position();
        AABB proxBox = player.getBoundingBox().inflate(ConsciousnessStealthRules.WARDEN_MARK_DISTANCE + 0.5);
        for (Mob mob : world.getEntitiesOfClass(Mob.class, proxBox,
                m -> m.isAlive() && (m instanceof Enemy || m instanceof Warden))) {
            boolean isWarden = mob instanceof Warden;
            double dist = mob.getBoundingBox().getCenter().distanceTo(player.getBoundingBox().getCenter());
            HazardCheckResult result = ConsciousnessStealthRules.evaluateMobProximity(isWarden, dist);
            if (result.hasHazard()) {
                HazardMarker marker = new HazardMarker(mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), result.markKind());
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
            Vec3 eyePos = player.getEyePosition();
            Vec3 look = player.getViewVector(1.0f).normalize();
            AABB scanBox = player.getBoundingBox().inflate(HOSTILE_SCAN_RANGE);
            for (Mob mob : world.getEntitiesOfClass(Mob.class, scanBox,
                    m -> m.isAlive() && (m instanceof Enemy || m instanceof Warden))) {
                if (session.spottedHostileIds.contains(mob.getId())) {
                    continue;
                }
                Vec3 center = mob.getBoundingBox().getCenter();
                double distSq = center.distanceToSqr(eyePos);
                if (distSq > HOSTILE_SCAN_RANGE * HOSTILE_SCAN_RANGE) {
                    continue;
                }
                if (distSq > HOSTILE_SCAN_CLOSE_DIST_SQ) {
                    Vec3 toMob = center.subtract(eyePos).normalize();
                    if (look.dot(toMob) < HOSTILE_SCAN_CONE_DOT) {
                        continue;
                    }
                }
                BlockHitResult hit = world.clip(new ClipContext(
                        eyePos, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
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
