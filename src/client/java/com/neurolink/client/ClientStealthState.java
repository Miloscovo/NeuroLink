package com.neurolink.client;

import com.neurolink.logic.ConsciousnessStealthRules;
import com.neurolink.logic.ConsciousnessStealthRules.HazardMarker;
import com.neurolink.logic.ConsciousnessStealthRules.PlaybackSample;
import com.neurolink.logic.ConsciousnessStealthRules.TrailPoint;
import com.neurolink.logic.ProjectionTransitionMath;
import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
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
 * silent path sampling solely for the 450ms reverse camera playback,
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

    private static long enterTransitionStartMs = 0L;
    private static long playbackStartMs = 0L;

    private static final List<TrailPoint> TRAIL = new ArrayList<>();
    private static final Map<Integer, Long> SPOTTED_HOSTILE_EXPIRY_MS = new ConcurrentHashMap<>();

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

    public static boolean isEnterTransitionActive() {
        if (!stealthing || enterTransitionStartMs <= 0L) {
            return false;
        }
        long elapsed = System.currentTimeMillis() - enterTransitionStartMs;
        if (elapsed >= TransitionKind.CONNECT.durationMs()) {
            enterTransitionStartMs = 0L;
            return false;
        }
        return true;
    }

    public static float getEnterTransitionProgress() {
        if (!isEnterTransitionActive()) {
            return 1.0f;
        }
        return ProjectionTransitionMath.computeProgress(
                TransitionKind.CONNECT,
                System.currentTimeMillis() - enterTransitionStartMs
        );
    }

    public static double getEnterTransitionFovOffset() {
        if (!isEnterTransitionActive()) {
            return 0.0;
        }
        return ProjectionTransitionMath.computeFovOffsetDegrees(
                TransitionKind.CONNECT,
                getEnterTransitionProgress()
        );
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
            double nextMaxRange
    ) {
        if (nextStealthing) {
            clearCachedData();
            originPos = origin;
            originYaw = yaw;
            originPitch = pitch;
            maxRange = Math.max(8.0, nextMaxRange);
            maxDurationTicks = Math.max(1, nextMaxDurationTicks);
            forcedBacklash = false;
            playingBack = false;
            enterTransitionStartMs = System.currentTimeMillis();
            playbackStartMs = 0L;
            remainingTicks = maxDurationTicks;
            stealthing = true;
            synchronized (TRAIL) {
                TRAIL.clear();
                TRAIL.add(new TrailPoint(origin.x, origin.y, origin.z, yaw, pitch));
            }
            return;
        }

        if (stealthing) {
            // Do NOT append client.player.getPos() here: the server already teleported the player
            // back to origin before sending this packet, which would create a straight return line.
            originPos = origin;
            originYaw = yaw;
            originPitch = pitch;
            forcedBacklash = nextForcedBacklash;
            stealthing = false;
            enterTransitionStartMs = 0L;
            remainingTicks = 0;
            playingBack = true;
            playbackStartMs = System.currentTimeMillis();
            long outlineExpiry = playbackStartMs
                    + ConsciousnessStealthRules.PLAYBACK_DURATION_MS
                    + ConsciousnessStealthRules.ENEMY_OUTLINE_DURATION_MS;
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
                synchronized (TRAIL) {
                    TrailPoint last = TRAIL.isEmpty() ? null : TRAIL.get(TRAIL.size() - 1);
                    if (!ConsciousnessStealthRules.isTeleportJump(last, pt)) {
                        ConsciousnessStealthRules.recordPoint(TRAIL, pt, ConsciousnessStealthRules.MAX_TRAIL_POINTS);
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
        synchronized (TRAIL) {
            TRAIL.clear();
        }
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

    private static void clearCachedData() {
        synchronized (TRAIL) {
            TRAIL.clear();
        }
        SPOTTED_HOSTILE_EXPIRY_MS.clear();
    }

    /**
     * Ends client-side stealth silently when transitioning directly into consciousness projection
     * without triggering the 450ms reverse playback camera; existing enemy outlines fade normally.
     */
    public static void cancelForProjectionHandoff() {
        stealthing = false;
        playingBack = false;
        forcedBacklash = false;
        enterTransitionStartMs = 0L;
        remainingTicks = 0;
        playbackStartMs = 0L;
        synchronized (TRAIL) {
            TRAIL.clear();
        }
        long expiry = System.currentTimeMillis() + ConsciousnessStealthRules.ENEMY_OUTLINE_DURATION_MS;
        SPOTTED_HOSTILE_EXPIRY_MS.replaceAll((id, old) -> expiry);
    }

    public static void reset() {
        stealthing = false;
        playingBack = false;
        forcedBacklash = false;
        enterTransitionStartMs = 0L;
        remainingTicks = 0;
        playbackStartMs = 0L;
        clearCachedData();
    }
}
