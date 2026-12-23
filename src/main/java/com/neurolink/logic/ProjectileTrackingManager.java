package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.mixin.PersistentProjectileEntityAccessor;
import com.neurolink.mixin.TridentEntityAccessor;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModSounds;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.entity.projectile.thrown.ExperienceBottleEntity;
import net.minecraft.entity.projectile.thrown.PotionEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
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
    private static final DustParticleEffect TRAIL_PARTICLE =
            new DustParticleEffect(new Vector3f(1.0f, 0.42f, 0.24f), 0.75f);

    private static final class TrackingTask {
        final UUID projectileUuid;
        final UUID targetUuid;
        final UUID ownerUuid;
        final RegistryKey<World> dimensionKey;
        final double cruiseSpeed;
        final boolean originalNoGravity;
        int remainingTicks;

        TrackingTask(
                UUID projectileUuid,
                UUID targetUuid,
                UUID ownerUuid,
                RegistryKey<World> dimensionKey,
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

    public static void setPlayerSelectedTarget(ServerPlayerEntity player, int entityId) {
        if (player == null) {
            return;
        }
        if (entityId < 0) {
            SELECTED_TARGETS.remove(player.getUuid());
        } else {
            SELECTED_TARGETS.put(player.getUuid(), entityId);
        }
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(player).getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.PROJECTILE_TRACKING)) {
            SELECTED_TARGETS.remove(player.getUuid());
            VOLLEY_CACHE.remove(player.getUuid());
        }
    }

    public static void registerEvents() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> onEntityLoaded(entity, world));
        ServerTickEvents.END_SERVER_TICK.register(ProjectileTrackingManager::tickServer);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> ModNetworking.sendServerRules(handler.player, server.isPvpEnabled()))
        );

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID playerId = handler.player.getUuid();
            VOLLEY_CACHE.remove(playerId);
            SELECTED_TARGETS.remove(playerId);
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof ProjectileEntity projectile) {
                TrackingTask removed = ACTIVE_TRACKS.remove(projectile.getUuid());
                if (removed != null) {
                    projectile.setNoGravity(removed.originalNoGravity);
                }
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ACTIVE_TRACKS.clear();
            VOLLEY_CACHE.clear();
            SELECTED_TARGETS.clear();
        });
    }

    public static boolean isTrackableProjectile(Entity entity) {
        if (!(entity instanceof ProjectileEntity projectile)) {
            return false;
        }
        if (projectile instanceof EnderPearlEntity || projectile instanceof ExperienceBottleEntity) {
            return false;
        }
        if (projectile instanceof PersistentProjectileEntity) {
            return !hasProjectileStopped(projectile);
        }
        if (projectile instanceof FireworkRocketEntity firework) {
            return firework.wasShotAtAngle();
        }
        return projectile instanceof SnowballEntity
                || projectile instanceof EggEntity
                || projectile instanceof PotionEntity;
    }

    private static void onEntityLoaded(Entity entity, ServerWorld world) {
        if (entity.age > 1 || !isTrackableProjectile(entity)) {
            return;
        }
        ProjectileEntity projectile = (ProjectileEntity) entity;
        if (ACTIVE_TRACKS.containsKey(projectile.getUuid())) {
            return;
        }
        if (!(projectile.getOwner() instanceof ServerPlayerEntity player)
                || !player.isAlive()
                || player.isDisconnected()
                || player.getServerWorld() != world) {
            return;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isConsciousnessDetached()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.PROJECTILE_TRACKING)) {
            return;
        }

        MinecraftServer server = world.getServer();
        int currentTick = server.getTicks();
        UUID lockedTargetUuid = null;

        VolleyLock cached = VOLLEY_CACHE.get(player.getUuid());
        if (cached != null && cached.serverTick() == currentTick) {
            if (!cached.paid() || cached.targetUuid() == null) {
                return;
            }
            lockedTargetUuid = cached.targetUuid();
        } else {
            LivingEntity target = resolveLockedTargetForShot(player, world);
            if (target == null) {
                VOLLEY_CACHE.put(player.getUuid(), new VolleyLock(currentTick, null, false));
                return;
            }
            int trackingCost = NeuralEnergyRules.getProjectileTrackingCost();
            if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, trackingCost)) {
                VOLLEY_CACHE.put(player.getUuid(), new VolleyLock(currentTick, null, false));
                return;
            }
            lockedTargetUuid = target.getUuid();
            VOLLEY_CACHE.put(player.getUuid(), new VolleyLock(currentTick, lockedTargetUuid, true));
            world.playSound(null, player.getBlockPos(), ModSounds.PROJECTILE_LAUNCH_LOCK,
                    SoundCategory.PLAYERS, 0.55f, 1.75f);
        }

        boolean originalNoGravity = projectile.hasNoGravity();
        double cruiseSpeed = Math.max(ProjectileTrackingRules.MIN_STEER_SPEED, projectile.getVelocity().length());
        projectile.setNoGravity(true);

        ACTIVE_TRACKS.put(
                projectile.getUuid(),
                new TrackingTask(
                        projectile.getUuid(),
                        lockedTargetUuid,
                        player.getUuid(),
                        world.getRegistryKey(),
                        cruiseSpeed,
                        originalNoGravity
                )
        );
    }

    private static LivingEntity resolveLockedTargetForShot(ServerPlayerEntity player, ServerWorld world) {
        boolean pvpEnabled = world.getServer().isPvpEnabled();
        Integer selectedId = SELECTED_TARGETS.get(player.getUuid());
        if (selectedId != null && selectedId >= 0) {
            Entity selected = world.getEntityById(selectedId);
            if (selected instanceof LivingEntity living
                    && ProjectileTrackingRules.isPinnedTargetStillValid(world, player, living, 1.0f, pvpEnabled)) {
                return living;
            }
            SELECTED_TARGETS.remove(player.getUuid());
        }
        return ProjectileTrackingRules.findConeTarget(world, player, 1.0f, pvpEnabled);
    }

    private static void tickServer(MinecraftServer server) {
        if (ACTIVE_TRACKS.isEmpty()) {
            return;
        }
        for (TrackingTask task : List.copyOf(ACTIVE_TRACKS.values())) {
            ServerWorld world = server.getWorld(task.dimensionKey);
            Entity projEntity = world != null ? world.getEntity(task.projectileUuid) : null;
            if (!(projEntity instanceof ProjectileEntity projectile) || !projectile.isAlive() || hasProjectileStopped(projectile)) {
                if (projEntity instanceof ProjectileEntity p) {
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
            if (projectile.squaredDistanceTo(target) > maxFlightRange * maxFlightRange) {
                projectile.setNoGravity(task.originalNoGravity);
                ACTIVE_TRACKS.remove(task.projectileUuid);
                continue;
            }

            projectile.setNoGravity(true);
            Vec3d steered = ProjectileTrackingRules.steerVelocity(
                    projectile.getVelocity(),
                    projectile.getPos(),
                    target.getBoundingBox().getCenter(),
                    target.getVelocity(),
                    task.cruiseSpeed
            );
            projectile.setVelocity(steered);
            syncProjectileRotation(projectile, steered);
            projectile.velocityModified = true;

            world.spawnParticles(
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

    private static boolean hasProjectileStopped(ProjectileEntity projectile) {
        if (projectile instanceof PersistentProjectileEntity persistent
                && ((PersistentProjectileEntityAccessor) persistent).neurolink$isInGround()) {
            return true;
        }
        if (projectile instanceof TridentEntity trident) {
            return trident.returnTimer > 0 || ((TridentEntityAccessor) trident).neurolink$hasDealtDamage();
        }
        return false;
    }

    private static void syncProjectileRotation(ProjectileEntity projectile, Vec3d vel) {
        double horiz = vel.horizontalLength();
        if (vel.lengthSquared() < 1.0E-8) {
            return;
        }
        float yaw = (float) (MathHelper.atan2(vel.x, vel.z) * MathHelper.DEGREES_PER_RADIAN);
        float pitch = (float) (MathHelper.atan2(vel.y, horiz) * MathHelper.DEGREES_PER_RADIAN);
        projectile.setYaw(yaw);
        projectile.setPitch(pitch);
    }
}
