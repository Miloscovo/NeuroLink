package com.neurolink.logic.aibuild;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.NbtCompound;

/**
 * Lightweight bounded in-memory undo stack storing palette-compressed reproduction-zone snapshots
 * (up to {@link #MAX_DEPTH} steps per player).
 */
public final class AiUndoStack<T> {
    public static final int MAX_DEPTH = 3;

    public record Snapshot<T>(
            boolean hadActiveBuild,
            int renderedVersion,
            int activeOriginX,
            int activeOriginY,
            int activeOriginZ,
            int activeWidth,
            int activeHeight,
            int activeDepth,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth,
            List<T> palette,
            int[] indices,
            List<String> previousHistory,
            Map<Integer,NbtCompound> entities
    ) {
        public Snapshot(
                boolean hadActiveBuild,
                int renderedVersion,
                int originX,
                int originY,
                int originZ,
                int width,
                int height,
                int depth,
                List<T> palette,
                int[] indices,
                List<String> previousHistory
        ) {
            this(
                    hadActiveBuild, renderedVersion,
                    originX, originY, originZ, width, height, depth,
                    originX, originY, originZ, width, height, depth,
                    palette, indices, previousHistory, Map.of()
            );
        }

        public Snapshot {
            palette = palette == null ? List.of() : List.copyOf(palette);
            indices = indices == null ? new int[0] : indices.clone();
            entities = Map.copyOf(entities);
            previousHistory = previousHistory == null ? List.of() : List.copyOf(previousHistory);
        }

        public T stateAt(int dx, int dy, int dz, T fallback) {
            if (dx < 0 || dx >= width || dy < 0 || dy >= height || dz < 0 || dz >= depth) {
                return fallback;
            }
            int idx = (dy * depth + dz) * width + dx;
            if (idx < 0 || idx >= indices.length) {
                return fallback;
            }
            int palIdx = indices[idx];
            if (palIdx < 0 || palIdx >= palette.size()) {
                return fallback;
            }
            return palette.get(palIdx);
        }
    }

    private final Deque<Snapshot<T>> stack = new ArrayDeque<>(MAX_DEPTH);

    public void push(Snapshot<T> snapshot) {
        if (snapshot == null) {
            return;
        }
        while (stack.size() >= MAX_DEPTH) {
            stack.removeLast();
        }
        stack.addFirst(snapshot);
    }

    public Snapshot<T> pop() {
        return stack.pollFirst();
    }

    public Snapshot<T> peek() {
        return stack.peekFirst();
    }

    public int size() {
        return stack.size();
    }

    public boolean isEmpty() {
        return stack.isEmpty();
    }

    public void clear() {
        stack.clear();
    }
}
