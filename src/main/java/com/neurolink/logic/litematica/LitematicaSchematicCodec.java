package com.neurolink.logic.litematica;

import com.neurolink.logic.SpatialImprintRules;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtTagSizeTracker;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;

/**
 * Pure NBT codec for Litematica {@code .litematic} files (Version 6 export, Version 5/6 import)
 * without requiring client rendering or {@code Registries.BLOCK} bootstrap.
 *
 * <p>Anti-dupe invariant: export always writes empty {@code TileEntities}, {@code Entities},
 * {@code PendingBlockTicks}, and {@code PendingFluidTicks}; import always ignores them.
 */
public final class LitematicaSchematicCodec {
    public static final int FORMAT_VERSION_V5 = 5;
    public static final int FORMAT_VERSION_V6 = 6;
    public static final int SUB_VERSION_V6 = 1;
    public static final int MC_1_20_1_DATA_VERSION = 3465;
    public static final int MAX_COMPRESSED_FILE_BYTES = 32 * 1024 * 1024;
    public static final long MAX_UNCOMPRESSED_NBT_BYTES = 64L * 1024L * 1024L;
    private static final int MAX_INSPECT_VOLUME = 262_144;

    private LitematicaSchematicCodec() {
    }

    /**
     * Canonical palette entry matching {@code NbtHelper.fromBlockState} / {@code toBlockState} layout.
     */
    public record BlockEntry(String id, Map<String, String> properties) {
        public static final BlockEntry AIR = new BlockEntry("minecraft:air", Map.of());

        public BlockEntry {
            id = (id == null || id.isBlank()) ? "minecraft:air" : id.trim();
            if (properties == null || properties.isEmpty()) {
                properties = Map.of();
            } else {
                properties = Collections.unmodifiableMap(new TreeMap<>(properties));
            }
        }

        public boolean isAir() {
            return "minecraft:air".equals(id)
                    || "minecraft:cave_air".equals(id)
                    || "minecraft:void_air".equals(id);
        }

        public NbtCompound toNbt() {
            NbtCompound tag = new NbtCompound();
            tag.putString("Name", id);
            if (!properties.isEmpty()) {
                NbtCompound props = new NbtCompound();
                for (Map.Entry<String, String> e : properties.entrySet()) {
                    props.putString(e.getKey(), e.getValue());
                }
                tag.put("Properties", props);
            }
            return tag;
        }

        public static BlockEntry fromNbt(NbtCompound tag) {
            if (tag == null || !tag.contains("Name", NbtElement.STRING_TYPE)) {
                return AIR;
            }
            String name = tag.getString("Name");
            if (name == null || name.isBlank()) {
                return AIR;
            }
            if (!tag.contains("Properties", NbtElement.COMPOUND_TYPE)) {
                return new BlockEntry(name, Map.of());
            }
            NbtCompound propsTag = tag.getCompound("Properties");
            Map<String, String> props = new TreeMap<>();
            for (String key : propsTag.getKeys()) {
                props.put(key, propsTag.getString(key));
            }
            return new BlockEntry(name, props);
        }
    }

    public record ExportMetadata(
            String name,
            String author,
            String description,
            long timeCreatedMs,
            long timeModifiedMs,
            int minecraftDataVersion
    ) {
        public static ExportMetadata create(String name, String author, String description, int dataVersion) {
            long now = System.currentTimeMillis();
            return new ExportMetadata(
                    (name == null || name.isBlank()) ? LitematicaPathRules.DEFAULT_EXPORT_NAME : name.trim(),
                    author == null ? "" : author.trim(),
                    description == null ? "" : description.trim(),
                    now,
                    now,
                    dataVersion > 0 ? dataVersion : MC_1_20_1_DATA_VERSION
            );
        }
    }

    public record DecodedSchematic(
            int formatVersion,
            int subVersion,
            String name,
            String author,
            String description,
            int width,
            int height,
            int depth,
            int nonAirCount,
            int skippedExcludedCount,
            List<BlockEntry> palette,
            int[] indices
    ) {
        public int volume() {
            return width * height * depth;
        }

        public BlockEntry entryAt(int x, int y, int z) {
            if (x < 0 || x >= width || y < 0 || y >= height || z < 0 || z >= depth) {
                return BlockEntry.AIR;
            }
            int idx = LitematicaBitArrayCodec.linearIndex(x, y, z, width, depth);
            if (idx < 0 || idx >= indices.length) {
                return BlockEntry.AIR;
            }
            int palIdx = indices[idx];
            return (palIdx >= 0 && palIdx < palette.size()) ? palette.get(palIdx) : BlockEntry.AIR;
        }
    }

    public enum Status {
        OK,
        INVALID_NBT,
        VERSION_TOO_NEW,
        UNSUPPORTED_VERSION,
        NO_REGIONS,
        INVALID_REGION_SIZE,
        EMPTY_BUILD,
        EDGE_TOO_LARGE,
        VOLUME_TOO_LARGE
    }

    public record DecodeResult(Status status, DecodedSchematic schematic, String detail) {
        public boolean isOk() {
            return status == Status.OK && schematic != null;
        }

        public static DecodeResult fail(Status status, String detail) {
            return new DecodeResult(status, null, detail == null ? "" : detail);
        }
    }

    public record Summary(
            Status status,
            int formatVersion,
            int subVersion,
            int regionCount,
            int width,
            int height,
            int depth,
            long totalVolume,
            int nonAirCount,
            String name,
            String author,
            String description,
            String detail
    ) {
        public boolean isReadable() {
            return status == Status.OK;
        }
    }

    private record ParsedRegionBounds(
            String key,
            NbtCompound tag,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ,
            int absX,
            int absY,
            int absZ
    ) {
        long volume() {
            return (long) absX * absY * absZ;
        }
    }

    /**
     * Reads a gzip-compressed NBT root safely with an inflated byte cap against zip bombs.
     */
    public static NbtCompound readCompressedSafe(InputStream rawIn) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new BufferedInputStream(rawIn));
             BoundedInputStream bounded = new BoundedInputStream(gzip, MAX_UNCOMPRESSED_NBT_BYTES);
             DataInputStream dataIn = new DataInputStream(new BufferedInputStream(bounded))) {
            return NbtIo.read(dataIn, new NbtTagSizeTracker(MAX_UNCOMPRESSED_NBT_BYTES));
        }
    }

    public static void writeCompressed(NbtCompound root, OutputStream out) throws IOException {
        NbtIo.writeCompressed(Objects.requireNonNull(root, "root"), Objects.requireNonNull(out, "out"));
    }

    /**
     * Trims a full {@code width x height x depth} voxel grid down to the tightest bounding box of non-air blocks.
     * Returns {@code null} when every voxel is air or invalid.
     */
    public static DecodedSchematic trimNonAir(
            int width,
            int height,
            int depth,
            List<BlockEntry> sourcePalette,
            int[] sourceIndices,
            String name,
            String author,
            String description
    ) {
        if (width <= 0 || height <= 0 || depth <= 0 || sourcePalette == null || sourceIndices == null) {
            return null;
        }
        int minX = width, minY = height, minZ = depth;
        int maxX = -1, maxY = -1, maxZ = -1;
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    int idx = LitematicaBitArrayCodec.linearIndex(x, y, z, width, depth);
                    if (idx < 0 || idx >= sourceIndices.length) {
                        continue;
                    }
                    int palIdx = sourceIndices[idx];
                    if (palIdx < 0 || palIdx >= sourcePalette.size()) {
                        continue;
                    }
                    BlockEntry entry = sourcePalette.get(palIdx);
                    if (entry != null && !entry.isAir()) {
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                        if (z < minZ) minZ = z;
                        if (z > maxZ) maxZ = z;
                    }
                }
            }
        }
        if (maxX < minX || maxY < minY || maxZ < minZ) {
            return null;
        }

        int tw = maxX - minX + 1;
        int th = maxY - minY + 1;
        int td = maxZ - minZ + 1;
        List<BlockEntry> compactPalette = new ArrayList<>();
        Map<BlockEntry, Integer> paletteMap = new HashMap<>();
        compactPalette.add(BlockEntry.AIR);
        paletteMap.put(BlockEntry.AIR, 0);

        int[] compactIndices = new int[tw * th * td];
        int nonAir = 0;
        for (int y = 0; y < th; y++) {
            for (int z = 0; z < td; z++) {
                for (int x = 0; x < tw; x++) {
                    int srcIdx = LitematicaBitArrayCodec.linearIndex(minX + x, minY + y, minZ + z, width, depth);
                    int srcPal = (srcIdx >= 0 && srcIdx < sourceIndices.length) ? sourceIndices[srcIdx] : 0;
                    BlockEntry entry = (srcPal >= 0 && srcPal < sourcePalette.size())
                            ? sourcePalette.get(srcPal)
                            : BlockEntry.AIR;
                    if (entry == null || entry.isAir()) {
                        continue;
                    }
                    Integer dstPal = paletteMap.get(entry);
                    if (dstPal == null) {
                        dstPal = compactPalette.size();
                        compactPalette.add(entry);
                        paletteMap.put(entry, dstPal);
                    }
                    compactIndices[LitematicaBitArrayCodec.linearIndex(x, y, z, tw, td)] = dstPal;
                    nonAir++;
                }
            }
        }
        return new DecodedSchematic(
                FORMAT_VERSION_V6,
                SUB_VERSION_V6,
                name == null ? LitematicaPathRules.DEFAULT_EXPORT_NAME : name,
                author == null ? "" : author,
                description == null ? "" : description,
                tw, th, td,
                nonAir, 0,
                List.copyOf(compactPalette),
                compactIndices
        );
    }

    /**
     * Builds a standard Litematica Version 6 ({@code SubVersion: 1}) single-region {@link NbtCompound}.
     * Always leaves {@code TileEntities}, {@code Entities}, {@code PendingBlockTicks}, and {@code PendingFluidTicks} empty.
     */
    public static NbtCompound encodeV6(
            int width,
            int height,
            int depth,
            List<BlockEntry> rawPalette,
            int[] rawIndices,
            ExportMetadata metadata
    ) {
        if (width <= 0 || height <= 0 || depth <= 0) {
            throw new IllegalArgumentException("Invalid schematic dimensions: " + width + "x" + height + "x" + depth);
        }
        long volLong = (long) width * height * depth;
        if (volLong > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Schematic volume exceeds int limit: " + volLong);
        }
        int volume = (int) volLong;
        if (rawIndices == null || rawIndices.length != volume) {
            throw new IllegalArgumentException("Expected indices length " + volume + ", got "
                    + (rawIndices == null ? -1 : rawIndices.length));
        }

        // Normalize palette so index 0 is always minecraft:air
        List<BlockEntry> palette = new ArrayList<>();
        Map<BlockEntry, Integer> paletteMap = new HashMap<>();
        palette.add(BlockEntry.AIR);
        paletteMap.put(BlockEntry.AIR, 0);

        int[] normalizedIndices = new int[volume];
        int totalBlocks = 0;
        for (int i = 0; i < volume; i++) {
            int pIdx = rawIndices[i];
            BlockEntry entry = (rawPalette != null && pIdx >= 0 && pIdx < rawPalette.size())
                    ? rawPalette.get(pIdx)
                    : BlockEntry.AIR;
            if (entry == null || entry.isAir()) {
                normalizedIndices[i] = 0;
                continue;
            }
            Integer mapped = paletteMap.get(entry);
            if (mapped == null) {
                mapped = palette.size();
                palette.add(entry);
                paletteMap.put(entry, mapped);
            }
            normalizedIndices[i] = mapped;
            totalBlocks++;
        }

        ExportMetadata meta = metadata != null
                ? metadata
                : ExportMetadata.create(LitematicaPathRules.DEFAULT_EXPORT_NAME, "", "", MC_1_20_1_DATA_VERSION);

        int bitsPerEntry = LitematicaBitArrayCodec.bitsPerEntryForPalette(palette.size());
        long[] packedStates = LitematicaBitArrayCodec.pack(normalizedIndices, bitsPerEntry);

        NbtCompound root = new NbtCompound();
        root.putInt("Version", FORMAT_VERSION_V6);
        root.putInt("SubVersion", SUB_VERSION_V6);
        root.putInt("MinecraftDataVersion", meta.minecraftDataVersion());

        NbtCompound metaTag = new NbtCompound();
        metaTag.putString("Name", meta.name());
        metaTag.putString("Author", meta.author());
        metaTag.putString("Description", meta.description());
        metaTag.putInt("RegionCount", 1);
        metaTag.putInt("TotalBlocks", totalBlocks);
        metaTag.putInt("TotalVolume", volume);
        metaTag.putLong("TimeCreated", meta.timeCreatedMs());
        metaTag.putLong("TimeModified", meta.timeModifiedMs());
        metaTag.put("EnclosingSize", xyzCompound(width, height, depth));
        root.put("Metadata", metaTag);

        NbtList paletteNbt = new NbtList();
        for (BlockEntry entry : palette) {
            paletteNbt.add(entry.toNbt());
        }

        NbtCompound regionTag = new NbtCompound();
        regionTag.put("Position", xyzCompound(0, 0, 0));
        regionTag.put("Size", xyzCompound(width, height, depth));
        regionTag.put("BlockStatePalette", paletteNbt);
        regionTag.putLongArray("BlockStates", packedStates);
        regionTag.put("TileEntities", new NbtList());
        regionTag.put("Entities", new NbtList());
        regionTag.put("PendingBlockTicks", new NbtList());
        regionTag.put("PendingFluidTicks", new NbtList());

        NbtCompound regions = new NbtCompound();
        regions.put(meta.name(), regionTag);
        root.put("Regions", regions);
        return root;
    }

    /**
     * Reads metadata and enclosing bounds cheaply without allocating large merged voxel arrays.
     */
    public static Summary inspect(NbtCompound root) {
        if (root == null || root.isEmpty()) {
            return new Summary(Status.INVALID_NBT, 0, 0, 0, 0, 0, 0, 0L, 0, "", "", "", "Empty NBT");
        }
        int version = root.getInt("Version");
        int subVersion = root.getInt("SubVersion");
        Status verStatus = checkFormatVersion(version);
        if (verStatus != Status.OK) {
            return new Summary(verStatus, version, subVersion, 0, 0, 0, 0, 0L, 0, "", "", "",
                    "Version=" + version);
        }

        NbtCompound meta = root.contains("Metadata", NbtElement.COMPOUND_TYPE)
                ? root.getCompound("Metadata")
                : new NbtCompound();
        String name = meta.getString("Name");
        String author = meta.getString("Author");
        String desc = meta.getString("Description");

        List<ParsedRegionBounds> regions = collectRegionBounds(root);
        if (regions == null) {
            return new Summary(Status.INVALID_REGION_SIZE, version, subVersion, 0, 0, 0, 0, 0L, 0,
                    name, author, desc, "Invalid region Size (zero)");
        }
        if (regions.isEmpty()) {
            return new Summary(Status.NO_REGIONS, version, subVersion, 0, 0, 0, 0, 0L, 0,
                    name, author, desc, "No regions found");
        }

        int[] box = enclosingBox(regions);
        int w = box[0];
        int h = box[1];
        int d = box[2];
        long totalVol = (long) w * h * d;
        int nonAir = meta.contains("TotalBlocks", NbtElement.NUMBER_TYPE)
                ? Math.max(0, meta.getInt("TotalBlocks"))
                : -1;
        if (nonAir < 0 && totalVol > 0 && totalVol <= MAX_INSPECT_VOLUME) {
            nonAir = countNonAirApprox(regions);
        }
        if (nonAir < 0) {
            nonAir = 0;
        }
        return new Summary(Status.OK, version, subVersion, regions.size(), w, h, d, totalVol, nonAir,
                name, author, desc, "");
    }

    /**
     * Decodes a Version 5/6 {@code .litematic} compound, normalizing negative region sizes,
     * merging multi-region layouts, ignoring tile-entity/entity NBT, and stripping excluded block IDs.
     */
    public static DecodeResult decode(
            NbtCompound root,
            Predicate<String> excludedBlockIdFilter,
            int maxEdge,
            int maxVolume
    ) {
        if (root == null || root.isEmpty()) {
            return DecodeResult.fail(Status.INVALID_NBT, "Empty NBT");
        }
        int version = root.getInt("Version");
        int subVersion = root.getInt("SubVersion");
        Status verStatus = checkFormatVersion(version);
        if (verStatus != Status.OK) {
            return DecodeResult.fail(verStatus, String.valueOf(version));
        }

        NbtCompound meta = root.contains("Metadata", NbtElement.COMPOUND_TYPE)
                ? root.getCompound("Metadata")
                : new NbtCompound();
        String name = meta.getString("Name");
        String author = meta.getString("Author");
        String desc = meta.getString("Description");

        List<ParsedRegionBounds> regions = collectRegionBounds(root);
        if (regions == null) {
            return DecodeResult.fail(Status.INVALID_REGION_SIZE, "Region size axis cannot be 0");
        }
        if (regions.isEmpty()) {
            return DecodeResult.fail(Status.NO_REGIONS, "No regions found");
        }

        int globalMinX = Integer.MAX_VALUE, globalMinY = Integer.MAX_VALUE, globalMinZ = Integer.MAX_VALUE;
        int globalMaxX = Integer.MIN_VALUE, globalMaxY = Integer.MIN_VALUE, globalMaxZ = Integer.MIN_VALUE;
        for (ParsedRegionBounds r : regions) {
            if (r.minX < globalMinX) globalMinX = r.minX;
            if (r.minY < globalMinY) globalMinY = r.minY;
            if (r.minZ < globalMinZ) globalMinZ = r.minZ;
            if (r.maxX > globalMaxX) globalMaxX = r.maxX;
            if (r.maxY > globalMaxY) globalMaxY = r.maxY;
            if (r.maxZ > globalMaxZ) globalMaxZ = r.maxZ;
        }

        long widthL = (long) globalMaxX - globalMinX + 1L;
        long heightL = (long) globalMaxY - globalMinY + 1L;
        long depthL = (long) globalMaxZ - globalMinZ + 1L;
        long maxSide = Math.max(widthL, Math.max(heightL, depthL));
        if (maxEdge > 0 && maxSide > maxEdge) {
            return DecodeResult.fail(Status.EDGE_TOO_LARGE, maxSide + " > " + maxEdge);
        }
        if (widthL <= 0 || heightL <= 0 || depthL <= 0) {
            return DecodeResult.fail(Status.INVALID_REGION_SIZE, "Overflowed enclosing bounds");
        }
        long totalVolL = widthL * heightL * depthL;
        if (maxVolume > 0 && totalVolL > maxVolume) {
            return DecodeResult.fail(Status.VOLUME_TOO_LARGE, totalVolL + " > " + maxVolume);
        }
        if (totalVolL > Integer.MAX_VALUE) {
            return DecodeResult.fail(Status.VOLUME_TOO_LARGE, String.valueOf(totalVolL));
        }

        int totalW = (int) widthL;
        int totalH = (int) heightL;
        int totalD = (int) depthL;
        int[] mergedIndices = new int[(int) totalVolL];
        List<BlockEntry> mergedPalette = new ArrayList<>();
        Map<BlockEntry, Integer> paletteMap = new HashMap<>();
        mergedPalette.add(BlockEntry.AIR);
        paletteMap.put(BlockEntry.AIR, 0);

        int skippedExcluded = 0;

        for (ParsedRegionBounds r : regions) {
            long rVolL = r.volume();
            if (rVolL <= 0 || rVolL > Integer.MAX_VALUE) {
                return DecodeResult.fail(Status.VOLUME_TOO_LARGE, "Region " + r.key + " volume invalid");
            }
            int rVol = (int) rVolL;

            NbtList palList = r.tag.getList("BlockStatePalette", NbtElement.COMPOUND_TYPE);
            if (palList.isEmpty()) {
                continue;
            }
            int[] localToGlobalPal = new int[palList.size()];
            boolean[] localExcluded = new boolean[palList.size()];
            for (int p = 0; p < palList.size(); p++) {
                BlockEntry entry = BlockEntry.fromNbt(palList.getCompound(p));
                if (entry.isAir()) {
                    localToGlobalPal[p] = 0;
                    continue;
                }
                if (excludedBlockIdFilter != null && excludedBlockIdFilter.test(entry.id())) {
                    localToGlobalPal[p] = 0;
                    localExcluded[p] = true;
                    continue;
                }
                Integer globalIdx = paletteMap.get(entry);
                if (globalIdx == null) {
                    globalIdx = mergedPalette.size();
                    mergedPalette.add(entry);
                    paletteMap.put(entry, globalIdx);
                }
                localToGlobalPal[p] = globalIdx;
            }

            long[] rawLongs = r.tag.getLongArray("BlockStates");
            int bits = LitematicaBitArrayCodec.bitsPerEntryForPalette(palList.size());
            int[] unpacked;
            try {
                unpacked = LitematicaBitArrayCodec.unpack(rawLongs, bits, rVol);
            } catch (IllegalArgumentException ex) {
                return DecodeResult.fail(Status.INVALID_NBT, "Region " + r.key + ": " + ex.getMessage());
            }

            for (int ly = 0; ly < r.absY; ly++) {
                int dy = r.minY + ly - globalMinY;
                for (int lz = 0; lz < r.absZ; lz++) {
                    int dz = r.minZ + lz - globalMinZ;
                    for (int lx = 0; lx < r.absX; lx++) {
                        int dx = r.minX + lx - globalMinX;
                        int srcIdx = LitematicaBitArrayCodec.linearIndex(lx, ly, lz, r.absX, r.absZ);
                        int localPal = unpacked[srcIdx];
                        if (localPal < 0 || localPal >= localToGlobalPal.length) {
                            continue;
                        }
                        if (localExcluded[localPal]) {
                            skippedExcluded++;
                            mergedIndices[LitematicaBitArrayCodec.linearIndex(dx, dy, dz, totalW, totalD)] = 0;
                            continue;
                        }
                        int mappedPal = localToGlobalPal[localPal];
                        mergedIndices[LitematicaBitArrayCodec.linearIndex(dx, dy, dz, totalW, totalD)] = mappedPal;
                    }
                }
            }
        }

        int nonAirCount = 0;
        for (int idx : mergedIndices) {
            if (idx > 0) {
                nonAirCount++;
            }
        }
        if (nonAirCount <= 0) {
            return DecodeResult.fail(Status.EMPTY_BUILD, "No non-air safe blocks");
        }

        return new DecodeResult(
                Status.OK,
                new DecodedSchematic(
                        version,
                        subVersion,
                        name,
                        author,
                        desc,
                        totalW,
                        totalH,
                        totalD,
                        nonAirCount,
                        skippedExcluded,
                        List.copyOf(mergedPalette),
                        mergedIndices
                ),
                ""
        );
    }

    /**
     * Convenience wrapper encoding a decoded schematic's flat indices into NeuroLink's RLE format.
     */
    public static byte[] encodeIndicesRle(DecodedSchematic decoded) {
        return SpatialImprintRules.encodePaletteIndices(decoded.indices());
    }

    private static Status checkFormatVersion(int version) {
        if (version == FORMAT_VERSION_V5 || version == FORMAT_VERSION_V6) {
            return Status.OK;
        }
        if (version >= 7) {
            return Status.VERSION_TOO_NEW;
        }
        return Status.UNSUPPORTED_VERSION;
    }

    private static List<ParsedRegionBounds> collectRegionBounds(NbtCompound root) {
        if (!root.contains("Regions", NbtElement.COMPOUND_TYPE)) {
            return List.of();
        }
        NbtCompound regionsTag = root.getCompound("Regions");
        List<ParsedRegionBounds> out = new ArrayList<>();
        for (String key : regionsTag.getKeys()) {
            if (!regionsTag.contains(key, NbtElement.COMPOUND_TYPE)) {
                continue;
            }
            NbtCompound rTag = regionsTag.getCompound(key);
            if (!rTag.contains("Size", NbtElement.COMPOUND_TYPE)) {
                return null;
            }
            NbtCompound pos = rTag.contains("Position", NbtElement.COMPOUND_TYPE)
                    ? rTag.getCompound("Position")
                    : new NbtCompound();
            NbtCompound size = rTag.getCompound("Size");
            int px = pos.getInt("x");
            int py = pos.getInt("y");
            int pz = pos.getInt("z");
            int sx = size.getInt("x");
            int sy = size.getInt("y");
            int sz = size.getInt("z");
            if (sx == 0 || sy == 0 || sz == 0) {
                return null;
            }
            int minX = sx < 0 ? px + sx + 1 : px;
            int maxX = sx < 0 ? px : px + sx - 1;
            int minY = sy < 0 ? py + sy + 1 : py;
            int maxY = sy < 0 ? py : py + sy - 1;
            int minZ = sz < 0 ? pz + sz + 1 : pz;
            int maxZ = sz < 0 ? pz : pz + sz - 1;
            out.add(new ParsedRegionBounds(
                    key, rTag,
                    minX, minY, minZ,
                    maxX, maxY, maxZ,
                    Math.abs(sx), Math.abs(sy), Math.abs(sz)
            ));
        }
        return out;
    }

    private static int[] enclosingBox(List<ParsedRegionBounds> regions) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (ParsedRegionBounds r : regions) {
            if (r.minX < minX) minX = r.minX;
            if (r.minY < minY) minY = r.minY;
            if (r.minZ < minZ) minZ = r.minZ;
            if (r.maxX > maxX) maxX = r.maxX;
            if (r.maxY > maxY) maxY = r.maxY;
            if (r.maxZ > maxZ) maxZ = r.maxZ;
        }
        long w = Math.max(1L, (long) maxX - minX + 1L);
        long h = Math.max(1L, (long) maxY - minY + 1L);
        long d = Math.max(1L, (long) maxZ - minZ + 1L);
        return new int[]{
                (int) Math.min(Integer.MAX_VALUE, w),
                (int) Math.min(Integer.MAX_VALUE, h),
                (int) Math.min(Integer.MAX_VALUE, d)
        };
    }

    private static int countNonAirApprox(List<ParsedRegionBounds> regions) {
        int count = 0;
        for (ParsedRegionBounds r : regions) {
            long vol = r.volume();
            if (vol <= 0 || vol > MAX_INSPECT_VOLUME) {
                continue;
            }
            NbtList pal = r.tag.getList("BlockStatePalette", NbtElement.COMPOUND_TYPE);
            if (pal.isEmpty()) {
                continue;
            }
            boolean[] isAir = new boolean[pal.size()];
            for (int i = 0; i < pal.size(); i++) {
                isAir[i] = BlockEntry.fromNbt(pal.getCompound(i)).isAir();
            }
            try {
                int bits = LitematicaBitArrayCodec.bitsPerEntryForPalette(pal.size());
                int[] unpacked = LitematicaBitArrayCodec.unpack(r.tag.getLongArray("BlockStates"), bits, (int) vol);
                for (int idx : unpacked) {
                    if (idx >= 0 && idx < isAir.length && !isAir[idx]) {
                        count++;
                    }
                }
            } catch (IllegalArgumentException ignored) {
                // Skip malformed preview region cleanly
            }
        }
        return count;
    }

    private static NbtCompound xyzCompound(int x, int y, int z) {
        NbtCompound c = new NbtCompound();
        c.putInt("x", x);
        c.putInt("y", y);
        c.putInt("z", z);
        return c;
    }

    private static final class BoundedInputStream extends InputStream {
        private final InputStream delegate;
        private long remaining;

        BoundedInputStream(InputStream delegate, long maxBytes) {
            this.delegate = delegate;
            this.remaining = maxBytes;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                throw new IOException("Compressed NBT exceeds maximum uncompressed size");
            }
            int b = delegate.read();
            if (b >= 0) {
                remaining--;
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) {
                throw new IOException("Compressed NBT exceeds maximum uncompressed size");
            }
            int allowed = (int) Math.min(len, remaining);
            int n = delegate.read(b, off, allowed);
            if (n > 0) {
                remaining -= n;
            }
            return n;
        }
    }
}
