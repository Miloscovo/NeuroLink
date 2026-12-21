package com.neurolink.logic.litematica;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.SpatialImprintManager;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.logic.VirtualSpaceRules;
import com.neurolink.logic.VirtualSpaceState;
import com.neurolink.logic.VirtualSpaceState.ActiveBuildData;
import com.neurolink.logic.VirtualSpaceState.ImprintData;
import com.neurolink.logic.aibuild.AiBuilderManager;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.BlockEntry;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.DecodedSchematic;
import com.neurolink.logic.litematica.LitematicaTransferChunker.Reassembler;
import com.neurolink.logic.litematica.LitematicaTransferCodec.TransferPayload;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModDimensions;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server-side orchestrator for chunked {@code .litematic} export (from active Virtual Space builds)
 * and anti-dupe validated import (into chip {@code ImprintData} + immediate Virtual Space reproduction).
 */
public final class LitematicaTransferManager {
    private static final AtomicInteger EXPORT_TRANSFER_IDS = new AtomicInteger(1);
    private static final Map<UUID, Reassembler> ACTIVE_IMPORTS = new ConcurrentHashMap<>();

    private LitematicaTransferManager() {
    }

    public static void clearPlayer(UUID uuid) {
        if (uuid != null) {
            ACTIVE_IMPORTS.remove(uuid);
        }
    }

    public static void clearAll() {
        ACTIVE_IMPORTS.clear();
    }

    public static void handleExportRequest(ServerPlayerEntity player, String rawName, boolean autoLoadInLitematica) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        if (!VirtualSpaceManager.isInVirtualSpace(player) || VirtualSpaceManager.isPendingExit(player.getUuid())) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_only_virtual_space"), true);
            return;
        }
        MinecraftServer server = player.getServer();
        ServerWorld virtualWorld = server != null ? server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD) : null;
        if (virtualWorld == null) {
            return;
        }
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        if (active == null || !active.currentlyPresent()) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_export_no_build"), true);
            return;
        }

        // Ensure pending layer assembly finishes before snapshotting live world blocks
        SpatialImprintManager.flushActiveAssembly(virtualWorld, player.getUuid());

        int ox = active.originX();
        int oy = Math.max(VirtualSpaceRules.SPAWN_Y, active.originY());
        int oz = active.originZ();
        int width = Math.max(1, active.width());
        int maxY = Math.min(virtualWorld.getTopY() - 1, active.originY() + active.height() - 1);
        int height = Math.max(1, maxY - oy + 1);
        int depth = Math.max(1, active.depth());

        long volLong = (long) width * height * depth;
        if (volLong <= 0 || volLong > Integer.MAX_VALUE) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_export_too_large"), true);
            return;
        }

        ensureChunksLoaded(virtualWorld, ox, oz, ox + width - 1, oz + depth - 1);

        List<BlockEntry> palette = new ArrayList<>();
        Map<BlockEntry, Integer> paletteMap = new HashMap<>();
        palette.add(BlockEntry.AIR);
        paletteMap.put(BlockEntry.AIR, 0);

        int[] indices = new int[(int) volLong];
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int idx = 0;
        for (int dy = 0; dy < height; dy++) {
            for (int dz = 0; dz < depth; dz++) {
                for (int dx = 0; dx < width; dx++) {
                    pos.set(ox + dx, oy + dy, oz + dz);
                    BlockState state = virtualWorld.getBlockState(pos);
                    if (state.isAir() || SpatialImprintRules.isExcludedBlockId(Registries.BLOCK.getId(state.getBlock()))) {
                        indices[idx++] = 0;
                        continue;
                    }
                    BlockEntry entry = blockStateToEntry(state);
                    Integer palIdx = paletteMap.get(entry);
                    if (palIdx == null) {
                        palIdx = palette.size();
                        palette.add(entry);
                        paletteMap.put(entry, palIdx);
                    }
                    indices[idx++] = palIdx;
                }
            }
        }

        String safeName = LitematicaPathRules.sanitizeExportBaseName(rawName);
        DecodedSchematic trimmed = LitematicaSchematicCodec.trimNonAir(
                width,
                height,
                depth,
                palette,
                indices,
                safeName,
                player.getGameProfile().getName(),
                "Exported from NeuroLink Neural Network Space"
        );
        if (trimmed == null) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_export_empty"), true);
            return;
        }

        byte[] payload;
        try {
            payload = LitematicaTransferCodec.encodeDecodedSchematic(safeName, trimmed);
        } catch (IOException ex) {
            NeuroLinkMod.LOGGER.warn("Failed to encode litematic export payload: {}", ex.getMessage());
            player.sendMessage(Text.translatable("message.neurolink.litematica_export_failed", ex.getMessage()), true);
            return;
        }

        if (payload.length > LitematicaTransferChunker.MAX_TRANSFER_BYTES) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_export_too_large"), true);
            return;
        }

        byte[][] chunks = LitematicaTransferChunker.split(payload, LitematicaTransferChunker.DEFAULT_CHUNK_SIZE);
        int transferId = EXPORT_TRANSFER_IDS.getAndIncrement();
        for (int i = 0; i < chunks.length; i++) {
            ModNetworking.sendExportLitematicChunk(
                    player,
                    transferId,
                    safeName,
                    autoLoadInLitematica,
                    i,
                    chunks.length,
                    chunks[i]
            );
        }
    }

    public static void handleImportChunk(
            ServerPlayerEntity player,
            int transferId,
            String sourceName,
            int chunkIndex,
            int totalChunks,
            byte[] chunkBytes
    ) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        UUID uuid = player.getUuid();
        Reassembler reassembler;
        if (chunkIndex == 0) {
            try {
                reassembler = new Reassembler(transferId, totalChunks);
            } catch (IllegalArgumentException ex) {
                ACTIVE_IMPORTS.remove(uuid);
                player.sendMessage(Text.translatable("message.neurolink.litematica_import_failed", ex.getMessage()), true);
                return;
            }
            ACTIVE_IMPORTS.put(uuid, reassembler);
        } else {
            reassembler = ACTIVE_IMPORTS.get(uuid);
            if (reassembler == null || reassembler.transferId() != transferId || reassembler.totalChunks() != totalChunks) {
                ACTIVE_IMPORTS.remove(uuid);
                player.sendMessage(Text.translatable("message.neurolink.litematica_import_failed", "Transfer sequence reset"), true);
                return;
            }
        }

        boolean done;
        try {
            done = reassembler.accept(chunkIndex, chunkBytes);
        } catch (IllegalStateException ex) {
            ACTIVE_IMPORTS.remove(uuid);
            player.sendMessage(Text.translatable("message.neurolink.litematica_import_failed", ex.getMessage()), true);
            return;
        }
        if (!done) {
            return;
        }
        ACTIVE_IMPORTS.remove(uuid);

        byte[] fullBytes;
        try {
            fullBytes = reassembler.finish();
        } catch (IllegalStateException ex) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_import_failed", ex.getMessage()), true);
            return;
        }
        applyImportedPayload(player, sourceName, fullBytes);
    }

    private static void applyImportedPayload(ServerPlayerEntity player, String sourceName, byte[] compressedBytes) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator()) {
            return;
        }
        boolean inVirtual = VirtualSpaceManager.isInVirtualSpace(player)
                && !VirtualSpaceManager.isPendingExit(player.getUuid());
        ItemStack equipped = comp.getEquippedInterface();
        int tier = equipped.getItem() instanceof NeuralInterfaceItem iface ? iface.getTier() : 0;
        boolean hasImprintChip = !equipped.isEmpty() && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.SPATIAL_IMPRINT);

        if (!inVirtual && (tier < 2 || !hasImprintChip)) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_import_permission"), true);
            return;
        }
        if (tier < 2) {
            tier = 2;
        }
        if (inVirtual && AiBuilderManager.isBusy(player.getUuid())) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_import_ai_busy"), true);
            return;
        }

        TransferPayload payload;
        try {
            payload = LitematicaTransferCodec.decode(compressedBytes);
        } catch (IOException ex) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_import_failed", ex.getMessage()), true);
            return;
        }

        int maxEdge = SpatialImprintRules.maxEdgeForTier(tier);
        int maxVol = SpatialImprintRules.maxVolumeForTier(tier);
        int w = payload.width();
        int h = payload.height();
        int d = payload.depth();
        if (Math.max(w, Math.max(h, d)) > maxEdge) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_edge_too_large", maxEdge), true);
            return;
        }
        long volL = (long) w * h * d;
        if (volL <= 0 || volL > maxVol) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_volume_too_large", maxVol), true);
            return;
        }
        int volume = (int) volL;

        List<BlockState> serverPalette = new ArrayList<>();
        Map<BlockState, Integer> paletteMap = new HashMap<>();
        BlockState air = Blocks.AIR.getDefaultState();
        serverPalette.add(air);
        paletteMap.put(air, 0);

        List<BlockEntry> srcPalette = payload.palette();
        int[] srcToServer = new int[srcPalette.size()];
        boolean[] srcSkipped = new boolean[srcPalette.size()];
        for (int i = 0; i < srcPalette.size(); i++) {
            BlockEntry entry = srcPalette.get(i);
            if (entry == null || entry.isAir()) {
                srcToServer[i] = 0;
                continue;
            }
            Identifier id = Identifier.tryParse(entry.id());
            if (id == null || !Registries.BLOCK.containsId(id) || SpatialImprintRules.isExcludedBlockId(id)) {
                srcToServer[i] = 0;
                srcSkipped[i] = true;
                continue;
            }
            BlockState parsed = NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), entry.toNbt());
            if (parsed == null || parsed.isAir()
                    || SpatialImprintRules.isExcludedBlockId(Registries.BLOCK.getId(parsed.getBlock()))) {
                srcToServer[i] = 0;
                srcSkipped[i] = true;
                continue;
            }
            Integer mapped = paletteMap.get(parsed);
            if (mapped == null) {
                mapped = serverPalette.size();
                serverPalette.add(parsed);
                paletteMap.put(parsed, mapped);
            }
            srcToServer[i] = mapped;
        }

        int[] rawIndices = SpatialImprintRules.decodePaletteIndices(payload.rleIndices(), volume);
        int[] finalIndices = new int[volume];
        int nonAirCount = 0;
        int skippedCount = 0;
        for (int i = 0; i < volume; i++) {
            int p = rawIndices[i];
            if (p < 0 || p >= srcToServer.length) {
                continue;
            }
            if (srcSkipped[p]) {
                skippedCount++;
                continue;
            }
            int mapped = srcToServer[p];
            finalIndices[i] = mapped;
            if (mapped > 0) {
                nonAirCount++;
            }
        }
        if (nonAirCount <= 0) {
            player.sendMessage(Text.translatable("message.neurolink.litematica_import_empty"), true);
            return;
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        String label = LitematicaPathRules.sanitizeExportBaseName(
                (sourceName == null || sourceName.isBlank()) ? payload.name() : sourceName
        );
        ImprintData saved = stateStore.saveImprint(
                player.getUuid(),
                "litematica:" + label,
                w, h, d,
                nonAirCount,
                serverPalette,
                SpatialImprintRules.encodePaletteIndices(finalIndices)
        );
        SpatialImprintManager.writeImprintSummaryToEquippedChip(equipped, saved);
        comp.sync();

        if (inVirtual) {
            ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
            if (virtualWorld != null) {
                SpatialImprintManager.flushActiveAssembly(virtualWorld, player.getUuid());
                AiBuilderManager.pushExternalUndoSnapshot(virtualWorld, player);
                SpatialImprintManager.reproduceImprintNow(virtualWorld, player, stateStore, saved);
            }
            if (skippedCount > 0) {
                player.sendMessage(Text.translatable(
                        "message.neurolink.litematica_import_done_skipped",
                        w, h, d, nonAirCount, skippedCount
                ), true);
            } else {
                player.sendMessage(Text.translatable(
                        "message.neurolink.litematica_import_done",
                        w, h, d, nonAirCount
                ), true);
            }
        } else {
            player.sendMessage(Text.translatable(
                    "message.neurolink.litematica_import_saved_chip",
                    w, h, d, nonAirCount
            ), true);
        }
    }

    private static BlockEntry blockStateToEntry(BlockState state) {
        NbtCompound tag = NbtHelper.fromBlockState(state);
        return BlockEntry.fromNbt(tag);
    }

    private static void ensureChunksLoaded(ServerWorld world, int minX, int minZ, int maxX, int maxZ) {
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                world.getChunk(cx, cz);
            }
        }
    }
}
