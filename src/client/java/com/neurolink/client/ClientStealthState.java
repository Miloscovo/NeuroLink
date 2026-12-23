package com.neurolink.client;

import com.neurolink.logic.ConsciousnessStealthRules;
import com.neurolink.logic.ConsciousnessStealthRules.GhostSnapshot;
import com.neurolink.logic.ConsciousnessStealthRules.HazardMarker;
import com.neurolink.logic.ConsciousnessStealthRules.PlaybackSample;
import com.neurolink.logic.ConsciousnessStealthRules.TrailPoint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Holds client-side state for the Consciousness Stealth Chip:
 * active trail sampling, 450ms reverse camera playback, post-return AR echo trail/hazards,
 * and 7-second fading red memory outlines for spotted hostile mobs.
 */
public final class ClientStealthState {
    private static boolean stealthing = false;
    private static boolean playingBack = false;
    private static boolean forcedBacklash = false;

    private static Vec3d originPos = Vec3d.ZERO;
    private static float originYaw = 0.0f;
    private static float originPitch = 0.0f;
    private static double maxRange = 64.0;
    private static int maxDurationTicks = 600;
    private static int remainingTicks = 0;
    private static long echoDurationMs = 15_000L;

    private static long playbackStartMs = 0L;
    private static long echoStartMs = 0L;

    private static final List<TrailPoint> TRAIL = new ArrayList<>();
    private static final List<GhostSnapshot> GHOSTS = new ArrayList<>();
    private static final Map<Integer, Long> SPOTTED_HOSTILE_EXPIRY_MS = new ConcurrentHashMap<>();
    private static double lastGhostX = 0.0;
    private static double lastGhostY = 0.0;
    private static double lastGhostZ = 0.0;

    private ClientStealthState() {
    }

    public static boolean isStealthing() {
        return stealthing;
    }

    public static boolean isPlayingBack() {
        if (!playingBack) {
            return false;
        }
        if (System.currentTimeMillis() - playbackStartMs >= ConsciousnessStealthRules.PLAYBACK_DURATION_MS) {
            finishPlayback();
            return false;
        }
        return true;
    }

    public static boolean isStealthingOrPlayingBack() {
        return stealthing || isPlayingBack();
    }

    public static boolean isForcedBacklash() {
        return forcedBacklash;
    }

    public static Vec3d getOriginPos() {
        return originPos;
    }

    public static double getMaxRange() {
        return maxRange;
    }

    public static int getMaxDurationTicks() {
        return maxDurationTicks;
    }

    public static int getRemainingTicks() {
        return remainingTicks;
    }

    public static float getPlaybackProgress() {
        if (!isPlayingBack()) {
            return 1.0f;
        }
        long elapsed = Math.max(0L, System.currentTimeMillis() - playbackStartMs);
        return Math.min(1.0f, (float) elapsed / (float) ConsciousnessStealthRules.PLAYBACK_DURATION_MS);
    }

    public static double getPlaybackFovOffset() {
        if (!isPlayingBack()) {
            return 0.0;
        }
        return ConsciousnessStealthRules.computePlaybackFovOffset(getPlaybackProgress());
    }

    public static PlaybackSample sampleActivePlayback() {
        long elapsed = Math.max(0L, System.currentTimeMillis() - playbackStartMs);
        return ConsciousnessStealthRules.samplePlayback(TRAIL, elapsed, ConsciousnessStealthRules.PLAYBACK_DURATION_MS);
    }

    public static float getEchoAlpha() {
        if (stealthing || isPlayingBack()) {
            return 1.0f;
        }
        if (echoStartMs <= 0L || echoDurationMs <= 0L) {
            return 0.0f;
        }
        long elapsed = System.currentTimeMillis() - echoStartMs;
        long remaining = echoDurationMs - elapsed;
        if (remaining <= 0L) {
            clearEchoData();
            return 0.0f;
        }
        return ConsciousnessStealthRules.computeEchoAlpha(remaining, echoDurationMs);
    }

    public static List<TrailPoint> getTrailSnapshot() {
        synchronized (TRAIL) {
            return TRAIL.isEmpty() ? List.of() : List.copyOf(TRAIL);
        }
    }

    public static List<GhostSnapshot> getGhostsSnapshot() {
        synchronized (GHOSTS) {
            return GHOSTS.isEmpty() ? List.of() : List.copyOf(GHOSTS);
        }
    }

    public static boolean isSpottedHostileOutlined(Entity entity) {
        if (entity == null || SPOTTED_HOSTILE_EXPIRY_MS.isEmpty()) {
            return false;
        }
        Long expiry = SPOTTED_HOSTILE_EXPIRY_MS.get(entity.getId());
        if (expiry == null) {
            return false;
        }
        if (stealthing || isPlayingBack()) {
            return true;
        }
        if (System.currentTimeMillis() >= expiry) {
            SPOTTED_HOSTILE_EXPIRY_MS.remove(entity.getId());
            return false;
        }
        return true;
    }

    public static int getSpottedHostileOutlineColor(Entity entity) {
        if (entity == null) {
            return 0xFF4444;
        }
        Long expiry = SPOTTED_HOSTILE_EXPIRY_MS.get(entity.getId());
        if (expiry == null || stealthing || isPlayingBack()) {
            return 0xFF5555;
        }
        long remaining = Math.max(0L, expiry - System.currentTimeMillis());
        float fade = ConsciousnessStealthRules.computeOutlineFade(remaining, ConsciousnessStealthRules.ENEMY_OUTLINE_DURATION_MS);
        float pulse = 0.85f + 0.15f * (float) Math.sin(System.currentTimeMillis() * 0.012);
        float intensity = Math.max(0.28f, fade * pulse);
        int r = Math.min(255, Math.round(255 * intensity));
        int g = Math.min(255, Math.round(88 * intensity));
        int b = Math.min(255, Math.round(92 * intensity));
        return (r << 16) | (g << 8) | b;
    }

    public static void onStealthStatePacket(
            boolean nextStealthing,
            Vec3d origin,
            float yaw,
            float pitch,
            boolean nextForcedBacklash,
            int nextMaxDurationTicks,
            int nextEchoDurationTicks,
            double nextMaxRange
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (nextStealthing) {
            clearEchoData();
            originPos = origin;
            originYaw = yaw;
            originPitch = pitch;
            maxRange = Math.max(8.0, nextMaxRange);
            maxDurationTicks = Math.max(1, nextMaxDurationTicks);
            remainingTicks = maxDurationTicks;
            echoDurationMs = Math.max(1, nextEchoDurationTicks) * 50L;
            forcedBacklash = false;
            playingBack = false;
            playbackStartMs = 0L;
            echoStartMs = 0L;
            stealthing = true;
            synchronized (TRAIL) {
                TRAIL.clear();
                TRAIL.add(new TrailPoint(origin.x, origin.y, origin.z, yaw, pitch));
            }
            lastGhostX = origin.x;
            lastGhostY = origin.y;
            lastGhostZ = origin.z;
            return;
        }

        if (stealthing) {
            // Do NOT append client.player.getPos() here: the server already teleported the player
            // back to origin before sending this packet, which would create a straight return line.
            originPos = origin;
            originYaw = yaw;
            originPitch = pitch;
            forcedBacklash = nextForcedBacklash;
            echoDurationMs = Math.max(1, nextEchoDurationTicks) * 50L;
            stealthing = false;
            remainingTicks = 0;
            playingBack = true;
            playbackStartMs = System.currentTimeMillis();
            echoStartMs = playbackStartMs + ConsciousnessStealthRules.PLAYBACK_DURATION_MS;
            long outlineExpiry = echoStartMs + ConsciousnessStealthRules.ENEMY_OUTLINE_DURATION_MS;
            SPOTTED_HOSTILE_EXPIRY_MS.replaceAll((id, old) -> outlineExpiry);
        } else {
            reset();
        }
    }

    public static void onHazardPacket(List<HazardMarker> ignoredHazards, List<Integer> hostileIds) {
        if (hostileIds != null && !hostileIds.isEmpty()) {
            long expiry = (stealthing || playingBack)
                    ? Long.MAX_VALUE
                    : System.currentTimeMillis() + ConsciousnessStealthRules.ENEMY_OUTLINE_DURATION_MS;
            for (int id : hostileIds) {
                SPOTTED_HOSTILE_EXPIRY_MS.put(id, expiry);
            }
        }
    }

    public static void tick(MinecraftClient client) {
        if (stealthing) {
            if (remainingTicks > 0) {
                remainingTicks--;
            }
            if (client != null && client.player != null) {
                TrailPoint pt = new TrailPoint(
                        client.player.getX(),
                        client.player.getY(),
                        client.player.getZ(),
                        client.player.getYaw(),
                        client.player.getPitch()
                );
                boolean teleportSpike = false;
                synchronized (TRAIL) {
                    TrailPoint last = TRAIL.isEmpty() ? null : TRAIL.get(TRAIL.size() - 1);
                    if (ConsciousnessStealthRules.isTeleportJump(last, pt)) {
                        teleportSpike = true;
                    } else {
                        ConsciousnessStealthRules.recordPoint(TRAIL, pt, ConsciousnessStealthRules.MAX_TRAIL_POINTS);
                    }
                }
                if (!teleportSpike) {
                    GhostSnapshot candidate = new GhostSnapshot(
                            client.player.getX(),
                            client.player.getY(),
                            client.player.getZ(),
                            client.player.bodyYaw,
                            client.player.headYaw,
                            client.player.getPitch(),
                            client.player.isInSneakingPose(),
                            client.player.limbAnimator.getPos(),
                            Math.min(1.0f, client.player.limbAnimator.getSpeed()),
                            client.player.getLeaningPitch(1.0f)
                    );
                    if (ConsciousnessStealthRules.shouldRecordGhost(lastGhostX, lastGhostY, lastGhostZ, candidate)) {
                        lastGhostX = candidate.x();
                        lastGhostY = candidate.y();
                        lastGhostZ = candidate.z();
                        synchronized (GHOSTS) {
                            ConsciousnessStealthRules.appendGhostSnapshot(GHOSTS, candidate);
                        }
                    }
                }
            }
            return;
        }

        if (playingBack) {
            if (System.currentTimeMillis() - playbackStartMs >= ConsciousnessStealthRules.PLAYBACK_DURATION_MS) {
                finishPlayback();
            }
            return;
        }

        long now = System.currentTimeMillis();
        if (echoStartMs > 0L && now - echoStartMs >= echoDurationMs) {
            clearEchoData();
        }
        if (!SPOTTED_HOSTILE_EXPIRY_MS.isEmpty()) {
            Iterator<Map.Entry<Integer, Long>> it = SPOTTED_HOSTILE_EXPIRY_MS.entrySet().iterator();
            while (it.hasNext()) {
                if (now >= it.next().getValue()) {
                    it.remove();
                }
            }
        }
    }

    private static void finishPlayback() {
        playingBack = false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.player != null) {
            client.player.setYaw(originYaw);
            client.player.prevYaw = originYaw;
            client.player.setHeadYaw(originYaw);
            client.player.prevHeadYaw = originYaw;
            client.player.setPitch(originPitch);
            client.player.prevPitch = originPitch;
        }
    }

    private static void clearEchoData() {
        synchronized (TRAIL) {
            TRAIL.clear();
        }
        synchronized (GHOSTS) {
            GHOSTS.clear();
        }
        SPOTTED_HOSTILE_EXPIRY_MS.clear();
        echoStartMs = 0L;
    }

    public static void reset() {
        stealthing = false;
        playingBack = false;
        forcedBacklash = false;
        remainingTicks = 0;
        playbackStartMs = 0L;
        clearEchoData();
    }
}
