package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Validates and drives single-target telekinetic item pulling on the server, ensuring
 * strict anti-floating cleanup on arrival, pickup, timeout, disconnect, or world unload.
 */
public final class TelekinesisPullManager {
    private static final class PullTask {
        final UUID itemUuid;
        final UUID ownerUuid;
        final RegistryKey<World> dimensionKey;
        int remainingTicks;

        PullTask(UUID itemUuid, UUID ownerUuid, RegistryKey<World> dimensionKey, int remainingTicks) {
            this.itemUuid = itemUuid;
            this.ownerUuid = ownerUuid;
            this.dimensionKey = dimensionKey;
            this.remainingTicks = remainingTicks;
        }
    }

    private static final Map<UUID, PullTask> ACTIVE_PULLS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> COOLDOWN_UNTIL_TICK = new ConcurrentHashMap<>();

    private TelekinesisPullManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(TelekinesisPullManager::tickServer);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID playerId = handler.player.getUuid();
            COOLDOWN_UNTIL_TICK.remove(playerId);
            releasePlayerTasks(server, playerId);
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof ItemEntity item && ACTIVE_PULLS.remove(item.getUuid()) != null) {
                item.setNoGravity(false);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (PullTask task : List.copyOf(ACTIVE_PULLS.values())) {
                ServerWorld world = server.getWorld(task.dimensionKey);
                if (world != null && world.getEntity(task.itemUuid) instanceof ItemEntity item) {
                    releaseItem(item, false);
                }
            }
            ACTIVE_PULLS.clear();
            COOLDOWN_UNTIL_TICK.clear();
        });
    }

    public static void tryStartPull(ServerPlayerEntity player, int entityId) {
        if (player == null || !player.isAlive() || player.isDisconnected()) {
            return;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || VirtualSpaceManager.isInVirtualSpace(player)) {
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_PULL)) {
            return;
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        int nowTick = server.getTicks();
        int readyTick = COOLDOWN_UNTIL_TICK.getOrDefault(player.getUuid(), 0);
        if (nowTick < readyTick) {
            return;
        }

        ServerWorld world = player.getServerWorld();
        Entity target = world.getEntityById(entityId);
        if (!(target instanceof ItemEntity item) || !item.isAlive()) {
            return;
        }

        if (ACTIVE_PULLS.containsKey(item.getUuid())) {
            return;
        }

        Vec3d eyePos = player.getEyePos();
        Vec3d itemCenter = item.getBoundingBox().getCenter();
        double dist = eyePos.distanceTo(itemCenter);
        if (dist > TelekinesisConstants.getMaxServerPullRange() || dist <= TelekinesisConstants.ARRIVAL_DISTANCE) {
            return;
        }

        BlockHitResult blockHit = world.raycast(new RaycastContext(
                eyePos,
                itemCenter,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player
        ));
        if (blockHit.getType() != HitResult.Type.MISS) {
            return;
        }

        int energyCost = TelekinesisConstants.getEnergyCost();
        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, energyCost)) {
            player.sendMessage(Text.translatable("message.neurolink.telekinesis_no_energy",
                    energyCost), true);
            return;
        }

        COOLDOWN_UNTIL_TICK.put(player.getUuid(), nowTick + TelekinesisConstants.COOLDOWN_TICKS);

        item.resetPickupDelay();
        item.setNoGravity(true);
        ACTIVE_PULLS.put(
                item.getUuid(),
                new PullTask(item.getUuid(), player.getUuid(), world.getRegistryKey(), TelekinesisConstants.MAX_PULL_TICKS)
        );

        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 0.65f, 1.45f);
        world.playSound(null, item.getBlockPos(), SoundEvents.BLOCK_SCULK_CHARGE,
                SoundCategory.PLAYERS, 0.45f, 1.55f);
    }

    private static void tickServer(MinecraftServer server) {
        if (ACTIVE_PULLS.isEmpty()) {
            return;
        }
        for (PullTask task : List.copyOf(ACTIVE_PULLS.values())) {
            ServerWorld world = server.getWorld(task.dimensionKey);
            Entity entity = world != null ? world.getEntity(task.itemUuid) : null;
            if (!(entity instanceof ItemEntity item) || !item.isAlive()) {
                ACTIVE_PULLS.remove(task.itemUuid);
                continue;
            }

            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(task.ownerUuid);
            if (owner == null
                    || owner.isDisconnected()
                    || !owner.isAlive()
                    || owner.getServerWorld() != world
                    || ModComponents.PLAYER_NEURAL.get(owner).isProjecting()) {
                releaseItem(item, true);
                ACTIVE_PULLS.remove(task.itemUuid);
                continue;
            }

            Vec3d torsoTarget = owner.getPos().add(0.0, owner.getHeight() * 0.6, 0.0);
            Vec3d toTarget = torsoTarget.subtract(item.getPos());
            double dist = toTarget.length();

            if (dist <= TelekinesisConstants.ARRIVAL_DISTANCE || task.remainingTicks <= 0) {
                releaseItem(item, true);
                ACTIVE_PULLS.remove(task.itemUuid);
                continue;
            }

            Vec3d dir = toTarget.multiply(1.0 / dist);
            double speed = TelekinesisConstants.computePullSpeed(dist);
            Vec3d desiredVel = dir.multiply(speed);

            Vec3d blended = item.getVelocity().lerp(desiredVel, 0.75);
            Vec3d nextVel = blended.lengthSquared() > 1.0E-6
                    ? blended.normalize().multiply(speed)
                    : desiredVel;

            if (item.horizontalCollision && dir.y < 0.25) {
                nextVel = new Vec3d(nextVel.x, Math.max(nextVel.y, TelekinesisConstants.OBSTACLE_LIFT_VELOCITY), nextVel.z);
            }

            item.setVelocity(nextVel);
            item.velocityModified = true;

            if (task.remainingTicks % 2 == 0) {
                world.spawnParticles(
                        ParticleTypes.SCULK_CHARGE_POP,
                        item.getX(),
                        item.getY() + 0.15,
                        item.getZ(),
                        1,
                        0.05,
                        0.05,
                        0.05,
                        0.0
                );
            }

            task.remainingTicks--;
        }
    }

    private static void releasePlayerTasks(MinecraftServer server, UUID playerUuid) {
        for (PullTask task : List.copyOf(ACTIVE_PULLS.values())) {
            if (task.ownerUuid.equals(playerUuid)) {
                ServerWorld world = server.getWorld(task.dimensionKey);
                if (world != null && world.getEntity(task.itemUuid) instanceof ItemEntity item) {
                    releaseItem(item, true);
                }
                ACTIVE_PULLS.remove(task.itemUuid);
            }
        }
    }

    private static void releaseItem(ItemEntity item, boolean dampVelocity) {
        item.setNoGravity(false);
        if (dampVelocity) {
            item.setVelocity(item.getVelocity().multiply(TelekinesisConstants.ARRIVAL_VELOCITY_DAMPING));
        }
        item.velocityModified = true;
    }
}
