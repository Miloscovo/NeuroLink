package com.neurolink.network;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectileTrackingManager;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.TelekinesisPullManager;
import com.neurolink.logic.TelekineticOperationManager;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/**
 * Defines C2S and S2C networking channels and registers server packet receivers.
 */
public final class ModNetworking {
    public static final Identifier OPEN_GUI_C2S = new Identifier(NeuroLinkMod.MOD_ID, "open_gui");
    public static final Identifier TOGGLE_PROJECTION_C2S = new Identifier(NeuroLinkMod.MOD_ID, "toggle_projection");
    public static final Identifier REMOTE_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "remote_interact");
    public static final Identifier OPEN_BOUND_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "open_bound_interact");
    public static final Identifier UNBIND_REMOTE_INTERACT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "unbind_remote_interact");
    public static final Identifier TELEKINETIC_PULL_C2S = new Identifier(NeuroLinkMod.MOD_ID, "telekinetic_pull");
    public static final Identifier TELEKINETIC_TOOL_TOGGLE_C2S = new Identifier(NeuroLinkMod.MOD_ID, "telekinetic_tool_toggle");
    public static final Identifier TELEKINETIC_TOOL_RETARGET_C2S = new Identifier(NeuroLinkMod.MOD_ID, "telekinetic_tool_retarget");
    public static final Identifier SET_TRACKING_TARGET_C2S = new Identifier(NeuroLinkMod.MOD_ID, "set_tracking_target");
    public static final Identifier CONTROL_INPUT_C2S = new Identifier(NeuroLinkMod.MOD_ID, "control_input");

    public static final Identifier PROJECTION_STATE_S2C = new Identifier(NeuroLinkMod.MOD_ID, "projection_state");
    public static final Identifier PROJECTION_TELEMETRY_S2C = new Identifier(NeuroLinkMod.MOD_ID, "projection_telemetry");
    public static final Identifier OPERATION_TELEMETRY_S2C = new Identifier(NeuroLinkMod.MOD_ID, "operation_telemetry");
    public static final Identifier BODY_ATTACK_ALERT_S2C = new Identifier(NeuroLinkMod.MOD_ID, "body_attack_alert");
    public static final Identifier SERVER_RULES_S2C = new Identifier(NeuroLinkMod.MOD_ID, "server_rules");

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
}
