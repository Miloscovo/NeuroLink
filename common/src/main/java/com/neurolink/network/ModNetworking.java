package com.neurolink.network;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.logic.ConsciousnessStealthManager;
import com.neurolink.logic.ConsciousnessStealthRules.HazardKind;
import com.neurolink.logic.ConsciousnessStealthRules.HazardMarker;
import com.neurolink.logic.DangerScanManager;
import com.neurolink.logic.DangerScanManager.ScannedTarget;
import com.neurolink.logic.DangerScanRules;
import com.neurolink.logic.DatapackProjectionProfile;
import com.neurolink.logic.DatapackProjectionProfile.CustomProfileEntry;
import com.neurolink.logic.MobControlExecutor;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectileTrackingManager;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.TelekinesisPullManager;
import com.neurolink.logic.TelekineticOperationManager;
import com.neurolink.logic.VitalScanManager;
import com.neurolink.logic.VitalScanMath;
import com.neurolink.logic.VitalScanMath.EffectEntry;
import com.neurolink.logic.VitalScanMath.ScanPayload;
import com.neurolink.platform.Services;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Defines all 15 C2S and 12 S2C networking channels, payload codecs, and server dispatch handlers.
 */
public final class ModNetworking {
    @FunctionalInterface
    public interface ServerPacketHandler {
        void handle(MinecraftServer server, ServerPlayer player, FriendlyByteBuf buf);
    }

    public static final ResourceLocation OPEN_GUI_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "open_gui");
    public static final ResourceLocation TOGGLE_PROJECTION_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "toggle_projection");
    public static final ResourceLocation REMOTE_INTERACT_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "remote_interact");
    public static final ResourceLocation OPEN_BOUND_INTERACT_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "open_bound_interact");
    public static final ResourceLocation UNBIND_REMOTE_INTERACT_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "unbind_remote_interact");
    public static final ResourceLocation BIND_REMOTE_INTERACT_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "bind_remote_interact");
    public static final ResourceLocation RENAME_REMOTE_INTERACT_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "rename_remote_interact");
    public static final ResourceLocation TELEKINETIC_PULL_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "telekinetic_pull");
    public static final ResourceLocation TELEKINETIC_TOOL_TOGGLE_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "telekinetic_tool_toggle");
    public static final ResourceLocation TELEKINETIC_TOOL_RETARGET_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "telekinetic_tool_retarget");
    public static final ResourceLocation SET_TRACKING_TARGET_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "set_tracking_target");
    public static final ResourceLocation CONTROL_INPUT_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "control_input");
    public static final ResourceLocation VITAL_SCAN_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "vital_scan");
    public static final ResourceLocation TOGGLE_STEALTH_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "toggle_stealth");
    public static final ResourceLocation DANGER_SCAN_C2S = new ResourceLocation(NeuroLinkMod.MOD_ID, "danger_scan");

    public static final ResourceLocation PROJECTION_STATE_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "projection_state");
    public static final ResourceLocation PROJECTION_TELEMETRY_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "projection_telemetry");
    public static final ResourceLocation OPERATION_TELEMETRY_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "operation_telemetry");
    public static final ResourceLocation BODY_ATTACK_ALERT_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "body_attack_alert");
    public static final ResourceLocation SERVER_RULES_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "server_rules");
    public static final ResourceLocation CONFIG_SYNC_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "config_sync");
    public static final ResourceLocation PROJECTION_PROFILES_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "projection_profiles_sync");
    public static final ResourceLocation OPEN_BIND_NAMING_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "open_bind_naming");
    public static final ResourceLocation VITAL_SCAN_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "vital_scan_result");
    public static final ResourceLocation STEALTH_STATE_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "stealth_state");
    public static final ResourceLocation STEALTH_HAZARD_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "stealth_hazard");
    public static final ResourceLocation DANGER_SCAN_PULSE_S2C = new ResourceLocation(NeuroLinkMod.MOD_ID, "danger_scan_pulse");

    private ModNetworking() {
    }

    public static Map<ResourceLocation, ServerPacketHandler> buildServerHandlers() {
        Map<ResourceLocation, ServerPacketHandler> map = new LinkedHashMap<>();

        map.put(OPEN_GUI_C2S, (server, player, buf) ->
                server.execute(() -> {
                    if (!player.isAlive() || player.hasDisconnected() || player.isSpectator()) {
                        return;
                    }
                    if (ModComponents.getPlayerNeural(player).isConsciousnessDetached()) {
                        return;
                    }
                    player.openMenu(new SimpleMenuProvider(
                            (syncId, inv, p) -> new NeuralInterfaceScreenHandler(syncId, inv, p),
                            Component.translatable("gui.neurolink.title")
                    ));
                })
        );

        map.put(TOGGLE_PROJECTION_C2S, (server, player, buf) -> {
            int targetEntityId = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> {
                PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
                if (comp.isProjecting()) {
                    if (targetEntityId < 0) {
                        NeuralProjectionManager.disconnectProjection(player, false);
                    }
                } else {
                    NeuralProjectionManager.startRemoteProjection(player, targetEntityId);
                }
            });
        });

        map.put(REMOTE_INTERACT_C2S, (server, player, buf) ->
                server.execute(() -> RemoteInteractManager.tryInteract(player))
        );

        map.put(OPEN_BOUND_INTERACT_C2S, (server, player, buf) -> {
            int bindingIndex = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> RemoteInteractManager.openBoundTarget(player, bindingIndex));
        });

        map.put(UNBIND_REMOTE_INTERACT_C2S, (server, player, buf) -> {
            int bindingIndex = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> RemoteInteractManager.unbindTarget(player, bindingIndex));
        });

        map.put(BIND_REMOTE_INTERACT_C2S, (server, player, buf) -> {
            BlockPos pos = buf.readBlockPos();
            String customName = buf.readUtf(64);
            server.execute(() -> RemoteInteractManager.confirmBindTarget(player, pos, customName));
        });

        map.put(RENAME_REMOTE_INTERACT_C2S, (server, player, buf) -> {
            int bindingIndex = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            String customName = buf.readUtf(64);
            server.execute(() -> RemoteInteractManager.renameTarget(player, bindingIndex, customName));
        });

        map.put(TELEKINETIC_PULL_C2S, (server, player, buf) -> {
            int entityId = buf.readInt();
            server.execute(() -> TelekinesisPullManager.tryStartPull(player, entityId));
        });

        map.put(TELEKINETIC_TOOL_TOGGLE_C2S, (server, player, buf) ->
                server.execute(() -> TelekineticOperationManager.toggleTool(player))
        );

        map.put(TELEKINETIC_TOOL_RETARGET_C2S, (server, player, buf) ->
                server.execute(() -> TelekineticOperationManager.retargetTool(player))
        );

        map.put(SET_TRACKING_TARGET_C2S, (server, player, buf) -> {
            int entityId = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> ProjectileTrackingManager.setPlayerSelectedTarget(player, entityId));
        });

        map.put(CONTROL_INPUT_C2S, (server, player, buf) -> {
            float forward = buf.readFloat();
            float strafe = buf.readFloat();
            boolean jump = buf.readBoolean();
            boolean sneak = buf.readBoolean();
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            boolean abilityHeld = buf.readBoolean();
            boolean attackPressed = buf.readBoolean();
            server.execute(() -> MobControlExecutor.acceptClientInput(
                    player, new MobControlExecutor.ControlInput(forward, strafe, jump, sneak, yaw, pitch, abilityHeld, attackPressed)
            ));
        });

        map.put(VITAL_SCAN_C2S, (server, player, buf) -> {
            int targetEntityId = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> VitalScanManager.handleScanRequest(player, targetEntityId));
        });

        map.put(TOGGLE_STEALTH_C2S, (server, player, buf) ->
                server.execute(() -> ConsciousnessStealthManager.toggleStealth(player))
        );

        map.put(DANGER_SCAN_C2S, (server, player, buf) ->
                server.execute(() -> DangerScanManager.tryTriggerScan(player))
        );

        return Map.copyOf(map);
    }

    public static void registerServerHandlers(BiConsumer<ResourceLocation, ServerPacketHandler> registrar) {
        buildServerHandlers().forEach(registrar);
    }

    public static void sendProjectionState(
            ServerPlayer player,
            boolean projecting,
            int possessedEntityId,
            Vec3 bodyPos,
            boolean forcedBacklash
    ) {
        Services.NETWORK.sendToPlayer(player, PROJECTION_STATE_S2C, buf -> {
            buf.writeBoolean(projecting);
            buf.writeInt(possessedEntityId);
            buf.writeDouble(bodyPos.x);
            buf.writeDouble(bodyPos.y);
            buf.writeDouble(bodyPos.z);
            buf.writeBoolean(forcedBacklash);
        });
    }

    public static void sendProjectionTelemetry(
            ServerPlayer player,
            float overload,
            int creeperChargeTicks,
            int golemCooldownTicks,
            float signalRatio
    ) {
        Services.NETWORK.sendToPlayer(player, PROJECTION_TELEMETRY_S2C, buf -> {
            buf.writeFloat(overload);
            buf.writeInt(creeperChargeTicks);
            buf.writeInt(golemCooldownTicks);
            buf.writeFloat(signalRatio);
        });
    }

    public static void sendBodyAttackAlert(ServerPlayer player, int alertTicks) {
        Services.NETWORK.sendToPlayer(player, BODY_ATTACK_ALERT_S2C, buf -> buf.writeInt(alertTicks));
    }

    public static void sendOperationTelemetry(ServerPlayer player, float overload) {
        Services.NETWORK.sendToPlayer(player, OPERATION_TELEMETRY_S2C, buf -> buf.writeFloat(overload));
    }

    public static void sendServerRules(ServerPlayer player, boolean pvpEnabled) {
        Services.NETWORK.sendToPlayer(player, SERVER_RULES_S2C, buf -> buf.writeBoolean(pvpEnabled));
    }

    public static void sendConfigSync(ServerPlayer player, NeuroLinkConfig.ServerSyncSnapshot snapshot) {
        if (player == null || snapshot == null) {
            return;
        }
        Services.NETWORK.sendToPlayer(player, CONFIG_SYNC_S2C, snapshot::writeToBuf);
    }

    public static void broadcastConfigSync(MinecraftServer server, NeuroLinkConfig.ServerSyncSnapshot snapshot) {
        if (server == null || snapshot == null) {
            return;
        }
        Services.NETWORK.sendToAll(server, CONFIG_SYNC_S2C, snapshot::writeToBuf);
    }

    public static NeuroLinkConfig.ServerSyncSnapshot readConfigSync(FriendlyByteBuf buf) {
        return NeuroLinkConfig.ServerSyncSnapshot.readFromBuf(buf);
    }

    public static void sendProjectionProfilesSync(ServerPlayer player, Collection<CustomProfileEntry> entries) {
        if (player == null) {
            return;
        }
        Services.NETWORK.sendToPlayer(player, PROJECTION_PROFILES_S2C, buf ->
                DatapackProjectionProfile.writeProfilesToBuf(buf, entries)
        );
    }

    public static void broadcastProjectionProfilesSync(MinecraftServer server, Collection<CustomProfileEntry> entries) {
        if (server == null) {
            return;
        }
        Services.NETWORK.sendToAll(server, PROJECTION_PROFILES_S2C, buf ->
                DatapackProjectionProfile.writeProfilesToBuf(buf, entries)
        );
    }

    public static Map<String, CustomProfileEntry> readProjectionProfilesSync(FriendlyByteBuf buf) {
        return DatapackProjectionProfile.readProfilesFromBuf(buf);
    }

    public static void sendOpenBindNaming(ServerPlayer player, BlockPos pos, Component defaultName) {
        if (player == null || pos == null) {
            return;
        }
        Services.NETWORK.sendToPlayer(player, OPEN_BIND_NAMING_S2C, buf -> {
            buf.writeBlockPos(pos);
            buf.writeComponent(defaultName != null ? defaultName : Component.empty());
        });
    }

    public static void sendVitalScanResult(ServerPlayer player, ScanPayload payload) {
        Services.NETWORK.sendToPlayer(player, VITAL_SCAN_S2C, buf -> writeVitalScanPayload(buf, payload));
    }

    public static void sendStealthState(
            ServerPlayer player,
            boolean stealthing,
            Vec3 originPos,
            float originYaw,
            float originPitch,
            boolean forcedBacklash,
            double maxRange
    ) {
        if (player == null || originPos == null) {
            return;
        }
        Services.NETWORK.sendToPlayer(player, STEALTH_STATE_S2C, buf -> {
            buf.writeBoolean(stealthing);
            buf.writeDouble(originPos.x);
            buf.writeDouble(originPos.y);
            buf.writeDouble(originPos.z);
            buf.writeFloat(originYaw);
            buf.writeFloat(originPitch);
            buf.writeBoolean(forcedBacklash);
            buf.writeDouble(maxRange);
        });
    }

    public static void sendStealthHazards(
            ServerPlayer player,
            List<HazardMarker> hazards,
            List<Integer> spottedHostileIds
    ) {
        if (player == null) {
            return;
        }
        Services.NETWORK.sendToPlayer(player, STEALTH_HAZARD_S2C, buf -> {
            int hazardCount = hazards != null ? Math.min(hazards.size(), 32) : 0;
            buf.writeVarInt(hazardCount);
            for (int i = 0; i < hazardCount; i++) {
                HazardMarker h = hazards.get(i);
                buf.writeDouble(h.x());
                buf.writeDouble(h.y());
                buf.writeDouble(h.z());
                buf.writeByte(h.kind().ordinal());
            }
            int mobCount = spottedHostileIds != null ? Math.min(spottedHostileIds.size(), 48) : 0;
            buf.writeVarInt(mobCount);
            for (int i = 0; i < mobCount; i++) {
                buf.writeVarInt(spottedHostileIds.get(i));
            }
        });
    }

    public static List<HazardMarker> readStealthHazards(FriendlyByteBuf buf) {
        int count = Math.max(0, Math.min(buf.readVarInt(), 32));
        HazardKind[] values = HazardKind.values();
        List<HazardMarker> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            int ordinal = buf.readByte();
            if (ordinal >= 0 && ordinal < values.length) {
                result.add(new HazardMarker(x, y, z, values[ordinal]));
            }
        }
        return result;
    }

    public static void sendDangerScanPulse(
            ServerPlayer player,
            double originX,
            double originY,
            double originZ,
            float maxRadius,
            int waveDurationMs,
            int outlineDurationMs,
            int cooldownTicks,
            List<ScannedTarget> targets
    ) {
        if (player == null) {
            return;
        }
        List<ScannedTarget> safeTargets = targets != null ? targets : List.of();
        int count = Math.min(safeTargets.size(), DangerScanRules.MAX_TARGETS);
        Services.NETWORK.sendToPlayer(player, DANGER_SCAN_PULSE_S2C, buf -> {
            buf.writeDouble(originX);
            buf.writeDouble(originY);
            buf.writeDouble(originZ);
            buf.writeFloat(maxRadius);
            buf.writeInt(waveDurationMs);
            buf.writeInt(outlineDurationMs);
            buf.writeInt(cooldownTicks);
            buf.writeInt(count);
            for (int i = 0; i < count; i++) {
                ScannedTarget t = safeTargets.get(i);
                buf.writeInt(t.entityId());
                buf.writeFloat(t.distance());
            }
        });
    }

    public static void writeVitalScanPayload(FriendlyByteBuf buf, ScanPayload payload) {
        buf.writeInt(payload.entityId());
        buf.writeBoolean(payload.hasAttackDamage());
        if (payload.hasAttackDamage()) {
            buf.writeFloat(payload.attackDamage());
        }
        buf.writeByte(payload.tameState());
        if (payload.tameState() == VitalScanMath.TAME_TAMED) {
            String owner = payload.ownerName() != null ? payload.ownerName() : "";
            buf.writeUtf(owner, 64);
        }
        buf.writeBoolean(payload.hasVillagerData());
        if (payload.hasVillagerData()) {
            buf.writeResourceLocation(payload.professionId());
            buf.writeVarInt(payload.villagerLevel());
        }
        buf.writeBoolean(payload.hasMountStats());
        if (payload.hasMountStats()) {
            buf.writeFloat(payload.mountSpeedBlocksPerSec());
            buf.writeFloat(payload.mountJumpBlocks());
        }
        List<EffectEntry> effects = payload.effects() != null ? payload.effects() : List.of();
        int count = Math.min(effects.size(), VitalScanMath.MAX_TRANSMITTED_EFFECTS);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            EffectEntry eff = effects.get(i);
            buf.writeResourceLocation(eff.effectId());
            buf.writeVarInt(eff.amplifier());
            buf.writeVarInt(eff.durationTicks());
            buf.writeBoolean(eff.infinite());
            buf.writeByte(eff.category());
        }
    }

    public static ScanPayload readVitalScanPayload(FriendlyByteBuf buf) {
        int entityId = buf.readInt();
        boolean hasAtk = buf.readBoolean();
        float atk = hasAtk ? buf.readFloat() : 0.0f;
        byte tameState = buf.readByte();
        String ownerName = tameState == VitalScanMath.TAME_TAMED ? buf.readUtf(64) : "";
        boolean hasVillager = buf.readBoolean();
        ResourceLocation profId = hasVillager ? buf.readResourceLocation() : new ResourceLocation("minecraft", "none");
        int villagerLevel = hasVillager ? buf.readVarInt() : 0;
        boolean hasMount = buf.readBoolean();
        float mountSpeed = hasMount ? buf.readFloat() : 0.0f;
        float mountJump = hasMount ? buf.readFloat() : 0.0f;
        int rawCount = Math.max(0, Math.min(buf.readVarInt(), VitalScanMath.MAX_TRANSMITTED_EFFECTS));
        List<EffectEntry> effects = new ArrayList<>(rawCount);
        for (int i = 0; i < rawCount; i++) {
            ResourceLocation effId = buf.readResourceLocation();
            int amplifier = buf.readVarInt();
            int duration = buf.readVarInt();
            boolean infinite = buf.readBoolean();
            byte category = buf.readByte();
            effects.add(new EffectEntry(effId, amplifier, duration, infinite, category));
        }
        return new ScanPayload(
                entityId, hasAtk, atk,
                tameState, ownerName,
                hasVillager, profId, villagerLevel,
                hasMount, mountSpeed, mountJump,
                effects
        );
    }
}
