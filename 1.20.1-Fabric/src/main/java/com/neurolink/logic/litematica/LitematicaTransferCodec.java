package com.neurolink.logic.litematica;

import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.BlockEntry;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Compact GZip binary wire codec for palette + RLE-indexed schematic transfers over chunked Fabric packets.
 */
public final class LitematicaTransferCodec {
    private static final int MAGIC = 0x4E4C_4C54; // "NLLT"
    private static final int WIRE_VERSION = 1;
    private static final int MAX_PALETTE_ENTRIES = 65_536;
    private static final int MAX_PROPERTIES_PER_ENTRY = 64;

    public record TransferPayload(
            String name,
            int width,
            int height,
            int depth,
            int nonAirCount,
            List<BlockEntry> palette,
            byte[] rleIndices
    ) {
    }

    private LitematicaTransferCodec() {
    }

    public static byte[] encode(TransferPayload payload) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream(1024);
        try (GZIPOutputStream gzip = new GZIPOutputStream(raw);
             DataOutputStream out = new DataOutputStream(gzip)) {
            out.writeInt(MAGIC);
            out.writeByte(WIRE_VERSION);
            out.writeUTF(payload.name() == null ? "" : payload.name());
            out.writeInt(payload.width());
            out.writeInt(payload.height());
            out.writeInt(payload.depth());
            out.writeInt(payload.nonAirCount());

            List<BlockEntry> palette = payload.palette() == null ? List.of(BlockEntry.AIR) : payload.palette();
            out.writeInt(palette.size());
            for (BlockEntry entry : palette) {
                BlockEntry safe = entry == null ? BlockEntry.AIR : entry;
                out.writeUTF(safe.id());
                Map<String, String> props = safe.properties();
                out.writeShort(Math.min(MAX_PROPERTIES_PER_ENTRY, props.size()));
                int written = 0;
                for (Map.Entry<String, String> e : props.entrySet()) {
                    if (written >= MAX_PROPERTIES_PER_ENTRY) {
                        break;
                    }
                    out.writeUTF(e.getKey());
                    out.writeUTF(e.getValue());
                    written++;
                }
            }

            byte[] rle = payload.rleIndices() == null ? new byte[0] : payload.rleIndices();
            out.writeInt(rle.length);
            out.write(rle);
        }
        return raw.toByteArray();
    }

    public static TransferPayload decode(byte[] compressed) throws IOException {
        if (compressed == null || compressed.length == 0) {
            throw new IOException("Empty transfer payload");
        }
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
             DataInputStream in = new DataInputStream(gzip)) {
            int magic = in.readInt();
            if (magic != MAGIC) {
                throw new IOException("Invalid schematic transfer magic");
            }
            int version = in.readUnsignedByte();
            if (version != WIRE_VERSION) {
                throw new IOException("Unsupported schematic transfer version: " + version);
            }
            String name = in.readUTF();
            int width = in.readInt();
            int height = in.readInt();
            int depth = in.readInt();
            int nonAir = in.readInt();
            if (width <= 0 || height <= 0 || depth <= 0) {
                throw new IOException("Invalid schematic dimensions");
            }

            int palSize = in.readInt();
            if (palSize < 1 || palSize > MAX_PALETTE_ENTRIES) {
                throw new IOException("Invalid palette size: " + palSize);
            }
            List<BlockEntry> palette = new ArrayList<>(palSize);
            for (int i = 0; i < palSize; i++) {
                String id = in.readUTF();
                int propCount = in.readUnsignedShort();
                if (propCount > MAX_PROPERTIES_PER_ENTRY) {
                    throw new IOException("Too many blockstate properties: " + propCount);
                }
                Map<String, String> props = new TreeMap<>();
                for (int p = 0; p < propCount; p++) {
                    props.put(in.readUTF(), in.readUTF());
                }
                palette.add(new BlockEntry(id, props));
            }

            int rleLen = in.readInt();
            if (rleLen < 0 || rleLen > LitematicaTransferChunker.MAX_TRANSFER_BYTES) {
                throw new IOException("Invalid RLE byte length: " + rleLen);
            }
            byte[] rle = in.readNBytes(rleLen);
            if (rle.length != rleLen) {
                throw new IOException("Truncated RLE payload");
            }
            return new TransferPayload(name, width, height, depth, Math.max(0, nonAir), List.copyOf(palette), rle);
        }
    }

    public static byte[] encodeDecodedSchematic(String name, LitematicaSchematicCodec.DecodedSchematic decoded)
            throws IOException {
        return encode(new TransferPayload(
                name,
                decoded.width(),
                decoded.height(),
                decoded.depth(),
                decoded.nonAirCount(),
                decoded.palette(),
                SpatialImprintRules.encodePaletteIndices(decoded.indices())
        ));
    }
}
