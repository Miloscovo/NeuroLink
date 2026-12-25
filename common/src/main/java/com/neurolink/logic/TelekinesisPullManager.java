package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
        final ResourceKey<Level> dimensionKey;
        int remainingTicks;

        PullTask(UUID itemUuid, UUID ownerUuid, ResourceKey<Level> dimensionKey, int remainingTicks) {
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

    public static void onServerTickEnd(MinecraftServer server) {
        tickServer(server);
    }

    public static void onPlayerDisconnect(ServerPlayer player, MinecraftServer server) {
        UUID playerId = player.getUUID();
        COOLDOWN_UNTIL_TICK.remove(playerId);
        releasePlayerTasks(server, playerId);
    }

    public static void onEntityUnload(Entity entity) {
        if (entity instanceof ItemEntity item && ACTIVE_PULLS.remove(item.getUUID()) != null) {
            item.setNoGravity(false);
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        for (PullTask task : List.copyOf(ACTIVE_PULLS.values())) {
            ServerLevel world = server.getLevel(task.dimensionKey);
            if (world != null && world.getEntity(task.itemUuid) instanceof ItemEntity item) {
                releaseItem(item, false);
            }
        }
        ACTIVE_PULLS.clear();
        COOLDOWN_UNTIL_TICK.clear();
    }

    public static void tryStartPull(ServerPlayer player, int entityId) {
        if (player == null || !player.isAlive() || player.hasDisconnected()) {
            return;
        }

        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isConsciousnessDetached()) {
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
        int nowTick = server.getTickCount();
        int readyTick = COOLDOWN_UNTIL_TICK.getOrDefault(player.getUUID(), 0);
        if (nowTick < readyTick) {
            return;
        }

        ServerLevel world = player.serverLevel();
        Entity target = world.getEntity(entityId);
        if (!(target instanceof ItemEntity item) || !item.isAlive()) {
            return;
        }

        if (ACTIVE_PULLS.containsKey(item.getUUID())) {
            return;
        }

        Vec3 eyePos = player.getEyePosition();
        Vec3 itemCenter = item.getBoundingBox().getCenter();
        double dist = eyePos.distanceTo(itemCenter);
        if (dist > TelekinesisConstants.getMaxServerPullRange() || dist <= TelekinesisConstants.ARRIVAL_DISTANCE) {
            return;
        }

        BlockHitResult blockHit = world.clip(new ClipContext(
                eyePos,
                itemCenter,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        if (blockHit.getType() != HitResult.Type.MISS) {
            return;
        }

        int energyCost = TelekinesisConstants.getEnergyCost();
        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, energyCost)) {
            player.displayClientMessage(Component.translatable("message.neurolink.telekinesis_no_energy",
                    energyCost), true);
            return;
        }

        COOLDOWN_UNTIL_TICK.put(player.getUUID(), nowTick + TelekinesisConstants.COOLDOWN_TICKS);

        item.setNoPickUpDelay();
        item.setNoGravity(true);
        ACTIVE_PULLS.put(
                item.getUUID(),
                new PullTask(item.getUUID(), player.getUUID(), world.dimension(), TelekinesisConstants.MAX_PULL_TICKS)
        );

        world.playSound(null, player.blockPosition(), ModSounds.TELEKINESIS_PULL.get(),
                SoundSource.PLAYERS, 0.65f, 1.45f);
        world.playSound(null, item.blockPosition(), ModSounds.TELEKINESIS_PULL_TARGET.get(),
                SoundSource.PLAYERS, 0.45f, 1.55f);
    }

    private static void tickServer(MinecraftServer server) {
        if (ACTIVE_PULLS.isEmpty()) {
            return;
        }
        for (PullTask task : List.copyOf(ACTIVE_PULLS.values())) {
            ServerLevel world = server.getLevel(task.dimensionKey);
            Entity entity = world != null ? world.getEntity(task.itemUuid) : null;
            if (!(entity instanceof ItemEntity item) || !item.isAlive()) {
                ACTIVE_PULLS.remove(task.itemUuid);
                continue;
            }

            ServerPlayer owner = server.getPlayerList().getPlayer(task.ownerUuid);
            if (owner == null
                    || owner.hasDisconnected()
                    || !owner.isAlive()
                    || owner.serverLevel() != world
                    || ModComponents.getPlayerNeural(owner).isConsciousnessDetached()) {
                releaseItem(item, true);
                ACTIVE_PULLS.remove(task.itemUuid);
                continue;
            }

            Vec3 torsoTarget = owner.position().add(0.0, owner.getBbHeight() * 0.6, 0.0);
            Vec3 toTarget = torsoTarget.subtract(item.position());
            double dist = toTarget.length();

            if (dist <= TelekinesisConstants.ARRIVAL_DISTANCE || task.remainingTicks <= 0) {
                releaseItem(item, true);
                ACTIVE_PULLS.remove(task.itemUuid);
                continue;
            }

            Vec3 dir = toTarget.scale(1.0 / dist);
            double speed = TelekinesisConstants.computePullSpeed(dist);
            Vec3 desiredVel = dir.scale(speed);

            Vec3 blended = item.getDeltaMovement().lerp(desiredVel, 0.75);
            Vec3 nextVel = blended.lengthSqr() > 1.0E-6
                    ? blended.normalize().scale(speed)
                    : desiredVel;

            if (item.horizontalCollision && dir.y < 0.25) {
                nextVel = new Vec3(nextVel.x, Math.max(nextVel.y, TelekinesisConstants.OBSTACLE_LIFT_VELOCITY), nextVel.z);
            }

            item.setDeltaMovement(nextVel);
            item.hurtMarked = true;

            if (task.remainingTicks % 2 == 0) {
                world.sendParticles(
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
                ServerLevel world = server.getLevel(task.dimensionKey);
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
            item.setDeltaMovement(item.getDeltaMovement().scale(TelekinesisConstants.ARRIVAL_VELOCITY_DAMPING));
        }
        item.hurtMarked = true;
    }
}
