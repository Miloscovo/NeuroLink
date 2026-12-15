package com.neurolink.logic;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.SpatialImprintRules.PlacementFootprint;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.SpatialImprintRules.SelectionCheck;
import com.neurolink.logic.VirtualSpaceState.ActiveBuildData;
import com.neurolink.logic.VirtualSpaceState.ImprintData;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModDimensions;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Handles reality-side spatial scanning/imprinting and Virtual Space 1:1 reproduction & clearing.
 */
public final class SpatialImprintManager {
    private static final double SERVER_CORNER_MAX_RANGE = SpatialImprintRules.MAX_SELECTION_RANGE + 8.0;
    private static final int PASTE_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;

    private SpatialImprintManager() {
    }

    public static void handleImprintRequest(ServerPlayerEntity player, BlockPos rawP1, BlockPos rawP2) {
        if (player == null || player.isDisconnected() || rawP1 == null || rawP2 == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator() || VirtualSpaceManager.isInVirtualSpace(player)) {
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        ServerWorld world = player.getServerWorld();
        String dimId = world.getRegistryKey().getValue().toString();

        SelectionCheck check = SpatialImprintRules.validateSelection(equipped, rawP1, rawP2, dimId, dimId);
        switch (check) {
            case MISSING_INTERFACE_OR_TIER -> {
                player.sendMessage(Text.translatable("message.neurolink.imprint_need_t2"), true);
                return;
            }
            case MISSING_CHIP -> {
                player.sendMessage(Text.translatable("message.neurolink.imprint_need_chip"), true);
                return;
            }
            case EDGE_TOO_LONG -> {
                int tier = equipped.getItem() instanceof NeuralInterfaceItem iface ? iface.getTier() : 2;
                player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_edge_too_large",
                        SpatialImprintRules.maxEdgeForTier(tier)
                ), true);
                return;
            }
            case VOLUME_TOO_LARGE -> {
                int tier = equipped.getItem() instanceof NeuralInterfaceItem iface ? iface.getTier() : 2;
                player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_volume_too_large",
                        SpatialImprintRules.maxVolumeForTier(tier)
                ), true);
                return;
            }
            case INCOMPLETE_BOUNDS, CROSS_DIMENSION -> {
                player.sendMessage(Text.translatable("message.neurolink.imprint_invalid_bounds"), true);
                return;
            }
            case VALID -> {
            }
        }

        SelectionBox box = SelectionBox.fromCorners(rawP1, rawP2);
        BlockPos min = box.min();
        BlockPos max = box.max();

        // Check range and loaded chunks safely before scanning
        Vec3d eye = player.getEyePos();
        if (eye.squaredDistanceTo(Vec3d.ofCenter(rawP1)) > SERVER_CORNER_MAX_RANGE * SERVER_CORNER_MAX_RANGE
                || eye.squaredDistanceTo(Vec3d.ofCenter(rawP2)) > SERVER_CORNER_MAX_RANGE * SERVER_CORNER_MAX_RANGE) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_out_of_range"), true);
            return;
        }
        int minChunkX = min.getX() >> 4;
        int maxChunkX = max.getX() >> 4;
        int minChunkZ = min.getZ() >> 4;
        int maxChunkZ = max.getZ() >> 4;
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                if (!world.isChunkLoaded(cx, cz)) {
                    player.sendMessage(Text.translatable("message.neurolink.imprint_unloaded"), true);
                    return;
                }
            }
        }

        int width = box.width();
        int height = box.height();
        int depth = box.depth();
        int volume = box.volume();

        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> paletteIndexMap = new HashMap<>();
        BlockState air = Blocks.AIR.getDefaultState();
        palette.add(air);
        paletteIndexMap.put(air, 0);

        int[] indices = new int[volume];
        int nonAirCount = 0;
        int idx = 0;
        BlockPos.Mutable scanPos = new BlockPos.Mutable();
        for (int dy = 0; dy < height; dy++) {
            for (int dz = 0; dz < depth; dz++) {
                for (int dx = 0; dx < width; dx++) {
                    scanPos.set(min.getX() + dx, min.getY() + dy, min.getZ() + dz);
                    BlockState state = world.getBlockState(scanPos);
                    if (state.isAir() || SpatialImprintRules.isExcludedBlockId(Registries.BLOCK.getId(state.getBlock()))) {
                        indices[idx++] = 0;
                        continue;
                    }
                    Integer palIdx = paletteIndexMap.get(state);
                    if (palIdx == null) {
                        palIdx = palette.size();
                        palette.add(state);
                        paletteIndexMap.put(state, palIdx);
                    }
                    indices[idx++] = palIdx;
                    nonAirCount++;
                }
            }
        }

        if (nonAirCount <= 0) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_empty"), true);
            return;
        }

        int baseCost = SpatialImprintRules.computeImprintEnergyCost(nonAirCount);
        int finalCost = NeuralEnergyRules.scaleEnergyCost(
                baseCost, NeuroLinkConfigManager.getActive().energy().energyCostMultiplier()
        );
        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, finalCost)) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_no_energy", finalCost), true);
            return;
        }

        byte[] encoded = SpatialImprintRules.encodePaletteIndices(indices);
        VirtualSpaceState stateStore = VirtualSpaceState.get(player.server);
        ImprintData saved = stateStore.saveImprint(
                player.getUuid(),
                dimId,
                width,
                height,
                depth,
                nonAirCount,
                palette,
                encoded
        );

        writeImprintSummaryToEquippedChip(equipped, saved);
        comp.sync();

        ModNetworking.broadcastSpatialImprintVfx(world, player, box.min(), box.max());
        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_CATALYST_BLOOM,
                SoundCategory.PLAYERS, 0.8f, 1.35f);
        player.sendMessage(Text.translatable(
                "message.neurolink.imprint_success",
                width, height, depth, nonAirCount, finalCost
        ), true);
    }

    public static void syncBuildOnEntry(
            ServerWorld virtualWorld,
            ServerPlayerEntity player,
            VirtualSpaceState stateStore,
            int slotIndex
    ) {
        if (virtualWorld == null || player == null || stateStore == null) {
            return;
        }
        ImprintData imprint = stateStore.getImprint(player.getUuid());
        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        if (imprint == null) {
            return;
        }
        if (active != null && active.renderedVersion() == imprint.version()) {
            return;
        }
        if (active != null && active.currentlyPresent()) {
            clearBuildFootprint(virtualWorld, active);
        }
        ActiveBuildData placed = pasteBuild(virtualWorld, slotIndex, imprint);
        stateStore.setActiveBuild(player.getUuid(), placed);
    }

    public static void toggleClearOrReproduce(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected() || !VirtualSpaceManager.isInVirtualSpace(player)) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (virtualWorld == null) {
            return;
        }
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        int slotIndex = comp.getVirtualSpaceSlot() >= 0
                ? comp.getVirtualSpaceSlot()
                : stateStore.getOrAllocateSlot(player.getUuid());

        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        ImprintData imprint = stateStore.getImprint(player.getUuid());

        if (active != null && active.currentlyPresent()) {
            clearBuildFootprint(virtualWorld, active);
            stateStore.setActiveBuild(player.getUuid(), new ActiveBuildData(
                    active.renderedVersion(),
                    active.originX(),
                    active.originY(),
                    active.originZ(),
                    active.width(),
                    active.height(),
                    active.depth(),
                    false
            ));
            virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.PLAYERS, 0.7f, 0.8f);
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_cleared"), true);
            return;
        }

        if (imprint == null) {
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_no_imprint"), true);
            return;
        }

        ActiveBuildData placed = pasteBuild(virtualWorld, slotIndex, imprint);
        stateStore.setActiveBuild(player.getUuid(), placed);
        virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_CATALYST_BLOOM,
                SoundCategory.PLAYERS, 0.8f, 1.4f);
        player.sendMessage(Text.translatable(
                "message.neurolink.virtual_space_reproduced",
                imprint.width(), imprint.height(), imprint.depth()
        ), true);
    }

    private static ActiveBuildData pasteBuild(ServerWorld virtualWorld, int slotIndex, ImprintData imprint) {
        BlockPos slotCenter = VirtualSpaceRules.computeSlotCenter(slotIndex);
        PlacementFootprint fp = SpatialImprintRules.computeCenteredPlacement(
                slotCenter, imprint.width(), imprint.height(), imprint.depth()
        );
        ensureFootprintChunksLoaded(virtualWorld, fp);

        int[] indices = SpatialImprintRules.decodePaletteIndices(imprint.encodedIndices(), imprint.volume());
        List<BlockState> palette = imprint.palette();
        BlockState gridGround = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockState gridBorder = ModBlocks.SCULK_GRID_BORDER.getDefaultState();

        BlockPos.Mutable pos = new BlockPos.Mutable();
        // Reset surface border zone to clean sculk grid and inlay glowing perimeter ring
        for (int z = fp.borderMinZ(); z <= fp.borderMaxZ(); z++) {
            for (int x = fp.borderMinX(); x <= fp.borderMaxX(); x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                boolean onPerimeter = x == fp.borderMinX() || x == fp.borderMaxX()
                        || z == fp.borderMinZ() || z == fp.borderMaxZ();
                virtualWorld.setBlockState(pos, onPerimeter ? gridBorder : gridGround, PASTE_FLAGS);
            }
        }

        int idx = 0;
        for (int dy = 0; dy < imprint.height(); dy++) {
            int wy = fp.originY() + dy;
            if (wy >= virtualWorld.getTopY()) {
                break;
            }
            for (int dz = 0; dz < imprint.depth(); dz++) {
                int wz = fp.originZ() + dz;
                for (int dx = 0; dx < imprint.width(); dx++) {
                    int wx = fp.originX() + dx;
                    int palIdx = idx < indices.length ? indices[idx] : 0;
                    idx++;
                    BlockState state = (palIdx >= 0 && palIdx < palette.size())
                            ? palette.get(palIdx)
                            : Blocks.AIR.getDefaultState();
                    pos.set(wx, wy, wz);
                    virtualWorld.setBlockState(pos, state, PASTE_FLAGS);
                }
            }
        }

        virtualWorld.spawnParticles(
                ParticleTypes.SCULK_SOUL,
                slotCenter.getX() + 0.5,
                VirtualSpaceRules.SPAWN_Y + 0.8,
                slotCenter.getZ() + 0.5,
                24,
                Math.max(1.5, imprint.width() * 0.35),
                Math.max(1.0, imprint.height() * 0.35),
                Math.max(1.5, imprint.depth() * 0.35),
                0.02
        );

        return new ActiveBuildData(
                imprint.version(),
                fp.originX(),
                fp.originY(),
                fp.originZ(),
                fp.width(),
                fp.height(),
                fp.depth(),
                true
        );
    }

    private static void clearBuildFootprint(ServerWorld virtualWorld, ActiveBuildData build) {
        if (virtualWorld == null || build == null) {
            return;
        }
        int minX = build.originX();
        int maxX = build.originX() + build.width() - 1;
        int minY = Math.max(VirtualSpaceRules.SPAWN_Y, build.originY());
        int maxY = Math.min(virtualWorld.getTopY() - 1, build.originY() + build.height() - 1);
        int minZ = build.originZ();
        int maxZ = build.originZ() + build.depth() - 1;

        int borderMinX = minX - 1;
        int borderMaxX = maxX + 1;
        int borderMinZ = minZ - 1;
        int borderMaxZ = maxZ + 1;

        for (int cx = borderMinX >> 4; cx <= borderMaxX >> 4; cx++) {
            for (int cz = borderMinZ >> 4; cz <= borderMaxZ >> 4; cz++) {
                virtualWorld.getChunk(cx, cz);
            }
        }

        BlockState air = Blocks.AIR.getDefaultState();
        BlockState gridGround = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();

        for (int y = maxY; y >= minY; y--) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    pos.set(x, y, z);
                    if (!virtualWorld.getBlockState(pos).isAir()) {
                        virtualWorld.setBlockState(pos, air, PASTE_FLAGS);
                    }
                }
            }
        }

        for (int z = borderMinZ; z <= borderMaxZ; z++) {
            for (int x = borderMinX; x <= borderMaxX; x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                if (!virtualWorld.getBlockState(pos).isOf(ModBlocks.SCULK_GRID_BLOCK)) {
                    virtualWorld.setBlockState(pos, gridGround, PASTE_FLAGS);
                }
            }
        }
    }

    private static void ensureFootprintChunksLoaded(ServerWorld world, PlacementFootprint fp) {
        int minCx = fp.borderMinX() >> 4;
        int maxCx = fp.borderMaxX() >> 4;
        int minCz = fp.borderMinZ() >> 4;
        int maxCz = fp.borderMaxZ() >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                world.getChunk(cx, cz);
            }
        }
    }

    private static void writeImprintSummaryToEquippedChip(ItemStack interfaceStack, ImprintData saved) {
        if (interfaceStack == null || interfaceStack.isEmpty() || saved == null) {
            return;
        }
        DefaultedList<ItemStack> chips = NeuralInterfaceItem.readChips(interfaceStack);
        boolean modified = false;
        for (int i = 0; i < chips.size(); i++) {
            ItemStack chip = chips.get(i);
            if (!chip.isEmpty()
                    && chip.getItem() instanceof NeuralChipItem chipItem
                    && chipItem.getChipType() == NeuralChipType.SPATIAL_IMPRINT) {
                NbtCompound nbt = chip.getOrCreateNbt();
                nbt.putInt(SpatialImprintRules.NBT_IMPRINT_WIDTH, saved.width());
                nbt.putInt(SpatialImprintRules.NBT_IMPRINT_HEIGHT, saved.height());
                nbt.putInt(SpatialImprintRules.NBT_IMPRINT_DEPTH, saved.depth());
                nbt.putInt(SpatialImprintRules.NBT_IMPRINT_BLOCKS, saved.nonAirCount());
                nbt.putString(SpatialImprintRules.NBT_IMPRINT_DIM, saved.sourceDimension());
                nbt.putInt(SpatialImprintRules.NBT_IMPRINT_VERSION, saved.version());
                chips.set(i, chip);
                modified = true;
            }
        }
        if (modified) {
            NeuralInterfaceItem.writeChips(interfaceStack, chips);
        }
    }
}
