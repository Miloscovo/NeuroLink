package com.neurolink.client.hud;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralHudMath;
import com.neurolink.logic.ProjectionTransitionMath;
import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;

/**
 * Top-level Tactical Cyber-Visor AR HUD coordinator registered with Fabric HudRenderCallback:
 * - Screen corner AR visor brackets & 0.4s boot/projection scan animations
 * - Edge alerts for overload >= 75%, out-of-range projection, and body attacks
 * - Top-left high-density telemetry panel, crosshair AR lock-on & context cards, and projection cockpit
 */
public final class NeuralHudOverlay {
    private static boolean wasEquipped = false;
    private static boolean wasProjecting = false;
    private static boolean wasStealthing = false;
    private static long equipBootStartMs = 0L;
    private static long projectionBootStartMs = 0L;
    private static long stealthBootStartMs = 0L;

    private NeuralHudOverlay() {
    }

    public static void reset() {
        wasEquipped = false;
        wasProjecting = false;
        wasStealthing = false;
        equipBootStartMs = 0L;
        projectionBootStartMs = 0L;
        stealthBootStartMs = 0L;
        CrosshairArRenderer.reset();
        ProjectileTrackingHudRenderer.reset();
        DangerWarningHudRenderer.reset();
    }

    public static void render(DrawContext context, float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.options.hudHidden) {
            return;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        boolean isEquipped = !equipped.isEmpty() && equipped.getItem() instanceof NeuralInterfaceItem;
        boolean projecting = ClientProjectionState.isProjecting();
        boolean stealthing = ClientStealthState.isStealthing();
        boolean stealthPlayback = ClientStealthState.isPlayingBack();
        TransitionKind activeTransition = ClientProjectionState.getActiveTransitionKind();
        float transitionProgress = ClientProjectionState.getTransitionProgress();

        long now = System.currentTimeMillis();
        if (isEquipped && !wasEquipped) {
            equipBootStartMs = now;
        }
        if (!isEquipped) {
            equipBootStartMs = 0L;
        }
        wasEquipped = isEquipped;

        if (projecting && !wasProjecting) {
            projectionBootStartMs = now;
        }
        if (!projecting) {
            projectionBootStartMs = 0L;
        }
        wasProjecting = projecting;

        if (stealthing && !wasStealthing) {
            stealthBootStartMs = now;
        }
        if (!stealthing) {
            stealthBootStartMs = 0L;
        }
        wasStealthing = stealthing;

        if (!isEquipped && !projecting && !stealthing && !stealthPlayback && activeTransition == TransitionKind.NONE) {
            DangerWarningHudRenderer.reset();
            return;
        }

        int width = client.getWindow().getScaledWidth();
        int height = client.getWindow().getScaledHeight();
        TextRenderer tr = client.textRenderer;

        float equipBoot = isEquipped
                ? NeuralHudMath.computeBootProgress(now - equipBootStartMs, NeuralHudMath.BOOT_ANIMATION_DURATION_MS)
                : 1.0f;
        float projBoot = projecting
                ? (activeTransition == TransitionKind.CONNECT
                        ? ProjectionTransitionMath.computeConnectCockpitReveal(transitionProgress)
                        : NeuralHudMath.computeBootProgress(now - projectionBootStartMs, NeuralHudMath.BOOT_ANIMATION_DURATION_MS))
                : 1.0f;
        boolean stealthEnterTransition = stealthing && ClientStealthState.isEnterTransitionActive();
        float stealthEnterProgress = stealthEnterTransition ? ClientStealthState.getEnterTransitionProgress() : 1.0f;
        float stealthBoot = stealthing
                ? (stealthEnterTransition
                        ? ProjectionTransitionMath.computeConnectCockpitReveal(stealthEnterProgress)
                        : NeuralHudMath.computeBootProgress(now - stealthBootStartMs, NeuralHudMath.BOOT_ANIMATION_DURATION_MS))
                : 1.0f;
        float returnReveal = (!projecting && activeTransition.isDisconnect())
                ? ProjectionTransitionMath.computeReturnTelemetryReveal(transitionProgress)
                : equipBoot;

        boolean enableArHud = NeuroLinkConfigManager.getActive().client().enableArHud();
        float activeOverload = projecting ? ClientProjectionState.getOverload() : ClientOperationHandler.getOperationOverload();
        boolean highOverload = activeOverload >= 75.0f;
        boolean outOfRange = projecting && ClientProjectionState.getSignalRatio() > NeuralHudMath.SIGNAL_CRITICAL_RATIO;
        int bodyAttackTicks = projecting ? ClientProjectionState.getBodyAttackAlertTicks() : 0;
        boolean backlashCooldown = !client.player.isSpectator() && comp.getProjectionCooldownTicks() > 0;
        boolean alertActive = highOverload || outOfRange || bodyAttackTicks > 0 || backlashCooldown;

        if (!enableArHud) {
            CrosshairArRenderer.reset();
            ProjectileTrackingHudRenderer.reset();
            DangerWarningHudRenderer.reset();
        }

        if (enableArHud && isEquipped && !client.options.debugEnabled) {
            NeuralInterfaceItem iface = (NeuralInterfaceItem) equipped.getItem();
            float cornerScale = NeuralHudMath.computeVisorCornerScale(width, height);
            int primary = alertActive
                    ? ArDrawHelper.COLOR_RED_ALERT
                    : ArDrawHelper.COLOR_CYAN;
            int core = alertActive
                    ? 0xFFFFB070
                    : ArDrawHelper.COLOR_PIXEL_DIAMOND;
            int secondary;
            if (alertActive) {
                secondary = ArDrawHelper.COLOR_AMBER;
            } else if (projecting) {
                secondary = ArDrawHelper.lerpColor(ArDrawHelper.COLOR_CYAN_SOFT, ArDrawHelper.COLOR_AMETHYST_BRIGHT, 0.55f);
            } else if (iface.getTier() >= 3) {
                secondary = ArDrawHelper.lerpColor(ArDrawHelper.COLOR_CYAN_SOFT, ArDrawHelper.COLOR_AMBER, 0.45f);
            } else if (iface.supportsProjection()) {
                secondary = ArDrawHelper.lerpColor(ArDrawHelper.COLOR_CYAN_SOFT, ArDrawHelper.COLOR_AMETHYST_BRIGHT, 0.45f);
            } else {
                secondary = ArDrawHelper.COLOR_CYAN_SOFT;
            }
            ArDrawHelper.drawVisorCornerBrackets(
                    context,
                    width,
                    height,
                    projecting ? projBoot : (stealthing ? stealthBoot : returnReveal),
                    cornerScale,
                    primary,
                    core,
                    secondary,
                    projecting || stealthing || stealthPlayback,
                    projecting,
                    alertActive
            );
        }

        if (alertActive && (enableArHud || projecting || highOverload)) {
            ArDrawHelper.drawAlertEdgeOverlay(context, width, height, highOverload, outOfRange, bodyAttackTicks);
        }

        if (enableArHud && !projecting && !stealthing && !stealthPlayback && isEquipped) {
            LeftTelemetryPanelRenderer.render(
                    context,
                    client,
                    tr,
                    comp,
                    equipped,
                    (NeuralInterfaceItem) equipped.getItem(),
                    returnReveal
            );
        } else if (projecting) {
            ProjectionCockpitRenderer.render(
                    context,
                    client,
                    tr,
                    equipped,
                    width,
                    height,
                    projBoot
            );
        }

        if (stealthing || stealthPlayback) {
            StealthCockpitRenderer.render(
                    context,
                    client,
                    tr,
                    equipped,
                    width,
                    height,
                    stealthing,
                    stealthPlayback,
                    activeOverload,
                    stealthBoot
            );
        }

        if (enableArHud && isEquipped && !stealthPlayback) {
            if (!projecting && !stealthing) {
                ProjectileTrackingHudRenderer.render(context, client, tr, width, height);
                DangerWarningHudRenderer.render(context, client, tr, equipped, width, height);
            } else {
                DangerWarningHudRenderer.reset();
            }
            CrosshairArRenderer.render(context, client, tr, comp, equipped, width, height, tickDelta);
        }

        if (activeTransition != TransitionKind.NONE) {
            ProjectionTransitionRenderer.render(context, width, height, activeTransition, transitionProgress);
        } else if (stealthEnterTransition) {
            ProjectionTransitionRenderer.render(context, width, height, TransitionKind.CONNECT, stealthEnterProgress);
        }
    }
}
