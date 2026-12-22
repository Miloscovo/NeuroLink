package com.neurolink.client.hud;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.DatapackProjectionProfile.AbilitySpec;
import com.neurolink.logic.DatapackProjectionProfile.AbilityType;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.MobControlExecutor;
import com.neurolink.logic.MobFirstPersonHandMath;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.NeuralHudMath;
import com.neurolink.logic.NeuralHudMath.SignalQuality;
import com.neurolink.logic.ProjectionMobRegistry;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.CrossbowUser;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.PufferfishEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Renders the dual-zone Tactical Projection Cockpit while possessing a mob:
 * - Top center bar: Possessed mob HP, neural overload gauge, relative bearing compass to body, and signal link meter
 * - Bottom center dock: Mob active ability status/gauge, dynamic [R] disconnect badge, and interface battery
 */
public final class ProjectionCockpitRenderer {
    private static final float SCALE = 0.78f;

    private ProjectionCockpitRenderer() {
    }

    public static void render(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            ItemStack equipped,
            int width,
            int height,
            float animProgress
    ) {
        if (client.world == null) {
            return;
        }

        float overload = ClientProjectionState.getOverload();
        float signalRatio = ClientProjectionState.getSignalRatio();
        Entity possessed = client.world.getEntityById(ClientProjectionState.getPossessedEntityId());

        String actionKey = KeybindLabelFormatter.getActiveAbilityKeyLabel();

        renderTopTelemetryBar(context, client, tr, possessed, overload, signalRatio, width, animProgress);
        renderBottomCommandDock(context, client, tr, possessed, equipped, actionKey, width, height, animProgress);
        renderCockpitAlerts(context, tr, signalRatio, ClientProjectionState.getBodyAttackAlertTicks(), actionKey, width);
    }

    private static void renderTopTelemetryBar(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            Entity possessed,
            float overload,
            float signalRatio,
            int width,
            float animProgress
    ) {
        int panelW = Math.min(248, width - 24);
        int panelH = 38;
        int px = (width - panelW) / 2;
        int py = 8;

        boolean animating = animProgress < 0.999f;
        if (animating) {
            int half = Math.max(12, Math.round((panelW * 0.5f) * animProgress));
            context.enableScissor(width / 2 - half, py - 1, width / 2 + half, py + panelH + 2);
        }

        try {
            int olColor = overload >= 75.0f
                    ? ArDrawHelper.COLOR_RED_ALERT
                    : (overload >= 50.0f ? ArDrawHelper.COLOR_AMBER : ArDrawHelper.COLOR_CYAN);

            ArDrawHelper.drawChamferedPanel(
                    context, px, py, panelW, panelH,
                    6, 6, 4, 4,
                    ArDrawHelper.COLOR_BG_DEEP,
                    ArDrawHelper.COLOR_CYAN_DIM
            );
            context.fill(px + 6, py + 1, px + panelW - 6, py + 2, ArDrawHelper.hudColor(ArDrawHelper.COLOR_CYAN));

            // Row 1 Left: Mob name + HP bar
            if (possessed instanceof LivingEntity mob) {
                float hp = mob.getHealth();
                float maxHp = Math.max(1.0f, mob.getMaxHealth());
                float hpRatio = MathHelper.clamp(hp / maxHp, 0.0f, 1.0f);
                int hpCol = hpRatio <= 0.25f ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_GREEN_OK;
                String title = mob.getDisplayName().getString() + " [" + String.format("%.1f/%.1f", hp, maxHp) + "]";
                ArDrawHelper.drawScaledText(context, tr, title, px + 8, py + 5.0f, SCALE, ArDrawHelper.COLOR_TEXT_MAIN);
                ArDrawHelper.drawSegmentedBar(
                        context, px + 8, py + 14, panelW / 2 - 14, 3,
                        10, NeuralHudMath.computeActiveSegments(hpRatio, 10),
                        hpCol, ArDrawHelper.COLOR_SEG_EMPTY
                );
            }

            // Row 1 Right: Overload percentage + segmented bar
            Text olText = Text.translatable("hud.neurolink.overload", Math.round(overload));
            int olW = Math.round(tr.getWidth(olText) * SCALE);
            ArDrawHelper.drawScaledText(context, tr, olText, px + panelW - olW - 8, py + 5.0f, SCALE, olColor);
            int olBarX = px + panelW / 2 + 6;
            int olBarW = panelW / 2 - 14;
            ArDrawHelper.drawSegmentedBar(
                    context, olBarX, py + 14, olBarW, 3,
                    10, NeuralHudMath.computeActiveSegments(overload / 100.0f, 10),
                    olColor, ArDrawHelper.COLOR_SEG_EMPTY
            );

            // Divider
            context.fill(px + 8, py + 20, px + panelW - 8, py + 21, ArDrawHelper.hudColor(0x332CE6D8));

            // Row 2 Left: Relative Body Bearing Compass & Distance
            Vec3d bodyPos = ClientProjectionState.getBodyPos();
            Vec3d mobPos = possessed != null ? possessed.getPos() : (client.player != null ? client.player.getPos() : bodyPos);
            float mobYaw = possessed != null ? possessed.getYaw() : (client.player != null ? client.player.getYaw() : 0.0f);
            double bearingDeg = NeuralHudMath.computeRelativeBearingDegrees(mobPos, mobYaw, bodyPos);
            float compassOffset = NeuralHudMath.computeCompassOffset(bearingDeg);
            boolean behind = Math.abs(bearingDeg) > 90.0;
            int distMeters = (int) Math.round(mobPos.distanceTo(bodyPos));

            int trackX = px + 8;
            int trackY = py + 27;
            int trackW = 56;
            context.fill(trackX, trackY, trackX + trackW, trackY + 1, ArDrawHelper.hudColor(ArDrawHelper.COLOR_CYAN_DIM));
            int centerTick = trackX + trackW / 2;
            context.fill(centerTick, trackY - 2, centerTick + 1, trackY + 3, ArDrawHelper.hudColor(0x778BE8E5));
            int markerX = centerTick + Math.round(compassOffset * (trackW * 0.5f - 2.0f));
            int markerCol = behind ? ArDrawHelper.COLOR_AMBER : ArDrawHelper.COLOR_AMETHYST_BRIGHT;
            context.fill(markerX - 1, trackY - 2, markerX + 2, trackY + 2, ArDrawHelper.hudColor(markerCol));

            Text distText = Text.translatable("hud.neurolink.cockpit.body_dist", distMeters);
            ArDrawHelper.drawScaledText(context, tr, distText, trackX + trackW + 5, py + 24.5f, SCALE, ArDrawHelper.COLOR_CYAN_SOFT);

            // Row 2 Right: Signal Link Quality Bars
            SignalQuality quality = NeuralHudMath.classifySignalQuality(signalRatio);
            int sigColor = switch (quality) {
                case NORMAL -> ArDrawHelper.COLOR_CYAN;
                case WARNING -> ArDrawHelper.COLOR_AMBER;
                case CRITICAL -> ArDrawHelper.COLOR_RED_ALERT;
            };
            int linkPct = NeuralHudMath.computeSignalStrengthPercent(signalRatio);
            Text sigText = Text.translatable("hud.neurolink.cockpit.signal", linkPct);
            int sigW = Math.round(tr.getWidth(sigText) * SCALE);
            int barsTotalW = 24;
            int barsX = px + panelW - barsTotalW - 8;
            ArDrawHelper.drawScaledText(context, tr, sigText, barsX - sigW - 5, py + 24.5f, SCALE, sigColor);

            int activeSignalBars = NeuralHudMath.computeSignalBarCount(signalRatio);
            for (int b = 0; b < 5; b++) {
                int bx = barsX + b * 5;
                int bh = 2 + b * 2;
                int by = py + 32 - bh;
                context.fill(bx, by, bx + 3, py + 32, ArDrawHelper.hudColor(b < activeSignalBars ? sigColor : ArDrawHelper.COLOR_SEG_EMPTY));
            }
        } finally {
            if (animating) {
                context.disableScissor();
            }
        }
    }

    private static void renderBottomCommandDock(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            Entity possessed,
            ItemStack equipped,
            String actionKey,
            int width,
            int height,
            float animProgress
    ) {
        int dockW = Math.min(286, width - 20);
        int dockH = 26;
        int dx = (width - dockW) / 2;
        int dy = height - 34;

        boolean animating = animProgress < 0.999f;
        if (animating) {
            int half = Math.max(14, Math.round((dockW * 0.5f) * animProgress));
            context.enableScissor(width / 2 - half, dy - 1, width / 2 + half, dy + dockH + 2);
        }

        try {
            ArDrawHelper.drawChamferedPanel(
                    context, dx, dy, dockW, dockH,
                    5, 5, 5, 5,
                    ArDrawHelper.COLOR_BG_DEEP,
                    ArDrawHelper.COLOR_AMETHYST
            );
            context.fill(dx + 5, dy + dockH - 2, dx + dockW - 5, dy + dockH - 1, ArDrawHelper.hudColor(ArDrawHelper.COLOR_AMETHYST_BRIGHT));

            // Left zone (~46%): Possessed mob active ability telemetry
            int leftW = Math.round(dockW * 0.44f);
            renderMobAbilityZone(context, client, tr, possessed, dx + 8, dy + 4, leftW - 12);

            // Divider 1
            int div1X = dx + leftW;
            context.fill(div1X, dy + 5, div1X + 1, dy + dockH - 5, ArDrawHelper.hudColor(0x559C5CD1));

            // Center zone (~24%): Disconnect key badge
            Text discText = Text.translatable("hud.neurolink.cockpit.disconnect", actionKey);
            int centerW = Math.round(dockW * 0.24f);
            float discScale = ArDrawHelper.computeFittedScale(tr, discText, centerW - 6.0f, SCALE);
            int discW = Math.round(tr.getWidth(discText) * discScale);
            int discX = div1X + Math.max(3, (centerW - discW) / 2);
            ArDrawHelper.drawScaledText(
                    context, tr, discText, discX, dy + 9.0f + (SCALE - discScale) * 4.0f,
                    discScale, ArDrawHelper.COLOR_CYAN_SOFT
            );

            // Divider 2
            int div2X = div1X + centerW;
            context.fill(div2X, dy + 5, div2X + 1, dy + dockH - 5, ArDrawHelper.hudColor(0x559C5CD1));

            // Right zone: Interface battery
            if (!equipped.isEmpty() && equipped.getItem() instanceof NeuralInterfaceItem iface) {
                int energy = NeuralInterfaceItem.getEnergy(equipped);
                int maxEnergy = iface.getMaxEnergy();
                int eCol = NeuralEnergyRules.computeEnergyColorArgb(energy, maxEnergy);
                Text eText = Text.translatable("hud.neurolink.energy", energy, maxEnergy);
                int rightX = div2X + 6;
                int rightW = dx + dockW - rightX - 8;
                ArDrawHelper.drawScaledText(context, tr, eText, rightX, dy + 4.5f, SCALE, eCol);
                ArDrawHelper.drawSegmentedBar(
                        context, rightX, dy + 15, rightW, 4,
                        8, NeuralHudMath.computeActiveSegments(NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy), 8),
                        eCol, ArDrawHelper.COLOR_SEG_EMPTY
                );
            }
        } finally {
            if (animating) {
                context.disableScissor();
            }
        }
    }

    private static void renderMobAbilityZone(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            Entity possessed,
            int x,
            int y,
            int w
    ) {
        if (!(possessed instanceof MobEntity mob)) {
            return;
        }
        MobProfile profile = ProjectionMobRegistry.findProfile(mob).orElse(null);
        if (profile == null) {
            return;
        }

        AbilitySpec datapackSpec = ProjectionMobRegistry.findDatapackAbilitySpec(mob).orElse(null);
        if (datapackSpec != null && datapackSpec.abilityType() != AbilityType.BUILTIN) {
            if (datapackSpec.abilityType() == AbilityType.NONE) {
                return;
            }
            int cd = ClientProjectionState.getAbilityCooldownTicks();
            boolean ready = cd <= 0;
            int maxCd = Math.max(1, profile.abilityCooldownTicks());
            float readyRatio = ready ? 1.0f : 1.0f - MathHelper.clamp(cd / (float) maxCd, 0.0f, 1.0f);
            Text text = ready
                    ? formatCockpitAbilityText(profile)
                    : Text.translatable("hud.neurolink.cockpit.skill_cooldown", String.format("%.1f", cd / 20.0f));
            int col = ready ? ArDrawHelper.COLOR_GREEN_OK : ArDrawHelper.COLOR_AMBER;
            ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, col);
            ArDrawHelper.drawSegmentedBar(
                    context, x, y + 11, w, 4,
                    8, NeuralHudMath.computeActiveSegments(readyRatio, 8),
                    col, ArDrawHelper.COLOR_SEG_EMPTY
            );
            return;
        }

        if (mob instanceof CreeperEntity) {
            int charge = ClientProjectionState.getCreeperChargeTicks();
            float ratio = MathHelper.clamp(charge / (float) MobControlExecutor.CREEPER_CHARGE_MAX_TICKS, 0.0f, 1.0f);
            int pct = Math.round(ratio * 100.0f);
            Text text = Text.translatable("hud.neurolink.creeper_fuse", pct);
            int col = pct > 0 ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_TEXT_MAIN;
            ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, col);
            ArDrawHelper.drawSegmentedBar(
                    context, x, y + 11, w, 4,
                    8, NeuralHudMath.computeActiveSegments(ratio, 8),
                    ArDrawHelper.COLOR_RED_ALERT, ArDrawHelper.COLOR_SEG_EMPTY
            );
            return;
        }

        if ((mob instanceof SkeletonEntity || mob instanceof StrayEntity)
                && ClientProjectionState.getAbilityStateTicks() > 0) {
            float pull = MobFirstPersonHandMath.computeBowPullProgress(ClientProjectionState.getAbilityStateTicks(), 0.0f);
            drawChargeSegmentedBar(context, tr, x, y, w, "hud.neurolink.cockpit.bow_draw", pull, ArDrawHelper.COLOR_CYAN);
            return;
        }

        if (mob instanceof CrossbowUser && ClientProjectionState.getAbilityStateTicks() > 0) {
            ItemStack main = mob.getMainHandStack();
            ItemStack off = mob.getOffHandStack();
            ItemStack cb = main.getItem() instanceof CrossbowItem ? main : (off.getItem() instanceof CrossbowItem ? off : ItemStack.EMPTY);
            if (!cb.isEmpty()) {
                int pullTime = Math.max(10, CrossbowItem.getPullTime(cb));
                float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(
                        ClientProjectionState.getAbilityStateTicks(), 0.0f, pullTime
                );
                drawChargeSegmentedBar(context, tr, x, y, w, "hud.neurolink.cockpit.crossbow_draw", pull, ArDrawHelper.COLOR_AMBER);
                return;
            }
        }

        if (mob instanceof DrownedEntity drowned && ClientProjectionState.getAbilityStateTicks() > 0
                && (drowned.getMainHandStack().isOf(Items.TRIDENT) || drowned.getOffHandStack().isOf(Items.TRIDENT))) {
            float pull = MobFirstPersonHandMath.computeTridentPullProgress(ClientProjectionState.getAbilityStateTicks(), 0.0f);
            drawChargeSegmentedBar(context, tr, x, y, w, "hud.neurolink.cockpit.trident_charge", pull, ArDrawHelper.COLOR_CYAN);
            return;
        }

        if (mob instanceof AllayEntity) {
            boolean active = client.currentScreen == null && client.options.useKey.isPressed();
            Text text = formatCockpitAbilityText(profile);
            int col = active ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_CYAN_SOFT;
            ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, col);
            ArDrawHelper.drawContinuousBar(
                    context, x, y + 11, w, 4,
                    active ? 1.0f : 0.25f, col, ArDrawHelper.COLOR_SEG_EMPTY
            );
            return;
        }

        if (mob instanceof BatEntity) {
            Text text = formatCockpitAbilityText(profile);
            ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, ArDrawHelper.COLOR_CYAN);
            ArDrawHelper.drawContinuousBar(context, x, y + 11, w, 4, 1.0f, ArDrawHelper.COLOR_CYAN, ArDrawHelper.COLOR_SEG_EMPTY);
            return;
        }

        if (ClientProjectionState.getAbilityStateTicks() > 0) {
            String activeKey = resolveActiveStateTranslationKey(mob);
            if (activeKey != null) {
                float sec = ClientProjectionState.getAbilityStateTicks() / 20.0f;
                Text text = Text.translatable(activeKey, String.format("%.1f", sec));
                int activeCol = mob instanceof PufferfishEntity ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN;
                ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, activeCol);
                ArDrawHelper.drawContinuousBar(context, x, y + 11, w, 4, 1.0f, activeCol, ArDrawHelper.COLOR_SEG_EMPTY);
                return;
            }
        }

        if (ProjectionMobRegistry.isGenericFallbackProfile(profile)) {
            int cd = ClientProjectionState.getAbilityCooldownTicks();
            boolean ready = cd <= 0;
            float readyRatio = ready
                    ? 1.0f
                    : 1.0f - MathHelper.clamp(cd / (float) ProjectionMobRegistry.FALLBACK_MELEE_COOLDOWN_TICKS, 0.0f, 1.0f);
            Text text = ready
                    ? Text.translatable("hud.neurolink.cockpit.skill_generic_modded", KeybindLabelFormatter.getAttackKeyLabel())
                    : Text.translatable("hud.neurolink.cockpit.skill_cooldown", String.format("%.1f", cd / 20.0f));
            int col = ready ? ArDrawHelper.COLOR_CYAN_SOFT : ArDrawHelper.COLOR_AMBER;
            ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, col);
            ArDrawHelper.drawSegmentedBar(
                    context, x, y + 11, w, 4,
                    8, NeuralHudMath.computeActiveSegments(readyRatio, 8),
                    col, ArDrawHelper.COLOR_SEG_EMPTY
            );
            return;
        }

        if (profile.abilityCooldownTicks() > 0) {
            int cd = ClientProjectionState.getAbilityCooldownTicks();
            boolean ready = cd <= 0;
            float readyRatio = ready
                    ? 1.0f
                    : 1.0f - MathHelper.clamp(cd / (float) profile.abilityCooldownTicks(), 0.0f, 1.0f);
            Text text = ready
                    ? formatCockpitAbilityText(profile)
                    : Text.translatable("hud.neurolink.cockpit.skill_cooldown", String.format("%.1f", cd / 20.0f));
            int col = ready ? ArDrawHelper.COLOR_GREEN_OK : ArDrawHelper.COLOR_AMBER;
            ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, col);
            ArDrawHelper.drawSegmentedBar(
                    context, x, y + 11, w, 4,
                    8, NeuralHudMath.computeActiveSegments(readyRatio, 8),
                    col, ArDrawHelper.COLOR_SEG_EMPTY
            );
        }
    }

    private static Text formatCockpitAbilityText(MobProfile profile) {
        return switch (profile.abilityInput()) {
            case PASSIVE -> Text.translatable(profile.abilityKey());
            case ATTACK -> Text.translatable(profile.abilityKey(), KeybindLabelFormatter.getAttackKeyLabel());
            case USE -> Text.translatable(profile.abilityKey(), KeybindLabelFormatter.getUseKeyLabel());
            case ATTACK_OR_USE -> Text.translatable(profile.abilityKey(), KeybindLabelFormatter.getAttackOrUseKeyLabel());
        };
    }

    private static void drawChargeSegmentedBar(
            DrawContext context,
            TextRenderer tr,
            int x,
            int y,
            int w,
            String key,
            float pull,
            int chargingColor
    ) {
        int pct = Math.round(pull * 100.0f);
        Text text = Text.translatable(key, pct);
        int col = pull >= 1.0f ? ArDrawHelper.COLOR_GREEN_OK : chargingColor;
        ArDrawHelper.drawScaledTextFitted(context, tr, text, x, y + 0.5f, w, SCALE, col);
        ArDrawHelper.drawSegmentedBar(
                context, x, y + 11, w, 4,
                8, NeuralHudMath.computeActiveSegments(pull, 8),
                col, ArDrawHelper.COLOR_SEG_EMPTY
        );
    }

    private static String resolveActiveStateTranslationKey(MobEntity mob) {
        if (mob instanceof AxolotlEntity) {
            return "hud.neurolink.cockpit.axolotl_healing";
        }
        if (mob instanceof SnifferEntity) {
            return "hud.neurolink.cockpit.sniffer_digging";
        }
        if (mob instanceof TurtleEntity) {
            return "hud.neurolink.cockpit.turtle_shell";
        }
        if (mob instanceof PufferfishEntity) {
            return "hud.neurolink.cockpit.pufferfish_puffed";
        }
        if (mob instanceof PandaEntity) {
            return "hud.neurolink.cockpit.panda_rolling";
        }
        if (mob instanceof PolarBearEntity) {
            return "hud.neurolink.cockpit.polar_bear_warning";
        }
        if (mob instanceof BlazeEntity) {
            return "hud.neurolink.cockpit.blaze_burst";
        }
        if (mob instanceof GhastEntity) {
            return "hud.neurolink.cockpit.ghast_charging";
        }
        if (mob instanceof GuardianEntity) {
            return "hud.neurolink.cockpit.guardian_laser";
        }
        if (mob instanceof ShulkerEntity) {
            return "hud.neurolink.cockpit.shulker_peek";
        }
        if (mob instanceof WardenEntity) {
            return "hud.neurolink.cockpit.warden_sonic";
        }
        return null;
    }

    private static void renderCockpitAlerts(
            DrawContext context,
            TextRenderer tr,
            float signalRatio,
            int bodyAttackAlertTicks,
            String actionKey,
            int width
    ) {
        int nextY = 50;
        long now = System.currentTimeMillis();

        if (bodyAttackAlertTicks > 0) {
            boolean flash = (bodyAttackAlertTicks % 10) < 5;
            Text alert = Text.translatable("hud.neurolink.cockpit.body_attack", actionKey);
            float alertScale = ArDrawHelper.computeFittedScale(tr, alert, width - 24.0f, SCALE);
            int aw = Math.round(tr.getWidth(alert) * alertScale) + 16;
            int ax = (width - aw) / 2;
            int fill = flash ? 0xCC4B0A0A : 0xAA2B0606;
            ArDrawHelper.drawChamferedPanel(context, ax, nextY, aw, 14, 4, 4, 4, 4, fill, ArDrawHelper.COLOR_RED_ALERT);
            ArDrawHelper.drawScaledText(context, tr, alert, ax + 8, nextY + 4.0f + (SCALE - alertScale) * 4.0f, alertScale, 0xFFFF6E6E);
            nextY += 17;
        }

        if (signalRatio > 1.0f) {
            boolean blink = (now / 260L) % 2L == 0L;
            Text sigWarn = Text.translatable("hud.neurolink.cockpit.signal_lost");
            int sw = Math.round(tr.getWidth(sigWarn) * SCALE) + 16;
            int sx = (width - sw) / 2;
            int fill = blink ? 0xCC4A2C08 : 0xAA291805;
            ArDrawHelper.drawChamferedPanel(context, sx, nextY, sw, 14, 4, 4, 4, 4, fill, ArDrawHelper.COLOR_AMBER);
            ArDrawHelper.drawScaledText(context, tr, sigWarn, sx + 8, nextY + 4.0f, SCALE, ArDrawHelper.COLOR_AMBER);
        }
    }
}
