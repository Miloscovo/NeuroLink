package com.neurolink.logic;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.item.SpatialScannerItem;
import com.neurolink.logic.SpatialImprintRules.PlacementFootprint;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.SpatialImprintRules.SelectionCheck;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.logic.VirtualSpaceInteractionRules.EntryBuildAction;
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
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles reality-side spatial scanning/imprinting and Virtual Space 1:1 reproduction & clearing.
 */
public final class SpatialImprintManager {
    private static final double SERVER_CORNER_MAX_RANGE = SpatialImprintRules.MAX_SELECTION_RANGE + 8.0;
    private static final int PASTE_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;

    public record BuildAssemblySummary(
            boolean hasBuild,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth,
            long assemblyDurationMs
    ) {
        public static final BuildAssemblySummary NONE = new BuildAssemblySummary(false, 0, 0, 0, 0, 0, 0, 0L);
    }

    public static boolean isChangingBuild(UUID id) {
        return ACTIVE_ASSEMBLIES.containsKey(id) || ACTIVE_DISASSEMBLIES.containsKey(id);
    }

    private static final class BuildAssemblyTask {
        final UUID playerUuid;
        final RegistryKey<World> worldKey;
        final PlacementFootprint fp;
        final ImprintData imprint;
        final int[] indices;
        final int rotationSteps;
        final int totalSteps;
        int delayTicksRemaining;
        int currentStep;
        int placedLayers;

        BuildAssemblyTask(
                UUID playerUuid,
                RegistryKey<World> worldKey,
                PlacementFootprint fp,
                ImprintData imprint,
                int[] indices,
                int rotationSteps,
                int delayTicksRemaining,
                int totalSteps
        ) {
            this.playerUuid = playerUuid;
            this.worldKey = worldKey;
            this.fp = fp;
            this.imprint = imprint;
            this.indices = indices;
            this.rotationSteps = rotationSteps;
            this.delayTicksRemaining = delayTicksRemaining;
            this.totalSteps = Math.max(1, totalSteps);
            this.currentStep = 0;
            this.placedLayers = 0;
        }
    }

    private static final class DisassemblyTask {
        final UUID playerUuid;
        final RegistryKey<World> worldKey;
        final ActiveBuildData build;
        final int totalSteps;
        int currentStep;
        int remainingLayers;

        DisassemblyTask(
                UUID playerUuid,
                RegistryKey<World> worldKey,
                ActiveBuildData build,
                int totalSteps
        ) {
            this.playerUuid = playerUuid;
            this.worldKey = worldKey;
            this.build = build;
            this.totalSteps = Math.max(1, totalSteps);
            this.currentStep = 0;
            this.remainingLayers = Math.max(0, build.height());
        }
    }

    private static final Map<UUID, BuildAssemblyTask> ACTIVE_ASSEMBLIES = new ConcurrentHashMap<>();
    private static final Map<UUID, DisassemblyTask> ACTIVE_DISASSEMBLIES = new ConcurrentHashMap<>();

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
        if (!(player.getMainHandStack().getItem() instanceof SpatialScannerItem)) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_need_scanner"), true);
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

    public static void prepareFoundationForEntry(
            ServerWorld virtualWorld,
            ServerPlayerEntity player,
            VirtualSpaceState stateStore,
            int slotIndex,
            float entryYaw
    ) {
        if (virtualWorld == null || player == null || stateStore == null) {
            return;
        }
        ACTIVE_ASSEMBLIES.remove(player.getUuid());
        ACTIVE_DISASSEMBLIES.remove(player.getUuid());
        BlockPos slotCenter = VirtualSpaceRules.computeSlotCenter(slotIndex);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                virtualWorld.getChunk((slotCenter.getX() >> 4) + dx, (slotCenter.getZ() >> 4) + dz);
            }
        }

        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        ImprintData imprint = stateStore.getImprint(player.getUuid());
        EntryBuildAction action = VirtualSpaceInteractionRules.resolveEntryBuildAction(
                imprint != null,
                imprint != null ? imprint.version() : 0,
                active != null,
                active != null && active.currentlyPresent(),
                active != null ? active.renderedVersion() : 0
        );

        switch (action) {
            case KEEP_EXISTING -> {
                PlacementFootprint existingFp = footprintFromBounds(new BuildBounds(
                        active.originX(), active.originY(), active.originZ(),
                        active.width(), active.height(), active.depth()
                ));
                ensureFootprintChunksLoaded(virtualWorld, existingFp);
                clearOrphanedBordersInSlot(virtualWorld, slotIndex, existingFp);
            }
            case KEEP_CLEARED -> clearOrphanedBordersInSlot(virtualWorld, slotIndex, null);
            case REPRODUCE_NEW_VERSION -> {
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
                }
                if (imprint != null) {
                    int rotSteps = SpatialImprintRules.rotationStepsFromYaw(entryYaw);
                    PlacementFootprint fp = SpatialImprintRules.computeDirectionalForwardPlacement(
                            slotCenter, imprint.width(), imprint.height(), imprint.depth(), rotSteps
                    );
                    ensureFootprintChunksLoaded(virtualWorld, fp);
                }
                // Only lay border when formally entering & recording ActiveBuildData; purge any stale borders here.
                clearOrphanedBordersInSlot(virtualWorld, slotIndex, null);
            }
        }
    }

    public static BuildAssemblySummary startEntryBuildAssembly(
            ServerWorld virtualWorld,
            ServerPlayerEntity player,
            VirtualSpaceState stateStore,
            int slotIndex,
            float entryYaw
    ) {
        if (virtualWorld == null || player == null || stateStore == null) {
            return BuildAssemblySummary.NONE;
        }
        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        ImprintData imprint = stateStore.getImprint(player.getUuid());
        EntryBuildAction action = VirtualSpaceInteractionRules.resolveEntryBuildAction(
                imprint != null,
                imprint != null ? imprint.version() : 0,
                active != null,
                active != null && active.currentlyPresent(),
                active != null ? active.renderedVersion() : 0
        );
        if (action != EntryBuildAction.REPRODUCE_NEW_VERSION) {
            return BuildAssemblySummary.NONE;
        }
        return scheduleForwardAssembly(
                virtualWorld,
                player.getUuid(),
                stateStore,
                slotIndex,
                VirtualSpaceTransitionMath.ASSEMBLY_DELAY_TICKS,
                entryYaw,
                null
        );
    }

    public static void toggleClearOrReproduce(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected() || !VirtualSpaceManager.isInVirtualSpace(player)
                || VirtualSpaceManager.isPendingExit(player.getUuid()) || com.neurolink.logic.aibuild.AiBuilderManager.isBusy(player.getUuid())) {
            return;
        }
        if (!(player.getMainHandStack().getItem() instanceof SpatialScannerItem)) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_need_scanner"), true);
            return;
        }
        ACTIVE_DISASSEMBLIES.remove(player.getUuid());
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

        boolean wasAssembling = ACTIVE_ASSEMBLIES.remove(player.getUuid()) != null;
        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        ImprintData imprint = stateStore.getImprint(player.getUuid());

        if (wasAssembling || (active != null && active.currentlyPresent())) {
            if (active != null) {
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
            }
            clearOrphanedBordersInSlot(virtualWorld, slotIndex, null);
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
            virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.PLAYERS, 0.7f, 0.8f);
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_cleared"), true);
            return;
        }

        if (imprint == null) {
            clearOrphanedBordersInSlot(virtualWorld, slotIndex, null);
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_no_imprint"), true);
            return;
        }

        BlockPos playerAnchor = new BlockPos(player.getBlockX(), VirtualSpaceRules.SURFACE_Y, player.getBlockZ());
        BuildAssemblySummary summary = scheduleForwardAssembly(
                virtualWorld, player.getUuid(), stateStore, slotIndex, 0, player.getYaw(), playerAnchor
        );
        if (summary.hasBuild()) {
            ModNetworking.sendVirtualSpaceBuildBounds(
                    player, true,
                    summary.originX(), summary.originY(), summary.originZ(),
                    summary.width(), summary.height(), summary.depth()
            );
            ModNetworking.sendVirtualSpaceTransition(
                    player,
                    VirtualSpaceTransitionMath.PACKET_BUILD_ASSEMBLY,
                    slotIndex,
                    true,
                    summary.originX(),
                    summary.originY(),
                    summary.originZ(),
                    summary.width(),
                    summary.height(),
                    summary.depth(),
                    summary.assemblyDurationMs()
            );
            virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_CATALYST_BLOOM,
                    SoundCategory.PLAYERS, 0.8f, 1.4f);
            player.sendMessage(Text.translatable(
                    "message.neurolink.virtual_space_reproduced",
                    imprint.width(), imprint.height(), imprint.depth()
            ), true);
        }
    }

    public static void handleResizeRequest(
            ServerPlayerEntity player,
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth
    ) {
        if (player == null || player.isDisconnected() || !VirtualSpaceManager.isInVirtualSpace(player)
                || VirtualSpaceManager.isPendingExit(player.getUuid()) || com.neurolink.logic.aibuild.AiBuilderManager.isBusy(player.getUuid())) {
            return;
        }
        if (!(player.getMainHandStack().getItem() instanceof SpatialScannerItem)) {
            player.sendMessage(Text.translatable("message.neurolink.imprint_need_scanner"), true);
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (virtualWorld == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        int slotIndex = comp.getVirtualSpaceSlot() >= 0
                ? comp.getVirtualSpaceSlot()
                : stateStore.getOrAllocateSlot(player.getUuid());

        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        if (active == null || !active.currentlyPresent()) {
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_no_active_zone"), true);
            return;
        }

        BuildBounds oldBounds = new BuildBounds(
                active.originX(), active.originY(), active.originZ(),
                active.width(), active.height(), active.depth()
        );
        BuildBounds nextBounds = new BuildBounds(originX, originY, originZ, width, height, depth);
        if (width < 1 || height < 1 || depth < 1
                || nextBounds.originY() != oldBounds.originY()
                || !VirtualSpaceInteractionRules.isValidResizedBounds(nextBounds, slotIndex)) {
            ModNetworking.sendVirtualSpaceBuildBounds(
                    player, true,
                    oldBounds.originX(), oldBounds.originY(), oldBounds.originZ(),
                    oldBounds.width(), oldBounds.height(), oldBounds.depth()
            );
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_boundary"), true);
            return;
        }

        // Complete any pending assembly before reshaping bounds so cropped layers cannot reappear
        flushActiveAssembly(virtualWorld, player.getUuid());

        PlacementFootprint oldFp = footprintFromBounds(oldBounds);
        PlacementFootprint nextFp = footprintFromBounds(nextBounds);
        ensureFootprintChunksLoaded(virtualWorld, oldFp);
        ensureFootprintChunksLoaded(virtualWorld, nextFp);

        // Immediately clear blocks cropped outside the new reproduction zone
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int clearMinY = Math.max(VirtualSpaceRules.SPAWN_Y, oldBounds.originY());
        int clearMaxY = Math.min(virtualWorld.getTopY() - 1, oldBounds.maxY());
        for (int y = clearMaxY; y >= clearMinY; y--) {
            for (int z = oldBounds.originZ(); z <= oldBounds.maxZ(); z++) {
                for (int x = oldBounds.originX(); x <= oldBounds.maxX(); x++) {
                    if (!nextBounds.contains(x, y, z)) {
                        pos.set(x, y, z);
                        if (!virtualWorld.getBlockState(pos).isAir()) {
                            virtualWorld.setBlockState(pos, air, PASTE_FLAGS);
                        }
                    }
                }
            }
        }

        // Restore old ground border footprint, then lay the resized border perimeter
        BlockState gridGround = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        for (int z = oldFp.borderMinZ(); z <= oldFp.borderMaxZ(); z++) {
            for (int x = oldFp.borderMinX(); x <= oldFp.borderMaxX(); x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                if (!virtualWorld.getBlockState(pos).isOf(ModBlocks.SCULK_GRID_BLOCK)) {
                    virtualWorld.setBlockState(pos, gridGround, PASTE_FLAGS);
                }
            }
        }
        laySurfaceBorderFoundation(virtualWorld, nextFp);

        stateStore.setActiveBuild(player.getUuid(), new ActiveBuildData(
                active.renderedVersion(),
                nextBounds.originX(),
                nextBounds.originY(),
                nextBounds.originZ(),
                nextBounds.width(),
                nextBounds.height(),
                nextBounds.depth(),
                true
        ));
        ModNetworking.sendVirtualSpaceBuildBounds(
                player, true,
                nextBounds.originX(), nextBounds.originY(), nextBounds.originZ(),
                nextBounds.width(), nextBounds.height(), nextBounds.depth()
        );
        virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 0.7f, 1.3f);
        player.sendMessage(Text.translatable(
                "message.neurolink.virtual_space_resized",
                nextBounds.width(), nextBounds.height(), nextBounds.depth()
        ), true);
    }

    private static PlacementFootprint footprintFromBounds(BuildBounds b) {
        return new PlacementFootprint(
                b.originX(), b.originY(), b.originZ(),
                b.width(), b.height(), b.depth(),
                b.borderMinX(), b.borderMaxX(), b.borderMinZ(), b.borderMaxZ()
        );
    }

    public static void tickAssemblies(MinecraftServer server) {
        if (server == null || ACTIVE_ASSEMBLIES.isEmpty()) {
            return;
        }
        for (BuildAssemblyTask task : List.copyOf(ACTIVE_ASSEMBLIES.values())) {
            ServerWorld world = server.getWorld(task.worldKey);
            if (world == null) {
                ACTIVE_ASSEMBLIES.remove(task.playerUuid, task);
                continue;
            }
            if (task.delayTicksRemaining > 0) {
                task.delayTicksRemaining--;
                continue;
            }

            task.currentStep++;
            int height = task.imprint.height();
            int targetLayers = VirtualSpaceTransitionMath.computeLayersPlacedAtStep(
                    height, task.currentStep, task.totalSteps
            );
            if (targetLayers > task.placedLayers) {
                pasteLayerRange(
                        world, task.fp, task.imprint, task.indices, task.rotationSteps,
                        task.placedLayers, targetLayers - 1
                );
                task.placedLayers = targetLayers;

                if (task.currentStep % 3 == 1 && task.placedLayers < height) {
                    int midX = task.fp.originX() + task.fp.width() / 2;
                    int curY = Math.min(world.getTopY() - 1, task.fp.originY() + task.placedLayers - 1);
                    int midZ = task.fp.originZ() + task.fp.depth() / 2;
                    world.playSound(null, new BlockPos(midX, curY, midZ), SoundEvents.BLOCK_SCULK_PLACE,
                            SoundCategory.PLAYERS, 0.35f, 1.15f + 0.35f * ((float) task.placedLayers / height));
                }
            }

            if (task.placedLayers >= height || task.currentStep >= task.totalSteps) {
                if (task.placedLayers < height) {
                    pasteLayerRange(
                            world, task.fp, task.imprint, task.indices, task.rotationSteps,
                            task.placedLayers, height - 1
                    );
                    task.placedLayers = height;
                }
                ACTIVE_ASSEMBLIES.remove(task.playerUuid, task);
                emitCompletionFeedback(world, task.fp);
            }
        }
    }

    public static BuildAssemblySummary startPreExitDisassembly(
            ServerWorld virtualWorld,
            ServerPlayerEntity player,
            VirtualSpaceState stateStore
    ) {
        if (virtualWorld == null || player == null || stateStore == null) {
            return BuildAssemblySummary.NONE;
        }
        ACTIVE_ASSEMBLIES.remove(player.getUuid());
        ACTIVE_DISASSEMBLIES.remove(player.getUuid());

        ActiveBuildData active = stateStore.getActiveBuild(player.getUuid());
        if (active == null || !active.currentlyPresent() || active.height() <= 0) {
            return BuildAssemblySummary.NONE;
        }

        int totalSteps = VirtualSpaceTransitionMath.computePreExitDisassemblyTickCount(true);
        long durationMs = VirtualSpaceTransitionMath.computePreExitDisassemblyDurationMs(true);
        ACTIVE_DISASSEMBLIES.put(player.getUuid(), new DisassemblyTask(
                player.getUuid(),
                virtualWorld.getRegistryKey(),
                active,
                totalSteps
        ));
        return new BuildAssemblySummary(
                true,
                active.originX(),
                active.originY(),
                active.originZ(),
                active.width(),
                active.height(),
                active.depth(),
                durationMs
        );
    }

    public static void tickDisassemblies(MinecraftServer server) {
        if (server == null || ACTIVE_DISASSEMBLIES.isEmpty()) {
            return;
        }
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        for (DisassemblyTask task : List.copyOf(ACTIVE_DISASSEMBLIES.values())) {
            ServerWorld world = server.getWorld(task.worldKey);
            if (world == null) {
                ACTIVE_DISASSEMBLIES.remove(task.playerUuid, task);
                continue;
            }
            task.currentStep++;
            int height = task.build.height();
            int targetRemaining = VirtualSpaceTransitionMath.computeDisassemblyRemainingLayersAtStep(
                    height, task.currentStep, task.totalSteps
            );
            if (targetRemaining < task.remainingLayers) {
                clearLayerRange(world, task.build, targetRemaining, task.remainingLayers - 1);
                task.remainingLayers = targetRemaining;

                if (task.currentStep % 3 == 1 && task.remainingLayers > 0) {
                    int midX = task.build.originX() + task.build.width() / 2;
                    int curY = Math.min(world.getTopY() - 1, task.build.originY() + task.remainingLayers);
                    int midZ = task.build.originZ() + task.build.depth() / 2;
                    world.playSound(null, new BlockPos(midX, curY, midZ), SoundEvents.BLOCK_SCULK_BREAK,
                            SoundCategory.PLAYERS, 0.35f, 1.50f - 0.35f * (1.0f - (float) task.remainingLayers / height));
                }
            }

            if (task.remainingLayers <= 0 || task.currentStep >= task.totalSteps) {
                clearBuildFootprint(world, task.build);
                stateStore.setActiveBuild(task.playerUuid, new ActiveBuildData(
                        task.build.renderedVersion(),
                        task.build.originX(),
                        task.build.originY(),
                        task.build.originZ(),
                        task.build.width(),
                        task.build.height(),
                        task.build.depth(),
                        false
                ));
                ACTIVE_DISASSEMBLIES.remove(task.playerUuid, task);
            }
        }
    }

    public static void flushActiveDisassembly(MinecraftServer server, ServerWorld virtualWorld, UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        DisassemblyTask task = ACTIVE_DISASSEMBLIES.remove(playerUuid);
        if (task == null) {
            return;
        }
        if (virtualWorld != null) {
            clearBuildFootprint(virtualWorld, task.build);
        }
        if (server != null) {
            VirtualSpaceState.get(server).setActiveBuild(playerUuid, new ActiveBuildData(
                    task.build.renderedVersion(),
                    task.build.originX(),
                    task.build.originY(),
                    task.build.originZ(),
                    task.build.width(),
                    task.build.height(),
                    task.build.depth(),
                    false
            ));
        }
    }

    public static void flushAllDisassemblies(MinecraftServer server) {
        if (server == null || ACTIVE_DISASSEMBLIES.isEmpty()) {
            ACTIVE_DISASSEMBLIES.clear();
            return;
        }
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        for (DisassemblyTask task : List.copyOf(ACTIVE_DISASSEMBLIES.values())) {
            ServerWorld world = server.getWorld(task.worldKey);
            if (world != null) {
                clearBuildFootprint(world, task.build);
            }
            stateStore.setActiveBuild(task.playerUuid, new ActiveBuildData(
                    task.build.renderedVersion(),
                    task.build.originX(),
                    task.build.originY(),
                    task.build.originZ(),
                    task.build.width(),
                    task.build.height(),
                    task.build.depth(),
                    false
            ));
        }
        ACTIVE_DISASSEMBLIES.clear();
    }

    public static void flushActiveAssembly(ServerWorld virtualWorld, UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        BuildAssemblyTask task = ACTIVE_ASSEMBLIES.remove(playerUuid);
        if (task != null && virtualWorld != null && task.placedLayers < task.imprint.height()) {
            pasteLayerRange(
                    virtualWorld, task.fp, task.imprint, task.indices, task.rotationSteps,
                    task.placedLayers, task.imprint.height() - 1
            );
        }
    }

    public static void flushAllAssemblies(MinecraftServer server) {
        if (server == null || ACTIVE_ASSEMBLIES.isEmpty()) {
            ACTIVE_ASSEMBLIES.clear();
            return;
        }
        for (BuildAssemblyTask task : List.copyOf(ACTIVE_ASSEMBLIES.values())) {
            ServerWorld world = server.getWorld(task.worldKey);
            if (world != null && task.placedLayers < task.imprint.height()) {
                pasteLayerRange(
                        world, task.fp, task.imprint, task.indices, task.rotationSteps,
                        task.placedLayers, task.imprint.height() - 1
                );
            }
        }
        ACTIVE_ASSEMBLIES.clear();
    }

    private static BuildAssemblySummary scheduleForwardAssembly(
            ServerWorld virtualWorld,
            UUID playerUuid,
            VirtualSpaceState stateStore,
            int slotIndex,
            int delayTicks,
            float entryYaw,
            BlockPos customAnchor
    ) {
        ACTIVE_ASSEMBLIES.remove(playerUuid);
        ImprintData imprint = stateStore.getImprint(playerUuid);
        ActiveBuildData active = stateStore.getActiveBuild(playerUuid);
        if (active != null && active.currentlyPresent()) {
            clearBuildFootprint(virtualWorld, active);
        }
        if (imprint == null) {
            return BuildAssemblySummary.NONE;
        }

        BlockPos slotCenter = VirtualSpaceRules.computeSlotCenter(slotIndex);
        int rotSteps = SpatialImprintRules.rotationStepsFromYaw(entryYaw);
        PlacementFootprint fp = customAnchor != null
                ? SpatialImprintRules.computeClampedForwardPlacement(
                        slotCenter,
                        customAnchor,
                        imprint.width(),
                        imprint.height(),
                        imprint.depth(),
                        rotSteps,
                        (int) Math.floor(VirtualSpaceRules.personalRadius())
                )
                : SpatialImprintRules.computeDirectionalForwardPlacement(
                        slotCenter, imprint.width(), imprint.height(), imprint.depth(), rotSteps
                );
        ensureFootprintChunksLoaded(virtualWorld, fp);
        laySurfaceBorderFoundation(virtualWorld, fp);

        int[] indices = SpatialImprintRules.decodePaletteIndices(imprint.encodedIndices(), imprint.volume());
        stateStore.setActiveBuild(playerUuid, new ActiveBuildData(
                imprint.version(),
                fp.originX(),
                fp.originY(),
                fp.originZ(),
                fp.width(),
                fp.height(),
                fp.depth(),
                true
        ));

        int totalSteps = VirtualSpaceTransitionMath.computeAssemblyTickCount(imprint.height());
        long durationMs = VirtualSpaceTransitionMath.computeAssemblyDurationMs(imprint.height());
        ACTIVE_ASSEMBLIES.put(playerUuid, new BuildAssemblyTask(
                playerUuid,
                virtualWorld.getRegistryKey(),
                fp,
                imprint,
                indices,
                rotSteps,
                delayTicks,
                totalSteps
        ));

        return new BuildAssemblySummary(
                true,
                fp.originX(),
                fp.originY(),
                fp.originZ(),
                fp.width(),
                fp.height(),
                fp.depth(),
                durationMs
        );
    }

    private static void laySurfaceBorderFoundation(ServerWorld virtualWorld, PlacementFootprint fp) {
        BlockState gridGround = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockState gridBorder = ModBlocks.SCULK_GRID_BORDER.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int z = fp.borderMinZ(); z <= fp.borderMaxZ(); z++) {
            for (int x = fp.borderMinX(); x <= fp.borderMaxX(); x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                boolean onPerimeter = x == fp.borderMinX() || x == fp.borderMaxX()
                        || z == fp.borderMinZ() || z == fp.borderMaxZ();
                virtualWorld.setBlockState(pos, onPerimeter ? gridBorder : gridGround, PASTE_FLAGS);
            }
        }
    }

    private static BlockRotation blockRotationFromSteps(int steps) {
        return switch (Math.floorMod(steps, 4)) {
            case 1 -> BlockRotation.CLOCKWISE_90;
            case 2 -> BlockRotation.CLOCKWISE_180;
            case 3 -> BlockRotation.COUNTERCLOCKWISE_90;
            default -> BlockRotation.NONE;
        };
    }

    private static void pasteLayerRange(
            ServerWorld virtualWorld,
            PlacementFootprint fp,
            ImprintData imprint,
            int[] indices,
            int rotationSteps,
            int startLayer,
            int endLayer
    ) {
        List<BlockState> palette = imprint.palette();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int origWidth = imprint.width();
        int origDepth = imprint.depth();
        BlockRotation blockRot = blockRotationFromSteps(rotationSteps);
        int maxLayer = Math.min(imprint.height() - 1, endLayer);

        for (int dy = Math.max(0, startLayer); dy <= maxLayer; dy++) {
            int wy = fp.originY() + dy;
            if (wy >= virtualWorld.getTopY()) {
                break;
            }
            int layerBase = dy * origDepth * origWidth;
            for (int dz = 0; dz < origDepth; dz++) {
                int rowBase = layerBase + dz * origWidth;
                for (int dx = 0; dx < origWidth; dx++) {
                    int idx = rowBase + dx;
                    int palIdx = idx < indices.length ? indices[idx] : 0;
                    BlockState state = (palIdx >= 0 && palIdx < palette.size())
                            ? palette.get(palIdx)
                            : Blocks.AIR.getDefaultState();
                    if (state.isAir()) {
                        continue;
                    }
                    int[] rotXZ = SpatialImprintRules.rotateLocalXZ(dx, dz, origWidth, origDepth, rotationSteps);
                    BlockState placed = (blockRot == BlockRotation.NONE) ? state : state.rotate(blockRot);
                    pos.set(fp.originX() + rotXZ[0], wy, fp.originZ() + rotXZ[1]);
                    virtualWorld.setBlockState(pos, placed, PASTE_FLAGS);
                }
            }
        }
    }

    private static void emitCompletionFeedback(ServerWorld virtualWorld, PlacementFootprint fp) {
        double cx = fp.originX() + fp.width() * 0.5;
        double cy = fp.originY() + fp.height() * 0.5;
        double cz = fp.originZ() + fp.depth() * 0.5;
        virtualWorld.playSound(null, BlockPos.ofFloored(cx, cy, cz), SoundEvents.BLOCK_SCULK_CATALYST_BLOOM,
                SoundCategory.PLAYERS, 0.7f, 1.45f);
    }

    private static void clearLayerRange(ServerWorld virtualWorld, ActiveBuildData build, int minLayer, int maxLayer) {
        if (virtualWorld == null || build == null || maxLayer < minLayer) {
            return;
        }
        int minX = build.originX();
        int maxX = build.originX() + build.width() - 1;
        int minZ = build.originZ();
        int maxZ = build.originZ() + build.depth() - 1;
        int bottomY = Math.max(VirtualSpaceRules.SPAWN_Y, build.originY() + Math.max(0, minLayer));
        int topY = Math.min(virtualWorld.getTopY() - 1, build.originY() + Math.min(build.height() - 1, maxLayer));
        if (topY < bottomY) {
            return;
        }
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                virtualWorld.getChunk(cx, cz);
            }
        }
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int y = topY; y >= bottomY; y--) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    pos.set(x, y, z);
                    if (!virtualWorld.getBlockState(pos).isAir()) {
                        virtualWorld.setBlockState(pos, air, PASTE_FLAGS);
                    }
                }
            }
        }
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

    private static final int ORPHAN_BORDER_CLEANUP_RADIUS = 48;

    private static void clearOrphanedBordersInSlot(
            ServerWorld virtualWorld,
            int slotIndex,
            PlacementFootprint keep
    ) {
        if (virtualWorld == null) {
            return;
        }
        BlockPos slotCenter = VirtualSpaceRules.computeSlotCenter(slotIndex);
        int minX = slotCenter.getX() - ORPHAN_BORDER_CLEANUP_RADIUS;
        int maxX = slotCenter.getX() + ORPHAN_BORDER_CLEANUP_RADIUS;
        int minZ = slotCenter.getZ() - ORPHAN_BORDER_CLEANUP_RADIUS;
        int maxZ = slotCenter.getZ() + ORPHAN_BORDER_CLEANUP_RADIUS;

        BlockState gridGround = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
            int chunkMinZ = Math.max(minZ, cz << 4);
            int chunkMaxZ = Math.min(maxZ, (cz << 4) + 15);
            for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
                if (!virtualWorld.isChunkLoaded(cx, cz)) {
                    continue;
                }
                int chunkMinX = Math.max(minX, cx << 4);
                int chunkMaxX = Math.min(maxX, (cx << 4) + 15);
                for (int z = chunkMinZ; z <= chunkMaxZ; z++) {
                    for (int x = chunkMinX; x <= chunkMaxX; x++) {
                        if (keep != null
                                && x >= keep.borderMinX() && x <= keep.borderMaxX()
                                && z >= keep.borderMinZ() && z <= keep.borderMaxZ()) {
                            continue;
                        }
                        pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                        if (virtualWorld.getBlockState(pos).isOf(ModBlocks.SCULK_GRID_BORDER)) {
                            virtualWorld.setBlockState(pos, gridGround, PASTE_FLAGS);
                        }
                    }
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

    public static void reproduceImprintNow(
            ServerWorld virtualWorld,
            ServerPlayerEntity player,
            VirtualSpaceState stateStore,
            ImprintData imprint
    ) {
        if (virtualWorld == null || player == null || stateStore == null || imprint == null) {
            return;
        }
        ACTIVE_DISASSEMBLIES.remove(player.getUuid());
        ACTIVE_ASSEMBLIES.remove(player.getUuid());
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        int slotIndex = comp.getVirtualSpaceSlot() >= 0
                ? comp.getVirtualSpaceSlot()
                : stateStore.getOrAllocateSlot(player.getUuid());
        BlockPos playerAnchor = new BlockPos(player.getBlockX(), VirtualSpaceRules.SURFACE_Y, player.getBlockZ());
        BuildAssemblySummary summary = scheduleForwardAssembly(
                virtualWorld, player.getUuid(), stateStore, slotIndex, 0, player.getYaw(), playerAnchor
        );
        if (summary.hasBuild()) {
            ModNetworking.sendVirtualSpaceBuildBounds(
                    player, true,
                    summary.originX(), summary.originY(), summary.originZ(),
                    summary.width(), summary.height(), summary.depth()
            );
            ModNetworking.sendVirtualSpaceTransition(
                    player,
                    VirtualSpaceTransitionMath.PACKET_BUILD_ASSEMBLY,
                    slotIndex,
                    true,
                    summary.originX(),
                    summary.originY(),
                    summary.originZ(),
                    summary.width(),
                    summary.height(),
                    summary.depth(),
                    summary.assemblyDurationMs()
            );
            virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_CATALYST_BLOOM,
                    SoundCategory.PLAYERS, 0.8f, 1.4f);
        }
    }

    public static void writeImprintSummaryToEquippedChip(ItemStack interfaceStack, ImprintData saved) {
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
