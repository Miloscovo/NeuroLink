package com.neurolink.logic.litematica;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LitematicaBitArrayCodecTest {

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5, 7, 9, 12})
    void packAndUnpackRoundTripAcross64BitBoundaries(int bitsPerEntry) {
        int maxVal = (1 << bitsPerEntry) - 1;
        int volume = 257; // Intentionally non-aligned to 64-bit word boundaries
        int[] expected = new int[volume];
        Random rng = new Random(1337L + bitsPerEntry);
        for (int i = 0; i < volume; i++) {
            if (i % 17 == 0) {
                expected[i] = maxVal;
            } else if (i % 13 == 0) {
                expected[i] = 0;
            } else {
                expected[i] = rng.nextInt(maxVal + 1);
            }
        }

        long[] packed = LitematicaBitArrayCodec.pack(expected, bitsPerEntry);
        int expectedLongs = (int) (((long) volume * bitsPerEntry + 63L) / 64L);
        assertEquals(expectedLongs, packed.length);

        int[] decoded = LitematicaBitArrayCodec.unpack(packed, bitsPerEntry, volume);
        assertArrayEquals(expected, decoded);
    }

    @Test
    void entrySpanningLongBoundaryMatchesLitematicaBitLayout() {
        // With 3 bits per entry, index 21 starts at bit 63:
        // bit 0 goes to word[0] bit 63, bits 1..2 go to word[1] bits 0..1.
        int[] values = new int[24];
        values[21] = 0b101; // low bit = 1, upper two bits = 0b10

        long[] packed = LitematicaBitArrayCodec.pack(values, 3);
        assertEquals(2, packed.length);
        assertEquals(1L, (packed[0] >>> 63) & 1L);
        assertEquals(0b10L, packed[1] & 0b11L);

        int[] decoded = LitematicaBitArrayCodec.unpack(packed, 3, values.length);
        assertArrayEquals(values, decoded);
    }

    @Test
    void bitsPerEntryForPaletteMatchesLitematicaFormula() {
        assertEquals(2, LitematicaBitArrayCodec.bitsPerEntryForPalette(1));
        assertEquals(2, LitematicaBitArrayCodec.bitsPerEntryForPalette(2));
        assertEquals(2, LitematicaBitArrayCodec.bitsPerEntryForPalette(4));
        assertEquals(3, LitematicaBitArrayCodec.bitsPerEntryForPalette(5));
        assertEquals(3, LitematicaBitArrayCodec.bitsPerEntryForPalette(8));
        assertEquals(4, LitematicaBitArrayCodec.bitsPerEntryForPalette(9));
        assertEquals(5, LitematicaBitArrayCodec.bitsPerEntryForPalette(17));
        assertEquals(12, LitematicaBitArrayCodec.bitsPerEntryForPalette(4096));
    }

    @Test
    void linearIndexFollowsYZXOrdering() {
        int sizeX = 5;
        int sizeZ = 4;
        assertEquals(0, LitematicaBitArrayCodec.linearIndex(0, 0, 0, sizeX, sizeZ));
        assertEquals(3, LitematicaBitArrayCodec.linearIndex(3, 0, 0, sizeX, sizeZ));
        assertEquals(sizeX, LitematicaBitArrayCodec.linearIndex(0, 0, 1, sizeX, sizeZ));
        assertEquals(sizeX * sizeZ, LitematicaBitArrayCodec.linearIndex(0, 1, 0, sizeX, sizeZ));
        assertEquals((2 * sizeZ + 3) * sizeX + 4, LitematicaBitArrayCodec.linearIndex(4, 2, 3, sizeX, sizeZ));
    }

    @Test
    void rejectsTruncatedBlockStatesArray() {
        assertThrows(IllegalArgumentException.class,
                () -> LitematicaBitArrayCodec.unpack(new long[1], 5, 20));
    }
}
