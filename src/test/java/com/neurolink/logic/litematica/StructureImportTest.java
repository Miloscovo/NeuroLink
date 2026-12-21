package com.neurolink.logic.litematica;

import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StructureImportTest {
    @Test void readsSparseVanillaAndStripsEntityData() throws Exception {
        var raw=StringNbtReader.parse("""
                {size:[2,1,1],palette:[{Name:"minecraft:stone"}],
                blocks:[{pos:[1,0,0],state:0,nbt:{CustomName:"secret"}}]}
                """);
        var normalized=StructureImport.normalize("a.nbt",raw);
        assertFalse(normalized.toString().contains("secret"));
        var result=LitematicaSchematicCodec.decode(normalized,id->false,16,4096);
        assertTrue(result.isOk());
        assertEquals(1,result.schematic().nonAirCount());
    }

    @Test void spongeFormatsAndMalformedVarint() throws Exception {
        for (String raw:java.util.List.of("""
                {Width:2s,Height:1s,Length:1s,Palette:{"minecraft:stone":0,"minecraft:air":1},BlockData:[B;1b,0b]}
                ""","""
                {Schematic:{Width:2s,Height:1s,Length:1s,Blocks:{Palette:{"minecraft:stone":0,"minecraft:air":1},Data:[B;1b,0b]}}}
                """)) {
            var root=StringNbtReader.parse(raw);
            var result=LitematicaSchematicCodec.decode(StructureImport.normalize("a.schem",root),id->false,16,4096);
            assertTrue(result.isOk());
            assertEquals(1,result.schematic().nonAirCount());
            assertThrows(IllegalArgumentException.class,()->StructureImport.normalize("a.schem",
                    StringNbtReader.parse(raw.replace("0b]","-128b]"))));
        }
    }
}
