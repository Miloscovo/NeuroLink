package com.neurolink.logic.litematica;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Pure byte-chunking splitter and bounded reassembler for transporting compressed schematic payloads
 * safely below Minecraft 1.20.1's C2S custom payload ceiling (32,767 bytes).
 */
public final class LitematicaTransferChunker {
    public static final int DEFAULT_CHUNK_SIZE = 24_000;
    public static final int MAX_TRANSFER_BYTES = 8 * 1024 * 1024;
    public static final int MAX_CHUNKS_PER_TRANSFER = (MAX_TRANSFER_BYTES + DEFAULT_CHUNK_SIZE - 1) / DEFAULT_CHUNK_SIZE + 8;

    private LitematicaTransferChunker() {
    }

    public static byte[][] split(byte[] payload, int chunkSize) {
        if (chunkSize <= 0) {
            throw new IllegalArgumentException("chunkSize must be > 0");
        }
        if (payload == null || payload.length == 0) {
            return new byte[][]{new byte[0]};
        }
        if (payload.length > MAX_TRANSFER_BYTES) {
            throw new IllegalArgumentException("Payload exceeds max transfer size: " + payload.length);
        }
        int count = (payload.length + chunkSize - 1) / chunkSize;
        byte[][] chunks = new byte[count][];
        for (int i = 0; i < count; i++) {
            int start = i * chunkSize;
            int end = Math.min(payload.length, start + chunkSize);
            chunks[i] = Arrays.copyOfRange(payload, start, end);
        }
        return chunks;
    }

    /**
     * Stateful sequential chunk accumulator with strict count and total-byte caps.
     */
    public static final class Reassembler {
        private final int transferId;
        private final int totalChunks;
        private final int maxTotalBytes;
        private int nextIndex = 0;
        private int totalBytes = 0;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        public Reassembler(int transferId, int totalChunks) {
            this(transferId, totalChunks, MAX_TRANSFER_BYTES);
        }

        public Reassembler(int transferId, int totalChunks, int maxTotalBytes) {
            if (totalChunks < 1 || totalChunks > MAX_CHUNKS_PER_TRANSFER) {
                throw new IllegalArgumentException("Invalid totalChunks: " + totalChunks);
            }
            this.transferId = transferId;
            this.totalChunks = totalChunks;
            this.maxTotalBytes = Math.max(1, maxTotalBytes);
        }

        public int transferId() {
            return transferId;
        }

        public int totalChunks() {
            return totalChunks;
        }

        /**
         * Appends chunk {@code chunkIndex}. Returns {@code true} when all chunks are received.
         * Throws {@link IllegalStateException} on out-of-order chunks or size limit violations.
         */
        public boolean accept(int chunkIndex, byte[] chunkData) {
            if (chunkIndex != nextIndex) {
                throw new IllegalStateException("Unexpected chunk index " + chunkIndex + ", expected " + nextIndex);
            }
            int len = chunkData == null ? 0 : chunkData.length;
            if (len < 0 || totalBytes + len > maxTotalBytes) {
                throw new IllegalStateException("Transfer exceeds byte limit " + maxTotalBytes);
            }
            if (len > 0) {
                out.write(chunkData, 0, len);
                totalBytes += len;
            }
            nextIndex++;
            return nextIndex >= totalChunks;
        }

        public byte[] finish() {
            if (nextIndex != totalChunks) {
                throw new IllegalStateException("Transfer incomplete: " + nextIndex + "/" + totalChunks);
            }
            return out.toByteArray();
        }
    }
}
