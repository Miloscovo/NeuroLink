package com.neurolink.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.neurolink.client.hud.CrosshairArRenderer;
import com.neurolink.client.hud.NeuralHudOverlay;
import com.neurolink.component.ModComponents;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.client.render.NeuralBodyEntityRenderer;
import com.neurolink.client.render.NeuralChargerBlockEntityRenderer;
import com.neurolink.client.render.SpatialImprintVfxRenderer;
import com.neurolink.client.render.SpatialSelectionRenderer;
import com.neurolink.client.render.TelekineticBlockHighlightRenderer;
import com.neurolink.client.render.TelekineticToolEntityRenderer;
import com.neurolink.client.screen.AiBuildTerminalScreen;
import com.neurolink.client.screen.NeuralChargerScreen;
import com.neurolink.client.screen.NeuralInterfaceScreen;
import com.neurolink.client.screen.NeuroLinkConfigScreen;
import com.neurolink.client.screen.RemoteTargetNameScreen;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.KeybindLabelFormatter.ShortKeyStrings;
import net.minecraft.client.MinecraftClient;
import com.neurolink.network.ModNetworking;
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
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/**
 * Client initialization: keybinds (N/R), screen & renderer registration, HUD, and S2C handlers.
 */
public class NeuroLinkClient implements ClientModInitializer {
    private static KeyBinding openGuiKey;
    private static KeyBinding activeAbilityKey;
    private static KeyBinding neuralDiveKey;
    private static KeyBinding aiBuildKey;
    private static boolean openConfigScreenNextTick = false;
    private static boolean openAiBuildScreenNextTick = false;

    public static KeyBinding getOpenGuiKey() {
        return openGuiKey;
    }

    public static KeyBinding getActiveAbilityKey() {
        return activeAbilityKey;
    }

    public static KeyBinding getNeuralDiveKey() {
        return neuralDiveKey;
    }

    public static String getKeyLabel(KeyBinding key, String fallback) {
        return formatKeyBinding(key, fallback, getLocalizedShortStrings());
    }

    private static String formatKeyBinding(KeyBinding key, String fallback, ShortKeyStrings shortStrings) {
        if (key == null) {
            return fallback;
        }
        return KeybindLabelFormatter.formatKeyLabel(
                key.getBoundKeyTranslationKey(),
                key.getBoundKeyLocalizedText().getString(),
                key.isUnbound(),
                fallback,
                shortStrings
        );
    }

    private static ShortKeyStrings getLocalizedShortStrings() {
        return new ShortKeyStrings(
                Text.translatable("key.neurolink.short.lmb").getString(),
                Text.translatable("key.neurolink.short.rmb").getString(),
                Text.translatable("key.neurolink.short.mmb").getString(),
                Text.translatable("key.neurolink.short.lmb_rmb").getString()
        );
    }

    public static boolean isSneakModifierPressed(MinecraftClient client) {
        if (client == null || client.player == null) {
            return false;
        }
        return client.options.sneakKey.isPressed() || client.player.isSneaking();
    }

    @Override
    public void onInitializeClient() {
        HandledScreens.register(ModScreenHandlers.NEURAL_INTERFACE, NeuralInterfaceScreen::new);
        HandledScreens.register(ModScreenHandlers.NEURAL_CHARGER, NeuralChargerScreen::new);
        EntityRendererRegistry.register(ModEntities.NEURAL_BODY, NeuralBodyEntityRenderer::new);
        EntityRendererRegistry.register(ModEntities.TELEKINETIC_TOOL, TelekineticToolEntityRenderer::new);
        BlockEntityRendererRegistry.register(ModBlocks.CHARGER_BLOCK_ENTITY, NeuralChargerBlockEntityRenderer::new);
        com.neurolink.client.render.NeuralInterfaceRenderers.register();
        HudRenderCallback.EVENT.register(NeuralHudOverlay::render);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(TelekineticBlockHighlightRenderer::render);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(SpatialSelectionRenderer::render);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(SpatialImprintVfxRenderer::render);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(ClientVirtualSpaceTransition::renderWorld);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(com.neurolink.client.render.AiBuildMaterializeRenderer::render);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(com.neurolink.client.render.ProjectileTrackingReticleRenderer::render);

        openGuiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.neurolink.open_gui",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_N,
                "key.categories.neurolink"
        ));
        activeAbilityKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.neurolink.active_ability",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "key.categories.neurolink"
        ));
        neuralDiveKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.neurolink.neural_dive",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_V,
                "key.categories.neurolink"
        ));
        aiBuildKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.neurolink.ai_build_terminal",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_B,
                "key.categories.neurolink"
        ));
        KeybindLabelFormatter.setClientProvider(new KeybindLabelFormatter.KeyLabelProvider() {
            @Override
            public String openGuiKey() {
                return formatKeyBinding(openGuiKey, "N", getLocalizedShortStrings());
            }

            @Override
            public String activeAbilityKey() {
                return formatKeyBinding(activeAbilityKey, "R", getLocalizedShortStrings());
            }

            @Override
            public String sneakKey() {
                MinecraftClient mc = MinecraftClient.getInstance();
                return mc != null && mc.options != null
                        ? formatKeyBinding(mc.options.sneakKey, "Shift", getLocalizedShortStrings())
                        : "Shift";
            }

            @Override
            public String attackKey() {
                MinecraftClient mc = MinecraftClient.getInstance();
                ShortKeyStrings shorts = getLocalizedShortStrings();
                return mc != null && mc.options != null
                        ? formatKeyBinding(mc.options.attackKey, shorts.lmb(), shorts)
                        : shorts.lmb();
            }

            @Override
            public String useKey() {
                MinecraftClient mc = MinecraftClient.getInstance();
                ShortKeyStrings shorts = getLocalizedShortStrings();
                return mc != null && mc.options != null
                        ? formatKeyBinding(mc.options.useKey, shorts.rmb(), shorts)
                        : shorts.rmb();
            }

            @Override
            public String attackOrUseKey() {
                MinecraftClient mc = MinecraftClient.getInstance();
                ShortKeyStrings shorts = getLocalizedShortStrings();
                if (mc == null || mc.options == null) {
                    return shorts.lmbRmb();
                }
                KeyBinding atk = mc.options.attackKey;
                KeyBinding use = mc.options.useKey;
                return KeybindLabelFormatter.formatDualActionLabel(
                        atk != null ? atk.getBoundKeyTranslationKey() : null,
                        formatKeyBinding(atk, shorts.lmb(), shorts),
                        use != null ? use.getBoundKeyTranslationKey() : null,
                        formatKeyBinding(use, shorts.rmb(), shorts),
                        shorts
                );
            }

            @Override
            public String neuralDiveKey() {
                return formatKeyBinding(neuralDiveKey, "V", getLocalizedShortStrings());
            }
        });
        TelekineticToolEntity.setClientTrailColorResolver(ClientOperationHandler::getToolOutlineColor);

        registerNetworkReceivers();

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            NeuroLinkConfigManager.clearServerSync();
            ClientProjectionState.reset();
            ClientVirtualSpaceState.reset();
            ClientAiBuildState.reset();
            ClientLitematicaHandler.reset();
            com.neurolink.client.render.AiBuildMaterializeRenderer.reset();
            ClientSpatialImprintHandler.reset();
            SpatialImprintVfxRenderer.reset();
            ClientVirtualSpaceTransition.reset();
            ClientProjectionTargetHandler.reset();
            ClientProjectileTrackingHandler.reset();
            ClientTelekinesisHandler.reset();
            ClientRemoteInteractHandler.reset();
            ClientOperationHandler.reset();
            NeuralHudOverlay.reset();
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.PROJECT,(client,handler,buf,sender)->{
            int project=buf.readUnsignedByte(),size=buf.readVarInt();
            client.execute(()->{
                ClientAiBuildState.project=project;
                ClientAiBuildState.maxSize=Math.max(1,Math.min(48,size));
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openConfigScreenNextTick) {
                openConfigScreenNextTick = false;
                client.setScreen(new NeuroLinkConfigScreen(client.currentScreen));
                return;
            }
            if (openAiBuildScreenNextTick) {
                openAiBuildScreenNextTick = false;
                tryOpenAiBuildTerminal(client);
                return;
            }
            if (client.player == null) {
                return;
            }
            ClientProjectionTargetHandler.tick(client);
            ClientProjectileTrackingHandler.tick(client);
            ClientTelekinesisHandler.tick(client);
            ClientRemoteInteractHandler.tick(client);
            ClientOperationHandler.tick(client);
            ClientSpatialImprintHandler.tick(client);
            SpatialImprintVfxRenderer.tick(client);
            ClientVirtualSpaceTransition.tick(client);
            while (openGuiKey.wasPressed()) {
                if (!ClientProjectionState.isProjecting() && !client.player.isSpectator()) {
                    ClientPlayNetworking.send(ModNetworking.OPEN_GUI_C2S, PacketByteBufs.empty());
                }
            }
            while (neuralDiveKey.wasPressed()) {
                if (!isSneakModifierPressed(client)
                        && !ClientProjectionState.isProjecting()
                        && !ClientVirtualSpaceTransition.isBusyTransitioning()
                        && !client.player.isSpectator()) {
                    ClientPlayNetworking.send(ModNetworking.NEURAL_DIVE_C2S, PacketByteBufs.empty());
                }
            }
            while (aiBuildKey.wasPressed()) {
                tryOpenAiBuildTerminal(client);
            }
            while (activeAbilityKey.wasPressed()) {
                if (ClientProjectionState.isProjecting()) {
                    PacketByteBuf buf = PacketByteBufs.create();
                    buf.writeInt(-1);
                    ClientPlayNetworking.send(ModNetworking.TOGGLE_PROJECTION_C2S, buf);
                    continue;
                }
                if (ClientVirtualSpaceState.isInVirtualSpace(client)) {
                    continue;
                }

                var playerComp = ModComponents.PLAYER_NEURAL.get(client.player);
                var equipped = playerComp.getEquippedInterface();
                boolean sneaking = isSneakModifierPressed(client);
                boolean hasOpChip = !equipped.isEmpty()
                        && com.neurolink.item.NeuralInterfaceItem.hasChip(
                        equipped,
                        com.neurolink.logic.NeuralChipType.REMOTE_WORK
                );
                MobEntity aimedMob = ClientProjectionTargetHandler.getAimedControllableMob();
                ItemEntity aimedItem = ClientTelekinesisHandler.getAimedItemEntity();
                boolean hasRetarget = ClientOperationHandler.hasValidRetargetTarget(client);
                boolean hasTrackingSwitch = ClientProjectileTrackingHandler.canSwitchTargetOnKeyPress();
                boolean hasInteract = ClientRemoteInteractHandler.hasValidTarget();
                boolean hasVitalScan = CrosshairArRenderer.canTriggerVitalScan(client, equipped);

                var action = com.neurolink.logic.NeuralActionPriority.resolveKeyAction(
                        sneaking,
                        hasOpChip,
                        hasTrackingSwitch,
                        hasRetarget,
                        aimedMob != null,
                        aimedItem != null,
                        hasInteract,
                        hasVitalScan
                );
                switch (action) {
                    case DEPLOY_OR_RECALL_TOOL -> {
                        ClientPlayNetworking.send(ModNetworking.TELEKINETIC_TOOL_TOGGLE_C2S, PacketByteBufs.empty());
                        if (CrosshairArRenderer.hasActiveActionCard() || playerComp.hasActiveTool()) {
                            CrosshairArRenderer.triggerActionPulse();
                        }
                    }
                    case SWITCH_TRACKING_TARGET -> ClientProjectileTrackingHandler.cycleLockedTarget(client);
                    case PROJECT_MOB -> {
                        PacketByteBuf buf = PacketByteBufs.create();
                        buf.writeInt(aimedMob != null ? aimedMob.getId() : -1);
                        ClientPlayNetworking.send(ModNetworking.TOGGLE_PROJECTION_C2S, buf);
                    }
                    case RETARGET_TOOL -> {
                        ClientPlayNetworking.send(ModNetworking.TELEKINETIC_TOOL_RETARGET_C2S, PacketByteBufs.empty());
                        CrosshairArRenderer.triggerActionPulse();
                    }
                    case PULL_ENTITY -> {
                        if (aimedItem != null) {
                            PacketByteBuf buf = PacketByteBufs.create();
                            buf.writeInt(aimedItem.getId());
                            ClientPlayNetworking.send(ModNetworking.TELEKINETIC_PULL_C2S, buf);
                            CrosshairArRenderer.triggerActionPulse();
                        }
                    }
                    case REMOTE_INTERACT -> {
                        ClientPlayNetworking.send(ModNetworking.REMOTE_INTERACT_C2S, PacketByteBufs.empty());
                        if (CrosshairArRenderer.hasActiveActionCard()) {
                            CrosshairArRenderer.triggerActionPulse();
                        }
                    }
                    case VITAL_SCAN -> CrosshairArRenderer.triggerVitalScan(client);
                    case NONE -> {
                    }
                }
            }
            ClientProjectionState.onClientTick(client);
        });
    }

    private static void registerNetworkReceivers() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("neurolink")
                        .then(ClientCommandManager.literal("config")
                                .executes(ctx -> {
                                    openConfigScreenNextTick = true;
                                    return 1;
                                }))
                        .then(ClientCommandManager.literal("aibuild")
                                .executes(ctx -> {
                                    openAiBuildScreenNextTick = true;
                                    return 1;
                                }))
                        .then(ClientCommandManager.literal("exportlitematic")
                                .executes(ctx -> {
                                    MinecraftClient mc = ctx.getSource().getClient();
                                    String safe = ClientLitematicaHandler.findNextAvailableBaseName(
                                            mc, com.neurolink.logic.litematica.LitematicaPathRules.DEFAULT_EXPORT_NAME
                                    );
                                    ClientLitematicaHandler.requestExport(mc, safe, true);
                                    return 1;
                                })
                                .then(ClientCommandManager.argument("name", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            MinecraftClient mc = ctx.getSource().getClient();
                                            String raw = StringArgumentType.getString(ctx, "name");
                                            String safe = ClientLitematicaHandler.findNextAvailableBaseName(mc, raw);
                                            ClientLitematicaHandler.requestExport(mc, safe, true);
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("importlitematic")
                                .then(ClientCommandManager.argument("filename", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            MinecraftClient mc = ctx.getSource().getClient();
                                            String filename = StringArgumentType.getString(ctx, "filename");
                                            ClientLitematicaHandler.importFromRelativePath(mc, filename);
                                            return 1;
                                        }))))
        );

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.PROJECTION_STATE_S2C, (client, handler, buf, responseSender) -> {
            boolean projecting = buf.readBoolean();
            int entityId = buf.readInt();
            Vec3d bodyPos = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            boolean forcedBacklash = buf.readableBytes() >= 1 && buf.readBoolean();
            client.execute(() -> ClientProjectionState.onProjectionStatePacket(projecting, entityId, bodyPos, forcedBacklash));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.PROJECTION_TELEMETRY_S2C, (client, handler, buf, responseSender) -> {
            float overload = buf.readFloat();
            int creeperCharge = buf.readInt();
            int golemCooldown = buf.readInt();
            float signalRatio = buf.readFloat();
            client.execute(() -> ClientProjectionState.onTelemetryPacket(overload, creeperCharge, golemCooldown, signalRatio));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.BODY_ATTACK_ALERT_S2C, (client, handler, buf, responseSender) -> {
            int alertTicks = buf.readInt();
            client.execute(() -> ClientProjectionState.onBodyAttackAlertPacket(alertTicks));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.OPERATION_TELEMETRY_S2C, (client, handler, buf, responseSender) -> {
            float overload = buf.readFloat();
            client.execute(() -> ClientOperationHandler.onTelemetryPacket(overload));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.SERVER_RULES_S2C, (client, handler, buf, responseSender) -> {
            boolean pvpEnabled = buf.readBoolean();
            client.execute(() -> ClientProjectileTrackingHandler.setServerPvpEnabled(pvpEnabled));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.CONFIG_SYNC_S2C, (client, handler, buf, responseSender) -> {
            var snapshot = ModNetworking.readConfigSync(buf);
            client.execute(() -> NeuroLinkConfigManager.applyServerSync(snapshot));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.OPEN_BIND_NAMING_S2C, (client, handler, buf, responseSender) -> {
            var pos = buf.readBlockPos();
            var defaultName = buf.readText();
            client.execute(() -> client.setScreen(RemoteTargetNameScreen.forBind(pos, defaultName)));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.VITAL_SCAN_S2C, (client, handler, buf, responseSender) -> {
            var payload = ModNetworking.readVitalScanPayload(buf);
            client.execute(() -> CrosshairArRenderer.onVitalScanResult(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.VIRTUAL_SPACE_STATE_S2C, (client, handler, buf, responseSender) -> {
            boolean inVirtual = buf.readBoolean();
            int slotIndex = buf.readInt();
            client.execute(() -> ClientVirtualSpaceState.onStatePacket(inVirtual, slotIndex));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.VIRTUAL_SPACE_BUILD_BOUNDS_S2C, (client, handler, buf, responseSender) -> {
            boolean present = buf.readBoolean();
            com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds bounds = present
                    ? new com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds(
                            buf.readInt(), buf.readInt(), buf.readInt(),
                            buf.readInt(), buf.readInt(), buf.readInt()
                    )
                    : null;
            client.execute(() -> ClientVirtualSpaceState.onBuildBoundsPacket(present, bounds));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.VIRTUAL_SPACE_TRANSITION_S2C, (client, handler, buf, responseSender) -> {
            byte kind = buf.readByte();
            int slotIndex = buf.readInt();
            boolean hasBuild = buf.readBoolean();
            int ox = hasBuild ? buf.readInt() : 0;
            int oy = hasBuild ? buf.readInt() : 0;
            int oz = hasBuild ? buf.readInt() : 0;
            int w = hasBuild ? buf.readInt() : 0;
            int h = hasBuild ? buf.readInt() : 0;
            int d = hasBuild ? buf.readInt() : 0;
            long dur = hasBuild ? buf.readLong() : 0L;
            boolean hasTarget = buf.readBoolean();
            double tx = hasTarget ? buf.readDouble() : 0.0;
            double ty = hasTarget ? buf.readDouble() : 0.0;
            double tz = hasTarget ? buf.readDouble() : 0.0;
            client.execute(() -> ClientVirtualSpaceTransition.onTransitionPacket(
                    kind, slotIndex, hasBuild, ox, oy, oz, w, h, d, dur, hasTarget, tx, ty, tz
            ));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.VIRTUAL_SPACE_EXIT_ENTITIES_S2C, (client, handler, buf, responseSender) -> {
            var payload = ModNetworking.readExitLiveEntitiesPayload(buf);
            client.execute(() -> ClientVirtualSpaceTransition.onExitLiveEntitiesPacket(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.SPATIAL_IMPRINT_VFX_S2C, (client, handler, buf, responseSender) -> {
            java.util.UUID casterUuid = buf.readUuid();
            net.minecraft.util.math.BlockPos min = buf.readBlockPos();
            net.minecraft.util.math.BlockPos max = buf.readBlockPos();
            client.execute(() -> SpatialImprintVfxRenderer.trigger(client, casterUuid, min, max));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.DESIGN_PREVIEW,(client,handler,buf,sender)->{
            var preview=com.neurolink.client.screen.DesignPreviewScreen.read(buf);
            client.execute(()-> {
                if (client.currentScreen instanceof com.neurolink.client.screen.DesignPreviewScreen old) preview.inherit(old);
                if (client.player!=null && (client.currentScreen instanceof com.neurolink.client.screen.AiBuildTerminalScreen
                        || client.currentScreen instanceof com.neurolink.client.screen.DesignPreviewScreen))
                    client.setScreen(preview);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.AI_BUILD_STATUS_S2C, (client, handler, buf, responseSender) -> {
            boolean enabled = buf.readBoolean();
            boolean authReady = buf.readBoolean();
            int cd = buf.readVarInt();
            int undoDepth = buf.readVarInt();
            byte phase = buf.readByte();
            int done = buf.readVarInt();
            int total = buf.readVarInt();
            String detail = buf.readString(160);
            boolean vision=buf.isReadable() && buf.readBoolean();
            client.execute(() -> {
                ClientAiBuildState.visionEnabled=vision;
                ClientAiBuildState.onStatusPacket(
                    enabled, authReady, cd, undoDepth, phase, done, total, detail);
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.EXPORT_LITEMATIC_CHUNK_S2C, (client, handler, buf, responseSender) -> {
            int transferId = buf.readInt();
            String safeName = buf.readString(128);
            boolean autoLoad = buf.readBoolean();
            int chunkIndex = buf.readVarInt();
            int totalChunks = buf.readVarInt();
            byte[] chunkBytes = buf.readByteArray(com.neurolink.logic.litematica.LitematicaTransferChunker.DEFAULT_CHUNK_SIZE);
            client.execute(() -> ClientLitematicaHandler.handleExportChunk(
                    client, transferId, safeName, autoLoad, chunkIndex, totalChunks, chunkBytes
            ));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.AI_BUILD_MATERIALIZE_S2C, (client, handler, buf, responseSender) -> {
            byte kind = buf.readByte();
            switch (kind) {
                case com.neurolink.logic.aibuild.AiBuildMaterializeMath.EVENT_START -> {
                    int ox = buf.readInt();
                    int oy = buf.readInt();
                    int oz = buf.readInt();
                    int w = buf.readVarInt();
                    int h = buf.readVarInt();
                    int d = buf.readVarInt();
                    client.execute(() -> com.neurolink.client.render.AiBuildMaterializeRenderer.onStart(ox, oy, oz, w, h, d));
                }
                case com.neurolink.logic.aibuild.AiBuildMaterializeMath.EVENT_BATCH -> {
                    int frontierY = buf.readVarInt();
                    int count = Math.max(0, Math.min(buf.readVarInt(), 512));
                    java.util.List<net.minecraft.util.math.BlockPos> positions = new java.util.ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        positions.add(buf.readBlockPos());
                    }
                    client.execute(() -> com.neurolink.client.render.AiBuildMaterializeRenderer.onBatch(positions, frontierY));
                }
                case com.neurolink.logic.aibuild.AiBuildMaterializeMath.EVENT_FINISH ->
                        client.execute(com.neurolink.client.render.AiBuildMaterializeRenderer::onFinish);
                case com.neurolink.logic.aibuild.AiBuildMaterializeMath.EVENT_CLEAR ->
                        client.execute(com.neurolink.client.render.AiBuildMaterializeRenderer::reset);
                default -> {
                }
            }
        });
    }

    private static void tryOpenAiBuildTerminal(MinecraftClient client) {
        if (client == null || client.player == null || client.player.isSpectator()
                || ClientProjectionState.isProjecting()
                || ClientVirtualSpaceTransition.isBusyTransitioning()) {
            return;
        }
        if (!ClientVirtualSpaceState.isInVirtualSpace(client)) {
            client.player.sendMessage(Text.translatable("message.neurolink.aibuild_only_virtual_space"), true);
            return;
        }
        client.setScreen(new AiBuildTerminalScreen());
    }
}
