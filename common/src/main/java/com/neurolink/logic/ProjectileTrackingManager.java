package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.mixin.PersistentProjectileEntityAccessor;
import com.neurolink.mixin.TridentEntityAccessor;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles server-side missile-lock acquisition on player projectile spawn and agile
 * single-target homing steering in flight when the T3 Projectile Tracking Chip is installed.
 */
public final class ProjectileTrackingManager {
    private static final DustParticleOptions TRAIL_PARTICLE =
            new DustParticleOptions(new Vector3f(1.0f, 0.42f, 0.24f), 0.75f);

    private static final class TrackingTask {
        final UUID projectileUuid;
        final UUID targetUuid;
        final UUID ownerUuid;
        final ResourceKey<Level> dimensionKey;
        final double cruiseSpeed;
        final boolean originalNoGravity;
        int remainingTicks;

        TrackingTask(
                UUID projectileUuid,
                UUID targetUuid,
                UUID ownerUuid,
                ResourceKey<Level> dimensionKey,
                double cruiseSpeed,
                boolean originalNoGravity
        ) {
            this.projectileUuid = projectileUuid;
            this.targetUuid = targetUuid;
            this.ownerUuid = ownerUuid;
            this.dimensionKey = dimensionKey;
            this.cruiseSpeed = cruiseSpeed;
            this.originalNoGravity = originalNoGravity;
            this.remainingTicks = ProjectileTrackingRules.MAX_TRACK_TICKS;
        }
    }

    private record VolleyLock(int serverTick, UUID targetUuid, boolean paid) {
    }

    private static final Map<UUID, TrackingTask> ACTIVE_TRACKS = new ConcurrentHashMap<>();
    private static final Map<UUID, VolleyLock> VOLLEY_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> SELECTED_TARGETS = new ConcurrentHashMap<>();

    private ProjectileTrackingManager() {
    }

    public static void setPlayerSelectedTarget(ServerPlayer player, int entityId) {
        if (player == null) {
            return;
        }
        if (entityId < 0) {
            SELECTED_TARGETS.remove(player.getUUID());
        } else {
            SELECTED_TARGETS.put(player.getUUID(), entityId);
        }
    }

    public static void onEquipmentChanged(ServerPlayer player) {
        if (player == null) {
            return;
        }
        ItemStack equipped = ModComponents.getPlayerNeural(player).getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.PROJECTILE_TRACKING)) {
            SELECTED_TARGETS.remove(player.getUUID());
            VOLLEY_CACHE.remove(player.getUUID());
        }
    }

    public static void onEntityLoad(Entity entity, ServerLevel world) {
        onEntityLoaded(entity, world);
    }

    public static void onServerTickEnd(MinecraftServer server) {
        tickServer(server);
    }

    public static void onPlayerJoin(ServerPlayer player, MinecraftServer server) {
        ModNetworking.sendServerRules(player, server.isPvpAllowed());
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        UUID playerId = player.getUUID();
        VOLLEY_CACHE.remove(playerId);
        SELECTED_TARGETS.remove(playerId);
    }

    public static void onEntityUnload(Entity entity) {
        if (entity instanceof Projectile projectile) {
            TrackingTask removed = ACTIVE_TRACKS.remove(projectile.getUUID());
            if (removed != null) {
                projectile.setNoGravity(removed.originalNoGravity);
            }
        }
    }

    public static void onServerStopping() {
        ACTIVE_TRACKS.clear();
        VOLLEY_CACHE.clear();
        SELECTED_TARGETS.clear();
    }

    public static boolean isTrackableProjectile(Entity entity) {
        if (!(entity instanceof Projectile projectile)) {
            return false;
        }
        if (projectile instanceof ThrownEnderpearl || projectile instanceof ThrownExperienceBottle) {
            return false;
        }
        if (projectile instanceof AbstractArrow) {
            return !hasProjectileStopped(projectile);
        }
        if (projectile instanceof FireworkRocketEntity firework) {
            return firework.isShotAtAngle();
        }
        return projectile instanceof Snowball
                || projectile instanceof ThrownEgg
                || projectile instanceof ThrownPotion;
    }

    private static void onEntityLoaded(Entity entity, ServerLevel world) {
        if (entity.tickCount > 1 || !isTrackableProjectile(entity)) {
            return;
        }
        Projectile projectile = (Projectile) entity;
        if (ACTIVE_TRACKS.containsKey(projectile.getUUID())) {
            return;
        }
        if (!(projectile.getOwner() instanceof ServerPlayer player)
                || !player.isAlive()
                || player.hasDisconnected()
                || player.serverLevel() != world) {
            return;
        }

        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isConsciousnessDetached()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.PROJECTILE_TRACKING)) {
            return;
        }

        MinecraftServer server = world.getServer();
        int currentTick = server.getTickCount();
        UUID lockedTargetUuid = null;

        VolleyLock cached = VOLLEY_CACHE.get(player.getUUID());
        if (cached != null && cached.serverTick() == currentTick) {
            if (!cached.paid() || cached.targetUuid() == null) {
                return;
            }
            lockedTargetUuid = cached.targetUuid();
        } else {
            LivingEntity target = resolveLockedTargetForShot(player, world);
            if (target == null) {
                VOLLEY_CACHE.put(player.getUUID(), new VolleyLock(currentTick, null, false));
                return;
            }
            int trackingCost = NeuralEnergyRules.getProjectileTrackingCost();
            if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, trackingCost)) {
                VOLLEY_CACHE.put(player.getUUID(), new VolleyLock(currentTick, null, false));
                return;
            }
            lockedTargetUuid = target.getUUID();
            VOLLEY_CACHE.put(player.getUUID(), new VolleyLock(currentTick, lockedTargetUuid, true));
            world.playSound(null, player.blockPosition(), ModSounds.PROJECTILE_LAUNCH_LOCK.get(),
                    SoundSource.PLAYERS, 0.55f, 1.75f);
        }

        boolean originalNoGravity = projectile.isNoGravity();
        double cruiseSpeed = Math.max(ProjectileTrackingRules.MIN_STEER_SPEED, projectile.getDeltaMovement().length());
        projectile.setNoGravity(true);

        ACTIVE_TRACKS.put(
                projectile.getUUID(),
                new TrackingTask(
                        projectile.getUUID(),
                        lockedTargetUuid,
                        player.getUUID(),
                        world.dimension(),
                        cruiseSpeed,
                        originalNoGravity
                )
        );
    }

    private static LivingEntity resolveLockedTargetForShot(ServerPlayer player, ServerLevel world) {
        boolean pvpEnabled = world.getServer().isPvpAllowed();
        Integer selectedId = SELECTED_TARGETS.get(player.getUUID());
        if (selectedId != null && selectedId >= 0) {
            Entity selected = world.getEntity(selectedId);
            if (selected instanceof LivingEntity living
                    && ProjectileTrackingRules.isPinnedTargetStillValid(world, player, living, 1.0f, pvpEnabled)) {
                return living;
            }
            SELECTED_TARGETS.remove(player.getUUID());
        }
        return ProjectileTrackingRules.findConeTarget(world, player, 1.0f, pvpEnabled);
    }

    private static void tickServer(MinecraftServer server) {
        if (ACTIVE_TRACKS.isEmpty()) {
            return;
        }
        for (TrackingTask task : List.copyOf(ACTIVE_TRACKS.values())) {
            ServerLevel world = server.getLevel(task.dimensionKey);
            Entity projEntity = world != null ? world.getEntity(task.projectileUuid) : null;
            if (!(projEntity instanceof Projectile projectile) || !projectile.isAlive() || hasProjectileStopped(projectile)) {
                if (projEntity instanceof Projectile p) {
                    p.setNoGravity(task.originalNoGravity);
                }
                ACTIVE_TRACKS.remove(task.projectileUuid);
                continue;
            }

            Entity targetEntity = world.getEntity(task.targetUuid);
            if (!(targetEntity instanceof LivingEntity target) || !target.isAlive() || task.remainingTicks <= 0) {
                projectile.setNoGravity(task.originalNoGravity);
                ACTIVE_TRACKS.remove(task.projectileUuid);
                continue;
            }

            double maxFlightRange = ProjectileTrackingRules.getMaxFlightTrackRange();
            if (projectile.distanceToSqr(target) > maxFlightRange * maxFlightRange) {
                projectile.setNoGravity(task.originalNoGravity);
                ACTIVE_TRACKS.remove(task.projectileUuid);
                continue;
            }

            projectile.setNoGravity(true);
            Vec3 steered = ProjectileTrackingRules.steerVelocity(
                    projectile.getDeltaMovement(),
                    projectile.position(),
                    target.getBoundingBox().getCenter(),
                    target.getDeltaMovement(),
                    task.cruiseSpeed
            );
            projectile.setDeltaMovement(steered);
            syncProjectileRotation(projectile, steered);
            projectile.hurtMarked = true;

            world.sendParticles(
                    TRAIL_PARTICLE,
                    projectile.getX(),
                    projectile.getY(),
                    projectile.getZ(),
                    1,
                    0.02,
                    0.02,
                    0.02,
                    0.0
            );

            task.remainingTicks--;
        }
    }

    private static boolean hasProjectileStopped(Projectile projectile) {
        if (projectile instanceof AbstractArrow persistent
                && ((PersistentProjectileEntityAccessor) persistent).neurolink$isInGround()) {
            return true;
        }
        if (projectile instanceof ThrownTrident trident) {
            return trident.clientSideReturnTridentTickCount > 0 || ((TridentEntityAccessor) trident).neurolink$hasDealtDamage();
        }
        return false;
    }

    private static void syncProjectileRotation(Projectile projectile, Vec3 vel) {
        double horiz = vel.horizontalDistance();
        if (vel.lengthSqr() < 1.0E-8) {
            return;
        }
        float yaw = (float) (Mth.atan2(vel.x, vel.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (Mth.atan2(vel.y, horiz) * Mth.RAD_TO_DEG);
        projectile.setYRot(yaw);
        projectile.setXRot(pitch);
    }
}
