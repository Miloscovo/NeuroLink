package com.neurolink.client.hud;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientProjectileTrackingHandler;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientProjectionTargetHandler;
import com.neurolink.client.ClientRemoteInteractHandler;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.ClientTelekinesisHandler;
import com.neurolink.client.NeuroLinkClient;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralHudMath;
import com.neurolink.logic.NeuralHudMath.CrosshairActionKind;
import com.neurolink.logic.NeuralProjectionRules;
import com.neurolink.logic.VitalScanMath;
import com.neurolink.logic.VitalScanMath.EffectEntry;
import com.neurolink.logic.VitalScanMath.ScanPayload;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModSounds;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the Tactical AR crosshair lock-on brackets, dual callout leader lines, and animated context cards:
 * - Upper-right built-in Vital Scan card (active whenever the equipped interface has > 0 NL energy)
 * - Lower-right mutually-exclusive action card (Telekinetic Pull > Telekinetic Retarget / Deploy > Remote Interact)
 */
public final class CrosshairArRenderer {
    private static final double VITAL_SCAN_RANGE = VitalScanMath.MAX_SCAN_RANGE;
    private static final float CARD_TEXT_SCALE = 0.78f;
    private static final int MAX_VITAL_CARD_WIDTH = 216;
    private static final float LEADER_ELBOW_DX = 25.0f;
    private static final float LEADER_END_DX = 38.0f;
    private static final float LEADER_DY = 24.0f;
    private static final int COLOR_HP_GHOST = 0xCCFFA4A4;

    private record VitalSnapshot(
            int entityId,
            Text displayName,
            float hp,
            float maxHp,
            int armor,
            boolean hijackable,
            boolean stealthPrompt,
            @Nullable ScanPayload serverData
    ) {
    }

    private record CardLine(Text text, int color) {
    }

    private record ActionSnapshot(
            CrosshairActionKind kind,
            String signature,
            Text label,
            ItemStack icon,
            int accentColor
    ) {
    }

    private static long lastFrameMs = 0L;
    private static float vitalChannelProgress = 0.0f;
    private static float actionChannelProgress = 0.0f;
    private static VitalSnapshot vitalSnapshot = null;
    private static ActionSnapshot actionSnapshot = null;

    private static long vitalSwitchPulseStartMs = 0L;
    private static long actionSwitchPulseStartMs = 0L;
    private static long actionTriggerPulseStartMs = 0L;

    private static float displayedHpRatio = 1.0f;
    private static float ghostHpRatio = 1.0f;
    private static long damageFlashEndMs = 0L;
    private static float currentBracketSpread = 15.0f;
    private static int activeScannedEntityId = -1;
    private static boolean autoLockedByStealth = false;
    private static @Nullable ScanPayload serverScanData = null;
    private static long lastScanRequestMs = 0L;

    private CrosshairArRenderer() {
    }

    public static void reset() {
        lastFrameMs = 0L;
        vitalChannelProgress = 0.0f;
        actionChannelProgress = 0.0f;
        vitalSnapshot = null;
        actionSnapshot = null;
        vitalSwitchPulseStartMs = 0L;
        actionSwitchPulseStartMs = 0L;
        actionTriggerPulseStartMs = 0L;
        displayedHpRatio = 1.0f;
        ghostHpRatio = 1.0f;
        damageFlashEndMs = 0L;
        currentBracketSpread = 15.0f;
        activeScannedEntityId = -1;
        autoLockedByStealth = false;
        serverScanData = null;
        lastScanRequestMs = 0L;
    }

    public static void onVitalScanResult(@Nullable ScanPayload payload) {
        if (payload == null || payload.entityId() != activeScannedEntityId) {
            return;
        }
        serverScanData = payload;
        if (vitalSnapshot != null && vitalSnapshot.entityId() == payload.entityId()) {
            vitalSnapshot = new VitalSnapshot(
                    vitalSnapshot.entityId(),
                    vitalSnapshot.displayName(),
                    vitalSnapshot.hp(),
                    vitalSnapshot.maxHp(),
                    vitalSnapshot.armor(),
                    vitalSnapshot.hijackable(),
                    vitalSnapshot.stealthPrompt(),
                    payload
            );
        }
    }

    private static void sendVitalScanRequest(int entityId, long nowMs) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(entityId);
        ClientPlayNetworking.send(ModNetworking.VITAL_SCAN_C2S, buf);
        lastScanRequestMs = nowMs;
    }

    public static boolean canTriggerVitalScan(MinecraftClient client, ItemStack equipped) {
        if (client == null || client.player == null || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            return false;
        }
        if (equipped == null || equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)) {
            return false;
        }
        if (NeuralInterfaceItem.getEnergy(equipped) <= 0) {
            return false;
        }
        return ClientProjectionTargetHandler.scanLivingTarget(client, VITAL_SCAN_RANGE, 1.0f) != null;
    }

    public static void triggerVitalScan(MinecraftClient client) {
        if (client == null || client.player == null || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            return;
        }
        LivingEntity target = ClientProjectionTargetHandler.scanLivingTarget(client, VITAL_SCAN_RANGE, 1.0f);
        if (target == null) {
            activeScannedEntityId = -1;
            autoLockedByStealth = false;
            serverScanData = null;
            return;
        }
        int targetId = target.getId();
        if (serverScanData != null && serverScanData.entityId() != targetId) {
            serverScanData = null;
        }
        activeScannedEntityId = targetId;
        autoLockedByStealth = false;
        long now = System.currentTimeMillis();
        vitalSwitchPulseStartMs = now;
        sendVitalScanRequest(targetId, now);
        if (client.getSoundManager() != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(
                    ModSounds.VITAL_SCAN_COMPLETE, 1.85f, 0.38f
            ));
        }
    }

    public static boolean hasActiveActionCard() {
        return actionSnapshot != null && actionChannelProgress > 0.1f;
    }

    public static void triggerActionPulse() {
        actionTriggerPulseStartMs = System.currentTimeMillis();
    }

    public static void render(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            PlayerNeuralComponent comp,
            ItemStack equipped,
            int width,
            int height,
            float tickDelta
    ) {
        if (client.player == null || client.world == null) {
            return;
        }

        long now = System.currentTimeMillis();
        float dtMs = lastFrameMs == 0L ? 16.0f : MathHelper.clamp((float) (now - lastFrameMs), 0.0f, 100.0f);
        lastFrameMs = now;
        float dtSec = dtMs / 1000.0f;

        boolean projecting = ClientProjectionState.isProjecting();
        boolean stealthing = ClientStealthState.isStealthing();
        if (!stealthing && autoLockedByStealth) {
            activeScannedEntityId = -1;
            autoLockedByStealth = false;
            serverScanData = null;
        }
        boolean hasPower = NeuralInterfaceItem.getEnergy(equipped) > 0;
        LivingEntity aimedVital = (!projecting && hasPower)
                ? ClientProjectionTargetHandler.scanLivingTarget(client, VITAL_SCAN_RANGE, tickDelta)
                : null;
        if (stealthing && aimedVital != null) {
            int aimedId = aimedVital.getId();
            if (activeScannedEntityId != aimedId) {
                activeScannedEntityId = aimedId;
                autoLockedByStealth = true;
                if (serverScanData != null && serverScanData.entityId() != aimedId) {
                    serverScanData = null;
                }
                vitalSwitchPulseStartMs = now;
                sendVitalScanRequest(aimedId, now);
            }
        }
        LivingEntity vitalTarget = (aimedVital != null && aimedVital.getId() == activeScannedEntityId)
                ? aimedVital
                : null;
        if (vitalTarget == null) {
            activeScannedEntityId = -1;
            autoLockedByStealth = false;
        } else if (now - lastScanRequestMs >= VitalScanMath.CLIENT_REFRESH_INTERVAL_MS) {
            sendVitalScanRequest(vitalTarget.getId(), now);
        }
        boolean targetHijackable = !projecting && vitalTarget != null && ClientProjectionTargetHandler.isHighlightedTarget(vitalTarget);
        updateVitalState(vitalTarget, targetHijackable, stealthing, now, dtMs, dtSec);

        boolean hasOperationChip = NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK);
        boolean isSneaking = NeuroLinkClient.isSneakModifierPressed(client);
        boolean hasTrackingSwitch = ClientProjectileTrackingHandler.canSwitchTargetOnKeyPress();
        boolean hasAimedProjMob = ClientProjectionTargetHandler.getAimedControllableMob() != null;
        boolean showActionCards = NeuroLinkConfigManager.getActive().client().showCrosshairActionCards();
        boolean suppressActionCard = projecting
                || stealthing
                || !showActionCards
                || com.neurolink.logic.NeuralActionPriority.shouldSuppressSecondaryActionCard(
                        isSneaking, hasOperationChip, hasTrackingSwitch, hasAimedProjMob
                );
        ActionSnapshot nextAction = suppressActionCard ? null : resolveActionSnapshot(client, comp, equipped, tickDelta);
        updateActionState(nextAction, now, dtMs);

        float overallOpen = Math.max(vitalChannelProgress, actionChannelProgress);
        if (overallOpen <= 0.001f) {
            return;
        }

        int cx = width / 2;
        int cy = height / 2;

        float bracketProg = NeuralHudMath.computeBracketRevealProgress(overallOpen);
        float vitalSwitchPulse = NeuralHudMath.computePulseStrength(now - vitalSwitchPulseStartMs, NeuralHudMath.CROSSHAIR_SWITCH_PULSE_MS);
        float actionSwitchPulse = NeuralHudMath.computePulseStrength(now - actionSwitchPulseStartMs, NeuralHudMath.CROSSHAIR_SWITCH_PULSE_MS);
        float triggerPulse = NeuralHudMath.computePulseStrength(now - actionTriggerPulseStartMs, NeuralHudMath.CROSSHAIR_ACTION_PULSE_MS);
        float combinedPulse = Math.max(triggerPulse, Math.max(vitalSwitchPulse, actionSwitchPulse));
        float dmgFlash = damageFlashEndMs > now ? (damageFlashEndMs - now) / (float) NeuralHudMath.VITAL_DAMAGE_FLASH_MS : 0.0f;

        float targetSpread = MathHelper.lerp(bracketProg, 15.0f, 9.0f) + combinedPulse * 1.8f;
        currentBracketSpread = MathHelper.lerp(MathHelper.clamp(dtMs / 45.0f, 0.25f, 1.0f), currentBracketSpread, targetSpread);
        int spreadInt = Math.round(currentBracketSpread);

        int baseBracketColor = resolveBracketColor(vitalSnapshot, actionSnapshot, dmgFlash);
        int pulsedBracketColor = ArDrawHelper.lerpColor(baseBracketColor, ArDrawHelper.COLOR_TEXT_MAIN, combinedPulse * 0.65f);
        int bracketAlphaColor = ArDrawHelper.withAlpha(pulsedBracketColor, MathHelper.clamp(bracketProg * 1.15f, 0.0f, 1.0f));
        ArDrawHelper.drawCrosshairBrackets(context, cx, cy, spreadInt, 5, bracketAlphaColor);

        if (vitalSnapshot != null && vitalChannelProgress > 0.01f) {
            renderVitalChannel(context, tr, cx, cy, spreadInt, vitalSwitchPulse, dmgFlash, width, height);
        }

        if (actionSnapshot != null && actionChannelProgress > 0.01f) {
            renderActionChannel(context, tr, cx, cy, spreadInt, Math.max(triggerPulse, actionSwitchPulse));
        }
    }

    private static void updateVitalState(LivingEntity vitalTarget, boolean hijackable, boolean stealthPrompt, long now, float dtMs, float dtSec) {
        if (vitalTarget != null) {
            float hp = vitalTarget.getHealth();
            float maxHp = Math.max(1.0f, vitalTarget.getMaxHealth());
            float hpRatio = MathHelper.clamp(hp / maxHp, 0.0f, 1.0f);

            boolean isNewEntity = vitalSnapshot == null || vitalSnapshot.entityId() != vitalTarget.getId();
            if (isNewEntity) {
                boolean switchedWhileVisible = vitalSnapshot != null && vitalChannelProgress > 0.35f;
                displayedHpRatio = hpRatio;
                ghostHpRatio = hpRatio;
                damageFlashEndMs = 0L;
                if (switchedWhileVisible) {
                    vitalSwitchPulseStartMs = now;
                }
            } else {
                if (vitalSnapshot.hijackable() != hijackable && hijackable && vitalChannelProgress > 0.35f) {
                    vitalSwitchPulseStartMs = now;
                }
                if (hpRatio < displayedHpRatio - 0.004f) {
                    damageFlashEndMs = now + NeuralHudMath.VITAL_DAMAGE_FLASH_MS;
                }
                displayedHpRatio = MathHelper.lerp(MathHelper.clamp(dtSec * 14.0f, 0.0f, 1.0f), displayedHpRatio, hpRatio);
                if (hpRatio > ghostHpRatio) {
                    ghostHpRatio = displayedHpRatio;
                } else if (ghostHpRatio > displayedHpRatio) {
                    ghostHpRatio = Math.max(displayedHpRatio, ghostHpRatio - dtSec * 0.55f);
                }
            }
            ScanPayload matchedServerData = (serverScanData != null && serverScanData.entityId() == vitalTarget.getId())
                    ? serverScanData
                    : null;
            vitalSnapshot = new VitalSnapshot(
                    vitalTarget.getId(),
                    vitalTarget.getDisplayName(),
                    hp,
                    maxHp,
                    vitalTarget.getArmor(),
                    hijackable,
                    stealthPrompt,
                    matchedServerData
            );
        }

        vitalChannelProgress = NeuralHudMath.stepChannelProgress(
                vitalChannelProgress,
                vitalTarget != null,
                dtMs,
                NeuralHudMath.CROSSHAIR_LOCK_DURATION_MS,
                NeuralHudMath.CROSSHAIR_RELEASE_DURATION_MS
        );
        if (vitalTarget == null && vitalChannelProgress <= 0.001f) {
            vitalSnapshot = null;
            serverScanData = null;
            lastScanRequestMs = 0L;
        }
    }

    private static void updateActionState(ActionSnapshot nextAction, long now, float dtMs) {
        if (nextAction != null) {
            boolean switchedWhileVisible = actionSnapshot != null
                    && !actionSnapshot.signature().equals(nextAction.signature())
                    && actionChannelProgress > 0.35f;
            if (switchedWhileVisible) {
                actionSwitchPulseStartMs = now;
            }
            actionSnapshot = nextAction;
        }

        actionChannelProgress = NeuralHudMath.stepChannelProgress(
                actionChannelProgress,
                nextAction != null,
                dtMs,
                NeuralHudMath.CROSSHAIR_LOCK_DURATION_MS,
                NeuralHudMath.CROSSHAIR_RELEASE_DURATION_MS
        );
        if (nextAction == null && actionChannelProgress <= 0.001f) {
            actionSnapshot = null;
        }
    }

    private static ActionSnapshot resolveActionSnapshot(
            MinecraftClient client,
            PlayerNeuralComponent comp,
            ItemStack equipped,
            float tickDelta
    ) {
        ItemEntity pulledItem = ClientTelekinesisHandler.getAimedItemEntity();
        boolean hasPull = pulledItem != null;
        boolean hasRetarget = comp.hasActiveTool() && ClientOperationHandler.getRetargetLabel() != null;
        BlockPos interactPos = ClientRemoteInteractHandler.getAimedBlockPos();
        Text interactName = ClientRemoteInteractHandler.getAimedBlockName();

        CrosshairActionKind kind = NeuralHudMath.selectCrosshairAction(
                comp.hasActiveTool(),
                hasPull,
                hasRetarget,
                interactPos != null && interactName != null
        );
        if (kind == CrosshairActionKind.NONE) {
            return null;
        }

        String keyLabel = KeybindLabelFormatter.getActiveAbilityKeyLabel();
        return switch (kind) {
            case TELEKINETIC_PULL -> {
                if (pulledItem == null || pulledItem.getStack().isEmpty()) {
                    yield null;
                }
                ItemStack icon = pulledItem.getStack().copy();
                Text label = Text.translatable("hud.neurolink.telekinetic_pull_hint", keyLabel, icon.getName(), icon.getCount());
                yield new ActionSnapshot(kind, "PULL:" + pulledItem.getId(), label, icon, ArDrawHelper.COLOR_CYAN);
            }
            case TELEKINETIC_RETARGET -> {
                Text targetName = ClientOperationHandler.getRetargetLabel();
                if (targetName == null) {
                    yield null;
                }
                int accent = ClientOperationHandler.isRetargetOptimal() ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_AMBER;
                Text label = Text.translatable("hud.neurolink.operation_retarget_hint", keyLabel, targetName);
                yield new ActionSnapshot(kind, "RETARGET:" + targetName.getString(), label, ItemStack.EMPTY, accent);
            }
            case REMOTE_INTERACT -> {
                if (interactPos == null || interactName == null) {
                    yield null;
                }
                Text label = Text.translatable("hud.neurolink.remote_interact_hint", keyLabel, interactName);
                yield new ActionSnapshot(kind, "INTERACT:" + interactPos.asLong(), label, ItemStack.EMPTY, ArDrawHelper.COLOR_CYAN);
            }
            default -> null;
        };
    }

    private static int resolveBracketColor(VitalSnapshot vital, ActionSnapshot action, float dmgFlash) {
        if (dmgFlash > 0.1f) {
            return ArDrawHelper.COLOR_RED_ALERT;
        }
        if (action != null && action.kind() == CrosshairActionKind.TELEKINETIC_RETARGET
                && action.accentColor() == ArDrawHelper.COLOR_AMBER) {
            return ArDrawHelper.COLOR_AMBER;
        }
        if (vital != null && vital.maxHp() > 0.0f && (vital.hp() / vital.maxHp()) <= 0.25f) {
            return ArDrawHelper.COLOR_RED_ALERT;
        }
        if (vital != null && vital.hijackable()) {
            return ArDrawHelper.COLOR_AMETHYST_BRIGHT;
        }
        return ArDrawHelper.COLOR_CYAN;
    }

    private static void renderVitalChannel(
            DrawContext context,
            TextRenderer tr,
            int cx,
            int cy,
            int spreadInt,
            float switchPulse,
            float dmgFlash,
            int screenWidth,
            int screenHeight
    ) {
        float leaderProg = NeuralHudMath.computeLeaderRevealProgress(vitalChannelProgress);
        float cardProg = NeuralHudMath.computeCardRevealProgress(vitalChannelProgress);
        float cardAlpha = NeuralHudMath.computeCardAlpha(cardProg);

        float ax = cx + spreadInt + 1.0f;
        float ay = cy - spreadInt;
        float elbowX = cx + LEADER_ELBOW_DX;
        float elbowY = cy - LEADER_DY;
        float endX = cx + LEADER_END_DX;
        float endY = elbowY;

        int normalLeader = vitalSnapshot.hijackable() ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN;
        int leaderBase = dmgFlash > 0.01f
                ? ArDrawHelper.lerpColor(normalLeader, ArDrawHelper.COLOR_RED_ALERT, dmgFlash)
                : normalLeader;
        int leaderCol = ArDrawHelper.withAlpha(
                ArDrawHelper.lerpColor(leaderBase, ArDrawHelper.COLOR_TEXT_MAIN, switchPulse * 0.55f),
                MathHelper.clamp(leaderProg * 1.15f, 0.0f, 1.0f)
        );
        ArDrawHelper.drawLeaderLine(context, ax, ay, elbowX, elbowY, endX, endY, leaderProg, 1.1f, leaderCol);

        if (cardProg <= 0.04f) {
            return;
        }

        renderVitalScanCard(context, tr, vitalSnapshot, endX, endY, screenWidth, screenHeight, cardProg, cardAlpha, switchPulse, dmgFlash);
    }

    private static void renderVitalScanCard(
            DrawContext context,
            TextRenderer tr,
            VitalSnapshot target,
            float endX,
            float endY,
            int screenWidth,
            int screenHeight,
            float cardProg,
            float cardAlpha,
            float switchPulse,
            float dmgFlash
    ) {
        float hpRatio = MathHelper.clamp(target.hp() / Math.max(1.0f, target.maxHp()), 0.0f, 1.0f);
        int hpColor = hpRatio <= 0.25f
                ? ArDrawHelper.COLOR_RED_ALERT
                : (hpRatio <= 0.55f ? ArDrawHelper.COLOR_AMBER : ArDrawHelper.COLOR_GREEN_OK);

        ScanPayload data = target.serverData();
        Text name = target.displayName();
        Text hpText = Text.translatable("hud.neurolink.vital_scan_hp",
                VitalScanMath.formatCompactStat(target.hp()), VitalScanMath.formatCompactStat(target.maxHp()));
        Text combatText = (data != null && data.hasAttackDamage())
                ? Text.translatable("hud.neurolink.vital_scan_armor_atk",
                        target.armor(), VitalScanMath.formatCompactStat(data.attackDamage()))
                : Text.translatable("hud.neurolink.vital_scan_armor", target.armor());

        List<CardLine> extraLines = buildExtraVitalLines(target, data);

        int maxLineW = Math.max(
                Math.round(tr.getWidth(name) * CARD_TEXT_SCALE),
                Math.max(
                        Math.round(tr.getWidth(hpText) * CARD_TEXT_SCALE),
                        Math.round(tr.getWidth(combatText) * CARD_TEXT_SCALE)
                )
        );
        for (CardLine line : extraLines) {
            maxLineW = Math.max(maxLineW, Math.round(tr.getWidth(line.text()) * CARD_TEXT_SCALE));
        }

        int bw = MathHelper.clamp(maxLineW + 14, 78, MAX_VITAL_CARD_WIDTH);
        int bh = 36 + extraLines.size() * 9;

        int rx = Math.min(Math.round(endX + switchPulse * 2.5f), Math.max(6, screenWidth - bw - 6));
        int ry = MathHelper.clamp(Math.round(endY - Math.min(34.0f, bh * 0.5f)), 6, Math.max(6, screenHeight - bh - 6));

        int revealW = Math.max(4, Math.round(bw * cardProg));
        int baseOutline = target.hijackable() ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN_DIM;
        int borderBase = ArDrawHelper.lerpColor(baseOutline, ArDrawHelper.COLOR_TEXT_MAIN, switchPulse * 0.65f);
        if (dmgFlash > 0.01f) {
            borderBase = ArDrawHelper.lerpColor(borderBase, ArDrawHelper.COLOR_RED_ALERT, dmgFlash);
        }
        int fillCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_BG_DEEP, cardAlpha);
        int borderCol = ArDrawHelper.withAlpha(borderBase, cardAlpha);
        int railCol = ArDrawHelper.withAlpha(
                dmgFlash > 0.01f ? ArDrawHelper.lerpColor(hpColor, ArDrawHelper.COLOR_RED_ALERT, dmgFlash) : hpColor,
                cardAlpha
        );

        context.enableScissor(rx - 1, ry - 1, rx + revealW + 1, ry + bh + 1);
        try {
            ArDrawHelper.drawChamferedPanel(context, rx, ry, bw, bh, 4, 0, 4, 0, fillCol, borderCol);
            context.fill(rx + 1, ry + 4, rx + 3, ry + bh - 1, ArDrawHelper.hudColor(railCol));

            int activeSegs = NeuralHudMath.computeActiveSegments(displayedHpRatio, 10);
            int ghostSegs = NeuralHudMath.computeActiveSegments(ghostHpRatio, 10);
            ArDrawHelper.drawSegmentedBar(
                    context, rx + 6, ry + 12, bw - 12, 3,
                    10, activeSegs, ghostSegs,
                    ArDrawHelper.withAlpha(hpColor, cardAlpha),
                    ArDrawHelper.withAlpha(COLOR_HP_GHOST, cardAlpha),
                    ArDrawHelper.withAlpha(ArDrawHelper.COLOR_SEG_EMPTY, cardAlpha)
            );

            if (cardAlpha > 0.06f) {
                float innerMaxW = bw - 12.0f;
                ArDrawHelper.drawScaledTextFitted(context, tr, name, rx + 6, ry + 3.5f, innerMaxW, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(ArDrawHelper.COLOR_TEXT_MAIN, cardAlpha));
                ArDrawHelper.drawScaledTextFitted(context, tr, hpText, rx + 6, ry + 17.5f, innerMaxW, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(hpColor, cardAlpha));
                ArDrawHelper.drawScaledTextFitted(context, tr, combatText, rx + 6, ry + 25.5f, innerMaxW, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(0xFF9AC2E8, cardAlpha));

                float nextY = ry + 34.0f;
                for (CardLine line : extraLines) {
                    ArDrawHelper.drawScaledTextFitted(context, tr, line.text(), rx + 6, nextY, innerMaxW, CARD_TEXT_SCALE,
                            ArDrawHelper.withAlpha(line.color(), cardAlpha));
                    nextY += 9.0f;
                }
            }

            if (cardProg < 0.98f) {
                context.fill(rx + revealW - 1, ry + 1, rx + revealW, ry + bh - 1, ArDrawHelper.hudColor(railCol));
            }
        } finally {
            context.disableScissor();
        }
    }

    private static List<CardLine> buildExtraVitalLines(VitalSnapshot target, @Nullable ScanPayload data) {
        List<CardLine> lines = new ArrayList<>();
        if (data != null) {
            if (data.hasMountStats()) {
                lines.add(new CardLine(
                        Text.translatable(
                                "hud.neurolink.vital_scan_mount",
                                VitalScanMath.formatCompactStat(data.mountSpeedBlocksPerSec()),
                                VitalScanMath.formatCompactStat(data.mountJumpBlocks())
                        ),
                        ArDrawHelper.COLOR_CYAN_SOFT
                ));
            }
            if (data.hasVillagerData()) {
                Identifier profId = data.professionId();
                boolean isUnemployed = "minecraft".equals(profId.getNamespace()) && "none".equals(profId.getPath());
                boolean isNitwit = "minecraft".equals(profId.getNamespace()) && "nitwit".equals(profId.getPath());
                Text profText = isUnemployed
                        ? Text.translatable("hud.neurolink.vital_scan_villager_unemployed")
                        : Text.translatable("entity." + profId.getNamespace() + ".villager." + profId.getPath());
                Text roleLine;
                if (isUnemployed || isNitwit || data.villagerLevel() <= 0) {
                    roleLine = Text.translatable("hud.neurolink.vital_scan_villager_simple", profText);
                } else {
                    Text rankText = Text.translatable("merchant.level." + MathHelper.clamp(data.villagerLevel(), 1, 5));
                    roleLine = Text.translatable("hud.neurolink.vital_scan_villager", profText, data.villagerLevel(), rankText);
                }
                lines.add(new CardLine(roleLine, 0xFFF4D57B));
            }
            if (data.tameState() == VitalScanMath.TAME_UNTAMED) {
                lines.add(new CardLine(Text.translatable("hud.neurolink.vital_scan_untamed"), ArDrawHelper.COLOR_AMBER));
            } else if (data.tameState() == VitalScanMath.TAME_TAMED) {
                String owner = data.ownerName();
                Text tameText = (owner != null && !owner.isBlank())
                        ? Text.translatable("hud.neurolink.vital_scan_tamed_owner", owner)
                        : Text.translatable("hud.neurolink.vital_scan_tamed");
                lines.add(new CardLine(tameText, ArDrawHelper.COLOR_GREEN_OK));
            }
            appendEffectLines(data.effects(), lines);
        }
        if (target.hijackable()) {
            Text hijackLine = target.stealthPrompt()
                    ? Text.translatable("hud.neurolink.vital_scan_hijackable_stealth", KeybindLabelFormatter.getUseKeyLabel())
                    : Text.translatable("hud.neurolink.vital_scan_hijackable", KeybindLabelFormatter.getSneakAbilityComboLabel());
            lines.add(new CardLine(hijackLine, ArDrawHelper.COLOR_AMETHYST_BRIGHT));
        }
        return lines;
    }

    private static void appendEffectLines(List<EffectEntry> effects, List<CardLine> lines) {
        if (effects == null || effects.isEmpty()) {
            return;
        }
        int shown = Math.min(effects.size(), VitalScanMath.MAX_DISPLAYED_EFFECTS);
        int extraCount = Math.max(0, effects.size() - shown);

        MutableText row1 = Text.translatable("hud.neurolink.vital_scan_effects_prefix");
        int row1Beneficial = 0;
        int row1Harmful = 0;
        for (int i = 0; i < Math.min(2, shown); i++) {
            EffectEntry eff = effects.get(i);
            if (i > 0) {
                row1.append(" · ");
            }
            row1.append(formatSingleEffect(eff));
            if (eff.category() == VitalScanMath.EFFECT_CAT_BENEFICIAL) row1Beneficial++;
            else if (eff.category() == VitalScanMath.EFFECT_CAT_HARMFUL) row1Harmful++;
        }
        if (shown <= 2 && extraCount > 0) {
            row1.append(" (+" + extraCount + ")");
        }
        lines.add(new CardLine(row1, resolveEffectLineColor(row1Beneficial, row1Harmful)));

        if (shown > 2) {
            EffectEntry third = effects.get(2);
            MutableText row2 = Text.literal("  ").append(formatSingleEffect(third));
            if (extraCount > 0) {
                row2.append(" (+" + extraCount + ")");
            }
            int row2Ben = third.category() == VitalScanMath.EFFECT_CAT_BENEFICIAL ? 1 : 0;
            int row2Harm = third.category() == VitalScanMath.EFFECT_CAT_HARMFUL ? 1 : 0;
            lines.add(new CardLine(row2, resolveEffectLineColor(row2Ben, row2Harm)));
        }
    }

    private static MutableText formatSingleEffect(EffectEntry eff) {
        StatusEffect statusEffect = Registries.STATUS_EFFECT.get(eff.effectId());
        Text nameText = statusEffect != null
                ? statusEffect.getName()
                : Text.literal(eff.effectId().getPath());
        String suffix = VitalScanMath.formatAmplifierSuffix(eff.amplifier())
                + " " + VitalScanMath.formatEffectDuration(eff.durationTicks(), eff.infinite());
        return nameText.copy().append(suffix);
    }

    private static int resolveEffectLineColor(int beneficialCount, int harmfulCount) {
        if (harmfulCount > 0 && beneficialCount == 0) {
            return 0xFFFF9671;
        }
        if (beneficialCount > 0 && harmfulCount == 0) {
            return ArDrawHelper.COLOR_PIXEL_DIAMOND;
        }
        return ArDrawHelper.COLOR_CYAN_SOFT;
    }

    private static void renderActionChannel(
            DrawContext context,
            TextRenderer tr,
            int cx,
            int cy,
            int spreadInt,
            float pulse
    ) {
        float leaderProg = NeuralHudMath.computeLeaderRevealProgress(actionChannelProgress);
        float cardProg = NeuralHudMath.computeCardRevealProgress(actionChannelProgress);
        float cardAlpha = NeuralHudMath.computeCardAlpha(cardProg);

        float ax = cx + spreadInt + 1.0f;
        float ay = cy + spreadInt;
        float elbowX = cx + LEADER_ELBOW_DX;
        float elbowY = cy + LEADER_DY;
        float endX = cx + LEADER_END_DX;
        float endY = elbowY;

        int pulsedAccent = ArDrawHelper.lerpColor(actionSnapshot.accentColor(), ArDrawHelper.COLOR_TEXT_MAIN, pulse * 0.65f);
        int leaderCol = ArDrawHelper.withAlpha(pulsedAccent, MathHelper.clamp(leaderProg * 1.15f, 0.0f, 1.0f));
        ArDrawHelper.drawLeaderLine(context, ax, ay, elbowX, elbowY, endX, endY, leaderProg, 1.1f, leaderCol);

        if (cardProg <= 0.04f) {
            return;
        }

        int cardX = Math.round(endX + pulse * 2.5f);
        int cardY = Math.round(endY - 8.0f);
        renderActionCard(context, tr, actionSnapshot, cardX, cardY, cardProg, cardAlpha, pulse);
    }

    private static void renderActionCard(
            DrawContext context,
            TextRenderer tr,
            ActionSnapshot action,
            int rx,
            int ry,
            float cardProg,
            float cardAlpha,
            float pulse
    ) {
        ItemStack icon = action.icon();
        int iconOffset = icon.isEmpty() ? 0 : 11;
        int tw = Math.round(tr.getWidth(action.label()) * CARD_TEXT_SCALE);
        int bw = tw + 12 + iconOffset;
        int bh = 16;

        int revealW = Math.max(4, Math.round(bw * cardProg));
        int pulsedAccent = ArDrawHelper.lerpColor(action.accentColor(), ArDrawHelper.COLOR_TEXT_MAIN, pulse * 0.72f);
        int fillBase = ArDrawHelper.lerpColor(ArDrawHelper.COLOR_BG_DEEP, 0xCC183A44, pulse * 0.65f);
        int fillCol = ArDrawHelper.withAlpha(fillBase, cardAlpha);
        int borderCol = ArDrawHelper.withAlpha(pulsedAccent, cardAlpha);

        context.enableScissor(rx - 1, ry - 1, rx + revealW + 1, ry + bh + 1);
        try {
            ArDrawHelper.drawChamferedPanel(context, rx, ry, bw, bh, 0, 4, 0, 4, fillCol, borderCol);
            context.fill(rx + 1, ry + 1, rx + 3, ry + bh - 4, ArDrawHelper.hudColor(borderCol));

            if (!icon.isEmpty() && cardProg >= 0.35f) {
                ArDrawHelper.drawItemIconScaled(context, icon, rx + 5, ry + 4, 0.5f);
            }
            if (cardAlpha > 0.06f) {
                ArDrawHelper.drawScaledText(context, tr, action.label(), rx + 6 + iconOffset, ry + 5.0f, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(ArDrawHelper.COLOR_TEXT_MAIN, cardAlpha));
            }
            if (cardProg < 0.98f) {
                context.fill(rx + revealW - 1, ry + 1, rx + revealW, ry + bh - 1, ArDrawHelper.hudColor(borderCol));
            }
        } finally {
            context.disableScissor();
        }
    }
}
