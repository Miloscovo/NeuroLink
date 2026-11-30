package com.neurolink.client.hud;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientProjectileTrackingHandler;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientProjectionTargetHandler;
import com.neurolink.client.ClientTelekinesisHandler;
import com.neurolink.client.NeuroLinkClient;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.GazeRedstoneHelper;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralHudMath;
import com.neurolink.logic.NeuralHudMath.CrosshairActionKind;
import com.neurolink.logic.NeuralProjectionRules;
import net.minecraft.block.BlockState;
import net.minecraft.block.ButtonBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Renders the Tactical AR crosshair lock-on brackets, dual callout leader lines, and animated context cards:
 * - Upper-right built-in Vital Scan card (active whenever the equipped interface has > 0 NL energy)
 * - Lower-right mutually-exclusive action card (Telekinetic Pull > Telekinetic Retarget / Deploy > Gaze Redstone)
 */
public final class CrosshairArRenderer {
    private static final double VITAL_SCAN_RANGE = NeuralProjectionRules.LOCK_ON_RANGE;
    private static final float CARD_TEXT_SCALE = 0.78f;
    private static final float LEADER_ELBOW_DX = 25.0f;
    private static final float LEADER_END_DX = 38.0f;
    private static final float LEADER_DY = 24.0f;
    private static final int COLOR_HP_GHOST = 0xCCFFA4A4;

    private record VitalSnapshot(int entityId, Text displayName, float hp, float maxHp, int armor, boolean hijackable) {
    }

    private record ActionSnapshot(
            CrosshairActionKind kind,
            String signature,
            Text label,
            ItemStack icon,
            int accentColor
    ) {
    }

    private record RedstoneTarget(BlockPos pos, Text blockName) {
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
        boolean hasPower = NeuralInterfaceItem.getEnergy(equipped) > 0;
        LivingEntity vitalTarget = hasPower ? ClientProjectionTargetHandler.scanLivingTarget(client, VITAL_SCAN_RANGE, tickDelta) : null;
        boolean targetHijackable = !projecting && vitalTarget != null && ClientProjectionTargetHandler.isTargetHijackable(client, vitalTarget);
        updateVitalState(vitalTarget, targetHijackable, now, dtMs, dtSec);

        boolean hasOperationChip = NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK);
        boolean isSneaking = client.options.sneakKey.isPressed() || client.player.isSneaking();
        boolean hasTrackingSwitch = ClientProjectileTrackingHandler.canSwitchTargetOnKeyPress();
        boolean hasAimedProjMob = ClientProjectionTargetHandler.getAimedControllableMob() != null;
        boolean suppressActionCard = projecting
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
            renderVitalChannel(context, tr, cx, cy, spreadInt, vitalSwitchPulse, dmgFlash);
        }

        if (actionSnapshot != null && actionChannelProgress > 0.01f) {
            renderActionChannel(context, tr, cx, cy, spreadInt, Math.max(triggerPulse, actionSwitchPulse));
        }
    }

    private static void updateVitalState(LivingEntity vitalTarget, boolean hijackable, long now, float dtMs, float dtSec) {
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
            vitalSnapshot = new VitalSnapshot(vitalTarget.getId(), vitalTarget.getDisplayName(), hp, maxHp, vitalTarget.getArmor(), hijackable);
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
        boolean hasDeploy = !comp.hasActiveTool() && ClientOperationHandler.getDeployPreviewLabel() != null;
        RedstoneTarget redstone = NeuralInterfaceItem.hasChip(equipped, NeuralChipType.GAZE_REDSTONE)
                ? scanRedstoneTarget(client, tickDelta)
                : null;

        CrosshairActionKind kind = NeuralHudMath.selectCrosshairAction(
                comp.hasActiveTool(),
                hasPull,
                hasRetarget,
                hasDeploy,
                redstone != null
        );
        if (kind == CrosshairActionKind.NONE) {
            return null;
        }

        String keyLabel = NeuroLinkClient.getKeyLabel(NeuroLinkClient.getActiveAbilityKey(), "R");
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
            case TELEKINETIC_DEPLOY -> {
                Text targetName = ClientOperationHandler.getDeployPreviewLabel();
                if (targetName == null) {
                    yield null;
                }
                int accent = ClientOperationHandler.isDeployPreviewOptimal() ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_AMBER;
                Text label = Text.translatable("hud.neurolink.operation_deploy_hint", keyLabel, targetName);
                yield new ActionSnapshot(kind, "DEPLOY:" + targetName.getString(), label, ItemStack.EMPTY, accent);
            }
            case GAZE_REDSTONE -> {
                if (redstone == null) {
                    yield null;
                }
                Text label = Text.translatable("hud.neurolink.gaze_redstone_hint", keyLabel, redstone.blockName());
                yield new ActionSnapshot(kind, "REDSTONE:" + redstone.pos().asLong(), label, ItemStack.EMPTY, ArDrawHelper.COLOR_CYAN);
            }
            default -> null;
        };
    }

    private static int resolveBracketColor(VitalSnapshot vital, ActionSnapshot action, float dmgFlash) {
        if (dmgFlash > 0.1f) {
            return ArDrawHelper.COLOR_RED_ALERT;
        }
        if (action != null && (action.kind() == CrosshairActionKind.TELEKINETIC_RETARGET
                || action.kind() == CrosshairActionKind.TELEKINETIC_DEPLOY)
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
            float dmgFlash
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

        int cardX = Math.round(endX + switchPulse * 2.5f);
        int cardY = Math.round(endY - (vitalSnapshot.hijackable() ? 24.0f : 18.0f));
        renderVitalScanCard(context, tr, vitalSnapshot, cardX, cardY, cardProg, cardAlpha, switchPulse, dmgFlash);
    }

    private static void renderVitalScanCard(
            DrawContext context,
            TextRenderer tr,
            VitalSnapshot target,
            int rx,
            int ry,
            float cardProg,
            float cardAlpha,
            float switchPulse,
            float dmgFlash
    ) {
        float hpRatio = MathHelper.clamp(target.hp() / Math.max(1.0f, target.maxHp()), 0.0f, 1.0f);
        int hpColor = hpRatio <= 0.25f
                ? ArDrawHelper.COLOR_RED_ALERT
                : (hpRatio <= 0.55f ? ArDrawHelper.COLOR_AMBER : ArDrawHelper.COLOR_GREEN_OK);

        Text name = target.displayName();
        Text hpText = Text.translatable("hud.neurolink.vital_scan_hp",
                String.format("%.1f", target.hp()), String.format("%.1f", target.maxHp()));
        Text armorText = Text.translatable("hud.neurolink.vital_scan_armor", target.armor());
        Text hijackText = target.hijackable()
                ? Text.translatable("hud.neurolink.vital_scan_hijackable",
                        NeuroLinkClient.getKeyLabel(NeuroLinkClient.getActiveAbilityKey(), "R"))
                : null;

        int nameW = Math.round(tr.getWidth(name) * CARD_TEXT_SCALE);
        int hpW = Math.round(tr.getWidth(hpText) * CARD_TEXT_SCALE);
        int armorW = Math.round(tr.getWidth(armorText) * CARD_TEXT_SCALE);
        int hijackW = hijackText != null ? Math.round(tr.getWidth(hijackText) * CARD_TEXT_SCALE) : 0;
        int bw = Math.max(76, Math.max(nameW, Math.max(hpW, Math.max(armorW, hijackW))) + 14);
        int bh = hijackText != null ? 45 : 36;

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
            context.fill(rx + 1, ry + 4, rx + 3, ry + bh - 1, railCol);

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
                ArDrawHelper.drawScaledText(context, tr, name, rx + 6, ry + 3.5f, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(ArDrawHelper.COLOR_TEXT_MAIN, cardAlpha));
                ArDrawHelper.drawScaledText(context, tr, hpText, rx + 6, ry + 17.5f, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(hpColor, cardAlpha));
                ArDrawHelper.drawScaledText(context, tr, armorText, rx + 6, ry + 25.5f, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(0xFF9AC2E8, cardAlpha));
                if (hijackText != null) {
                    ArDrawHelper.drawScaledText(context, tr, hijackText, rx + 6, ry + 34.0f, CARD_TEXT_SCALE,
                            ArDrawHelper.withAlpha(ArDrawHelper.COLOR_AMETHYST_BRIGHT, cardAlpha));
                }
            }

            if (cardProg < 0.98f) {
                context.fill(rx + revealW - 1, ry + 1, rx + revealW, ry + bh - 1, railCol);
            }
        } finally {
            context.disableScissor();
        }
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
            context.fill(rx + 1, ry + 1, rx + 3, ry + bh - 4, borderCol);

            if (!icon.isEmpty() && cardProg >= 0.35f) {
                ArDrawHelper.drawItemIconScaled(context, icon, rx + 5, ry + 4, 0.5f);
            }
            if (cardAlpha > 0.06f) {
                ArDrawHelper.drawScaledText(context, tr, action.label(), rx + 6 + iconOffset, ry + 5.0f, CARD_TEXT_SCALE,
                        ArDrawHelper.withAlpha(ArDrawHelper.COLOR_TEXT_MAIN, cardAlpha));
            }
            if (cardProg < 0.98f) {
                context.fill(rx + revealW - 1, ry + 1, rx + revealW, ry + bh - 1, borderCol);
            }
        } finally {
            context.disableScissor();
        }
    }

    private static RedstoneTarget scanRedstoneTarget(MinecraftClient client, float tickDelta) {
        if (client.player == null || client.world == null || client.player.isSpectator()) {
            return null;
        }
        Vec3d start = client.player.getCameraPosVec(tickDelta);
        Vec3d look = client.player.getRotationVec(tickDelta);
        Vec3d end = start.add(look.multiply(GazeRedstoneHelper.MAX_GAZE_RANGE));

        BlockHitResult hit = client.world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, client.player
        ));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = hit.getBlockPos();
        if (!client.world.canPlayerModifyAt(client.player, pos)) {
            return null;
        }
        BlockState state = client.world.getBlockState(pos);
        if (!GazeRedstoneHelper.isInteractableRedstoneBlock(state)) {
            return null;
        }
        if (state.getBlock() instanceof ButtonBlock && state.get(ButtonBlock.POWERED)) {
            return null;
        }
        return new RedstoneTarget(pos.toImmutable(), state.getBlock().getName());
    }
}
