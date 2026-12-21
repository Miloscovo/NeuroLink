package com.neurolink.client;

import com.neurolink.logic.aibuild.AiBuildMode;
import com.neurolink.logic.aibuild.AiBuilderManager;

/**
 * Client-side cache of non-sensitive AI Builder status synchronized from the server
 * (API keys and endpoints are never transmitted to clients), plus local UI draft memory.
 */
public final class ClientAiBuildState {
    public static int project, maxSize=24, creativity=40;
    private static boolean enabled = true;
    public static boolean visionEnabled;
    private static boolean authReady = false;
    private static int cooldownSeconds = 0;
    private static int undoDepth = 0;
    private static byte phase = AiBuilderManager.PHASE_IDLE;
    private static int progressDone = 0;
    private static int progressTotal = 0;
    private static String detail = "";
    private static long lastSyncMs = 0L;
    private static String draftPrompt = "";
    private static AiBuildMode lastMode = null;

    private ClientAiBuildState() {
    }

    public static void onStatusPacket(
            boolean nextEnabled,
            boolean nextAuthReady,
            int nextCooldownSeconds,
            int nextUndoDepth,
            byte nextPhase,
            int nextDone,
            int nextTotal,
            String nextDetail
    ) {
        enabled = nextEnabled;
        authReady = nextAuthReady;
        cooldownSeconds = Math.max(0, nextCooldownSeconds);
        undoDepth = Math.max(0, nextUndoDepth);
        phase = nextPhase;
        progressDone = Math.max(0, nextDone);
        progressTotal = Math.max(0, nextTotal);
        detail = nextDetail == null ? "" : nextDetail;
        lastSyncMs = System.currentTimeMillis();
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean isAuthReady() {
        return authReady;
    }

    public static int getCooldownRemainingSeconds() {
        if (cooldownSeconds <= 0 || lastSyncMs <= 0L) {
            return 0;
        }
        long elapsedSec = (System.currentTimeMillis() - lastSyncMs) / 1000L;
        return (int) Math.max(0, cooldownSeconds - elapsedSec);
    }

    public static int getUndoDepth() {
        return undoDepth;
    }

    public static byte getPhase() {
        return phase;
    }

    public static boolean isBusy() {
        return phase == AiBuilderManager.PHASE_RESTORING || phase == AiBuilderManager.PHASE_REQUESTING || phase == AiBuilderManager.PHASE_PRINTING || phase == AiBuilderManager.PHASE_PAUSED;
    }

    public static int getProgressDone() {
        return progressDone;
    }

    public static int getProgressTotal() {
        return progressTotal;
    }

    public static int getProgressPercent() {
        if (progressTotal <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(100, (int) Math.round((progressDone * 100.0) / progressTotal)));
    }

    public static String getDetail() {
        return detail;
    }

    public static String getDraftPrompt() {
        return draftPrompt;
    }

    public static void setDraftPrompt(String prompt) {
        draftPrompt = prompt == null ? "" : prompt;
    }

    public static AiBuildMode getLastMode() {
        return lastMode;
    }

    public static void setLastMode(AiBuildMode mode) {
        lastMode = mode;
    }

    public static void reset() {
        project=0;
        maxSize=24;
        creativity=40;
        enabled = true;
        visionEnabled=false;
        authReady = false;
        cooldownSeconds = 0;
        undoDepth = 0;
        phase = AiBuilderManager.PHASE_IDLE;
        progressDone = 0;
        progressTotal = 0;
        detail = "";
        lastSyncMs = 0L;
    }
}
