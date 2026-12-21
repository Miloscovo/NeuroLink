package com.neurolink.client.mixin;

import com.neurolink.client.ClientSpatialImprintHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts mouse wheel scrolling exclusively when framing an airborne P2 corner
 * during Spatial Imprint selection so distance can be stepped cleanly without shifting the hotbar.
 */
@Mixin(Mouse.class)
public abstract class MouseMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Shadow
    private double eventDeltaWheel;

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void neurolink$adjustAirSelectionDistance(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (this.client == null || window != this.client.getWindow().getHandle()) {
            return;
        }
        if (this.client.getOverlay() != null || this.client.currentScreen != null) {
            return;
        }
        if (this.client.player == null || this.client.player.isSpectator()) {
            return;
        }
        if (!ClientSpatialImprintHandler.shouldInterceptScroll(this.client)) {
            return;
        }

        double rawDelta = this.client.options.getDiscreteMouseScroll().getValue() ? Math.signum(vertical) : vertical;
        double sensitivity = Math.max(0.1, this.client.options.getMouseWheelSensitivity().getValue());
        double scaledDelta = rawDelta * sensitivity;
        if (scaledDelta != 0.0) {
            if (this.eventDeltaWheel != 0.0 && Math.signum(scaledDelta) != Math.signum(this.eventDeltaWheel)) {
                this.eventDeltaWheel = 0.0;
            }
            this.eventDeltaWheel += scaledDelta;
            int steps = (int) this.eventDeltaWheel;
            if (steps != 0) {
                this.eventDeltaWheel -= steps;
                ClientSpatialImprintHandler.onAirDistanceScroll(this.client, steps);
            }
        }
        ci.cancel();
    }
}
