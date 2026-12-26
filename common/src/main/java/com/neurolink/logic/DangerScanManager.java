package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.DangerScanRules.ValidationResult;
import com.neurolink.network.ModNetworking;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Authoritative server-side handler for the Danger Warning Chip's active tactical pulse scan.
 * Validates equipment, cooldown, and NL energy; collects hostile mobs inside a sphere sorted
 * near-to-far (capped at {@link DangerScanRules#MAX_TARGETS}); and sends the wave payload only
 * to the triggering player (never applying vanilla Glowing).
 */
public final class DangerScanManager {
    public record ScannedTarget(int entityId, float distance) {
    }

    private static final Map<UUID, Long> COOLDOWN_UNTIL_GAME_TIME = new ConcurrentHashMap<>();

    private DangerScanManager() {
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        if (player != null) {
            COOLDOWN_UNTIL_GAME_TIME.remove(player.getUUID());
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        COOLDOWN_UNTIL_GAME_TIME.clear();
    }

    public static void tryTriggerScan(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        ItemStack equipped = comp.getEquippedInterface();
        boolean hasInterface = !equipped.isEmpty() && equipped.getItem() instanceof NeuralInterfaceItem;
        boolean hasChip = hasInterface && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.DANGER_WARNING);
        boolean detached = comp.isConsciousnessDetached();
        boolean spectator = player.isSpectator();
        int energy = hasInterface ? NeuralInterfaceItem.getEnergy(equipped) : 0;

        NeuroLinkConfig cfg = NeuroLinkConfigManager.getActive();
        int cost = NeuralEnergyRules.scaleEnergyCost(
                cfg.energy().dangerScanCost(),
                cfg.energy().energyCostMultiplier()
        );
        long nowTick = getServerTick(player);
        long cooldownUntil = COOLDOWN_UNTIL_GAME_TIME.getOrDefault(player.getUUID(), 0L);
        int remainingTicks = (int) Math.max(0L, cooldownUntil - nowTick);

        ValidationResult validation = DangerScanRules.validateScanAttempt(
                hasInterface, hasChip, detached, spectator, energy, cost, remainingTicks
        );
        switch (validation) {
            case NO_CHIP, DETACHED -> {
                return;
            }
            case ON_COOLDOWN -> {
                String seconds = String.format(Locale.ROOT, "%.1f", Math.max(0.1, remainingTicks / 20.0));
                player.displayClientMessage(Component.translatable("message.neurolink.danger_scan_cooldown", seconds), true);
                return;
            }
            case NO_ENERGY -> {
                player.displayClientMessage(Component.translatable("message.neurolink.danger_scan_no_energy", cost), true);
                return;
            }
            case OK -> {
            }
        }

        if (cost > 0 && !NeuralInterfaceItem.tryConsumeEnergy(player, comp, cost)) {
            player.displayClientMessage(Component.translatable("message.neurolink.danger_scan_no_energy", cost), true);
            return;
        }

        int cooldownTicks = cfg.abilities().dangerScanCooldownTicks();
        COOLDOWN_UNTIL_GAME_TIME.put(player.getUUID(), nowTick + cooldownTicks);

        double maxRadius = cfg.abilities().dangerScanRadius();
        double maxRadiusSq = maxRadius * maxRadius;
        Vec3 origin = player.position();
        ServerLevel level = player.serverLevel();
        AABB box = player.getBoundingBox().inflate(maxRadius + 1.0);

        List<ScannedTarget> targets = new ArrayList<>();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box, m -> isScanHostile(m, player))) {
            Vec3 center = mob.getBoundingBox().getCenter();
            double distSq = center.distanceToSqr(origin);
            if (distSq <= maxRadiusSq) {
                targets.add(new ScannedTarget(mob.getId(), (float) Math.sqrt(distSq)));
            }
        }

        targets.sort(Comparator.comparingDouble(ScannedTarget::distance));
        if (targets.size() > DangerScanRules.MAX_TARGETS) {
            targets = new ArrayList<>(targets.subList(0, DangerScanRules.MAX_TARGETS));
        }

        ModNetworking.sendDangerScanPulse(
                player,
                origin.x,
                origin.y,
                origin.z,
                (float) maxRadius,
                (int) DangerScanRules.WAVE_DURATION_MS,
                (int) DangerScanRules.OUTLINE_DURATION_MS,
                cooldownTicks,
                targets
        );
    }

    private static boolean isScanHostile(Mob mob, ServerPlayer player) {
        if (mob == null || !mob.isAlive() || mob.isSpectator()) {
            return false;
        }
        if (mob instanceof Enemy) {
            return true;
        }
        if (mob instanceof EnderMan enderman && enderman.isCreepy()) {
            return true;
        }
        if (mob instanceof NeutralMob neutral && (neutral.isAngry() || neutral.isAngryAt(player))) {
            return true;
        }
        return mob.getTarget() == player;
    }

    private static long getServerTick(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server != null) {
            return server.overworld().getGameTime();
        }
        return player.serverLevel().getGameTime();
    }
}
