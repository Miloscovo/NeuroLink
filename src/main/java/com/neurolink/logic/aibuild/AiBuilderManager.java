package com.neurolink.logic.aibuild;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfig.AiBuilderConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.SpatialImprintRules.PlacementFootprint;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.logic.VirtualSpaceRules;
import com.neurolink.logic.VirtualSpaceState;
import com.neurolink.logic.VirtualSpaceState.ActiveBuildData;
import com.neurolink.logic.VirtualSpaceState.ImprintData;
import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockOp;
import com.neurolink.logic.aibuild.AiBuildRasterizer.LocalBounds;
import com.neurolink.logic.aibuild.AiBuildRasterizer.RasterResult;
import com.neurolink.logic.aibuild.AiBuilderHttpClient.ApiResult;
import com.neurolink.logic.aibuild.AiSceneSummarizer.SceneSummary;
import com.neurolink.logic.aibuild.AiUndoStack.Snapshot;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModDimensions;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Coordinates server-side AI construction inside Neural Network Space:
 * validates requests, summarizes existing structures, invokes the OpenAI-compatible API asynchronously,
 * snapshots undo state, prints blocks frame-by-frame, and deducts energy only on successful completion.
 */
public final class AiBuilderManager {
    public static final int MAX_PROMPT_LENGTH = 500;
    public static final byte PHASE_IDLE = 0;
    public static final byte PHASE_REQUESTING = 1;
    public static final byte PHASE_PRINTING = 2;

    private static final int PASTE_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;
    private static final AtomicLong REQUEST_IDS = new AtomicLong(1);

    private record PendingJob(
            long requestId,
            AiBuildMode mode,
            int originX,
            int originY,
            int originZ,
            int effectiveMaxSize,
            int finalEnergyCost,
            CompletableFuture<ApiResult> future
    ) {
    }

    private static final class ActivePrintTask {
        final UUID playerUuid;
        final RegistryKey<World> worldKey;
        final AiBuildMode mode;
        final int originX;
        final int originY;
        final int originZ;
        final int blocksPerTick;
        final int finalEnergyCost;
        final int skippedTotal;
        final int truncatedTotal;
        final List<BlockOp<BlockState>> ops;
        final List<String> planHistory;
        int nextIndex = 0;
        int ticksElapsed = 0;

        ActivePrintTask(
                UUID playerUuid,
                RegistryKey<World> worldKey,
                AiBuildMode mode,
                int originX,
                int originY,
                int originZ,
                int blocksPerTick,
                int finalEnergyCost,
                int skippedTotal,
                int truncatedTotal,
                List<BlockOp<BlockState>> ops,
                List<String> planHistory
        ) {
            this.playerUuid = playerUuid;
            this.worldKey = worldKey;
            this.mode = mode;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.blocksPerTick = Math.max(1, blocksPerTick);
            this.finalEnergyCost = Math.max(0, finalEnergyCost);
            this.skippedTotal = Math.max(0, skippedTotal);
            this.truncatedTotal = Math.max(0, truncatedTotal);
            this.ops = ops;
            this.planHistory = planHistory;
        }
    }

    private static final Map<UUID, Long> COOLDOWN_UNTIL_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, AiUndoStack<BlockState>> UNDO_STACKS = new ConcurrentHashMap<>();
    private static final Map<UUID, List<String>> LAST_HISTORY = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingJob> PENDING_JOBS = new ConcurrentHashMap<>();
    private static final Map<UUID, ActivePrintTask> ACTIVE_PRINTS = new ConcurrentHashMap<>();

    private AiBuilderManager() {
    }

    public static void handleStatusRequest(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        sendStatus(player, "");
    }

    public static void handleBuildRequest(ServerPlayerEntity player, AiBuildMode mode, String rawPrompt) {
        if (player == null || player.isDisconnected() || mode == null) {
            return;
        }
        if (!VirtualSpaceManager.isInVirtualSpace(player)
                || VirtualSpaceManager.isPendingExit(player.getUuid())) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_only_virtual_space"), true);
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)) {
            player.sendMessage(Text.translatable("message.neurolink.dive_need_t2"), true);
            return;
        }

        String prompt = rawPrompt == null ? "" : rawPrompt.trim();
        if (prompt.isEmpty()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_empty_prompt"), true);
            return;
        }
        if (prompt.length() > MAX_PROMPT_LENGTH) {
            prompt = prompt.substring(0, MAX_PROMPT_LENGTH);
        }

        NeuroLinkConfig fullCfg = NeuroLinkConfigManager.getLocal();
        AiBuilderConfig cfg = fullCfg.aiBuilder();
        if (!cfg.enabled()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_disabled"), true);
            sendStatus(player, "");
            return;
        }
        if (!cfg.hasUsableAuth()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_missing_key"), true);
            sendStatus(player, "");
            return;
        }

        UUID uuid = player.getUuid();
        if (PENDING_JOBS.containsKey(uuid) || ACTIVE_PRINTS.containsKey(uuid)) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_busy"), true);
            sendStatus(player, "");
            return;
        }

        long now = System.currentTimeMillis();
        long cdUntil = COOLDOWN_UNTIL_MS.getOrDefault(uuid, 0L);
        if (now < cdUntil) {
            int remSec = (int) Math.ceil((cdUntil - now) / 1000.0);
            player.sendMessage(Text.translatable("message.neurolink.aibuild_cooldown", remSec), true);
            sendStatus(player, "");
            return;
        }

        int finalCost = NeuralEnergyRules.scaleEnergyCost(cfg.energyCost(), fullCfg.energy().energyCostMultiplier());
        if (!player.isCreative() && finalCost > 0 && NeuralInterfaceItem.getEnergy(equipped) < finalCost) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_no_energy", finalCost), true);
            sendStatus(player, "");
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

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        int slotIndex = comp.getVirtualSpaceSlot() >= 0
                ? comp.getVirtualSpaceSlot()
                : stateStore.getOrAllocateSlot(uuid);
        ActiveBuildData active = stateStore.getActiveBuild(uuid);
        boolean hasActive = active != null && active.currentlyPresent();

        if (mode == AiBuildMode.REMODEL && !hasActive) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_no_active_remodel"), true);
            sendStatus(player, "");
            return;
        }

        BlockPos slotCenter = VirtualSpaceRules.computeSlotCenter(slotIndex);
        int radius = (int) Math.floor(VirtualSpaceRules.PERSONAL_RADIUS);
        int originX;
        int originY = VirtualSpaceRules.SPAWN_Y;
        int originZ;
        int effectiveMaxSize = cfg.maxBuildSize();

        if (hasActive) {
            originX = active.originX();
            originZ = active.originZ();
            int maxSpanX = (slotCenter.getX() + radius - 1) - originX + 1;
            int maxSpanZ = (slotCenter.getZ() + radius - 1) - originZ + 1;
            int maxSpanY = (int) Math.floor(VirtualSpaceRules.MAX_ALLOWED_Y) - originY + 1;
            effectiveMaxSize = Math.max(1, Math.min(effectiveMaxSize, Math.min(maxSpanX, Math.min(maxSpanZ, maxSpanY))));
        } else {
            int rotSteps = SpatialImprintRules.rotationStepsFromYaw(player.getYaw());
            BlockPos playerAnchor = new BlockPos(player.getBlockX(), VirtualSpaceRules.SURFACE_Y, player.getBlockZ());
            int span = Math.max(1, Math.min(effectiveMaxSize, radius * 2 - 2));
            PlacementFootprint fp = SpatialImprintRules.computeClampedForwardPlacement(
                    slotCenter, playerAnchor, span, 1, span, rotSteps, radius
            );
            originX = fp.originX();
            originZ = fp.originZ();
            effectiveMaxSize = span;
        }

        String sceneSummaryText = "";
        if (mode == AiBuildMode.REMODEL) {
            int scanW = Math.min(active.width(), effectiveMaxSize);
            int scanH = Math.min(active.height(), effectiveMaxSize);
            int scanD = Math.min(active.depth(), effectiveMaxSize);
            ensureBoxChunksLoaded(virtualWorld, originX, originZ, originX + scanW - 1, originZ + scanD - 1);
            SceneSummary summary = AiSceneSummarizer.summarize(
                    active.width(),
                    active.height(),
                    active.depth(),
                    effectiveMaxSize,
                    (lx, ly, lz) -> virtualWorld.getBlockState(new BlockPos(originX + lx, originY + ly, originZ + lz)),
                    AiBuildBlockFilter.minecraftValidator(),
                    LAST_HISTORY.getOrDefault(uuid, List.of())
            );
            if (summary.clampedToMaxBuildSize()) {
                player.sendMessage(Text.translatable("message.neurolink.aibuild_remodel_clamped", effectiveMaxSize), false);
            }
            sceneSummaryText = summary.toPromptText();
        }

        String systemPrompt = AiBuildPrompts.buildSystemPrompt(mode, effectiveMaxSize, cfg.maxPrimitivesPerRequest());
        String userPrompt = AiBuildPrompts.buildUserPrompt(mode, prompt, sceneSummaryText);

        long reqId = REQUEST_IDS.getAndIncrement();
        CompletableFuture<ApiResult> future = AiBuilderHttpClient.requestPlanAsync(cfg, systemPrompt, userPrompt);
        PendingJob job = new PendingJob(reqId, mode, originX, originY, originZ, effectiveMaxSize, finalCost, future);
        PENDING_JOBS.put(uuid, job);

        sendStatus(player, "");
        player.sendMessage(Text.translatable("message.neurolink.aibuild_requesting"), true);

        final int maxPrims = cfg.maxPrimitivesPerRequest();
        final int maxBlocks = cfg.maxBlocksPerBuild();
        final int blocksPerTick = cfg.blocksPerTick();
        future.thenAccept(result -> server.execute(() -> onPlanResponse(server, uuid, reqId, result, maxPrims, maxBlocks, blocksPerTick)));
    }

    private static void onPlanResponse(
            MinecraftServer server,
            UUID uuid,
            long reqId,
            ApiResult result,
            int maxPrimitives,
            int maxBlocksPerBuild,
            int blocksPerTick
    ) {
        PendingJob job = PENDING_JOBS.get(uuid);
        if (job == null || job.requestId() != reqId) {
            return;
        }
        PENDING_JOBS.remove(uuid);

        ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
        if (player == null || player.isDisconnected() || !player.isAlive()
                || !VirtualSpaceManager.isInVirtualSpace(player)
                || VirtualSpaceManager.isPendingExit(uuid)) {
            return;
        }

        if (!result.isSuccess()) {
            String key = switch (result.status()) {
                case TIMEOUT -> "message.neurolink.aibuild_timeout";
                case CANCELLED -> "message.neurolink.aibuild_cancelled";
                default -> "message.neurolink.aibuild_api_error";
            };
            player.sendMessage(Text.translatable(key, result.errorMessage()), true);
            sendStatus(player, result.errorMessage());
            return;
        }

        AiBuildPlan plan = AiBuildDslParser.parse(result.content(), job.effectiveMaxSize(), maxPrimitives);
        if (plan.isEmpty()) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_parse_empty"), true);
            sendStatus(player, "");
            return;
        }

        ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (virtualWorld == null) {
            sendStatus(player, "");
            return;
        }

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        ActiveBuildData active = stateStore.getActiveBuild(uuid);
        boolean hadActive = active != null && active.currentlyPresent();
        int ox = job.originX();
        int oy = job.originY();
        int oz = job.originZ();
        int maxSize = job.effectiveMaxSize();

        ensureBoxChunksLoaded(virtualWorld, ox - 1, oz - 1, ox + maxSize, oz + maxSize);

        RasterResult<BlockState> raster = AiBuildRasterizer.rasterize(
                plan,
                maxSize,
                maxBlocksPerBuild,
                AiBuildBlockFilter.minecraftValidator(),
                (lx, ly, lz) -> virtualWorld.getBlockState(new BlockPos(ox + lx, oy + ly, oz + lz))
        );
        if (raster.isEmpty()) {
            player.sendMessage(Text.translatable(
                    "message.neurolink.aibuild_no_valid_blocks",
                    plan.skippedPrimitives() + raster.skippedInvalidBlocks()
            ), true);
            sendStatus(player, "");
            return;
        }

        // Compute snapshot & target bounds safely
        LocalBounds nonAir = raster.nonAirBounds();
        int snapMinX = ox;
        int snapMinZ = oz;
        int snapMaxX = ox + maxSize - 1;
        int snapMaxZ = oz + maxSize - 1;
        int snapMaxY = oy + maxSize - 1;
        if (hadActive) {
            snapMinX = Math.min(snapMinX, active.originX());
            snapMinZ = Math.min(snapMinZ, active.originZ());
            snapMaxX = Math.max(snapMaxX, active.originX() + active.width() - 1);
            snapMaxZ = Math.max(snapMaxZ, active.originZ() + active.depth() - 1);
            snapMaxY = Math.max(snapMaxY, active.originY() + active.height() - 1);
        }
        snapMaxY = Math.min(virtualWorld.getTopY() - 1, snapMaxY);

        ensureBoxChunksLoaded(virtualWorld, snapMinX - 1, snapMinZ - 1, snapMaxX + 1, snapMaxZ + 1);
        Snapshot<BlockState> snapshot = captureSnapshot(
                virtualWorld, active, snapMinX, oy, snapMinZ,
                snapMaxX - snapMinX + 1, snapMaxY - oy + 1, snapMaxZ - snapMinZ + 1,
                LAST_HISTORY.getOrDefault(uuid, List.of())
        );
        UNDO_STACKS.computeIfAbsent(uuid, k -> new AiUndoStack<>()).push(snapshot);

        // Compute new ActiveBuildData bounds
        ImprintData imprint = stateStore.getImprint(uuid);
        int keptVersion = imprint != null ? imprint.version() : 0;

        int nextOriginX;
        int nextOriginZ;
        int nextW;
        int nextH;
        int nextD;
        boolean nextPresent;
        if (job.mode() == AiBuildMode.SCRATCH) {
            if (hadActive) {
                clearArea(virtualWorld, active.originX(), active.originY(), active.originZ(),
                        active.originX() + active.width() - 1,
                        Math.min(virtualWorld.getTopY() - 1, active.originY() + active.height() - 1),
                        active.originZ() + active.depth() - 1);
                restoreGroundRange(virtualWorld, active.originX() - 1, active.originZ() - 1,
                        active.originX() + active.width(), active.originZ() + active.depth());
            }
            if (nonAir != null) {
                nextOriginX = ox + nonAir.minX();
                nextOriginZ = oz + nonAir.minZ();
                nextW = nonAir.width();
                nextH = Math.max(1, nonAir.maxY() + 1);
                nextD = nonAir.depth();
                nextPresent = true;
            } else {
                nextOriginX = ox;
                nextOriginZ = oz;
                nextW = 1;
                nextH = 1;
                nextD = 1;
                nextPresent = false;
            }
        } else {
            // REMODEL preserves existing blocks and expands bounds only if new blocks reach outside
            int rMinX = hadActive ? active.originX() : ox;
            int rMinZ = hadActive ? active.originZ() : oz;
            int rMaxX = hadActive ? active.originX() + active.width() - 1 : ox;
            int rMaxZ = hadActive ? active.originZ() + active.depth() - 1 : oz;
            int rMaxY = hadActive ? active.originY() + active.height() - 1 : oy;
            if (nonAir != null) {
                rMinX = Math.min(rMinX, ox + nonAir.minX());
                rMinZ = Math.min(rMinZ, oz + nonAir.minZ());
                rMaxX = Math.max(rMaxX, ox + nonAir.maxX());
                rMaxZ = Math.max(rMaxZ, oz + nonAir.maxZ());
                rMaxY = Math.max(rMaxY, oy + nonAir.maxY());
            }
            if (hadActive) {
                restoreGroundRange(virtualWorld, active.originX() - 1, active.originZ() - 1,
                        active.originX() + active.width(), active.originZ() + active.depth());
            }
            nextOriginX = rMinX;
            nextOriginZ = rMinZ;
            nextW = rMaxX - rMinX + 1;
            nextH = Math.max(1, rMaxY - oy + 1);
            nextD = rMaxZ - rMinZ + 1;
            nextPresent = true;
        }

        if (nextPresent) {
            ensureBoxChunksLoaded(virtualWorld, nextOriginX - 1, nextOriginZ - 1,
                    nextOriginX + nextW, nextOriginZ + nextD);
            layBorderRing(virtualWorld, nextOriginX, nextOriginZ, nextW, nextD);
        }
        stateStore.setActiveBuild(uuid, new ActiveBuildData(
                keptVersion, nextOriginX, oy, nextOriginZ, nextW, nextH, nextD, nextPresent
        ));
        ModNetworking.sendVirtualSpaceBuildBounds(
                player, nextPresent, nextOriginX, oy, nextOriginZ, nextW, nextH, nextD
        );

        List<String> newHistory = new ArrayList<>();
        if (job.mode() == AiBuildMode.REMODEL) {
            newHistory.addAll(LAST_HISTORY.getOrDefault(uuid, List.of()));
        }
        for (AiBuildPlan.Primitive p : plan.primitives()) {
            newHistory.add(p.toCompactSummary());
        }
        if (newHistory.size() > AiSceneSummarizer.DEFAULT_MAX_HISTORY) {
            newHistory = new ArrayList<>(newHistory.subList(newHistory.size() - AiSceneSummarizer.DEFAULT_MAX_HISTORY, newHistory.size()));
        }

        int skippedTotal = plan.skippedPrimitives() + raster.skippedInvalidBlocks();
        int truncatedTotal = plan.truncatedPrimitives() + raster.truncatedBlocks();
        ActivePrintTask task = new ActivePrintTask(
                uuid,
                virtualWorld.getRegistryKey(),
                job.mode(),
                ox, oy, oz,
                blocksPerTick,
                job.finalEnergyCost(),
                skippedTotal,
                truncatedTotal,
                raster.operations(),
                newHistory
        );
        ACTIVE_PRINTS.put(uuid, task);
        if (nextPresent) {
            ModNetworking.sendAiBuildMaterializeStart(player, nextOriginX, oy, nextOriginZ, nextW, nextH, nextD);
        }
        sendStatus(player, plan.summary());
    }

    public static void tickServer(MinecraftServer server) {
        if (server == null || ACTIVE_PRINTS.isEmpty()) {
            return;
        }
        for (ActivePrintTask task : List.copyOf(ACTIVE_PRINTS.values())) {
            ServerWorld world = server.getWorld(task.worldKey);
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(task.playerUuid);
            if (world == null || player == null || player.isDisconnected() || !player.isAlive()
                    || !VirtualSpaceManager.isInVirtualSpace(player)
                    || VirtualSpaceManager.isPendingExit(task.playerUuid)) {
                ACTIVE_PRINTS.remove(task.playerUuid, task);
                if (player != null && !player.isDisconnected()) {
                    ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_CLEAR);
                }
                continue;
            }

            task.ticksElapsed++;
            int end = Math.min(task.ops.size(), task.nextIndex + task.blocksPerTick);
            BlockPos.Mutable pos = new BlockPos.Mutable();
            int sampleX = task.originX;
            int sampleY = task.originY;
            int sampleZ = task.originZ;
            int maxPlacedY = task.originY;
            List<BlockPos> placedNonAir = new ArrayList<>(Math.max(1, end - task.nextIndex));

            for (int i = task.nextIndex; i < end; i++) {
                BlockOp<BlockState> op = task.ops.get(i);
                int wx = task.originX + op.x();
                int wy = task.originY + op.y();
                int wz = task.originZ + op.z();
                if (wy < VirtualSpaceRules.SPAWN_Y || wy >= world.getTopY()) {
                    continue;
                }
                pos.set(wx, wy, wz);
                world.setBlockState(pos, op.state(), PASTE_FLAGS);
                sampleX = wx;
                sampleY = wy;
                sampleZ = wz;
                if (!op.state().isAir()) {
                    placedNonAir.add(pos.toImmutable());
                    if (wy + 1 > maxPlacedY) {
                        maxPlacedY = wy + 1;
                    }
                }
            }
            task.nextIndex = end;

            if (!placedNonAir.isEmpty()) {
                ModNetworking.sendAiBuildMaterializeBatch(player, placedNonAir, maxPlacedY);
            }

            if (task.ticksElapsed % 3 == 1 && task.nextIndex < task.ops.size()) {
                float progress = (float) task.nextIndex / Math.max(1, task.ops.size());
                world.playSound(null, new BlockPos(sampleX, sampleY, sampleZ), SoundEvents.BLOCK_SCULK_PLACE,
                        SoundCategory.PLAYERS, 0.35f, 1.05f + 0.45f * progress);
            }

            if (task.nextIndex >= task.ops.size()) {
                ACTIVE_PRINTS.remove(task.playerUuid, task);
                finishPrintTask(player, world, task);
            } else if (task.ticksElapsed % 4 == 0) {
                sendStatus(player, "");
            }
        }
    }

    private static void finishPrintTask(ServerPlayerEntity player, ServerWorld world, ActivePrintTask task) {
        UUID uuid = player.getUuid();
        List<BlockPos> extraPlaced = runPostPrintPolish(world, task);
        if (!extraPlaced.isEmpty()) {
            int maxExtraY = task.originY;
            for (BlockPos p : extraPlaced) {
                if (p.getY() + 1 > maxExtraY) {
                    maxExtraY = p.getY() + 1;
                }
            }
            ModNetworking.sendAiBuildMaterializeBatch(player, extraPlaced, maxExtraY);
        }
        ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_FINISH);
        LAST_HISTORY.put(uuid, List.copyOf(task.planHistory));

        AiBuilderConfig cfg = NeuroLinkConfigManager.getLocal().aiBuilder();
        if (cfg.cooldownSeconds() > 0) {
            COOLDOWN_UNTIL_MS.put(uuid, System.currentTimeMillis() + cfg.cooldownSeconds() * 1000L);
        }

        if (!player.isCreative() && task.finalEnergyCost > 0) {
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, task.finalEnergyCost)) {
                int current = NeuralInterfaceItem.getEnergy(comp.getEquippedInterface());
                if (current > 0) {
                    NeuralInterfaceItem.tryConsumeEnergy(player, comp, current);
                }
            }
        }

        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SCULK_CATALYST_BLOOM,
                SoundCategory.PLAYERS, 0.75f, 1.35f);

        int placed = task.ops.size();
        if (task.skippedTotal > 0 || task.truncatedTotal > 0) {
            player.sendMessage(Text.translatable(
                    "message.neurolink.aibuild_done_with_skips",
                    placed, task.skippedTotal, task.truncatedTotal
            ), false);
        } else {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_done", placed), true);
        }
        sendStatus(player, "");
    }

    /**
     * Completes two-block doors/plants/beds and updates neighbor-connected shapes
     * (glass panes, iron bars, fences, walls, corner stairs) without popping unsupported decor.
     */
    private static List<BlockPos> runPostPrintPolish(ServerWorld world, ActivePrintTask task) {
        if (world == null || task == null || task.ops.isEmpty()) {
            return List.of();
        }
        Set<BlockPos> touched = new HashSet<>();
        List<BlockPos> extraPlaced = new ArrayList<>();
        for (BlockOp<BlockState> op : task.ops) {
            BlockPos pos = new BlockPos(task.originX + op.x(), task.originY + op.y(), task.originZ + op.z());
            if (pos.getY() < VirtualSpaceRules.SPAWN_Y || pos.getY() >= world.getTopY()) {
                continue;
            }
            touched.add(pos);
            BlockState state = world.getBlockState(pos);
            Block block = state.getBlock();
            if (block instanceof DoorBlock && state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                BlockPos upper = pos.up();
                if (upper.getY() < world.getTopY() && world.getBlockState(upper).isAir()) {
                    world.setBlockState(upper, state.with(DoorBlock.HALF, DoubleBlockHalf.UPPER), PASTE_FLAGS);
                    touched.add(upper);
                    extraPlaced.add(upper);
                }
            } else if (block instanceof TallPlantBlock && state.get(TallPlantBlock.HALF) == DoubleBlockHalf.LOWER) {
                BlockPos upper = pos.up();
                if (upper.getY() < world.getTopY() && world.getBlockState(upper).isAir()) {
                    world.setBlockState(upper, state.with(TallPlantBlock.HALF, DoubleBlockHalf.UPPER), PASTE_FLAGS);
                    touched.add(upper);
                    extraPlaced.add(upper);
                }
            } else if (block instanceof BedBlock && state.get(BedBlock.PART) == BedPart.FOOT) {
                BlockPos head = pos.offset(state.get(BedBlock.FACING));
                if (head.getY() >= VirtualSpaceRules.SPAWN_Y && head.getY() < world.getTopY() && world.getBlockState(head).isAir()) {
                    world.setBlockState(head, state.with(BedBlock.PART, BedPart.HEAD), PASTE_FLAGS);
                    touched.add(head);
                    extraPlaced.add(head);
                }
            }
        }

        Set<BlockPos> updateTargets = new HashSet<>(touched.size() * 2);
        for (BlockPos p : touched) {
            updateTargets.add(p);
            for (Direction dir : Direction.values()) {
                BlockPos np = p.offset(dir);
                if (np.getY() >= VirtualSpaceRules.SPAWN_Y && np.getY() < world.getTopY()) {
                    updateTargets.add(np);
                }
            }
        }

        for (BlockPos p : updateTargets) {
            BlockState orig = world.getBlockState(p);
            if (orig.isAir()) {
                continue;
            }
            BlockState updated = orig;
            for (Direction dir : Direction.values()) {
                BlockPos np = p.offset(dir);
                BlockState candidate = updated.getStateForNeighborUpdate(dir, world.getBlockState(np), world, p, np);
                // Never delete decorative blocks (torches, lanterns, signs) during shape reconnection
                if (!candidate.isAir()) {
                    updated = candidate;
                }
            }
            if (!updated.equals(orig)) {
                world.setBlockState(p, updated, PASTE_FLAGS);
            }
        }
        return extraPlaced;
    }

    public static boolean isBusy(UUID uuid) {
        return uuid != null && (PENDING_JOBS.containsKey(uuid) || ACTIVE_PRINTS.containsKey(uuid));
    }

    /**
     * Pushes the player's current active reproduction-zone blocks and bounds onto the AI undo stack
     * so external overwrites (such as importing a {@code .litematic} file) can be rolled back.
     */
    public static void pushExternalUndoSnapshot(ServerWorld virtualWorld, ServerPlayerEntity player) {
        if (virtualWorld == null || player == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        UUID uuid = player.getUuid();
        ActiveBuildData active = VirtualSpaceState.get(server).getActiveBuild(uuid);
        int minX, minY, minZ, w, h, d;
        if (active != null && active.currentlyPresent()) {
            minX = active.originX();
            minY = active.originY();
            minZ = active.originZ();
            w = active.width();
            h = active.height();
            d = active.depth();
            ensureBoxChunksLoaded(virtualWorld, minX - 1, minZ - 1, minX + w, minZ + d);
        } else {
            minX = player.getBlockX();
            minY = VirtualSpaceRules.SPAWN_Y;
            minZ = player.getBlockZ();
            w = 1;
            h = 1;
            d = 1;
        }
        List<String> prevHistory = LAST_HISTORY.getOrDefault(uuid, List.of());
        Snapshot<BlockState> snap = captureSnapshot(virtualWorld, active, minX, minY, minZ, w, h, d, prevHistory);
        UNDO_STACKS.computeIfAbsent(uuid, k -> new AiUndoStack<>()).push(snap);
        LAST_HISTORY.remove(uuid);
        sendStatus(player, "");
    }

    public static void handleUndoRequest(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        if (!VirtualSpaceManager.isInVirtualSpace(player) || VirtualSpaceManager.isPendingExit(player.getUuid())) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_only_virtual_space"), true);
            return;
        }
        UUID uuid = player.getUuid();
        if (PENDING_JOBS.containsKey(uuid) || ACTIVE_PRINTS.containsKey(uuid)) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_cancel_before_undo"), true);
            sendStatus(player, "");
            return;
        }
        AiUndoStack<BlockState> stack = UNDO_STACKS.get(uuid);
        Snapshot<BlockState> snapshot = stack != null ? stack.pop() : null;
        if (snapshot == null) {
            player.sendMessage(Text.translatable("message.neurolink.aibuild_undo_empty"), true);
            sendStatus(player, "");
            return;
        }
        ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_CLEAR);
        MinecraftServer server = player.getServer();
        ServerWorld virtualWorld = server != null ? server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD) : null;
        if (virtualWorld == null) {
            return;
        }
        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        ActiveBuildData currentActive = stateStore.getActiveBuild(uuid);

        ensureBoxChunksLoaded(virtualWorld, snapshot.originX() - 1, snapshot.originZ() - 1,
                snapshot.originX() + snapshot.width(), snapshot.originZ() + snapshot.depth());
        if (currentActive != null && currentActive.currentlyPresent()) {
            ensureBoxChunksLoaded(virtualWorld, currentActive.originX() - 1, currentActive.originZ() - 1,
                    currentActive.originX() + currentActive.width(), currentActive.originZ() + currentActive.depth());
            clearArea(virtualWorld, currentActive.originX(), currentActive.originY(), currentActive.originZ(),
                    currentActive.originX() + currentActive.width() - 1,
                    Math.min(virtualWorld.getTopY() - 1, currentActive.originY() + currentActive.height() - 1),
                    currentActive.originZ() + currentActive.depth() - 1);
            restoreGroundRange(virtualWorld, currentActive.originX() - 1, currentActive.originZ() - 1,
                    currentActive.originX() + currentActive.width(), currentActive.originZ() + currentActive.depth());
        }

        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int dy = 0; dy < snapshot.height(); dy++) {
            for (int dz = 0; dz < snapshot.depth(); dz++) {
                for (int dx = 0; dx < snapshot.width(); dx++) {
                    pos.set(snapshot.originX() + dx, snapshot.originY() + dy, snapshot.originZ() + dz);
                    BlockState target = snapshot.stateAt(dx, dy, dz, air);
                    if (!virtualWorld.getBlockState(pos).equals(target)) {
                        virtualWorld.setBlockState(pos, target, PASTE_FLAGS);
                    }
                }
            }
        }
        restoreGroundRange(virtualWorld, snapshot.originX() - 1, snapshot.originZ() - 1,
                snapshot.originX() + snapshot.width(), snapshot.originZ() + snapshot.depth());

        if (snapshot.hadActiveBuild()) {
            ensureBoxChunksLoaded(virtualWorld, snapshot.activeOriginX() - 1, snapshot.activeOriginZ() - 1,
                    snapshot.activeOriginX() + snapshot.activeWidth(), snapshot.activeOriginZ() + snapshot.activeDepth());
            layBorderRing(virtualWorld, snapshot.activeOriginX(), snapshot.activeOriginZ(),
                    snapshot.activeWidth(), snapshot.activeDepth());
            stateStore.setActiveBuild(uuid, new ActiveBuildData(
                    snapshot.renderedVersion(),
                    snapshot.activeOriginX(), snapshot.activeOriginY(), snapshot.activeOriginZ(),
                    snapshot.activeWidth(), snapshot.activeHeight(), snapshot.activeDepth(),
                    true
            ));
            ModNetworking.sendVirtualSpaceBuildBounds(
                    player, true,
                    snapshot.activeOriginX(), snapshot.activeOriginY(), snapshot.activeOriginZ(),
                    snapshot.activeWidth(), snapshot.activeHeight(), snapshot.activeDepth()
            );
        } else {
            stateStore.setActiveBuild(uuid, new ActiveBuildData(
                    snapshot.renderedVersion(),
                    snapshot.activeOriginX(), snapshot.activeOriginY(), snapshot.activeOriginZ(),
                    1, 1, 1,
                    false
            ));
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
        }

        if (snapshot.previousHistory().isEmpty()) {
            LAST_HISTORY.remove(uuid);
        } else {
            LAST_HISTORY.put(uuid, snapshot.previousHistory());
        }
        virtualWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 0.7f, 0.85f);
        player.sendMessage(Text.translatable("message.neurolink.aibuild_undo_done"), true);
        sendStatus(player, "");
    }

    public static void handleCancelRequest(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        UUID uuid = player.getUuid();
        PendingJob job = PENDING_JOBS.remove(uuid);
        if (job != null) {
            job.future().cancel(true);
            player.sendMessage(Text.translatable("message.neurolink.aibuild_cancelled"), true);
            sendStatus(player, "");
            return;
        }
        ActivePrintTask print = ACTIVE_PRINTS.remove(uuid);
        if (print != null) {
            ModNetworking.sendAiBuildMaterializeEvent(player, AiBuildMaterializeMath.EVENT_CLEAR);
            player.sendMessage(Text.translatable("message.neurolink.aibuild_stopped_printing"), true);
            sendStatus(player, "");
        }
    }

    public static void clearPlayerSession(UUID uuid) {
        if (uuid == null) {
            return;
        }
        PendingJob job = PENDING_JOBS.remove(uuid);
        if (job != null) {
            job.future().cancel(true);
        }
        ACTIVE_PRINTS.remove(uuid);
        UNDO_STACKS.remove(uuid);
        LAST_HISTORY.remove(uuid);
    }

    public static void clearAllSessions() {
        for (PendingJob job : PENDING_JOBS.values()) {
            try {
                job.future().cancel(true);
            } catch (Exception ex) {
                NeuroLinkMod.LOGGER.debug("Ignoring AI builder cancel error on shutdown: {}", ex.getMessage());
            }
        }
        PENDING_JOBS.clear();
        ACTIVE_PRINTS.clear();
        UNDO_STACKS.clear();
        LAST_HISTORY.clear();
        COOLDOWN_UNTIL_MS.clear();
    }

    private static void sendStatus(ServerPlayerEntity player, String detail) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        UUID uuid = player.getUuid();
        AiBuilderConfig cfg = NeuroLinkConfigManager.getLocal().aiBuilder();
        boolean enabled = cfg.enabled();
        boolean authReady = cfg.hasUsableAuth();
        long cdUntil = COOLDOWN_UNTIL_MS.getOrDefault(uuid, 0L);
        int cdRemaining = (int) Math.max(0, Math.ceil((cdUntil - System.currentTimeMillis()) / 1000.0));
        AiUndoStack<BlockState> stack = UNDO_STACKS.get(uuid);
        int undoDepth = stack != null ? stack.size() : 0;

        byte phase = PHASE_IDLE;
        int done = 0;
        int total = 0;
        PendingJob job = PENDING_JOBS.get(uuid);
        ActivePrintTask print = ACTIVE_PRINTS.get(uuid);
        if (job != null) {
            phase = PHASE_REQUESTING;
        } else if (print != null) {
            phase = PHASE_PRINTING;
            done = print.nextIndex;
            total = print.ops.size();
        }
        ModNetworking.sendAiBuildStatus(player, enabled, authReady, cdRemaining, undoDepth, phase, done, total, detail == null ? "" : detail);
    }

    private static Snapshot<BlockState> captureSnapshot(
            ServerWorld world,
            ActiveBuildData active,
            int minX,
            int minY,
            int minZ,
            int width,
            int height,
            int depth,
            List<String> history
    ) {
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> indexMap = new HashMap<>();
        BlockState air = Blocks.AIR.getDefaultState();
        palette.add(air);
        indexMap.put(air, 0);

        int[] indices = new int[Math.max(0, width * height * depth)];
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int idx = 0;
        for (int dy = 0; dy < height; dy++) {
            for (int dz = 0; dz < depth; dz++) {
                for (int dx = 0; dx < width; dx++) {
                    pos.set(minX + dx, minY + dy, minZ + dz);
                    BlockState st = world.getBlockState(pos);
                    Integer palIdx = indexMap.get(st);
                    if (palIdx == null) {
                        palIdx = palette.size();
                        palette.add(st);
                        indexMap.put(st, palIdx);
                    }
                    indices[idx++] = palIdx;
                }
            }
        }
        boolean hadActive = active != null && active.currentlyPresent();
        int ver = active != null ? active.renderedVersion() : 0;
        int aOx = hadActive ? active.originX() : minX;
        int aOy = hadActive ? active.originY() : minY;
        int aOz = hadActive ? active.originZ() : minZ;
        int aW = hadActive ? active.width() : width;
        int aH = hadActive ? active.height() : height;
        int aD = hadActive ? active.depth() : depth;
        return new Snapshot<>(hadActive, ver, aOx, aOy, aOz, aW, aH, aD, minX, minY, minZ, width, height, depth, palette, indices, history);
    }

    private static void clearArea(ServerWorld world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int y = maxY; y >= minY; y--) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    pos.set(x, y, z);
                    if (!world.getBlockState(pos).isAir()) {
                        world.setBlockState(pos, air, PASTE_FLAGS);
                    }
                }
            }
        }
    }

    private static void restoreGroundRange(ServerWorld world, int minX, int minZ, int maxX, int maxZ) {
        BlockState ground = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                if (!world.getBlockState(pos).isOf(ModBlocks.SCULK_GRID_BLOCK)) {
                    world.setBlockState(pos, ground, PASTE_FLAGS);
                }
            }
        }
    }

    private static void layBorderRing(ServerWorld world, int originX, int originZ, int width, int depth) {
        int bMinX = originX - 1;
        int bMaxX = originX + width;
        int bMinZ = originZ - 1;
        int bMaxZ = originZ + depth;
        BlockState ground = ModBlocks.SCULK_GRID_BLOCK.getDefaultState();
        BlockState border = ModBlocks.SCULK_GRID_BORDER.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int z = bMinZ; z <= bMaxZ; z++) {
            for (int x = bMinX; x <= bMaxX; x++) {
                pos.set(x, VirtualSpaceRules.SURFACE_Y, z);
                boolean onPerimeter = x == bMinX || x == bMaxX || z == bMinZ || z == bMaxZ;
                world.setBlockState(pos, onPerimeter ? border : ground, PASTE_FLAGS);
            }
        }
    }

    private static void ensureBoxChunksLoaded(ServerWorld world, int minX, int minZ, int maxX, int maxZ) {
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                world.getChunk(cx, cz);
            }
        }
    }
}
