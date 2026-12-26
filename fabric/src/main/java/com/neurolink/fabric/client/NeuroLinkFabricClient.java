package com.neurolink.fabric.client;

import com.neurolink.client.ClientNetworking;
import com.neurolink.client.NeuroLinkClient;
import com.neurolink.client.hud.NeuralHudOverlay;
import com.neurolink.client.render.DangerScanPulseRenderer;
import com.neurolink.client.render.NeuralBodyEntityRenderer;
import com.neurolink.client.render.NeuralChargerBlockEntityRenderer;
import com.neurolink.client.render.NeuralInterfaceFeatureRenderer;
import com.neurolink.client.render.ProjectileTrackingReticleRenderer;
import com.neurolink.client.render.TelekineticBlockHighlightRenderer;
import com.neurolink.client.render.TelekineticToolEntityRenderer;
import com.neurolink.client.render.model.AdvancedNeuralInterfaceModel;
import com.neurolink.client.render.model.BasicNeuralInterfaceModel;
import com.neurolink.client.render.model.IntermediateNeuralInterfaceModel;
import com.neurolink.client.screen.NeuralChargerScreen;
import com.neurolink.client.screen.NeuralInterfaceScreen;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModScreenHandlers;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;

/**
 * Fabric client initialization wiring screens, renderers, model layers, keybinds, HUD, world overlays, and networking.
 */
public final class NeuroLinkFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MenuScreens.register(ModScreenHandlers.NEURAL_INTERFACE.get(), NeuralInterfaceScreen::new);
        MenuScreens.register(ModScreenHandlers.NEURAL_CHARGER.get(), NeuralChargerScreen::new);

        EntityRendererRegistry.register(ModEntities.NEURAL_BODY.get(), NeuralBodyEntityRenderer::new);
        EntityRendererRegistry.register(ModEntities.TELEKINETIC_TOOL.get(), TelekineticToolEntityRenderer::new);
        BlockEntityRendererRegistry.register(ModBlocks.CHARGER_BLOCK_ENTITY.get(), NeuralChargerBlockEntityRenderer::new);

        EntityModelLayerRegistry.registerModelLayer(
                BasicNeuralInterfaceModel.LAYER,
                BasicNeuralInterfaceModel::getTexturedModelData
        );
        EntityModelLayerRegistry.registerModelLayer(
                IntermediateNeuralInterfaceModel.LAYER,
                IntermediateNeuralInterfaceModel::getTexturedModelData
        );
        EntityModelLayerRegistry.registerModelLayer(
                AdvancedNeuralInterfaceModel.LAYER,
                AdvancedNeuralInterfaceModel::getTexturedModelData
        );
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, entityRenderer, registrationHelper, context) -> {
            if (entityRenderer instanceof PlayerRenderer playerRenderer) {
                registrationHelper.register(new NeuralInterfaceFeatureRenderer<>(playerRenderer, context.getModelSet()));
            } else if (entityRenderer instanceof NeuralBodyEntityRenderer bodyRenderer) {
                registrationHelper.register(new NeuralInterfaceFeatureRenderer<>(bodyRenderer, context.getModelSet()));
            }
        });

        HudRenderCallback.EVENT.register(NeuralHudOverlay::render);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(ctx -> {
            TelekineticBlockHighlightRenderer.render(
                    ctx.world(), ctx.matrixStack(), ctx.consumers(), ctx.camera(), ctx.tickDelta()
            );
            ProjectileTrackingReticleRenderer.render(
                    ctx.world(), ctx.matrixStack(), ctx.consumers(), ctx.camera(), ctx.projectionMatrix(), ctx.tickDelta()
            );
            DangerScanPulseRenderer.render(
                    ctx.world(), ctx.matrixStack(), ctx.consumers(), ctx.camera(), ctx.tickDelta()
            );
        });

        NeuroLinkClient.registerKeyMappings(KeyBindingHelper::registerKeyBinding);
        NeuroLinkClient.initCommonClient();

        ClientNetworking.registerClientHandlers((channel, handler) ->
                ClientPlayNetworking.registerGlobalReceiver(channel, (client, netHandler, buf, sender) ->
                        handler.handle(client, buf)
                )
        );

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("neurolink")
                        .then(ClientCommandManager.literal("config")
                                .executes(ctx -> {
                                    NeuroLinkClient.requestOpenConfigScreen();
                                    return 1;
                                })))
        );

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> NeuroLinkClient.onClientDisconnect());
        ClientTickEvents.END_CLIENT_TICK.register(NeuroLinkClient::onClientTickEnd);
    }
}
