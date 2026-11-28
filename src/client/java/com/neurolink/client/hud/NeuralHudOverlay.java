package com.neurolink.client.hud;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralHudMath;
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
    private static long equipBootStartMs = 0L;
    private static long projectionBootStartMs = 0L;

    private NeuralHudOverlay() {
    }

    public static void reset() {
        wasEquipped = false;
        wasProjecting = false;
        equipBootStartMs = 0L;
        projectionBootStartMs = 0L;
        CrosshairArRenderer.reset();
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

        if (!isEquipped && !projecting) {
            return;
        }

        int width = client.getWindow().getScaledWidth();
        int height = client.getWindow().getScaledHeight();
        TextRenderer tr = client.textRenderer;

        float equipBoot = isEquipped
                ? NeuralHudMath.computeBootProgress(now - equipBootStartMs, NeuralHudMath.BOOT_ANIMATION_DURATION_MS)
                : 1.0f;
        float projBoot = projecting
                ? NeuralHudMath.computeBootProgress(now - projectionBootStartMs, NeuralHudMath.BOOT_ANIMATION_DURATION_MS)
                : 1.0f;

        if (isEquipped) {
            NeuralInterfaceItem iface = (NeuralInterfaceItem) equipped.getItem();
            int primary = iface.getTier() >= 3
                    ? ArDrawHelper.COLOR_AMBER
                    : (iface.supportsProjection() ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_CYAN_SOFT);
            int secondary = iface.getTier() >= 3
                    ? ArDrawHelper.COLOR_AMETHYST_BRIGHT
                    : (iface.supportsProjection() ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN_DIM);
            ArDrawHelper.drawVisorCornerBrackets(context, width, height, projecting ? projBoot : equipBoot, primary, secondary);
        }

        float activeOverload = projecting ? ClientProjectionState.getOverload() : ClientOperationHandler.getOperationOverload();
        boolean highOverload = activeOverload >= 75.0f;
        boolean outOfRange = projecting && ClientProjectionState.getSignalRatio() > NeuralHudMath.SIGNAL_CRITICAL_RATIO;
        int bodyAttackTicks = projecting ? ClientProjectionState.getBodyAttackAlertTicks() : 0;
        if (highOverload || outOfRange || bodyAttackTicks > 0) {
            ArDrawHelper.drawAlertEdgeOverlay(context, width, height, highOverload, outOfRange, bodyAttackTicks);
        }

        if (!projecting && isEquipped) {
            LeftTelemetryPanelRenderer.render(
                    context,
                    client,
                    tr,
                    comp,
                    equipped,
                    (NeuralInterfaceItem) equipped.getItem(),
                    equipBoot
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

        if (isEquipped) {
            CrosshairArRenderer.render(context, client, tr, comp, equipped, width, height, tickDelta);
        }
    }
}
