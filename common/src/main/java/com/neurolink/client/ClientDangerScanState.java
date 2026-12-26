package com.neurolink.client;

import com.neurolink.logic.DangerScanManager.ScannedTarget;
import com.neurolink.logic.DangerScanRules;
import com.neurolink.registry.ModSounds;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Holds local-only client state for the Danger Warning Chip's active tactical pulse scan:
 * active 3D expanding wave, staggered near-to-far enemy outlines, throttled ping audio,
 * and compact HUD status/result timing.
 */
public final class ClientDangerScanState {
    private static final long STATUS_FADE_OUT_MS = 600L;
    private static final float LAUNCH_SOUND_PITCH = 1.25f;
    private static final float LAUNCH_SOUND_VOLUME = 0.55f;
    private static final float PING_SOUND_PITCH = 1.75f;
    private static final float PING_SOUND_VOLUME = 0.18f;

    public record ActiveWave(
            Vec3 origin,
            long startMs,
            double maxRadius,
            long waveDurationMs,
            int totalDetectedCount
    ) {
    }

    public record ScanStatus(
            boolean scanning,
            int detectedCount,
            float alpha
    ) {
    }

    public static final class TargetRevealEntry {
        private final int entityId;
        private final long revealAtMs;
        private final long expireAtMs;
        private final long outlineDurationMs;
        private volatile boolean pingPlayed;

        TargetRevealEntry(int entityId, long revealAtMs, long expireAtMs, long outlineDurationMs) {
            this.entityId = entityId;
            this.revealAtMs = revealAtMs;
            this.expireAtMs = expireAtMs;
            this.outlineDurationMs = outlineDurationMs;
            this.pingPlayed = false;
        }

        public int entityId() {
            return entityId;
        }

        public long revealAtMs() {
            return revealAtMs;
        }

        public long expireAtMs() {
            return expireAtMs;
        }

        public long outlineDurationMs() {
            return outlineDurationMs;
        }

        public boolean pingPlayed() {
            return pingPlayed;
        }

        void markPingPlayed() {
            this.pingPlayed = true;
        }
    }

    private static volatile ActiveWave activeWave = null;
    private static volatile long cooldownUntilMs = 0L;
    private static volatile long lastWaveEndMs = 0L;
    private static volatile long lastResultEndMs = 0L;
    private static volatile int lastResultCount = -1;
    private static long lastPingSoundMs = 0L;
    private static final Map<Integer, TargetRevealEntry> TARGET_ENTRIES = new ConcurrentHashMap<>();

    private ClientDangerScanState() {
    }

    public static void reset() {
        activeWave = null;
        cooldownUntilMs = 0L;
        lastWaveEndMs = 0L;
        lastResultEndMs = 0L;
        lastResultCount = -1;
        lastPingSoundMs = 0L;
        TARGET_ENTRIES.clear();
    }

    public static void onPulsePacket(
            double originX,
            double originY,
            double originZ,
            float maxRadius,
            int waveDurationMs,
            int outlineDurationMs,
            int cooldownTicks,
            List<ScannedTarget> targets
    ) {
        long now = System.currentTimeMillis();
        long safeWaveDuration = Math.max(100L, waveDurationMs);
        long safeOutlineDuration = Math.max(500L, outlineDurationMs);
        double safeRadius = Math.max(1.0, maxRadius);
        List<ScannedTarget> safeTargets = targets != null ? targets : List.of();

        activeWave = new ActiveWave(
                new Vec3(originX, originY, originZ),
                now,
                safeRadius,
                safeWaveDuration,
                safeTargets.size()
        );
        cooldownUntilMs = now + Math.max(0L, cooldownTicks) * 50L;
        lastWaveEndMs = now + safeWaveDuration;
        lastResultEndMs = lastWaveEndMs + DangerScanRules.RESULT_HUD_HOLD_MS;
        lastResultCount = safeTargets.size();

        for (ScannedTarget target : safeTargets) {
            long delayMs = DangerScanRules.computeRevealDelayMs(target.distance(), safeRadius, safeWaveDuration);
            long revealAtMs = now + delayMs;
            long expireAtMs = revealAtMs + safeOutlineDuration;
            TARGET_ENTRIES.put(
                    target.entityId(),
                    new TargetRevealEntry(target.entityId(), revealAtMs, expireAtMs, safeOutlineDuration)
            );
        }

        Minecraft client = Minecraft.getInstance();
        if (client != null && client.getSoundManager() != null) {
            client.getSoundManager().play(SimpleSoundInstance.forUI(
                    ModSounds.DANGER_SCAN_PULSE.get(), LAUNCH_SOUND_PITCH, LAUNCH_SOUND_VOLUME
            ));
        }
    }

    public static void tick(Minecraft client) {
        long now = System.currentTimeMillis();
        ActiveWave wave = activeWave;
        if (wave != null && now >= wave.startMs() + wave.waveDurationMs()) {
            activeWave = null;
        }
        if (lastResultCount >= 0 && now >= lastResultEndMs) {
            lastResultCount = -1;
        }
        if (TARGET_ENTRIES.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, TargetRevealEntry>> it = TARGET_ENTRIES.entrySet().iterator();
        while (it.hasNext()) {
            TargetRevealEntry entry = it.next().getValue();
            if (now >= entry.expireAtMs()) {
                it.remove();
                continue;
            }
            if (!entry.pingPlayed() && now >= entry.revealAtMs()) {
                entry.markPingPlayed();
                boolean soundReady = lastPingSoundMs <= 0L
                        || (now - lastPingSoundMs) >= DangerScanRules.PING_SOUND_THROTTLE_MS;
                if (soundReady && client != null && client.level != null && client.getSoundManager() != null) {
                    Entity entity = client.level.getEntity(entry.entityId());
                    if (entity != null && entity.isAlive()) {
                        lastPingSoundMs = now;
                        client.getSoundManager().play(SimpleSoundInstance.forUI(
                                ModSounds.DANGER_WARNING.get(), PING_SOUND_PITCH, PING_SOUND_VOLUME
                        ));
                    }
                }
            }
        }
    }

    public static ActiveWave getActiveWave() {
        ActiveWave wave = activeWave;
        if (wave == null) {
            return null;
        }
        if (System.currentTimeMillis() >= wave.startMs() + wave.waveDurationMs()) {
            return null;
        }
        return wave;
    }

    public static Collection<TargetRevealEntry> getTargetEntries() {
        if (TARGET_ENTRIES.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(TARGET_ENTRIES.values());
    }

    public static long getLocalCooldownRemainingMs() {
        return Math.max(0L, cooldownUntilMs - System.currentTimeMillis());
    }

    public static ScanStatus getStatusDisplay(long nowMs) {
        if (lastResultCount < 0) {
            return null;
        }
        if (nowMs < lastWaveEndMs) {
            return new ScanStatus(true, lastResultCount, 1.0f);
        }
        if (nowMs >= lastResultEndMs) {
            return null;
        }
        long remaining = lastResultEndMs - nowMs;
        float alpha = remaining < STATUS_FADE_OUT_MS
                ? Math.max(0.0f, Math.min(1.0f, (float) remaining / (float) STATUS_FADE_OUT_MS))
                : 1.0f;
        return new ScanStatus(false, lastResultCount, alpha);
    }

    public static boolean isScannedHostileOutlined(Entity entity) {
        if (entity == null || TARGET_ENTRIES.isEmpty()) {
            return false;
        }
        TargetRevealEntry entry = TARGET_ENTRIES.get(entity.getId());
        if (entry == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now >= entry.expireAtMs()) {
            TARGET_ENTRIES.remove(entity.getId(), entry);
            return false;
        }
        return DangerScanRules.isTargetOutlineActive(now, entry.revealAtMs(), entry.outlineDurationMs());
    }

    public static int getScannedHostileOutlineColor(Entity entity) {
        if (entity == null) {
            return DangerScanRules.OUTLINE_COLOR_PRIMARY;
        }
        TargetRevealEntry entry = TARGET_ENTRIES.get(entity.getId());
        if (entry == null) {
            return DangerScanRules.OUTLINE_COLOR_PRIMARY;
        }
        return DangerScanRules.computeOutlineColor(
                System.currentTimeMillis(),
                entry.revealAtMs(),
                entry.outlineDurationMs()
        );
    }
}
