package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.NeuralHudMath;
import com.neurolink.logic.ProjectileTrackingRules;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModSounds;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.EggItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SnowballItem;
import net.minecraft.item.ThrowablePotionItem;
import net.minecraft.item.TridentItem;
import net.minecraft.network.PacketByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-side pre-lock scanner and [R] target-cycling controller for the T3 Projectile Tracking Chip.
 * Syncs the chosen target entity ID to the server so shots match what the in-world reticle marks.
 */
public final class ClientProjectileTrackingHandler {
    public record ReticleScreenAnchor(int entityId, float screenX, float screenY, float radiusPx, double distanceMeters) {
    }

    private static final int PULSE_DURATION_MS = 260;

    private static List<LivingEntity> coneCandidates = List.of();
    private static LivingEntity lockedTarget = null;
    private static boolean pinned = false;
    private static boolean hasEnoughPower = false;
    private static boolean holdingTrackableWeapon = false;
    private static int lastSyncedTargetId = -1;
    private static long lockPulseStartMs = 0L;
    private static boolean serverPvpEnabled = true;
    private static volatile ReticleScreenAnchor reticleScreenAnchor = null;

    private ClientProjectileTrackingHandler() {
    }

    public static void setServerPvpEnabled(boolean pvpEnabled) {
        serverPvpEnabled = pvpEnabled;
    }

    public static void reset() {
        coneCandidates = List.of();
        lockedTarget = null;
        pinned = false;
        hasEnoughPower = false;
        holdingTrackableWeapon = false;
        lastSyncedTargetId = -1;
        lockPulseStartMs = 0L;
        serverPvpEnabled = true;
        reticleScreenAnchor = null;
    }

    public static ReticleScreenAnchor getReticleScreenAnchor() {
        return reticleScreenAnchor;
    }

    public static void setReticleScreenAnchor(ReticleScreenAnchor anchor) {
        reticleScreenAnchor = anchor;
    }

    public static void clearReticleScreenAnchor() {
        reticleScreenAnchor = null;
    }

    public static LivingEntity getLockedTarget() {
        return lockedTarget != null && lockedTarget.isAlive() ? lockedTarget : null;
    }

    public static boolean isPinned() {
        return pinned && getLockedTarget() != null;
    }

    public static boolean hasEnoughPower() {
        return hasEnoughPower;
    }

    public static boolean isHoldingTrackableWeapon() {
        return holdingTrackableWeapon;
    }

    public static float getLockPulseStrength() {
        return NeuralHudMath.computePulseStrength(System.currentTimeMillis() - lockPulseStartMs, PULSE_DURATION_MS);
    }

    public static boolean canSwitchTargetOnKeyPress() {
        return !ClientProjectionState.isProjecting() && !ClientStealthState.isStealthingOrPlayingBack()
                && holdingTrackableWeapon
                && (!coneCandidates.isEmpty() || getLockedTarget() != null);
    }

    public static boolean isTrackableWeaponItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item instanceof BowItem
                || item instanceof CrossbowItem
                || item instanceof TridentItem
                || item instanceof SnowballItem
                || item instanceof EggItem
                || item instanceof ThrowablePotionItem;
    }

    public static void cycleLockedTarget(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null || !holdingTrackableWeapon) {
            return;
        }
        List<LivingEntity> candidates = ProjectileTrackingRules.findConeTargets(client.world, client.player, 1.0f, serverPvpEnabled);
        coneCandidates = candidates;

        List<Integer> orderedIds = new ArrayList<>(candidates.size());
        for (LivingEntity candidate : candidates) {
            orderedIds.add(candidate.getId());
        }

        int currentId = lockedTarget != null ? lockedTarget.getId() : -1;
        int nextId = ProjectileTrackingRules.selectNextCycledTargetId(orderedIds, currentId, pinned);
        if (nextId < 0) {
            pinned = false;
            lockedTarget = null;
            syncTargetToServer(-1);
            return;
        }

        Entity nextEntity = client.world.getEntityById(nextId);
        if (nextEntity instanceof LivingEntity nextLiving
                && ProjectileTrackingRules.isPinnedTargetStillValid(client.world, client.player, nextLiving, 1.0f, serverPvpEnabled)) {
            lockedTarget = nextLiving;
            pinned = true;
            lockPulseStartMs = System.currentTimeMillis();
            client.player.playSound(ModSounds.PROJECTILE_LOCK_CYCLE, 0.45f, 1.9f);
            syncTargetToServer(nextId);
        }
    }

    public static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null || client.player.isSpectator()
                || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            clearAndSyncIfNeeded();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.PROJECTILE_TRACKING)) {
            clearAndSyncIfNeeded();
            return;
        }

        holdingTrackableWeapon = isTrackableWeaponItem(client.player.getMainHandStack())
                || isTrackableWeaponItem(client.player.getOffHandStack());
        if (!holdingTrackableWeapon) {
            clearAndSyncIfNeeded();
            return;
        }

        hasEnoughPower = client.player.isCreative()
                || NeuralInterfaceItem.getEnergy(equipped) >= NeuralEnergyRules.getProjectileTrackingCost();
        coneCandidates = ProjectileTrackingRules.findConeTargets(client.world, client.player, 1.0f, serverPvpEnabled);

        LivingEntity previous = getLockedTarget();
        if (pinned) {
            if (previous != null
                    && ProjectileTrackingRules.isPinnedTargetStillValid(client.world, client.player, previous, 1.0f, serverPvpEnabled)) {
                syncTargetToServer(previous.getId());
                return;
            }
            pinned = false;
        }

        LivingEntity autoNext = coneCandidates.isEmpty() ? null : coneCandidates.get(0);
        int nextId = autoNext != null ? autoNext.getId() : -1;
        int prevId = previous != null ? previous.getId() : -1;
        if (nextId != prevId && autoNext != null) {
            lockPulseStartMs = System.currentTimeMillis();
        }
        lockedTarget = autoNext;
        syncTargetToServer(nextId);
    }

    private static void clearAndSyncIfNeeded() {
        boolean shouldSendClear = lastSyncedTargetId != -1;
        reset();
        if (shouldSendClear) {
            sendTargetPacket(-1);
        }
    }

    private static void syncTargetToServer(int targetId) {
        if (targetId == lastSyncedTargetId) {
            return;
        }
        lastSyncedTargetId = targetId;
        sendTargetPacket(targetId);
    }

    private static void sendTargetPacket(int targetId) {
        if (MinecraftClient.getInstance().getNetworkHandler() == null) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(targetId);
        ClientPlayNetworking.send(ModNetworking.SET_TRACKING_TARGET_C2S, buf);
    }
}
