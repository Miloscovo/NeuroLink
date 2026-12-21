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
import com.neurolink.logic.VirtualSpaceExitSyncRules;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.logic.VitalScanManager;
import com.neurolink.logic.VitalScanMath;
import com.neurolink.logic.VitalScanMath.EffectEntry;
import com.neurolink.logic.VitalScanMath.ScanPayload;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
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
import java.util.UUID;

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
    public static final Identifier VIRTUAL_SPACE_RESIZE_C2S = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_resize");
    public static final Identifier MOVE_PROJECT = new Identifier(NeuroLinkMod.MOD_ID,"move_project");
    public static final Identifier PROJECT = new Identifier(NeuroLinkMod.MOD_ID,"project");
    public static final Identifier DESIGN_RATE=new Identifier(NeuroLinkMod.MOD_ID,"design_rate");
    public static final Identifier DESIGN_EDIT = new Identifier(NeuroLinkMod.MOD_ID,"design_edit");
    public static final Identifier DESIGN_LOAD = new Identifier(NeuroLinkMod.MOD_ID,"design_load");
    public static final Identifier DESIGN_PREVIEW = new Identifier(NeuroLinkMod.MOD_ID,"design_preview");
    public static final Identifier DESIGN_CHOICE = new Identifier(NeuroLinkMod.MOD_ID,"design_choice");

    public static void sendDesigns(ServerPlayerEntity player,long token,
            List<List<com.neurolink.logic.aibuild.AiBuildRasterizer.BlockOp<net.minecraft.block.BlockState>>> choices,List<String> recipes,List<Integer> costs) {
        PacketByteBuf buf=PacketByteBufs.create();
        buf.writeLong(token);
        buf.writeVarInt(choices.size());
        int idx=0;
        for (var design:choices) {
            buf.writeVarInt(costs.get(idx));
            buf.writeString(com.neurolink.logic.aibuild.LocalBlueprint.sanitize(recipes.get(idx++)),8192);
            buf.writeVarInt(design.size());
            for (var op:design) {
                buf.writeByte(op.x());
                buf.writeByte(op.y());
                buf.writeByte(op.z());
                buf.writeVarInt(net.minecraft.block.Block.getRawIdFromState(op.state()));
            }
        }
        ServerPlayNetworking.send(player,DESIGN_PREVIEW,buf);
    }

    public static final Identifier AI_BUILD_REQUEST_C2S = new Identifier(NeuroLinkMod.MOD_ID, "ai_build_request");
    public static final Identifier AI_BUILD_PAUSE_C2S = new Identifier(NeuroLinkMod.MOD_ID,"ai_build_pause");
    public static final Identifier AI_BUILD_REDO_C2S = new Identifier(NeuroLinkMod.MOD_ID,"ai_build_redo");
    public static final Identifier AI_BUILD_UNDO_C2S = new Identifier(NeuroLinkMod.MOD_ID, "ai_build_undo");
    public static final Identifier AI_BUILD_CANCEL_C2S = new Identifier(NeuroLinkMod.MOD_ID, "ai_build_cancel");
    public static final Identifier AI_BUILD_STATUS_REQUEST_C2S = new Identifier(NeuroLinkMod.MOD_ID, "ai_build_status_request");
    public static final Identifier EXPORT_LITEMATIC_REQUEST_C2S = new Identifier(NeuroLinkMod.MOD_ID, "export_litematic_request");
    public static final Identifier IMPORT_LITEMATIC_CHUNK_C2S = new Identifier(NeuroLinkMod.MOD_ID, "import_litematic_chunk");

    public static final Identifier PROJECTION_STATE_S2C = new Identifier(NeuroLinkMod.MOD_ID, "projection_state");
    public static final Identifier PROJECTION_TELEMETRY_S2C = new Identifier(NeuroLinkMod.MOD_ID, "projection_telemetry");
    public static final Identifier OPERATION_TELEMETRY_S2C = new Identifier(NeuroLinkMod.MOD_ID, "operation_telemetry");
    public static final Identifier BODY_ATTACK_ALERT_S2C = new Identifier(NeuroLinkMod.MOD_ID, "body_attack_alert");
    public static final Identifier SERVER_RULES_S2C = new Identifier(NeuroLinkMod.MOD_ID, "server_rules");
    public static final Identifier CONFIG_SYNC_S2C = new Identifier(NeuroLinkMod.MOD_ID, "config_sync");
    public static final Identifier OPEN_BIND_NAMING_S2C = new Identifier(NeuroLinkMod.MOD_ID, "open_bind_naming");
    public static final Identifier VITAL_SCAN_S2C = new Identifier(NeuroLinkMod.MOD_ID, "vital_scan_result");
    public static final Identifier VIRTUAL_SPACE_STATE_S2C = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_state");
    public static final Identifier VIRTUAL_SPACE_BUILD_BOUNDS_S2C = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_build_bounds");
    public static final Identifier VIRTUAL_SPACE_TRANSITION_S2C = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_transition");
    public static final Identifier VIRTUAL_SPACE_EXIT_ENTITIES_S2C = new Identifier(NeuroLinkMod.MOD_ID, "virtual_space_exit_entities");
    public static final Identifier SPATIAL_IMPRINT_VFX_S2C = new Identifier(NeuroLinkMod.MOD_ID, "spatial_imprint_vfx");
    public static final Identifier AI_BUILD_STATUS_S2C = new Identifier(NeuroLinkMod.MOD_ID, "ai_build_status");
    public static final Identifier AI_BUILD_MATERIALIZE_S2C = new Identifier(NeuroLinkMod.MOD_ID, "ai_build_materialize");
    public static final Identifier EXPORT_LITEMATIC_CHUNK_S2C = new Identifier(NeuroLinkMod.MOD_ID, "export_litematic_chunk");

    public static final EquipmentSlot[] EXIT_EQUIPMENT_SLOTS = {
            EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND,
            EquipmentSlot.FEET,
            EquipmentSlot.LEGS,
            EquipmentSlot.CHEST,
            EquipmentSlot.HEAD
    };

    /**
     * Lightweight visual-only appearance metadata synced once per entity when exiting Neural Network Space.
     */
    public record ExitEntityAppearance(
            Identifier entityTypeId,
            UUID uuid,
            boolean isBaby,
            byte appearanceKind,
            int variantMeta,
            float width,
            float height,
            ItemStack droppedItem,
            ItemStack[] equipment
    ) {
    }

    /**
     * Tracked reality entity coordinates, facing angles, and optional initial appearance payload.
     */
    public record ExitLiveEntityEntry(
            int entityId,
            double relX,
            double relY,
            double relZ,
            float bodyYaw,
            float headYaw,
            float pitch,
            boolean includeAppearance,
            ExitEntityAppearance appearance
    ) {
    }

    /**
     * Server-to-client snapshot or incremental update of surviving entities around the reality exit anchor.
     */
    public record ExitLiveEntitiesPayload(
            boolean replaceAll,
            List<ExitLiveEntityEntry> entries
    ) {
    }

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

        ServerPlayNetworking.registerGlobalReceiver(VIRTUAL_SPACE_RESIZE_C2S, (server, player, handler, buf, responseSender) -> {
            int ox = buf.readInt();
            int oy = buf.readInt();
            int oz = buf.readInt();
            int w = buf.readInt();
            int h = buf.readInt();
            int d = buf.readInt();
            server.execute(() -> SpatialImprintManager.handleResizeRequest(player, ox, oy, oz, w, h, d));
        });

        ServerPlayNetworking.registerGlobalReceiver(MOVE_PROJECT,(server,player,handler,buf,sender)->{
            int dx=buf.readByte(),dz=buf.readByte();
            server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.moveProject(player,dx,dz));
        });
        ServerPlayNetworking.registerGlobalReceiver(PROJECT,(server,player,handler,buf,sender)->{
            int index=buf.readUnsignedByte();
            server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.switchProject(player,index));
        });
        ServerPlayNetworking.registerGlobalReceiver(DESIGN_RATE,(server,player,handler,buf,sender)->{
            long token=buf.readLong();
            int index=buf.readUnsignedByte();
            boolean liked=buf.readBoolean();
            server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.rate(player,token,index,liked));
        });
        ServerPlayNetworking.registerGlobalReceiver(DESIGN_EDIT,(server,player,handler,buf,sender)->{
            long token=buf.readLong();
            int index=buf.readUnsignedByte();
            String edit=buf.readString(500);
            int part=buf.isReadable()?buf.readByte():-1;
            byte[] image=buf.isReadable()?buf.readByteArray(24000):new byte[0];
            if (image.length!=0 && (image.length<4 || image[0]!=(byte)0xff || image[1]!=(byte)0xd8)) return;
            server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.revise(player,token,index,edit,part,image));
        });
        ServerPlayNetworking.registerGlobalReceiver(DESIGN_LOAD,(server,player,handler,buf,sender)->{
            String json=buf.readString(8192);
            if (buf.isReadable()) {
                long token=buf.readLong();
                int index=buf.readUnsignedByte();
                server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.variant(player,json,token,index));
            } else server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.loadBlueprint(player,json));
        });
        ServerPlayNetworking.registerGlobalReceiver(DESIGN_CHOICE,(server,player,handler,buf,sender)->{
            long token=buf.readLong();
            int choice=buf.readByte();
            server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.choose(player,token,choice));
        });
        ServerPlayNetworking.registerGlobalReceiver(AI_BUILD_REQUEST_C2S, (server, player, handler, buf, responseSender) -> {
            boolean remodel = buf.readBoolean();
            String prompt = buf.readString(com.neurolink.logic.aibuild.AiBuilderManager.MAX_PROMPT_LENGTH);
            int quality=buf.isReadable() ? buf.readByte() : 0;
            List<byte[]> images=new ArrayList<>();
            int count=buf.isReadable() ? buf.readUnsignedByte() : 0;
            if (count>3) return;
            int remaining=24000;
            for (int i=0;i<count;i++) {
                byte[] image=buf.readByteArray(remaining);
                if (image.length<4 || image[0]!=(byte)0xff || image[1]!=(byte)0xd8) return;
                images.add(image);
                remaining-=image.length;
            }
            int creativity=buf.isReadable()?Math.min(100,buf.readUnsignedByte()):40;
            com.neurolink.logic.aibuild.AiBuildMode mode = remodel
                    ? com.neurolink.logic.aibuild.AiBuildMode.REMODEL
                    : com.neurolink.logic.aibuild.AiBuildMode.SCRATCH;
            server.execute(() -> com.neurolink.logic.aibuild.AiBuilderManager.handleBuildRequest(player, mode, prompt, quality,images,creativity));
        });

        ServerPlayNetworking.registerGlobalReceiver(AI_BUILD_PAUSE_C2S, (server,player,handler,buf,sender) ->
                server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.togglePause(player)));
        ServerPlayNetworking.registerGlobalReceiver(AI_BUILD_REDO_C2S, (server,player,handler,buf,sender) ->
                server.execute(()->com.neurolink.logic.aibuild.AiBuilderManager.handleRedoRequest(player)));
        ServerPlayNetworking.registerGlobalReceiver(AI_BUILD_UNDO_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> com.neurolink.logic.aibuild.AiBuilderManager.handleUndoRequest(player))
        );

        ServerPlayNetworking.registerGlobalReceiver(AI_BUILD_CANCEL_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> com.neurolink.logic.aibuild.AiBuilderManager.handleCancelRequest(player))
        );

        ServerPlayNetworking.registerGlobalReceiver(AI_BUILD_STATUS_REQUEST_C2S, (server, player, handler, buf, responseSender) ->
                server.execute(() -> com.neurolink.logic.aibuild.AiBuilderManager.handleStatusRequest(player))
        );

        ServerPlayNetworking.registerGlobalReceiver(EXPORT_LITEMATIC_REQUEST_C2S, (server, player, handler, buf, responseSender) -> {
            String rawName = buf.readString(128);
            boolean autoLoad = buf.readBoolean();
            server.execute(() -> com.neurolink.logic.litematica.LitematicaTransferManager.handleExportRequest(
                    player, rawName, autoLoad
            ));
        });

        ServerPlayNetworking.registerGlobalReceiver(IMPORT_LITEMATIC_CHUNK_C2S, (server, player, handler, buf, responseSender) -> {
            int transferId = buf.readInt();
            String sourceName = buf.readString(128);
            int chunkIndex = buf.readVarInt();
            int totalChunks = buf.readVarInt();
            byte[] chunkBytes = buf.readByteArray(com.neurolink.logic.litematica.LitematicaTransferChunker.DEFAULT_CHUNK_SIZE);
            server.execute(() -> com.neurolink.logic.litematica.LitematicaTransferManager.handleImportChunk(
                    player, transferId, sourceName, chunkIndex, totalChunks, chunkBytes
            ));
        });
    }

    public static void sendAiBuildMaterializeStart(
            ServerPlayerEntity player,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth
    ) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeByte(com.neurolink.logic.aibuild.AiBuildMaterializeMath.EVENT_START);
        buf.writeInt(originX);
        buf.writeInt(originY);
        buf.writeInt(originZ);
        buf.writeVarInt(Math.max(1, width));
        buf.writeVarInt(Math.max(1, height));
        buf.writeVarInt(Math.max(1, depth));
        ServerPlayNetworking.send(player, AI_BUILD_MATERIALIZE_S2C, buf);
    }

    public static void sendAiBuildMaterializeBatch(
            ServerPlayerEntity player,
            List<BlockPos> positions,
            int frontierY
    ) {
        if (player == null || player.isDisconnected() || positions == null || positions.isEmpty()) {
            return;
        }
        int count = Math.min(positions.size(), 512);
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeByte(com.neurolink.logic.aibuild.AiBuildMaterializeMath.EVENT_BATCH);
        buf.writeVarInt(frontierY);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buf.writeBlockPos(positions.get(i));
        }
        ServerPlayNetworking.send(player, AI_BUILD_MATERIALIZE_S2C, buf);
    }

    public static void sendAiBuildMaterializeEvent(ServerPlayerEntity player, byte eventKind) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeByte(eventKind);
        ServerPlayNetworking.send(player, AI_BUILD_MATERIALIZE_S2C, buf);
    }

    public static void sendExportLitematicChunk(
            ServerPlayerEntity player,
            int transferId,
            String safeName,
            boolean autoLoad,
            int chunkIndex,
            int totalChunks,
            byte[] chunkBytes
    ) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(transferId);
        buf.writeString(safeName == null ? "" : safeName, 128);
        buf.writeBoolean(autoLoad);
        buf.writeVarInt(chunkIndex);
        buf.writeVarInt(totalChunks);
        buf.writeByteArray(chunkBytes == null ? new byte[0] : chunkBytes);
        ServerPlayNetworking.send(player, EXPORT_LITEMATIC_CHUNK_S2C, buf);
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

    public static void sendVirtualSpaceBuildBounds(
            ServerPlayerEntity player,
            boolean present,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth
    ) {
        if (player == null) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(present);
        if (present) {
            buf.writeInt(originX);
            buf.writeInt(originY);
            buf.writeInt(originZ);
            buf.writeInt(width);
            buf.writeInt(height);
            buf.writeInt(depth);
        }
        ServerPlayNetworking.send(player, VIRTUAL_SPACE_BUILD_BOUNDS_S2C, buf);
    }

    public static void sendAiBuildStatus(
            ServerPlayerEntity player,
            boolean enabled,
            boolean authReady,
            int cooldownSeconds,
            int undoDepth,
            byte phase,
            int progressDone,
            int progressTotal,
            String detail
    ) {
        if (player == null) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(enabled);
        buf.writeBoolean(authReady);
        buf.writeVarInt(Math.max(0, cooldownSeconds));
        buf.writeVarInt(Math.max(0, undoDepth));
        buf.writeByte(phase);
        buf.writeVarInt(Math.max(0, progressDone));
        buf.writeVarInt(Math.max(0, progressTotal));
        String safeDetail = detail == null ? "" : (detail.length() > 160 ? detail.substring(0, 160) : detail);
        buf.writeString(safeDetail, 160);
        buf.writeBoolean(com.neurolink.config.NeuroLinkConfigManager.getLocal().aiBuilder().allowVision());
        ServerPlayNetworking.send(player, AI_BUILD_STATUS_S2C, buf);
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

    /**
     * Copies only safe visual tags (dye color, trim, potion tint, custom model, capped enchant glint)
     * so container items never transmit inventories or oversized NBT across exit sync packets.
     */
    public static ItemStack sanitizeVisualItemStack(ItemStack orig) {
        if (orig == null || orig.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack clean = new ItemStack(orig.getItem(), Math.max(1, Math.min(orig.getCount(), 64)));
        if (orig.hasNbt()) {
            NbtCompound src = orig.getNbt();
            NbtCompound dst = new NbtCompound();
            if (src.contains("display", NbtElement.COMPOUND_TYPE)) {
                NbtCompound dispSrc = src.getCompound("display");
                if (dispSrc.contains("color", NbtElement.INT_TYPE)) {
                    NbtCompound dispDst = new NbtCompound();
                    dispDst.putInt("color", dispSrc.getInt("color"));
                    dst.put("display", dispDst);
                }
            }
            if (src.contains("Trim", NbtElement.COMPOUND_TYPE)) {
                NbtCompound trim = src.getCompound("Trim");
                if (trim.getSize() <= 4) {
                    dst.put("Trim", trim.copy());
                }
            }
            if (src.contains("CustomModelData", NbtElement.INT_TYPE)) {
                dst.putInt("CustomModelData", src.getInt("CustomModelData"));
            }
            if (src.contains("Potion", NbtElement.STRING_TYPE)) {
                dst.putString("Potion", src.getString("Potion"));
            }
            if (src.contains("CustomPotionColor", NbtElement.INT_TYPE)) {
                dst.putInt("CustomPotionColor", src.getInt("CustomPotionColor"));
            }
            if (src.contains("Enchantments", NbtElement.LIST_TYPE)) {
                NbtList ench = src.getList("Enchantments", NbtElement.COMPOUND_TYPE);
                if (!ench.isEmpty()) {
                    NbtList glintOnly = new NbtList();
                    glintOnly.add(new NbtCompound());
                    dst.put("Enchantments", glintOnly);
                }
            }
            if (!dst.isEmpty()) {
                clean.setNbt(dst);
            }
        }
        return clean;
    }

    public static void sendVirtualSpaceExitEntities(
            ServerPlayerEntity player,
            boolean replaceAll,
            List<ExitLiveEntityEntry> entries
    ) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        List<ExitLiveEntityEntry> safe = entries != null ? entries : List.of();
        int count = Math.min(safe.size(), VirtualSpaceExitSyncRules.MAX_SYNC_ENTITIES);
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(replaceAll);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            ExitLiveEntityEntry e = safe.get(i);
            buf.writeInt(e.entityId());
            buf.writeFloat((float) e.relX());
            buf.writeFloat((float) e.relY());
            buf.writeFloat((float) e.relZ());
            buf.writeFloat(e.bodyYaw());
            buf.writeFloat(e.headYaw());
            buf.writeFloat(e.pitch());
            boolean hasApp = e.includeAppearance() && e.appearance() != null;
            buf.writeBoolean(hasApp);
            if (hasApp) {
                ExitEntityAppearance app = e.appearance();
                buf.writeIdentifier(app.entityTypeId());
                buf.writeUuid(app.uuid());
                buf.writeBoolean(app.isBaby());
                buf.writeByte(app.appearanceKind());
                buf.writeInt(app.variantMeta());
                buf.writeFloat(app.width());
                buf.writeFloat(app.height());
                if (app.appearanceKind() == VirtualSpaceExitSyncRules.APPEARANCE_ITEM) {
                    buf.writeItemStack(app.droppedItem() != null ? app.droppedItem() : ItemStack.EMPTY);
                }
                ItemStack[] eq = app.equipment();
                int mask = 0;
                for (int s = 0; s < EXIT_EQUIPMENT_SLOTS.length; s++) {
                    if (eq != null && s < eq.length && eq[s] != null && !eq[s].isEmpty()) {
                        mask |= (1 << s);
                    }
                }
                buf.writeByte(mask);
                for (int s = 0; s < EXIT_EQUIPMENT_SLOTS.length; s++) {
                    if ((mask & (1 << s)) != 0) {
                        buf.writeItemStack(eq[s]);
                    }
                }
            }
        }
        ServerPlayNetworking.send(player, VIRTUAL_SPACE_EXIT_ENTITIES_S2C, buf);
    }

    public static ExitLiveEntitiesPayload readExitLiveEntitiesPayload(PacketByteBuf buf) {
        boolean replaceAll = buf.readBoolean();
        int rawCount = Math.max(0, Math.min(buf.readVarInt(), VirtualSpaceExitSyncRules.MAX_SYNC_ENTITIES));
        List<ExitLiveEntityEntry> entries = new ArrayList<>(rawCount);
        for (int i = 0; i < rawCount; i++) {
            int entityId = buf.readInt();
            double relX = buf.readFloat();
            double relY = buf.readFloat();
            double relZ = buf.readFloat();
            float bodyYaw = buf.readFloat();
            float headYaw = buf.readFloat();
            float pitch = buf.readFloat();
            boolean hasApp = buf.readBoolean();
            ExitEntityAppearance app = null;
            if (hasApp) {
                Identifier typeId = buf.readIdentifier();
                UUID uuid = buf.readUuid();
                boolean isBaby = buf.readBoolean();
                byte kind = buf.readByte();
                int meta = buf.readInt();
                float width = buf.readFloat();
                float height = buf.readFloat();
                ItemStack dropped = kind == VirtualSpaceExitSyncRules.APPEARANCE_ITEM
                        ? buf.readItemStack()
                        : ItemStack.EMPTY;
                int mask = buf.readByte() & 0x3F;
                ItemStack[] eq = new ItemStack[EXIT_EQUIPMENT_SLOTS.length];
                for (int s = 0; s < EXIT_EQUIPMENT_SLOTS.length; s++) {
                    eq[s] = (mask & (1 << s)) != 0 ? buf.readItemStack() : ItemStack.EMPTY;
                }
                app = new ExitEntityAppearance(typeId, uuid, isBaby, kind, meta, width, height, dropped, eq);
            }
            entries.add(new ExitLiveEntityEntry(entityId, relX, relY, relZ, bodyYaw, headYaw, pitch, hasApp, app));
        }
        return new ExitLiveEntitiesPayload(replaceAll, entries);
    }
}
