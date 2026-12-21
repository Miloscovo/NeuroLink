package com.neurolink.logic.litematica;

/**
 * Pure cross-64-bit-boundary packed bit-array codec matching Litematica's pre-rewrite
 * {@code LitematicaBitArray} layout for Minecraft 1.20.1 (Version 5/6 {@code .litematic} files).
 *
 * <p>Unlike vanilla 1.16+ non-spanning {@code PackedIntegerArray}, Litematica packs entries tightly
 * across adjacent {@code long} elements using linear index order {@code (y * sizeZ + z) * sizeX + x}.
 */
public final class LitematicaBitArrayCodec {
    private LitematicaBitArrayCodec() {
    }

    /**
     * Mirrors {@code Math.max(2, 32 - Integer.numberOfLeadingZeros(paletteSize - 1))}.
     */
    public static int bitsPerEntryForPalette(int paletteSize) {
        int clamped = Math.max(1, paletteSize);
        return Math.max(2, 32 - Integer.numberOfLeadingZeros(clamped - 1));
    }

    public static int requiredLongCount(int volume, int bitsPerEntry) {
        validateParams(volume, bitsPerEntry);
        if (volume == 0) {
            return 0;
        }
        long totalBits = (long) volume * bitsPerEntry;
        long longs = (totalBits + 63L) / 64L;
        if (longs > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Packed bit array exceeds Java array limit: " + longs);
        }
        return (int) longs;
    }

    public static int linearIndex(int x, int y, int z, int sizeX, int sizeZ) {
        return (y * sizeZ + z) * sizeX + x;
    }

    public static long[] pack(int[] indices, int bitsPerEntry) {
        if (indices == null) {
            throw new IllegalArgumentException("indices cannot be null");
        }
        int volume = indices.length;
        validateParams(volume, bitsPerEntry);
        if (volume == 0) {
            return new long[0];
        }
        long maxEntryValue = entryMask(bitsPerEntry);
        long[] longArray = new long[requiredLongCount(volume, bitsPerEntry)];
        for (int i = 0; i < volume; i++) {
            long value = indices[i] & maxEntryValue;
            long startBit = (long) i * bitsPerEntry;
            int startArrIndex = (int) (startBit >>> 6);
            int endArrIndex = (int) (((long) (i + 1) * bitsPerEntry - 1L) >>> 6);
            int startBitOffset = (int) (startBit & 63L);

            longArray[startArrIndex] = (longArray[startArrIndex] & ~(maxEntryValue << startBitOffset))
                    | (value << startBitOffset);
            if (startArrIndex != endArrIndex) {
                int endBitOffset = 64 - startBitOffset;
                int spillBits = bitsPerEntry - endBitOffset;
                longArray[endArrIndex] = ((longArray[endArrIndex] >>> spillBits) << spillBits)
                        | (value >>> endBitOffset);
            }
        }
        return longArray;
    }

    public static int[] unpack(long[] longArray, int bitsPerEntry, int volume) {
        validateParams(volume, bitsPerEntry);
        if (volume == 0) {
            return new int[0];
        }
        int required = requiredLongCount(volume, bitsPerEntry);
        if (longArray == null || longArray.length < required) {
            throw new IllegalArgumentException(
                    "BlockStates long[] length " + (longArray == null ? 0 : longArray.length)
                            + " is shorter than required " + required
                            + " for volume=" + volume + ", bits=" + bitsPerEntry
            );
        }
        long maxEntryValue = entryMask(bitsPerEntry);
        int[] indices = new int[volume];
        for (int i = 0; i < volume; i++) {
            long startBit = (long) i * bitsPerEntry;
            int startArrIndex = (int) (startBit >>> 6);
            int endArrIndex = (int) (((long) (i + 1) * bitsPerEntry - 1L) >>> 6);
            int startBitOffset = (int) (startBit & 63L);

            if (startArrIndex == endArrIndex) {
                indices[i] = (int) ((longArray[startArrIndex] >>> startBitOffset) & maxEntryValue);
            } else {
                int endBitOffset = 64 - startBitOffset;
                indices[i] = (int) (((longArray[startArrIndex] >>> startBitOffset)
                        | (longArray[endArrIndex] << endBitOffset)) & maxEntryValue);
            }
        }
        return indices;
    }

    private static long entryMask(int bitsPerEntry) {
        return bitsPerEntry == 32 ? 0xFFFF_FFFFL : ((1L << bitsPerEntry) - 1L);
    }

    private static void validateParams(int volume, int bitsPerEntry) {
        if (volume < 0) {
            throw new IllegalArgumentException("volume must be >= 0, got " + volume);
        }
        if (bitsPerEntry < 1 || bitsPerEntry > 32) {
            throw new IllegalArgumentException("bitsPerEntry must be in [1, 32], got " + bitsPerEntry);
        }
    }
}
