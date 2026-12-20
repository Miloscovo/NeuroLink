package com.neurolink.logic.litematica;

import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.BlockEntry;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.DecodeResult;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.DecodedSchematic;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.ExportMetadata;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.Status;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.Summary;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LitematicaSchematicCodecTest {

    @Test
    void encodesValidV6RootStructureWithEmptyEntityAndTickLists() throws IOException {
        BlockEntry stone = new BlockEntry("minecraft:stone", Map.of());
        BlockEntry stair = new BlockEntry("minecraft:oak_stairs", Map.of("facing", "north", "half", "bottom"));
        List<BlockEntry> palette = List.of(BlockEntry.AIR, stone, stair);

        int w = 3, h = 2, d = 2;
        int[] indices = new int[w * h * d];
        indices[LitematicaBitArrayCodec.linearIndex(0, 0, 0, w, d)] = 1;
        indices[LitematicaBitArrayCodec.linearIndex(2, 1, 1, w, d)] = 2;

        ExportMetadata meta = new ExportMetadata("TestHouse", "Steve", "Unit test", 100L, 200L, 3465);
        NbtCompound root = LitematicaSchematicCodec.encodeV6(w, h, d, palette, indices, meta);

        assertEquals(6, root.getInt("Version"));
        assertEquals(1, root.getInt("SubVersion"));
        assertEquals(3465, root.getInt("MinecraftDataVersion"));

        NbtCompound metaTag = root.getCompound("Metadata");
        assertEquals("TestHouse", metaTag.getString("Name"));
        assertEquals("Steve", metaTag.getString("Author"));
        assertEquals("Unit test", metaTag.getString("Description"));
        assertEquals(1, metaTag.getInt("RegionCount"));
        assertEquals(2, metaTag.getInt("TotalBlocks"));
        assertEquals(12, metaTag.getInt("TotalVolume"));
        assertEquals(100L, metaTag.getLong("TimeCreated"));
        assertEquals(200L, metaTag.getLong("TimeModified"));
        NbtCompound enc = metaTag.getCompound("EnclosingSize");
        assertEquals(3, enc.getInt("x"));
        assertEquals(2, enc.getInt("y"));
        assertEquals(2, enc.getInt("z"));

        NbtCompound region = root.getCompound("Regions").getCompound("TestHouse");
        assertEquals(0, region.getList("TileEntities", NbtElement.COMPOUND_TYPE).size());
        assertEquals(0, region.getList("Entities", NbtElement.COMPOUND_TYPE).size());
        assertEquals(0, region.getList("PendingBlockTicks", NbtElement.COMPOUND_TYPE).size());
        assertEquals(0, region.getList("PendingFluidTicks", NbtElement.COMPOUND_TYPE).size());

        // GZip round-trip
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        LitematicaSchematicCodec.writeCompressed(root, baos);
        NbtCompound reread = LitematicaSchematicCodec.readCompressedSafe(new ByteArrayInputStream(baos.toByteArray()));

        DecodeResult res = LitematicaSchematicCodec.decode(reread, null, 24, 13824);
        assertTrue(res.isOk());
        DecodedSchematic s = res.schematic();
        assertEquals(3, s.width());
        assertEquals(2, s.height());
        assertEquals(2, s.depth());
        assertEquals(2, s.nonAirCount());
        assertEquals(stone, s.entryAt(0, 0, 0));
        assertEquals(stair, s.entryAt(2, 1, 1));
        assertEquals(BlockEntry.AIR, s.entryAt(1, 0, 0));
    }

    @Test
    void trimNonAirCropsEmptyPaddingAndRejectsAllAir() {
        BlockEntry planks = new BlockEntry("minecraft:oak_planks", Map.of());
        int w = 5, h = 4, d = 5;
        int[] empty = new int[w * h * d];
        assertNull(LitematicaSchematicCodec.trimNonAir(w, h, d, List.of(BlockEntry.AIR, planks), empty, "a", "b", "c"));

        int[] grid = new int[w * h * d];
        grid[LitematicaBitArrayCodec.linearIndex(1, 2, 1, w, d)] = 1;
        grid[LitematicaBitArrayCodec.linearIndex(3, 3, 2, w, d)] = 1;
        DecodedSchematic trimmed = LitematicaSchematicCodec.trimNonAir(
                w, h, d, List.of(BlockEntry.AIR, planks), grid, "Trim", "Alex", "Desc"
        );
        assertNotNull(trimmed);
        assertEquals(3, trimmed.width());
        assertEquals(2, trimmed.height());
        assertEquals(2, trimmed.depth());
        assertEquals(2, trimmed.nonAirCount());
        assertEquals(planks, trimmed.entryAt(0, 0, 0));
        assertEquals(planks, trimmed.entryAt(2, 1, 1));
    }

    @Test
    void mergesMultiRegionAndNormalizesNegativeSizesAndFiltersExcludedBlocks() {
        NbtCompound root = new NbtCompound();
        root.putInt("Version", 6);
        root.putInt("SubVersion", 1);

        // Region A: pos=(2,0,0), size=(-3,2,2) -> covers X=[0..2], Y=[0..1], Z=[0..1]
        NbtList palA = new NbtList();
        palA.add(BlockEntry.AIR.toNbt());
        palA.add(new BlockEntry("minecraft:stone", Map.of()).toNbt());
        palA.add(new BlockEntry("minecraft:bedrock", Map.of()).toNbt());
        int[] idxA = new int[3 * 2 * 2];
        idxA[LitematicaBitArrayCodec.linearIndex(0, 0, 0, 3, 2)] = 1; // merged (0, 0, 0)
        idxA[LitematicaBitArrayCodec.linearIndex(2, 1, 1, 3, 2)] = 2; // excluded bedrock at merged (2, 1, 1)

        NbtCompound regA = new NbtCompound();
        regA.put("Position", xyz(2, 0, 0));
        regA.put("Size", xyz(-3, 2, 2));
        regA.put("BlockStatePalette", palA);
        regA.putLongArray("BlockStates", LitematicaBitArrayCodec.pack(idxA, 2));
        // Fake non-empty entity/tile entity payloads that must be ignored on import
        NbtList fakeTe = new NbtList();
        NbtCompound chestTe = new NbtCompound();
        chestTe.putString("id", "minecraft:chest");
        fakeTe.add(chestTe);
        regA.put("TileEntities", fakeTe);

        // Region B: pos=(3,0,-1), size=(2,-2,2) -> covers X=[3..4], Y=[-1..0], Z=[-1..0]
        NbtList palB = new NbtList();
        palB.add(BlockEntry.AIR.toNbt());
        palB.add(new BlockEntry("minecraft:glass", Map.of()).toNbt());
        int[] idxB = new int[2 * 2 * 2];
        idxB[LitematicaBitArrayCodec.linearIndex(1, 0, 0, 2, 2)] = 1; // world (4, -1, -1) -> merged (4, 0, 0)

        NbtCompound regB = new NbtCompound();
        regB.put("Position", xyz(3, 0, -1));
        regB.put("Size", xyz(2, -2, 2));
        regB.put("BlockStatePalette", palB);
        regB.putLongArray("BlockStates", LitematicaBitArrayCodec.pack(idxB, 2));

        NbtCompound regions = new NbtCompound();
        regions.put("A", regA);
        regions.put("B", regB);
        root.put("Regions", regions);

        // Merged bounds: X=[0..4] (5), Y=[-1..1] (3), Z=[-1..1] (3)
        Summary summary = LitematicaSchematicCodec.inspect(root);
        assertTrue(summary.isReadable());
        assertEquals(2, summary.regionCount());
        assertEquals(5, summary.width());
        assertEquals(3, summary.height());
        assertEquals(3, summary.depth());

        DecodeResult res = LitematicaSchematicCodec.decode(
                root,
                id -> SpatialImprintRules.isExcludedBlockId(Identifier.tryParse(id)),
                16,
                4096
        );
        assertTrue(res.isOk());
        DecodedSchematic s = res.schematic();
        assertEquals(5, s.width());
        assertEquals(3, s.height());
        assertEquals(3, s.depth());
        assertEquals(2, s.nonAirCount());
        assertEquals(1, s.skippedExcludedCount());
        // Region A world (0,0,0) -> merged (0, 1, 1)
        assertEquals("minecraft:stone", s.entryAt(0, 1, 1).id());
        // Region A bedrock world (2,1,1) -> merged (2, 2, 2) filtered out to air
        assertTrue(s.entryAt(2, 2, 2).isAir());
        // Region B world (4,-1,-1) -> merged (4, 0, 0)
        assertEquals("minecraft:glass", s.entryAt(4, 0, 0).id());
    }

    @Test
    void rejectsV7AndUnsupportedVersionsAndEnforcesSizeCaps() {
        NbtCompound v7 = new NbtCompound();
        v7.putInt("Version", 7);
        assertEquals(Status.VERSION_TOO_NEW, LitematicaSchematicCodec.inspect(v7).status());
        assertEquals(Status.VERSION_TOO_NEW, LitematicaSchematicCodec.decode(v7, null, 24, 13824).status());

        NbtCompound v4 = new NbtCompound();
        v4.putInt("Version", 4);
        assertEquals(Status.UNSUPPORTED_VERSION, LitematicaSchematicCodec.inspect(v4).status());

        // Oversized check without allocating full array
        NbtCompound big = new NbtCompound();
        big.putInt("Version", 6);
        NbtCompound reg = new NbtCompound();
        reg.put("Position", xyz(0, 0, 0));
        reg.put("Size", xyz(20, 5, 5));
        reg.put("BlockStatePalette", new NbtList());
        NbtCompound regions = new NbtCompound();
        regions.put("Big", reg);
        big.put("Regions", regions);
        assertEquals(Status.EDGE_TOO_LARGE, LitematicaSchematicCodec.decode(big, null, 16, 4096).status());
    }

    @Test
    void sanitizesFilenamesAndBlocksPathTraversal(@TempDir Path tempDir) {
        assertEquals("my_house", LitematicaPathRules.sanitizeExportBaseName("my house.litematic"));
        assertEquals("etc_passwd", LitematicaPathRules.sanitizeExportBaseName("../../etc/passwd"));
        assertEquals("evil_name", LitematicaPathRules.sanitizeExportBaseName("..\\evil:name?*"));
        assertEquals(LitematicaPathRules.DEFAULT_EXPORT_NAME, LitematicaPathRules.sanitizeExportBaseName("CON"));
        assertEquals(LitematicaPathRules.DEFAULT_EXPORT_NAME, LitematicaPathRules.sanitizeExportBaseName("   ..  "));

        assertNotNull(LitematicaPathRules.resolveSafeRelativeImportPath(tempDir, "neurolink/house"));
        assertNotNull(LitematicaPathRules.resolveSafeRelativeImportPath(tempDir, "castle.litematic"));
        assertNull(LitematicaPathRules.resolveSafeRelativeImportPath(tempDir, "../secret.litematic"));
        assertNull(LitematicaPathRules.resolveSafeRelativeImportPath(tempDir, "sub/../../secret.litematic"));
        assertNull(LitematicaPathRules.resolveSafeRelativeImportPath(tempDir, "/etc/passwd.litematic"));
        assertNull(LitematicaPathRules.resolveSafeRelativeImportPath(tempDir, "C:\\Windows\\test.litematic"));
        assertEquals("base_2", LitematicaPathRules.withNumericSuffix("base", 2));
    }

    @Test
    void chunkerAndWireCodecRoundTripAndRejectOutOfOrder() throws IOException {
        BlockEntry oak = new BlockEntry("minecraft:oak_planks", Map.of());
        DecodedSchematic original = new DecodedSchematic(
                6, 1, "ChunkTest", "Alex", "Desc",
                2, 2, 2, 2, 0,
                List.of(BlockEntry.AIR, oak),
                new int[]{1, 0, 0, 0, 0, 0, 0, 1}
        );
        byte[] wire = LitematicaTransferCodec.encodeDecodedSchematic("ChunkTest", original);
        byte[][] chunks = LitematicaTransferChunker.split(wire, 16);
        assertTrue(chunks.length > 1);

        LitematicaTransferChunker.Reassembler re = new LitematicaTransferChunker.Reassembler(7, chunks.length);
        for (int i = 0; i < chunks.length; i++) {
            boolean done = re.accept(i, chunks[i]);
            assertEquals(i == chunks.length - 1, done);
        }
        byte[] rebuilt = re.finish();
        assertArrayEquals(wire, rebuilt);

        LitematicaTransferCodec.TransferPayload payload = LitematicaTransferCodec.decode(rebuilt);
        assertEquals("ChunkTest", payload.name());
        assertEquals(2, payload.width());
        assertEquals(2, payload.nonAirCount());
        assertFalse(payload.palette().isEmpty());

        LitematicaTransferChunker.Reassembler bad = new LitematicaTransferChunker.Reassembler(1, 2);
        assertThrows(IllegalStateException.class, () -> bad.accept(1, new byte[1]));
    }

    private static NbtCompound xyz(int x, int y, int z) {
        NbtCompound c = new NbtCompound();
        c.putInt("x", x);
        c.putInt("y", y);
        c.putInt("z", z);
        return c;
    }
}
