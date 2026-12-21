package com.neurolink.client;

import com.neurolink.NeuroLinkMod;
import com.neurolink.client.compat.LitematicaCompat;
import com.neurolink.component.ModComponents;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.litematica.LitematicaPathRules;
import com.neurolink.logic.litematica.LitematicaSchematicCodec;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.DecodeResult;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.ExportMetadata;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.Status;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.Summary;
import com.neurolink.logic.litematica.LitematicaTransferChunker;
import com.neurolink.logic.litematica.LitematicaTransferChunker.Reassembler;
import com.neurolink.logic.litematica.LitematicaTransferCodec;
import com.neurolink.logic.litematica.LitematicaTransferCodec.TransferPayload;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Client-side controller for scanning local {@code .litematic} files, chunked C2S/S2C transfers,
 * safe file writing, and optional Litematica {@code SchematicHolder} loading.
 */
public final class ClientLitematicaHandler {
    private static final int MAX_SCAN_DEPTH = 6;
    private static final AtomicInteger IMPORT_TRANSFER_IDS = new AtomicInteger(1);

    private static @Nullable Reassembler activeExportReassembler;
    private static @Nullable String activeExportName;
    private static boolean activeExportAutoLoad;

    private ClientLitematicaHandler() {
    }

    public static void reset() {
        activeExportReassembler = null;
        activeExportName = null;
        activeExportAutoLoad = false;
    }

    public static Path getSchematicsBaseDir(@Nullable MinecraftClient client) {
        return LitematicaCompat.resolveSchematicsBaseDirectory(client);
    }

    public static Path getNeuroLinkExportDir(@Nullable MinecraftClient client) {
        return getSchematicsBaseDir(client).resolve(LitematicaPathRules.NEUROLINK_SUBDIR);
    }

    public static Path resolveExportFile(@Nullable MinecraftClient client, String rawName) {
        return getNeuroLinkExportDir(client).resolve(LitematicaPathRules.toExportFileName(rawName));
    }

    public static String findNextAvailableBaseName(@Nullable MinecraftClient client, String rawName) {
        String base = LitematicaPathRules.sanitizeExportBaseName(rawName);
        Path dir = getNeuroLinkExportDir(client);
        if (!Files.exists(dir.resolve(base + LitematicaPathRules.EXTENSION))) {
            return base;
        }
        for (int i = 2; i <= 999; i++) {
            String candidate = LitematicaPathRules.withNumericSuffix(base, i);
            if (!Files.exists(dir.resolve(candidate + LitematicaPathRules.EXTENSION))) {
                return candidate;
            }
        }
        return LitematicaPathRules.withNumericSuffix(base, (int) (System.currentTimeMillis() % 10000L) + 1000);
    }

    public static int resolveEffectiveTier(@Nullable MinecraftClient client) {
        if (client == null || client.player == null) {
            return 0;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
        int tier = equipped.getItem() instanceof NeuralInterfaceItem iface ? iface.getTier() : 0;
        if (ClientVirtualSpaceState.isInVirtualSpace(client) && tier < 2) {
            return 2;
        }
        return tier;
    }

    public static boolean canImportNow(@Nullable MinecraftClient client) {
        if (client == null || client.player == null || client.player.isSpectator() || ClientProjectionState.isProjecting()) {
            return false;
        }
        if (ClientVirtualSpaceState.isInVirtualSpace(client)) {
            return true;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
        int tier = equipped.getItem() instanceof NeuralInterfaceItem iface ? iface.getTier() : 0;
        return tier >= 2 && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.SPATIAL_IMPRINT);
    }

    public static void requestExport(MinecraftClient client, String rawName, boolean autoLoad) {
        if (client == null || client.player == null) {
            return;
        }
        if (!ClientVirtualSpaceState.isInVirtualSpace(client)) {
            client.player.sendMessage(Text.translatable("message.neurolink.litematica_only_virtual_space"), true);
            return;
        }
        String safeName = LitematicaPathRules.sanitizeExportBaseName(rawName);
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(safeName, 128);
        buf.writeBoolean(autoLoad && LitematicaCompat.isLoaded());
        ClientPlayNetworking.send(ModNetworking.EXPORT_LITEMATIC_REQUEST_C2S, buf);
    }

    public static void handleExportChunk(
            MinecraftClient client,
            int transferId,
            String safeName,
            boolean autoLoad,
            int chunkIndex,
            int totalChunks,
            byte[] chunkBytes
    ) {
        if (chunkIndex == 0) {
            try {
                activeExportReassembler = new Reassembler(transferId, totalChunks);
                activeExportName = LitematicaPathRules.sanitizeExportBaseName(safeName);
                activeExportAutoLoad = autoLoad;
            } catch (IllegalArgumentException ex) {
                reset();
                sendClientMsg(client, Text.translatable("message.neurolink.litematica_export_failed", ex.getMessage()));
                return;
            }
        } else if (activeExportReassembler == null
                || activeExportReassembler.transferId() != transferId
                || activeExportReassembler.totalChunks() != totalChunks) {
            reset();
            sendClientMsg(client, Text.translatable("message.neurolink.litematica_export_failed", "Sequence mismatch"));
            return;
        }

        boolean done;
        try {
            done = activeExportReassembler.accept(chunkIndex, chunkBytes);
        } catch (IllegalStateException ex) {
            reset();
            sendClientMsg(client, Text.translatable("message.neurolink.litematica_export_failed", ex.getMessage()));
            return;
        }
        if (!done) {
            return;
        }

        byte[] compressed;
        String finalName = activeExportName != null ? activeExportName : LitematicaPathRules.DEFAULT_EXPORT_NAME;
        boolean doAutoLoad = activeExportAutoLoad;
        try {
            compressed = activeExportReassembler.finish();
        } catch (IllegalStateException ex) {
            reset();
            sendClientMsg(client, Text.translatable("message.neurolink.litematica_export_failed", ex.getMessage()));
            return;
        }
        reset();

        String playerName = (client != null && client.player != null)
                ? client.player.getGameProfile().getName()
                : "";
        int dataVersion = SharedConstants.getGameVersion().getSaveVersion().getId();
        Path exportDir = getNeuroLinkExportDir(client);
        Path outFile = exportDir.resolve(finalName + LitematicaPathRules.EXTENSION);

        CompletableFuture.runAsync(() -> {
            try {
                TransferPayload payload = LitematicaTransferCodec.decode(compressed);
                int volume = payload.width() * payload.height() * payload.depth();
                int[] indices = SpatialImprintRules.decodePaletteIndices(payload.rleIndices(), volume);
                ExportMetadata meta = ExportMetadata.create(
                        finalName,
                        playerName,
                        "Exported from NeuroLink Neural Network Space",
                        dataVersion
                );
                NbtCompound root = LitematicaSchematicCodec.encodeV6(
                        payload.width(), payload.height(), payload.depth(), payload.palette(), indices, meta
                );
                Files.createDirectories(exportDir);
                try (OutputStream out = Files.newOutputStream(outFile)) {
                    LitematicaSchematicCodec.writeCompressed(root, out);
                }
                client.execute(() -> {
                    boolean loaded = doAutoLoad && LitematicaCompat.loadSchematicIntoHolder(outFile);
                    String relDisplay = LitematicaPathRules.NEUROLINK_SUBDIR + "/" + outFile.getFileName();
                    if (loaded) {
                        sendClientMsg(client, Text.translatable(
                                "message.neurolink.litematica_export_done_loaded",
                                relDisplay, payload.width(), payload.height(), payload.depth(), payload.nonAirCount()
                        ));
                    } else if (doAutoLoad && LitematicaCompat.isLoaded()) {
                        sendClientMsg(client, Text.translatable(
                                "message.neurolink.litematica_export_done_load_warn", relDisplay
                        ));
                    } else {
                        sendClientMsg(client, Text.translatable(
                                "message.neurolink.litematica_export_done",
                                relDisplay, payload.width(), payload.height(), payload.depth(), payload.nonAirCount()
                        ));
                    }
                });
            } catch (Exception ex) {
                NeuroLinkMod.LOGGER.warn("Failed saving .litematic file {}: {}", outFile, ex.getMessage());
                client.execute(() -> sendClientMsg(
                        client, Text.translatable("message.neurolink.litematica_export_failed", ex.getMessage())
                ));
            }
        });
    }

    /**
     * Recursively lists supported structure files under {@code schematicsDir}, returning forward-slash relative paths.
     */
    public static List<String> scanSchematicRelativePaths(@Nullable MinecraftClient client) {
        Path base = getSchematicsBaseDir(client);
        if (!Files.isDirectory(base)) {
            return List.of();
        }
        Path realBase;
        try {
            realBase = base.toRealPath();
        } catch (IOException ex) {
            realBase = base.toAbsolutePath().normalize();
        }

        List<String> results = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(realBase, MAX_SCAN_DEPTH)) {
            Path finalRealBase = realBase;
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String fileName = p.getFileName() != null ? p.getFileName().toString() : "";
                        return !fileName.startsWith(".") && LitematicaPathRules.isImportFileName(fileName);
                    })
                    .forEach(p -> {
                        Path rel = finalRealBase.relativize(p);
                        String norm = rel.toString().replace('\\', '/');
                        if (!norm.isEmpty()) {
                            results.add(norm);
                        }
                    });
        } catch (IOException ex) {
            NeuroLinkMod.LOGGER.warn("Failed scanning schematics directory {}: {}", base, ex.getMessage());
        }
        results.sort(Comparator.comparing(String::toLowerCase));
        return results;
    }

    public static Summary inspectSchematic(@Nullable MinecraftClient client, String relativePath) {
        Path resolved = resolveSafeExistingFile(client, relativePath);
        if (resolved == null) {
            return new Summary(Status.INVALID_NBT, 0, 0, 0, 0, 0, 0, 0L, 0, "", "", "", "File not found");
        }
        try {
            long size = Files.size(resolved);
            if (size > LitematicaSchematicCodec.MAX_COMPRESSED_FILE_BYTES) {
                return new Summary(Status.VOLUME_TOO_LARGE, 0, 0, 0, 0, 0, 0, 0L, 0, "", "", "",
                        "File exceeds 32 MB limit");
            }
            try (InputStream in = Files.newInputStream(resolved)) {
                NbtCompound root = com.neurolink.logic.litematica.StructureImport.normalize(resolved.toString(),LitematicaSchematicCodec.readCompressedSafe(in));
                return LitematicaSchematicCodec.inspect(root);
            }
        } catch (Exception ex) {
            return new Summary(Status.INVALID_NBT, 0, 0, 0, 0, 0, 0, 0L, 0, "", "", "", ex.getMessage());
        }
    }

    public static void importFromRelativePath(MinecraftClient client, String rawRelPath) {
        if (client == null || client.player == null) {
            return;
        }
        if (!canImportNow(client)) {
            sendClientMsg(client, Text.translatable("message.neurolink.litematica_import_permission"));
            return;
        }
        if (ClientVirtualSpaceState.isInVirtualSpace(client) && ClientAiBuildState.isBusy()) {
            sendClientMsg(client, Text.translatable("message.neurolink.litematica_import_ai_busy"));
            return;
        }

        Path resolved = resolveSafeExistingFile(client, rawRelPath);
        if (resolved == null) {
            sendClientMsg(client, Text.translatable("message.neurolink.litematica_file_not_found", rawRelPath));
            return;
        }

        int tier = resolveEffectiveTier(client);
        int maxEdge = SpatialImprintRules.maxEdgeForTier(tier);
        int maxVol = SpatialImprintRules.maxVolumeForTier(tier);
        String sourceName = resolved.getFileName() != null ? resolved.getFileName().toString() : "schematic";

        CompletableFuture.runAsync(() -> {
            try {
                long fileSize = Files.size(resolved);
                if (fileSize > LitematicaSchematicCodec.MAX_COMPRESSED_FILE_BYTES) {
                    client.execute(() -> sendClientMsg(client,
                            Text.translatable("message.neurolink.litematica_import_failed", "File exceeds 32 MB")));
                    return;
                }
                NbtCompound root;
                try (InputStream in = Files.newInputStream(resolved)) {
                    root = com.neurolink.logic.litematica.StructureImport.normalize(resolved.toString(),LitematicaSchematicCodec.readCompressedSafe(in));
                }
                DecodeResult decoded = LitematicaSchematicCodec.decode(
                        root,
                        id -> SpatialImprintRules.isExcludedBlockId(Identifier.tryParse(id)),
                        maxEdge,
                        maxVol
                );
                if (!decoded.isOk()) {
                    Text err = formatDecodeError(decoded.status(), decoded.detail(), maxEdge, maxVol);
                    client.execute(() -> sendClientMsg(client, err));
                    return;
                }
                byte[] wire = LitematicaTransferCodec.encodeDecodedSchematic(
                        LitematicaPathRules.sanitizeExportBaseName(sourceName),
                        decoded.schematic()
                );
                if (wire.length > LitematicaTransferChunker.MAX_TRANSFER_BYTES) {
                    client.execute(() -> sendClientMsg(client,
                            Text.translatable("message.neurolink.litematica_import_failed", "Payload too large")));
                    return;
                }
                byte[][] chunks = LitematicaTransferChunker.split(wire, LitematicaTransferChunker.DEFAULT_CHUNK_SIZE);
                int transferId = IMPORT_TRANSFER_IDS.getAndIncrement();
                String cleanSource = LitematicaPathRules.sanitizeExportBaseName(sourceName);
                client.execute(() -> {
                    for (int i = 0; i < chunks.length; i++) {
                        PacketByteBuf buf = PacketByteBufs.create();
                        buf.writeInt(transferId);
                        buf.writeString(cleanSource, 128);
                        buf.writeVarInt(i);
                        buf.writeVarInt(chunks.length);
                        buf.writeByteArray(chunks[i]);
                        ClientPlayNetworking.send(ModNetworking.IMPORT_LITEMATIC_CHUNK_C2S, buf);
                    }
                });
            } catch (Exception ex) {
                NeuroLinkMod.LOGGER.warn("Failed reading .litematic file {}: {}", resolved, ex.getMessage());
                client.execute(() -> sendClientMsg(client,
                        Text.translatable("message.neurolink.litematica_import_failed", ex.getMessage())));
            }
        });
    }

    public static Text formatDecodeError(Status status, String detail, int maxEdge, int maxVol) {
        return switch (status) {
            case VERSION_TOO_NEW -> Text.translatable("message.neurolink.litematica_version_v7", detail);
            case UNSUPPORTED_VERSION -> Text.translatable("message.neurolink.litematica_unsupported_version", detail);
            case EDGE_TOO_LARGE -> Text.translatable("message.neurolink.imprint_edge_too_large", maxEdge);
            case VOLUME_TOO_LARGE -> Text.translatable("message.neurolink.imprint_volume_too_large", maxVol);
            case EMPTY_BUILD -> Text.translatable("message.neurolink.litematica_import_empty");
            case NO_REGIONS, INVALID_REGION_SIZE -> Text.translatable("message.neurolink.litematica_invalid_region");
            default -> Text.translatable("message.neurolink.litematica_import_failed", detail);
        };
    }

    private static @Nullable Path resolveSafeExistingFile(@Nullable MinecraftClient client, String rawRelPath) {
        Path base = getSchematicsBaseDir(client);
        Path candidate = LitematicaPathRules.resolveSafeRelativeImportPath(base, rawRelPath);
        if (candidate == null || !Files.isRegularFile(candidate)) {
            return null;
        }
        try {
            Path realBase = base.toRealPath();
            Path realCandidate = candidate.toRealPath();
            if (!realCandidate.startsWith(realBase)) {
                return null;
            }
            return realCandidate;
        } catch (IOException ex) {
            return null;
        }
    }

    private static void sendClientMsg(@Nullable MinecraftClient client, Text msg) {
        if (client != null && client.player != null) {
            client.player.sendMessage(msg, true);
        }
    }
}
