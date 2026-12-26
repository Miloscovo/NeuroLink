package com.neurolink.client;

import com.neurolink.client.hud.CrosshairArRenderer;
import com.neurolink.client.screen.RemoteTargetNameScreen;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.logic.DangerScanManager.ScannedTarget;
import com.neurolink.logic.DangerScanRules;
import com.neurolink.logic.ProjectionMobRegistry;
import com.neurolink.network.ModNetworking;
import com.neurolink.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Centralizes all 12 S2C client receivers and all outgoing C2S client sends via {@link Services#NETWORK}.
 */
public final class ClientNetworking {
    @FunctionalInterface
    public interface ClientPacketHandler {
        void handle(Minecraft client, FriendlyByteBuf buf);
    }

    private ClientNetworking() {
    }

    public static Map<ResourceLocation, ClientPacketHandler> buildClientHandlers() {
        Map<ResourceLocation, ClientPacketHandler> map = new LinkedHashMap<>();

        map.put(ModNetworking.PROJECTION_STATE_S2C, (client, buf) -> {
            boolean projecting = buf.readBoolean();
            int entityId = buf.readInt();
            Vec3 bodyPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            boolean forcedBacklash = buf.readableBytes() >= 1 && buf.readBoolean();
            client.execute(() -> ClientProjectionState.onProjectionStatePacket(projecting, entityId, bodyPos, forcedBacklash));
        });

        map.put(ModNetworking.PROJECTION_TELEMETRY_S2C, (client, buf) -> {
            float overload = buf.readFloat();
            int creeperCharge = buf.readInt();
            int golemCooldown = buf.readInt();
            float signalRatio = buf.readFloat();
            client.execute(() -> ClientProjectionState.onTelemetryPacket(overload, creeperCharge, golemCooldown, signalRatio));
        });

        map.put(ModNetworking.BODY_ATTACK_ALERT_S2C, (client, buf) -> {
            int alertTicks = buf.readInt();
            client.execute(() -> ClientProjectionState.onBodyAttackAlertPacket(alertTicks));
        });

        map.put(ModNetworking.OPERATION_TELEMETRY_S2C, (client, buf) -> {
            float overload = buf.readFloat();
            client.execute(() -> ClientOperationHandler.onTelemetryPacket(overload));
        });

        map.put(ModNetworking.SERVER_RULES_S2C, (client, buf) -> {
            boolean pvpEnabled = buf.readBoolean();
            client.execute(() -> ClientProjectileTrackingHandler.setServerPvpEnabled(pvpEnabled));
        });

        map.put(ModNetworking.CONFIG_SYNC_S2C, (client, buf) -> {
            var snapshot = ModNetworking.readConfigSync(buf);
            client.execute(() -> NeuroLinkConfigManager.applyServerSync(snapshot));
        });

        map.put(ModNetworking.PROJECTION_PROFILES_S2C, (client, buf) -> {
            var profiles = ModNetworking.readProjectionProfilesSync(buf);
            client.execute(() -> ProjectionMobRegistry.setDatapackProfiles(profiles));
        });

        map.put(ModNetworking.OPEN_BIND_NAMING_S2C, (client, buf) -> {
            var pos = buf.readBlockPos();
            var defaultName = buf.readComponent();
            client.execute(() -> client.setScreen(RemoteTargetNameScreen.forBind(pos, defaultName)));
        });

        map.put(ModNetworking.VITAL_SCAN_S2C, (client, buf) -> {
            var payload = ModNetworking.readVitalScanPayload(buf);
            client.execute(() -> CrosshairArRenderer.onVitalScanResult(payload));
        });

        map.put(ModNetworking.STEALTH_STATE_S2C, (client, buf) -> {
            boolean stealthing = buf.readBoolean();
            Vec3 origin = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            boolean forcedBacklash = buf.readBoolean();
            double maxRange = buf.readDouble();
            client.execute(() -> ClientStealthState.onStealthStatePacket(
                    stealthing, origin, yaw, pitch, forcedBacklash, maxRange
            ));
        });

        map.put(ModNetworking.STEALTH_HAZARD_S2C, (client, buf) -> {
            var hazards = ModNetworking.readStealthHazards(buf);
            int mobCount = Math.max(0, Math.min(buf.readVarInt(), 48));
            List<Integer> mobIds = new ArrayList<>(mobCount);
            for (int i = 0; i < mobCount; i++) {
                mobIds.add(buf.readVarInt());
            }
            client.execute(() -> ClientStealthState.onHazardPacket(hazards, mobIds));
        });

        map.put(ModNetworking.DANGER_SCAN_PULSE_S2C, (client, buf) -> {
            double originX = buf.readDouble();
            double originY = buf.readDouble();
            double originZ = buf.readDouble();
            float maxRadius = buf.readFloat();
            int waveDurationMs = buf.readInt();
            int outlineDurationMs = buf.readInt();
            int cooldownTicks = buf.readInt();
            int rawCount = Math.max(0, Math.min(buf.readInt(), DangerScanRules.MAX_TARGETS));
            List<ScannedTarget> targets = new ArrayList<>(rawCount);
            for (int i = 0; i < rawCount; i++) {
                int entityId = buf.readInt();
                float distance = buf.readFloat();
                targets.add(new ScannedTarget(entityId, distance));
            }
            client.execute(() -> ClientDangerScanState.onPulsePacket(
                    originX, originY, originZ,
                    maxRadius, waveDurationMs, outlineDurationMs, cooldownTicks,
                    targets
            ));
        });

        return Map.copyOf(map);
    }

    public static void registerClientHandlers(BiConsumer<ResourceLocation, ClientPacketHandler> registrar) {
        buildClientHandlers().forEach(registrar);
    }

    public static void sendEmpty(ResourceLocation channel) {
        Services.NETWORK.sendToServer(channel, buf -> {
        });
    }

    public static void sendInt(ResourceLocation channel, int value) {
        Services.NETWORK.sendToServer(channel, buf -> buf.writeInt(value));
    }

    public static void sendToggleStealth() {
        sendEmpty(ModNetworking.TOGGLE_STEALTH_C2S);
    }

    public static void sendDangerScan() {
        sendEmpty(ModNetworking.DANGER_SCAN_C2S);
    }

    public static void sendOpenGui() {
        sendEmpty(ModNetworking.OPEN_GUI_C2S);
    }

    public static void sendToggleProjection(int targetEntityId) {
        sendInt(ModNetworking.TOGGLE_PROJECTION_C2S, targetEntityId);
    }

    public static void sendTelekineticToolToggle() {
        sendEmpty(ModNetworking.TELEKINETIC_TOOL_TOGGLE_C2S);
    }

    public static void sendTelekineticToolRetarget() {
        sendEmpty(ModNetworking.TELEKINETIC_TOOL_RETARGET_C2S);
    }

    public static void sendTelekineticPull(int itemEntityId) {
        sendInt(ModNetworking.TELEKINETIC_PULL_C2S, itemEntityId);
    }

    public static void sendRemoteInteract() {
        sendEmpty(ModNetworking.REMOTE_INTERACT_C2S);
    }

    public static void sendSetTrackingTarget(int entityId) {
        sendInt(ModNetworking.SET_TRACKING_TARGET_C2S, entityId);
    }

    public static void sendVitalScan(int entityId) {
        sendInt(ModNetworking.VITAL_SCAN_C2S, entityId);
    }

    public static void sendControlInput(
            float forward,
            float strafe,
            boolean jump,
            boolean sneak,
            float yaw,
            float pitch,
            boolean abilityHeld,
            boolean attackPressed
    ) {
        Services.NETWORK.sendToServer(ModNetworking.CONTROL_INPUT_C2S, buf -> {
            buf.writeFloat(forward);
            buf.writeFloat(strafe);
            buf.writeBoolean(jump);
            buf.writeBoolean(sneak);
            buf.writeFloat(yaw);
            buf.writeFloat(pitch);
            buf.writeBoolean(abilityHeld);
            buf.writeBoolean(attackPressed);
        });
    }

    public static void sendBindRemoteInteract(BlockPos pos, String name) {
        Services.NETWORK.sendToServer(ModNetworking.BIND_REMOTE_INTERACT_C2S, buf -> {
            buf.writeBlockPos(pos);
            buf.writeUtf(name, 64);
        });
    }

    public static void sendRenameRemoteInteract(int bindingIndex, String name) {
        Services.NETWORK.sendToServer(ModNetworking.RENAME_REMOTE_INTERACT_C2S, buf -> {
            buf.writeInt(bindingIndex);
            buf.writeUtf(name, 64);
        });
    }
}
