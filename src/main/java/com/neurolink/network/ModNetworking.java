package com.neurolink.network;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.logic.MobControlExecutor;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectileTrackingManager;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.SpatialImprintAnimationMath;
import com.neurolink.logic.SpatialImprintManager;
import com.neurolink.logic.TelekinesisPullManager;
import com.neurolink.logic.TelekineticOperationManager;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.logic.VitalScanManager;
import com.neurolink.logic.VitalScanMath;
import com.neurolink.logic.VitalScanMath.EffectEntry;
import com.neurolink.logic.VitalScanMath.ScanPayload;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Defines C2S and S2C networking channels and registers server packet receivers.
 */
public final class ModNetworking {
    public static final Identifier OPEN_GUI_C2S = new Identifier(NeuroLinkMod.MOD_ID, "open_gui");
    public static final Identifier TOGGLE_PROJECTION_C2S = new Identifier(NeuroLinkMod.MOD_ID, "toggle_projection");
    public static final Identifier REMOTE_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "remote_interact");
    public static final Identifier OPEN_BOUND_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "open_bound_interact");
    public static final Identifier UNBIND_REMOTE_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "unbind_remote_interact");
    public static final Identifier BIND_REMOTE_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "bind_remote_interact");
    public static final Identifier RENAME_REMOTE_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "rename_remote_interact");
    public static final Identifier TELEKINETIC_PULL_C2S = new Identifier(NeuroLinkMod.MOD_ID, "telekinetic_pull");
    public static final Identifier TELEKINETIC_TOOL_TOGGLE_C2S = new Identifier(NeuroLinkMod.MOD_ID, "telekinetic_tool_toggle");
    public static final Identifier TELEKINETIC_TOOL_RETARGET_C2S = new Identifier(NeuroLinkMod.MOD_ID, "telekinetic_tool_retarget");
    public static final Identifier SET_TRACKING_TARGET_C2S = new Identifier(NeuroLinkMod.MOD_ID, "set_tracking_target");
    public static final Identifier CONTROL_INPUT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "control_input");
    public static final Identifier VITAL_SCAN_C2S = new Identifier(NeuroLinkMod.MOD_ID, "vital_scan");
    public static final Identifier NEURAL_DIVE_C2S = new Identifier(NeuroLinkMod.MOD_ID, "neural_dive");
    public static final Identifier IMPRINT_REGION_C2S = new Identifier(NeuroLinkMod.MOD_ID, "imprint_region");
    public static final Identifier VIRTUAL_SPACE_BUILD_ACTION_C2S = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_build_action");

    public static final Identifier PROJECTION_STATE_S2C = new Identifier(NeuroLinkMod.MOD_ID, "projection_state");
    public static final Identifier PROJECTION_TELEMETRY_S2C = new Identifier(NeuroLinkMod.MOD_ID, "projection_telemetry");
    public static final Identifier OPERATION_TELEMETRY_S2C = new Identifier(NeuroLinkMod.MOD_ID, "operation_telemetry");
    public static final Identifier BODY_ATTACK_ALERT_S2C = new Identifier(NeuroLinkMod.MOD_ID, "body_attack_alert");
    public static final Identifier SERVER_RULES_S2C = new Identifier(NeuroLinkMod.MOD_ID, "server_rules");
    public static final Identifier CONFIG_SYNC_S2C = new Identifier(NeuroLinkMod.MOD_ID, "config_sync");
    public static final Identifier OPEN_BIND_NAMING_S2C = new Identifier(NeuroLinkMod.MOD_ID, "open_bind_naming");
    public static final Identifier VITAL_SCAN_S2C = new Identifier(NeuroLinkMod.MOD_ID, "vital_scan_result");
    public static final Identifier VIRTUAL_SPACE_STATE_S2C = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_state");
    public static final Identifier VIRTUAL_SPACE_TRANSITION_S2C = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_transition");
    public static final Identifier SPATIAL_IMPRINT_VFX_S2C = new Identifier(NeuroLinkMod.MOD_ID, "spatial_imprint_vfx");

    private ModNetworking() {
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(OPEN_GUI_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> {
                    if (!player.isAlive() || player.isDisconnected() || player.isSpectator()) {
                        return;
                    }
                    if (ModComponents.PLAYER_NEURAL.get(player).isProjecting()) {
                        return;
                    }
                    player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                            (syncId, inv, p) -> new NeuralInterfaceScreenHandler(syncId, inv, p),
                            Text.translatable("gui.neurolink.title")
                    ));
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(TOGGLE_PROJECTION_C2S, (server, player, handler, buf, responseSender) -> {
            int targetEntityId = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> {
                PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
                if (comp.isProjecting()) {
                    NeuralProjectionManager.disconnectProjection(player, false);
                } else {
                    NeuralProjectionManager.startRemoteProjection(player, targetEntityId);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(REMOTE_INTERACT_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> RemoteInteractManager.tryInteract(player))
        );

        ServerPlayNetworking.registerGlobalReceiver(OPEN_BOUND_INTERACT_C2S, (server, player, handler, buf, responseSender) -> {
            int bindingIndex = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> RemoteInteractManager.openBoundTarget(player, bindingIndex));
        });

        ServerPlayNetworking.registerGlobalReceiver(UNBIND_REMOTE_INTERACT_C2S, (server, player, handler, buf, responseSender) -> {
            int bindingIndex = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> RemoteInteractManager.unbindTarget(player, bindingIndex));
        });

        ServerPlayNetworking.registerGlobalReceiver(BIND_REMOTE_INTERACT_C2S, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            String customName = buf.readString(64);
            server.execute(() -> RemoteInteractManager.confirmBindTarget(player, pos, customName));
        });

        ServerPlayNetworking.registerGlobalReceiver(RENAME_REMOTE_INTERACT_C2S, (server, player, handler, buf, responseSender) -> {
            int bindingIndex = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            String customName = buf.readString(64);
            server.execute(() -> RemoteInteractManager.renameTarget(player, bindingIndex, customName));
        });

        ServerPlayNetworking.registerGlobalReceiver(TELEKINETIC_PULL_C2S, (server, player, handler, buf, responseSender) -> {
            int entityId = buf.readInt();
            server.execute(() -> TelekinesisPullManager.tryStartPull(player, entityId));
        });

        ServerPlayNetworking.registerGlobalReceiver(TELEKINETIC_TOOL_TOGGLE_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> TelekineticOperationManager.toggleTool(player))
        );

        ServerPlayNetworking.registerGlobalReceiver(TELEKINETIC_TOOL_RETARGET_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> TelekineticOperationManager.retargetTool(player))
        );

        ServerPlayNetworking.registerGlobalReceiver(SET_TRACKING_TARGET_C2S, (server, player, handler, buf, responseSender) -> {
            int entityId = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> ProjectileTrackingManager.setPlayerSelectedTarget(player, entityId));
        });

        ServerPlayNetworking.registerGlobalReceiver(CONTROL_INPUT_C2S, (server, player, handler, buf, responseSender) -> {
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

        ServerPlayNetworking.registerGlobalReceiver(VITAL_SCAN_C2S, (server, player, handler, buf, responseSender) -> {
            int targetEntityId = buf.readableBytes() >= 4 ? buf.readInt() : -1;
            server.execute(() -> VitalScanManager.handleScanRequest(player, targetEntityId));
        });

        ServerPlayNetworking.registerGlobalReceiver(NEURAL_DIVE_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> VirtualSpaceManager.toggleDive(player))
        );

        ServerPlayNetworking.registerGlobalReceiver(IMPRINT_REGION_C2S, (server, player, handler, buf, responseSender) -> {
            BlockPos p1 = buf.readBlockPos();
            BlockPos p2 = buf.readBlockPos();
            server.execute(() -> SpatialImprintManager.handleImprintRequest(player, p1, p2));
        });

        ServerPlayNetworking.registerGlobalReceiver(VIRTUAL_SPACE_BUILD_ACTION_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> SpatialImprintManager.toggleClearOrReproduce(player))
        );
    }

    public static void sendProjectionState(
            ServerPlayerEntity player,
            boolean projecting,
            int possessedEntityId,
            Vec3d bodyPos,
            boolean forcedBacklash
    ) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(projecting);
        buf.writeInt(possessedEntityId);
        buf.writeDouble(bodyPos.x);
        buf.writeDouble(bodyPos.y);
        buf.writeDouble(bodyPos.z);
        buf.writeBoolean(forcedBacklash);
        ServerPlayNetworking.send(player, PROJECTION_STATE_S2C, buf);
    }

    public static void sendProjectionTelemetry(
            ServerPlayerEntity player,
            float overload,
            int creeperChargeTicks,
            int golemCooldownTicks,
            float signalRatio
    ) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeFloat(overload);
        buf.writeInt(creeperChargeTicks);
        buf.writeInt(golemCooldownTicks);
        buf.writeFloat(signalRatio);
        ServerPlayNetworking.send(player, PROJECTION_TELEMETRY_S2C, buf);
    }

    public static void sendBodyAttackAlert(ServerPlayerEntity player, int alertTicks) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(alertTicks);
        ServerPlayNetworking.send(player, BODY_ATTACK_ALERT_S2C, buf);
    }

    public static void sendOperationTelemetry(ServerPlayerEntity player, float overload) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeFloat(overload);
        ServerPlayNetworking.send(player, OPERATION_TELEMETRY_S2C, buf);
    }

    public static void sendServerRules(ServerPlayerEntity player, boolean pvpEnabled) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(pvpEnabled);
        ServerPlayNetworking.send(player, SERVER_RULES_S2C, buf);
    }

    public static void sendConfigSync(ServerPlayerEntity player, NeuroLinkConfig.ServerSyncSnapshot snapshot) {
        if (player == null || snapshot == null) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        snapshot.writeToBuf(buf);
        ServerPlayNetworking.send(player, CONFIG_SYNC_S2C, buf);
    }

    public static void broadcastConfigSync(MinecraftServer server, NeuroLinkConfig.ServerSyncSnapshot snapshot) {
        if (server == null || snapshot == null) {
            return;
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            sendConfigSync(player, snapshot);
        }
    }

    public static NeuroLinkConfig.ServerSyncSnapshot readConfigSync(PacketByteBuf buf) {
        return NeuroLinkConfig.ServerSyncSnapshot.readFromBuf(buf);
    }

    public static void sendOpenBindNaming(ServerPlayerEntity player, BlockPos pos, Text defaultName) {
        if (player == null || pos == null) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        buf.writeText(defaultName != null ? defaultName : Text.empty());
        ServerPlayNetworking.send(player, OPEN_BIND_NAMING_S2C, buf);
    }

    public static void sendVirtualSpaceState(ServerPlayerEntity player, boolean inVirtualSpace, int slotIndex) {
        if (player == null) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(inVirtualSpace);
        buf.writeInt(slotIndex);
        ServerPlayNetworking.send(player, VIRTUAL_SPACE_STATE_S2C, buf);
    }

    public static void sendVirtualSpaceTransition(
            ServerPlayerEntity player,
            byte kind,
            int slotIndex,
            boolean hasBuild,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth,
            long assemblyDurationMs
    ) {
        sendVirtualSpaceTransition(
                player, kind, slotIndex,
                hasBuild, originX, originY, originZ, width, height, depth, assemblyDurationMs,
                false, 0.0, 0.0, 0.0
        );
    }

    public static void sendVirtualSpaceTransition(
            ServerPlayerEntity player,
            byte kind,
            int slotIndex,
            boolean hasBuild,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth,
            long assemblyDurationMs,
            boolean hasTarget,
            double targetX,
            double targetY,
            double targetZ
    ) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeByte(kind);
        buf.writeInt(slotIndex);
        buf.writeBoolean(hasBuild);
        if (hasBuild) {
            buf.writeInt(originX);
            buf.writeInt(originY);
            buf.writeInt(originZ);
            buf.writeInt(width);
            buf.writeInt(height);
            buf.writeInt(depth);
            buf.writeLong(assemblyDurationMs);
        }
        buf.writeBoolean(hasTarget);
        if (hasTarget) {
            buf.writeDouble(targetX);
            buf.writeDouble(targetY);
            buf.writeDouble(targetZ);
        }
        ServerPlayNetworking.send(player, VIRTUAL_SPACE_TRANSITION_S2C, buf);
    }

    public static void broadcastSpatialImprintVfx(
            ServerWorld world,
            ServerPlayerEntity caster,
            BlockPos min,
            BlockPos max
    ) {
        if (world == null || caster == null || min == null || max == null) {
            return;
        }
        double centerX = (min.getX() + max.getX() + 1) * 0.5;
        double centerY = (min.getY() + max.getY() + 1) * 0.5;
        double centerZ = (min.getZ() + max.getZ() + 1) * 0.5;
        double maxDistSq = SpatialImprintAnimationMath.VFX_BROADCAST_RADIUS * SpatialImprintAnimationMath.VFX_BROADCAST_RADIUS;

        for (ServerPlayerEntity target : world.getPlayers()) {
            if (target.isDisconnected()) {
                continue;
            }
            boolean isCaster = target.getUuid().equals(caster.getUuid());
            if (!isCaster && target.squaredDistanceTo(centerX, centerY, centerZ) > maxDistSq) {
                continue;
            }
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeUuid(caster.getUuid());
            buf.writeBlockPos(min);
            buf.writeBlockPos(max);
            ServerPlayNetworking.send(target, SPATIAL_IMPRINT_VFX_S2C, buf);
        }
    }

    public static void sendVitalScanResult(ServerPlayerEntity player, ScanPayload payload) {
        PacketByteBuf buf = PacketByteBufs.create();
        writeVitalScanPayload(buf, payload);
        ServerPlayNetworking.send(player, VITAL_SCAN_S2C, buf);
    }

    public static void writeVitalScanPayload(PacketByteBuf buf, ScanPayload payload) {
        buf.writeInt(payload.entityId());
        buf.writeBoolean(payload.hasAttackDamage());
        if (payload.hasAttackDamage()) {
            buf.writeFloat(payload.attackDamage());
        }
        buf.writeByte(payload.tameState());
        if (payload.tameState() == VitalScanMath.TAME_TAMED) {
            String owner = payload.ownerName() != null ? payload.ownerName() : "";
            buf.writeString(owner, 64);
        }
        buf.writeBoolean(payload.hasVillagerData());
        if (payload.hasVillagerData()) {
            buf.writeIdentifier(payload.professionId());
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
            buf.writeIdentifier(eff.effectId());
            buf.writeVarInt(eff.amplifier());
            buf.writeVarInt(eff.durationTicks());
            buf.writeBoolean(eff.infinite());
            buf.writeByte(eff.category());
        }
    }

    public static ScanPayload readVitalScanPayload(PacketByteBuf buf) {
        int entityId = buf.readInt();
        boolean hasAtk = buf.readBoolean();
        float atk = hasAtk ? buf.readFloat() : 0.0f;
        byte tameState = buf.readByte();
        String ownerName = tameState == VitalScanMath.TAME_TAMED ? buf.readString(64) : "";
        boolean hasVillager = buf.readBoolean();
        Identifier profId = hasVillager ? buf.readIdentifier() : new Identifier("minecraft", "none");
        int villagerLevel = hasVillager ? buf.readVarInt() : 0;
        boolean hasMount = buf.readBoolean();
        float mountSpeed = hasMount ? buf.readFloat() : 0.0f;
        float mountJump = hasMount ? buf.readFloat() : 0.0f;
        int rawCount = Math.max(0, Math.min(buf.readVarInt(), VitalScanMath.MAX_TRANSMITTED_EFFECTS));
        List<EffectEntry> effects = new ArrayList<>(rawCount);
        for (int i = 0; i < rawCount; i++) {
            Identifier effId = buf.readIdentifier();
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
