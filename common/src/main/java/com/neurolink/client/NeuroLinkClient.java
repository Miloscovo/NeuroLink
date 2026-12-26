package com.neurolink.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.neurolink.client.hud.CrosshairArRenderer;
import com.neurolink.client.hud.NeuralHudOverlay;
import com.neurolink.client.screen.ClientInventoryRemoteTerminal;
import com.neurolink.client.screen.NeuroLinkConfigScreen;
import com.neurolink.client.screen.RemoteTerminalScreen;
import com.neurolink.component.ModComponents;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.KeybindLabelFormatter.ShortKeyStrings;
import com.neurolink.logic.NeuralActionPriority;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.ProjectionMobRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/**
 * Platform-neutral client state, keybinds (N/R/X), and tick/disconnect callbacks.
 */
public final class NeuroLinkClient {
    private static KeyMapping openGuiKey;
    private static KeyMapping activeAbilityKey;
    private static KeyMapping openRemoteTerminalKey;
    private static KeyMapping consciousnessStealthKey;
    private static KeyMapping dangerScanKey;
    private static boolean openConfigScreenNextTick = false;

    private NeuroLinkClient() {
    }

    public static void requestOpenConfigScreen() {
        openConfigScreenNextTick = true;
    }

    public static void registerKeyMappings(Consumer<KeyMapping> registrar) {
        openGuiKey = new KeyMapping(
                "key.neurolink.open_gui",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_N,
                "key.categories.neurolink"
        );
        activeAbilityKey = new KeyMapping(
                "key.neurolink.active_ability",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "key.categories.neurolink"
        );
        openRemoteTerminalKey = new KeyMapping(
                "key.neurolink.open_remote_terminal",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                "key.categories.neurolink"
        );
        consciousnessStealthKey = new KeyMapping(
                "key.neurolink.consciousness_stealth",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_X,
                "key.categories.neurolink"
        );
        dangerScanKey = new KeyMapping(
                "key.neurolink.danger_scan",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                "key.categories.neurolink"
        );
        registrar.accept(openGuiKey);
        registrar.accept(activeAbilityKey);
        registrar.accept(openRemoteTerminalKey);
        registrar.accept(consciousnessStealthKey);
        registrar.accept(dangerScanKey);
    }

    public static void initCommonClient() {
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
                Minecraft mc = Minecraft.getInstance();
                return mc != null && mc.options != null
                        ? formatKeyBinding(mc.options.keyShift, "Shift", getLocalizedShortStrings())
                        : "Shift";
            }

            @Override
            public String attackKey() {
                Minecraft mc = Minecraft.getInstance();
                ShortKeyStrings shorts = getLocalizedShortStrings();
                return mc != null && mc.options != null
                        ? formatKeyBinding(mc.options.keyAttack, shorts.lmb(), shorts)
                        : shorts.lmb();
            }

            @Override
            public String useKey() {
                Minecraft mc = Minecraft.getInstance();
                ShortKeyStrings shorts = getLocalizedShortStrings();
                return mc != null && mc.options != null
                        ? formatKeyBinding(mc.options.keyUse, shorts.rmb(), shorts)
                        : shorts.rmb();
            }

            @Override
            public String attackOrUseKey() {
                Minecraft mc = Minecraft.getInstance();
                ShortKeyStrings shorts = getLocalizedShortStrings();
                if (mc == null || mc.options == null) {
                    return shorts.lmbRmb();
                }
                KeyMapping atk = mc.options.keyAttack;
                KeyMapping use = mc.options.keyUse;
                return KeybindLabelFormatter.formatDualActionLabel(
                        atk != null ? atk.saveString() : null,
                        formatKeyBinding(atk, shorts.lmb(), shorts),
                        use != null ? use.saveString() : null,
                        formatKeyBinding(use, shorts.rmb(), shorts),
                        shorts
                );
            }

            @Override
            public String consciousnessStealthKey() {
                return formatKeyBinding(consciousnessStealthKey, "X", getLocalizedShortStrings());
            }
        });
        TelekineticToolEntity.setClientTrailColorResolver(ClientOperationHandler::getToolOutlineColor);
    }

    public static void onClientDisconnect() {
        NeuroLinkConfigManager.clearServerSync();
        ProjectionMobRegistry.clearDatapackProfiles();
        ClientProjectionState.reset();
        ClientStealthState.reset();
        ClientDangerScanState.reset();
        ClientProjectionTargetHandler.reset();
        ClientProjectileTrackingHandler.reset();
        ClientTelekinesisHandler.reset();
        ClientRemoteInteractHandler.reset();
        ClientOperationHandler.reset();
        NeuralHudOverlay.reset();
    }

    public static void onClientTickEnd(Minecraft client) {
        if (openConfigScreenNextTick) {
            openConfigScreenNextTick = false;
            client.setScreen(new NeuroLinkConfigScreen(client.screen));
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
        ClientStealthState.tick(client);
        ClientDangerScanState.tick(client);

        if (dangerScanKey != null) {
            while (dangerScanKey.consumeClick()) {
                if (ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()
                        || client.player.isSpectator() || !client.player.isAlive()) {
                    continue;
                }
                var equipped = ModComponents.getPlayerNeural(client.player).getEquippedInterface();
                if (!equipped.isEmpty() && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.DANGER_WARNING)) {
                    ClientNetworking.sendDangerScan();
                }
            }
        }

        if (consciousnessStealthKey != null) {
            while (consciousnessStealthKey.consumeClick()) {
                if (!ClientProjectionState.isProjecting() && !ClientStealthState.isPlayingBack() && !client.player.isSpectator()) {
                    ClientNetworking.sendToggleStealth();
                }
            }
        }
        if (openGuiKey != null) {
            while (openGuiKey.consumeClick()) {
                if (!ClientProjectionState.isProjecting() && !ClientStealthState.isStealthingOrPlayingBack() && !client.player.isSpectator()) {
                    ClientNetworking.sendOpenGui();
                }
            }
        }
        if (openRemoteTerminalKey != null) {
            while (openRemoteTerminalKey.consumeClick()) {
                if (client.screen instanceof RemoteTerminalScreen) {
                    client.setScreen(null);
                    continue;
                }
                if (ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()
                        || client.player.isSpectator() || !client.player.isAlive()) {
                    continue;
                }
                if (ClientInventoryRemoteTerminal.isTerminalAvailable()) {
                    client.setScreen(new RemoteTerminalScreen());
                } else {
                    client.player.displayClientMessage(Component.translatable("message.neurolink.connector_need_chip"), true);
                }
            }
        }
        if (activeAbilityKey != null) {
            while (activeAbilityKey.consumeClick()) {
                if (ClientStealthState.isStealthingOrPlayingBack()) {
                    continue;
                }
                if (ClientProjectionState.isProjecting()) {
                    ClientNetworking.sendToggleProjection(-1);
                    continue;
                }

                var playerComp = ModComponents.getPlayerNeural(client.player);
                var equipped = playerComp.getEquippedInterface();
                boolean sneaking = isSneakModifierPressed(client);
                boolean hasOpChip = !equipped.isEmpty()
                        && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK);
                Mob aimedMob = ClientProjectionTargetHandler.getAimedControllableMob();
                ItemEntity aimedItem = ClientTelekinesisHandler.getAimedItemEntity();
                boolean hasRetarget = ClientOperationHandler.hasValidRetargetTarget(client);
                boolean hasTrackingSwitch = ClientProjectileTrackingHandler.canSwitchTargetOnKeyPress();
                boolean hasInteract = ClientRemoteInteractHandler.hasValidTarget();
                boolean hasVitalScan = CrosshairArRenderer.canTriggerVitalScan(client, equipped);
                boolean hasDangerWarningChip = !equipped.isEmpty()
                        && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.DANGER_WARNING);

                var action = NeuralActionPriority.resolveKeyAction(
                        sneaking,
                        hasOpChip,
                        hasTrackingSwitch,
                        hasRetarget,
                        aimedMob != null,
                        aimedItem != null,
                        hasInteract,
                        hasVitalScan,
                        hasDangerWarningChip
                );
                switch (action) {
                    case DEPLOY_OR_RECALL_TOOL -> {
                        ClientNetworking.sendTelekineticToolToggle();
                        if (CrosshairArRenderer.hasActiveActionCard() || playerComp.hasActiveTool()) {
                            CrosshairArRenderer.triggerActionPulse();
                        }
                    }
                    case SWITCH_TRACKING_TARGET -> ClientProjectileTrackingHandler.cycleLockedTarget(client);
                    case PROJECT_MOB -> ClientNetworking.sendToggleProjection(aimedMob != null ? aimedMob.getId() : -1);
                    case RETARGET_TOOL -> {
                        ClientNetworking.sendTelekineticToolRetarget();
                        CrosshairArRenderer.triggerActionPulse();
                    }
                    case PULL_ENTITY -> {
                        if (aimedItem != null) {
                            ClientNetworking.sendTelekineticPull(aimedItem.getId());
                            CrosshairArRenderer.triggerActionPulse();
                        }
                    }
                    case REMOTE_INTERACT -> {
                        ClientNetworking.sendRemoteInteract();
                        if (CrosshairArRenderer.hasActiveActionCard()) {
                            CrosshairArRenderer.triggerActionPulse();
                        }
                    }
                    case VITAL_SCAN -> CrosshairArRenderer.triggerVitalScan(client);
                    case DANGER_PULSE_SCAN -> ClientNetworking.sendDangerScan();
                    case NONE -> {
                    }
                }
            }
        }
        ClientProjectionState.onClientTick(client);
    }

    public static KeyMapping getOpenGuiKey() {
        return openGuiKey;
    }

    public static KeyMapping getActiveAbilityKey() {
        return activeAbilityKey;
    }

    public static KeyMapping getOpenRemoteTerminalKey() {
        return openRemoteTerminalKey;
    }

    public static KeyMapping getConsciousnessStealthKey() {
        return consciousnessStealthKey;
    }

    public static KeyMapping getDangerScanKey() {
        return dangerScanKey;
    }

    public static String getKeyLabel(KeyMapping key, String fallback) {
        return formatKeyBinding(key, fallback, getLocalizedShortStrings());
    }

    private static String formatKeyBinding(KeyMapping key, String fallback, ShortKeyStrings shortStrings) {
        if (key == null) {
            return fallback;
        }
        return KeybindLabelFormatter.formatKeyLabel(
                key.saveString(),
                key.getTranslatedKeyMessage().getString(),
                key.isUnbound(),
                fallback,
                shortStrings
        );
    }

    private static ShortKeyStrings getLocalizedShortStrings() {
        return new ShortKeyStrings(
                Component.translatable("key.neurolink.short.lmb").getString(),
                Component.translatable("key.neurolink.short.rmb").getString(),
                Component.translatable("key.neurolink.short.mmb").getString(),
                Component.translatable("key.neurolink.short.lmb_rmb").getString()
        );
    }

    public static boolean isSneakModifierPressed(Minecraft client) {
        if (client == null || client.player == null) {
            return false;
        }
        return client.options.keyShift.isDown() || client.player.isShiftKeyDown();
    }
}
