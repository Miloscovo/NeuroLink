package com.neurolink.logic;

import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Pure NBT persistence and list-management helpers for blocks bound to a Remote Interact Chip.
 */
public final class RemoteInteractBindings {
    public static final int MAX_BINDINGS = 6;
    public static final int MAX_SUPPORTED_BINDINGS = NeuroLinkConfig.AbilitiesConfig.MAX_BINDINGS;
    public static final String BINDINGS_NBT_KEY = "NeuroLinkBoundTargets";

    private static final String KEY_DIM = "Dim";
    private static final String KEY_POS = "Pos";
    private static final String KEY_BLOCK = "Block";

    public record BoundTarget(String dimensionId, BlockPos pos, String blockId) {
        public BoundTarget {
            dimensionId = dimensionId == null ? "" : dimensionId;
            pos = pos == null ? BlockPos.ORIGIN : pos.toImmutable();
            blockId = blockId == null ? "minecraft:air" : blockId;
        }
    }

    public enum ToggleOutcome {
        BOUND,
        UNBOUND,
        FULL
    }

    public record ToggleResult(ToggleOutcome outcome, List<BoundTarget> updated, BoundTarget affected) {
    }

    private RemoteInteractBindings() {
    }

    public static int getMaxBindings() {
        return NeuroLinkConfigManager.getActive().abilities().remoteInteractMaxBindings();
    }

    public static List<BoundTarget> readBindings(ItemStack chipStack) {
        if (chipStack == null || chipStack.isEmpty()) {
            return List.of();
        }
        NbtCompound root = chipStack.getNbt();
        if (root == null || !root.contains(BINDINGS_NBT_KEY, NbtElement.LIST_TYPE)) {
            return List.of();
        }
        NbtList list = root.getList(BINDINGS_NBT_KEY, NbtElement.COMPOUND_TYPE);
        List<BoundTarget> result = new ArrayList<>(Math.min(MAX_SUPPORTED_BINDINGS, list.size()));
        for (int i = 0; i < list.size() && result.size() < MAX_SUPPORTED_BINDINGS; i++) {
            NbtCompound entry = list.getCompound(i);
            if (!entry.contains(KEY_DIM, NbtElement.STRING_TYPE) || !entry.contains(KEY_POS, NbtElement.LONG_TYPE)) {
                continue;
            }
            String dim = entry.getString(KEY_DIM);
            BlockPos pos = BlockPos.fromLong(entry.getLong(KEY_POS));
            String blockId = entry.getString(KEY_BLOCK);
            if (!dim.isEmpty()) {
                result.add(new BoundTarget(dim, pos, blockId));
            }
        }
        return Collections.unmodifiableList(result);
    }

    public static void writeBindings(ItemStack chipStack, List<BoundTarget> targets) {
        if (chipStack == null || chipStack.isEmpty()) {
            return;
        }
        if (targets == null || targets.isEmpty()) {
            chipStack.removeSubNbt(BINDINGS_NBT_KEY);
            return;
        }
        NbtList list = new NbtList();
        int limit = Math.min(MAX_SUPPORTED_BINDINGS, targets.size());
        for (int i = 0; i < limit; i++) {
            BoundTarget target = targets.get(i);
            if (target == null || target.dimensionId().isEmpty()) {
                continue;
            }
            NbtCompound entry = new NbtCompound();
            entry.putString(KEY_DIM, target.dimensionId());
            entry.putLong(KEY_POS, target.pos().asLong());
            entry.putString(KEY_BLOCK, target.blockId());
            list.add(entry);
        }
        if (list.isEmpty()) {
            chipStack.removeSubNbt(BINDINGS_NBT_KEY);
        } else {
            chipStack.getOrCreateNbt().put(BINDINGS_NBT_KEY, list);
        }
    }

    public static List<BoundTarget> readFromEquippedInterface(ItemStack interfaceStack) {
        ItemStack chipStack = findInstalledInteractChipStack(interfaceStack);
        return chipStack.isEmpty() ? List.of() : readBindings(chipStack);
    }

    public static ItemStack findInstalledInteractChipStack(ItemStack interfaceStack) {
        if (interfaceStack == null || interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem)) {
            return ItemStack.EMPTY;
        }
        DefaultedList<ItemStack> chips = NeuralInterfaceItem.readChips(interfaceStack);
        for (ItemStack chip : chips) {
            if (!chip.isEmpty()
                    && chip.getItem() instanceof NeuralChipItem chipItem
                    && chipItem.getChipType() == NeuralChipType.REMOTE_INTERACT) {
                return chip;
            }
        }
        return ItemStack.EMPTY;
    }

    public static boolean mutateInstalledBindings(ItemStack interfaceStack, UnaryOperator<List<BoundTarget>> mutator) {
        if (interfaceStack == null || interfaceStack.isEmpty()
                || !(interfaceStack.getItem() instanceof NeuralInterfaceItem)
                || mutator == null) {
            return false;
        }
        DefaultedList<ItemStack> chips = NeuralInterfaceItem.readChips(interfaceStack);
        for (int i = 0; i < chips.size(); i++) {
            ItemStack chip = chips.get(i);
            if (!chip.isEmpty()
                    && chip.getItem() instanceof NeuralChipItem chipItem
                    && chipItem.getChipType() == NeuralChipType.REMOTE_INTERACT) {
                List<BoundTarget> current = readBindings(chip);
                List<BoundTarget> updated = mutator.apply(current);
                if (updated == null) {
                    return false;
                }
                writeBindings(chip, updated);
                chips.set(i, chip);
                NeuralInterfaceItem.writeChips(interfaceStack, chips);
                return true;
            }
        }
        return false;
    }

    public static int findBindingIndex(
            List<BoundTarget> existing,
            String dimensionId,
            BlockPos pos,
            BlockPos partnerPos
    ) {
        if (existing == null || dimensionId == null || pos == null) {
            return -1;
        }
        for (int i = 0; i < existing.size(); i++) {
            BoundTarget entry = existing.get(i);
            if (!Objects.equals(entry.dimensionId(), dimensionId)) {
                continue;
            }
            if (entry.pos().equals(pos) || (partnerPos != null && entry.pos().equals(partnerPos))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Pure toggle logic: unbinds when the block (or double-chest partner) is already bound,
     * otherwise appends up to configured {@link #getMaxBindings()}.
     */
    public static ToggleResult toggleBinding(
            List<BoundTarget> existing,
            String dimensionId,
            BlockPos pos,
            BlockPos partnerPos,
            String blockId
    ) {
        return toggleBinding(existing, dimensionId, pos, partnerPos, blockId, getMaxBindings());
    }

    public static ToggleResult toggleBinding(
            List<BoundTarget> existing,
            String dimensionId,
            BlockPos pos,
            BlockPos partnerPos,
            String blockId,
            int maxBindings
    ) {
        int clampedMax = Math.max(NeuroLinkConfig.AbilitiesConfig.MIN_BINDINGS,
                Math.min(MAX_SUPPORTED_BINDINGS, maxBindings));
        List<BoundTarget> base = existing == null ? List.of() : existing;
        int matchIdx = findBindingIndex(base, dimensionId, pos, partnerPos);
        if (matchIdx >= 0) {
            List<BoundTarget> next = new ArrayList<>(base);
            BoundTarget removed = next.remove(matchIdx);
            return new ToggleResult(ToggleOutcome.UNBOUND, Collections.unmodifiableList(next), removed);
        }
        if (base.size() >= clampedMax) {
            return new ToggleResult(ToggleOutcome.FULL, base, null);
        }
        BoundTarget added = new BoundTarget(dimensionId, pos, blockId);
        List<BoundTarget> next = new ArrayList<>(base.size() + 1);
        next.addAll(base);
        next.add(added);
        return new ToggleResult(ToggleOutcome.BOUND, Collections.unmodifiableList(next), added);
    }

    public static List<BoundTarget> removeAt(List<BoundTarget> existing, int index) {
        if (existing == null || index < 0 || index >= existing.size()) {
            return existing == null ? List.of() : existing;
        }
        List<BoundTarget> next = new ArrayList<>(existing);
        next.remove(index);
        return Collections.unmodifiableList(next);
    }
}
