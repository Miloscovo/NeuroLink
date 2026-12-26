package com.neurolink.forge.client;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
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
import com.neurolink.client.screen.NeuroLinkConfigScreen;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModScreenHandlers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.Set;

/**
 * Forge client-only setup: screens, renderers, model layers, keybinds, HUD overlay,
 * ForgeGui bottom HUD suppression, world overlays, client commands, and ConfigScreenFactory.
 */
public final class ForgeClientInit {
    private static final Set<ResourceLocation> HIDDEN_DETACHED_OVERLAYS = Set.of(
            VanillaGuiOverlay.HOTBAR.id(),
            VanillaGuiOverlay.PLAYER_HEALTH.id(),
            VanillaGuiOverlay.ARMOR_LEVEL.id(),
            VanillaGuiOverlay.FOOD_LEVEL.id(),
            VanillaGuiOverlay.AIR_LEVEL.id(),
            VanillaGuiOverlay.EXPERIENCE_BAR.id(),
            VanillaGuiOverlay.MOUNT_HEALTH.id(),
            VanillaGuiOverlay.JUMP_BAR.id(),
            VanillaGuiOverlay.ITEM_NAME.id()
    );

    private ForgeClientInit() {
    }

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new NeuroLinkConfigScreen(parent))
        );

        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> {
            MenuScreens.register(ModScreenHandlers.NEURAL_INTERFACE.get(), NeuralInterfaceScreen::new);
            MenuScreens.register(ModScreenHandlers.NEURAL_CHARGER.get(), NeuralChargerScreen::new);
            NeuroLinkClient.initCommonClient();
        }));

        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(ModEntities.NEURAL_BODY.get(), NeuralBodyEntityRenderer::new);
            event.registerEntityRenderer(ModEntities.TELEKINETIC_TOOL.get(), TelekineticToolEntityRenderer::new);
            event.registerBlockEntityRenderer(ModBlocks.CHARGER_BLOCK_ENTITY.get(), NeuralChargerBlockEntityRenderer::new);
        });

        modBus.addListener((EntityRenderersEvent.RegisterLayerDefinitions event) -> {
            event.registerLayerDefinition(BasicNeuralInterfaceModel.LAYER, BasicNeuralInterfaceModel::getTexturedModelData);
            event.registerLayerDefinition(IntermediateNeuralInterfaceModel.LAYER, IntermediateNeuralInterfaceModel::getTexturedModelData);
            event.registerLayerDefinition(AdvancedNeuralInterfaceModel.LAYER, AdvancedNeuralInterfaceModel::getTexturedModelData);
        });

        modBus.addListener((EntityRenderersEvent.AddLayers event) -> {
            for (String skin : event.getSkins()) {
                EntityRenderer<?> renderer = event.getSkin(skin);
                if (renderer instanceof PlayerRenderer playerRenderer) {
                    playerRenderer.addLayer(new NeuralInterfaceFeatureRenderer<>(playerRenderer, event.getEntityModels()));
                }
            }
            EntityRenderer<?> bodyRenderer = event.getRenderer(ModEntities.NEURAL_BODY.get());
            if (bodyRenderer instanceof NeuralBodyEntityRenderer neuralBodyRenderer) {
                neuralBodyRenderer.addLayer(new NeuralInterfaceFeatureRenderer<>(neuralBodyRenderer, event.getEntityModels()));
            }
        });

        modBus.addListener((RegisterKeyMappingsEvent event) ->
                NeuroLinkClient.registerKeyMappings(event::register)
        );

        modBus.addListener((RegisterGuiOverlaysEvent event) ->
                event.registerAboveAll("neural_hud", (gui, guiGraphics, partialTick, screenWidth, screenHeight) ->
                        NeuralHudOverlay.render(guiGraphics, partialTick)
                )
        );

        IEventBus forgeBus = MinecraftForge.EVENT_BUS;
        forgeBus.addListener((RegisterClientCommandsEvent event) ->
                event.getDispatcher().register(Commands.literal("neurolink")
                        .then(Commands.literal("config")
                                .executes(ctx -> {
                                    NeuroLinkClient.requestOpenConfigScreen();
                                    return 1;
                                })))
        );

        forgeBus.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                NeuroLinkClient.onClientTickEnd(Minecraft.getInstance());
            }
        });

        forgeBus.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
                NeuroLinkClient.onClientDisconnect()
        );

        forgeBus.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return;
            }
            var bufferSource = mc.renderBuffers().bufferSource();
            TelekineticBlockHighlightRenderer.render(
                    mc.level, event.getPoseStack(), bufferSource, event.getCamera(), event.getPartialTick()
            );
            ProjectileTrackingReticleRenderer.render(
                    mc.level, event.getPoseStack(), bufferSource, event.getCamera(), event.getProjectionMatrix(), event.getPartialTick()
            );
            DangerScanPulseRenderer.render(
                    mc.level, event.getPoseStack(), bufferSource, event.getCamera(), event.getPartialTick()
            );
            bufferSource.endBatch();
        });

        forgeBus.addListener((RenderGuiOverlayEvent.Pre event) -> {
            if ((ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack())
                    && HIDDEN_DETACHED_OVERLAYS.contains(event.getOverlay().id())) {
                event.setCanceled(true);
            }
        });
    }
}
