package com.neurolink.client;

import com.neurolink.NeuroLinkMod;
import com.neurolink.client.hud.ArDrawHelper;
import com.neurolink.client.render.EntityHologramTransitionRenderer;
import com.neurolink.client.render.EntityHologramTransitionRenderer.EntityTransitionState;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.VirtualSpaceRules;
import com.neurolink.logic.VirtualSpaceTransitionMath;
import com.neurolink.network.ModNetworking.ExitLiveEntitiesPayload;
import com.neurolink.registry.ModBlocks;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.BambooSaplingBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.SeagrassBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.TallSeagrassBlock;
import net.minecraft.block.VineBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates the seamless in-world transition into and out of Neural Network Space:
 * - Suppresses vanilla dimension loading screens via client mixins,
 * - Cross-fades sky, clouds, and horizon fog smoothly so distant geometry melts rather than pops,
 * - Captures both solid blocks and zero-collision foliage/ground cover (grass, tall grass, flowers, snow)
 *   using OutlineShape bounds as translucent Sculk Cyber-Grid cuboids,
 * - Plays mirror dual-stage reverse playback on exit: homing + top-down disassembly + terrain rise
 *   in Neural Network Space, followed by an inward 32m -> 0m receding wave back in reality.
 */
public final class ClientVirtualSpaceTransition {
    public static final Identifier SCULK_GRID_TEXTURE = new Identifier(NeuroLinkMod.MOD_ID, "textures/block/sculk_grid_block.png");
    public static final Identifier SCULK_GRID_BORDER_TEXTURE = new Identifier(NeuroLinkMod.MOD_ID, "textures/block/sculk_grid_border.png");

    private static final float GRID_FACE_NUDGE = 0.003f;
    private static final float FRONTIER_NUDGE = 0.0045f;
    private static final double BOUNDARY_EPS = 0.002;
    private static final int MAX_CAPTURED_FACES = 80000;
    private static final int[] SHELL_STEPS = {12, 20, 28, 36, 42, 48};
    private static final Box FULL_BLOCK_BOX = new Box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);

    public enum Phase {
        NONE,
        PRE_DIVE_GRID,
        FLATTEN_TO_GRID,
        ASSEMBLING_BUILD,
        PRE_EXIT_REVERSE,
        EXIT_DISSOLVE
    }

    private record RelativeFace(
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float x4, float y4, float z4,
            float u0, float v0, float u1, float v1,
            float nx, float ny, float nz,
            float cx, float cy, float cz,
            float distance,
            float horizDist,
            boolean nonSolidOutline,
            boolean isVegetation
    ) {
    }

    private record AssemblySpec(
            int originX,
            int originY,
            int originZ,
            int width,
            int height,
            int depth,
            long durationMs
    ) {
    }

    private static Phase phase = Phase.NONE;
    private static long phaseStartMs = 0L;

    private static boolean suppressLoadingScreens = false;
    private static boolean respawnEnteringVirtual = false;

    private static int activeSlotIndex = 0;
    private static double originAnchorX = 0.0;
    private static double originAnchorY = 0.0;
    private static double originAnchorZ = 0.0;
    private static double virtualSpawnX = 0.5;
    private static double virtualSpawnZ = 0.5;
    private static float preservedYaw = 0.0f;
    private static float preservedPitch = 0.0f;

    private static int bakedShellIndex = 0;
    private static final List<RelativeFace> CAPTURED_FACES = new ArrayList<>(4096);
    private static final List<RelativeFace> ENTRY_SNAPSHOT_FACES = new ArrayList<>(4096);
    private static double snapshotAnchorX = 0.0;
    private static double snapshotAnchorY = 0.0;
    private static double snapshotAnchorZ = 0.0;

    private static long virtualEnterMs = -1L;
    private static long virtualChunksReadyMs = -1L;

    private static AssemblySpec pendingEntryAssembly = null;
    private static AssemblySpec activeAssembly = null;
    private static long assemblyStartMs = 0L;

    private static AssemblySpec activeDisassembly = null;
    private static long preExitDurationMs = VirtualSpaceTransitionMath.PRE_EXIT_NO_BUILD_DURATION_MS;
    private static boolean preExitTerrainStarted = false;
    private static double preExitTargetX = 0.5;
    private static double preExitTargetY = VirtualSpaceRules.SPAWN_Y;
    private static double preExitTargetZ = 0.5;
    private static long lastRespawnExitMs = -1L;
    private static boolean exitAnchorSynced = false;
    private static boolean preDiveMidPulsePlayed = false;
    private static long lastSwapSyncMs = -1L;

    private ClientVirtualSpaceTransition() {
    }

    public static void reset() {
        phase = Phase.NONE;
        phaseStartMs = 0L;
        suppressLoadingScreens = false;
        respawnEnteringVirtual = false;
        bakedShellIndex = 0;
        CAPTURED_FACES.clear();
        ENTRY_SNAPSHOT_FACES.clear();
        EntityHologramTransitionRenderer.clearSnapshots();
        virtualEnterMs = -1L;
        virtualChunksReadyMs = -1L;
        pendingEntryAssembly = null;
        activeAssembly = null;
        assemblyStartMs = 0L;
        activeDisassembly = null;
        preExitDurationMs = VirtualSpaceTransitionMath.PRE_EXIT_NO_BUILD_DURATION_MS;
        preExitTerrainStarted = false;
        lastRespawnExitMs = -1L;
        exitAnchorSynced = false;
        preDiveMidPulsePlayed = false;
        lastSwapSyncMs = -1L;
    }

    public static double getTransitionFovOffset() {
        long now = System.currentTimeMillis();
        long elapsed = now - phaseStartMs;
        return switch (phase) {
            case PRE_DIVE_GRID -> VirtualSpaceTransitionMath.computePreDiveFovOffset(elapsed);
            case FLATTEN_TO_GRID -> VirtualSpaceTransitionMath.computeVirtualEntryFovOffset(elapsed);
            case PRE_EXIT_REVERSE -> {
                boolean hasBuild = activeDisassembly != null;
                long terrainElapsed = VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(elapsed, hasBuild);
                long terrainDuration = VirtualSpaceTransitionMath.computePreExitTerrainDurationMs();
                yield VirtualSpaceTransitionMath.computePreExitFovOffset(terrainElapsed, terrainDuration);
            }
            case EXIT_DISSOLVE -> VirtualSpaceTransitionMath.computeExitFovOffset(elapsed);
            default -> 0.0;
        };
    }

    public static boolean shouldSuppressLoadingScreens() {
        return suppressLoadingScreens;
    }

    public static boolean shouldLockMovement() {
        return phase == Phase.PRE_DIVE_GRID || phase == Phase.PRE_EXIT_REVERSE;
    }

    public static boolean isBusyTransitioning() {
        return phase == Phase.PRE_DIVE_GRID || phase == Phase.FLATTEN_TO_GRID || phase == Phase.PRE_EXIT_REVERSE;
    }

    public static boolean isPreExiting() {
        return phase == Phase.PRE_EXIT_REVERSE;
    }

    /**
     * Prevents own surrogate body rendering outside mob-projection and handles entity transition state
     * across reality entry, flattening, and reality exit restoration.
     */
    public static EntityTransitionState evaluateEntityTransitionState(Entity entity) {
        if (entity == null) {
            return EntityTransitionState.NONE;
        }
        boolean ownSurrogate = isOwnSurrogateBody(entity);
        boolean activeReality = isActiveRealityEntityTransition();
        if (!ownSurrogate && !activeReality) {
            return EntityTransitionState.NONE;
        }
        long elapsed = activeReality ? Math.max(0L, System.currentTimeMillis() - phaseStartMs) : 0L;
        boolean entering = phase == Phase.PRE_DIVE_GRID;
        return EntityHologramTransitionRenderer.evaluateEntityState(
                entity,
                entering,
                activeReality,
                elapsed,
                originAnchorX,
                originAnchorY,
                originAnchorZ,
                snapshotAnchorX,
                snapshotAnchorZ,
                ownSurrogate
        );
    }

    public static boolean shouldSuppressEntityRender(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (isOwnSurrogateBody(entity)) {
            return true;
        }
        if (!isActiveRealityEntityTransition()) {
            return false;
        }
        return evaluateEntityTransitionState(entity).suppressAll();
    }

    public static boolean shouldHideEntityExtras(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (phase == Phase.PRE_EXIT_REVERSE || isOwnSurrogateBody(entity)) {
            return true;
        }
        if (!isActiveRealityEntityTransition()) {
            return false;
        }
        return evaluateEntityTransitionState(entity).hideExtras();
    }

    public static float getEntityLowLiftDelta(Entity entity) {
        if (entity == null || !isActiveRealityEntityTransition()) {
            return 0.0f;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || entity == mc.player || entity == mc.cameraEntity || isOwnSurrogateBody(entity)) {
            return 0.0f;
        }
        float horizDist = (float) Math.hypot(entity.getX() - originAnchorX, entity.getZ() - originAnchorZ);
        long elapsed = Math.max(0L, System.currentTimeMillis() - phaseStartMs);
        return VirtualSpaceTransitionMath.computeEntityLowLiftDelta(
                entity.getY(),
                originAnchorY,
                horizDist,
                elapsed,
                phase == Phase.PRE_DIVE_GRID
        );
    }

    public static VertexConsumerProvider beginEntityHologramScope(
            Entity entity,
            MatrixStack matrices,
            VertexConsumerProvider provider
    ) {
        if (entity == null || matrices == null || provider == null || !isActiveRealityEntityTransition()) {
            return provider;
        }
        EntityTransitionState state = evaluateEntityTransitionState(entity);
        if (state.suppressAll()) {
            return provider;
        }
        long elapsed = Math.max(0L, System.currentTimeMillis() - phaseStartMs);
        boolean captureWindow = phase == Phase.PRE_DIVE_GRID
                && elapsed >= VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS - 150L;
        if (!state.needsHologramWrap() && !captureWindow) {
            return provider;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.getCamera() == null) {
            return provider;
        }
        Vec3d cam = mc.gameRenderer.getCamera().getPos();
        double horizDist = Math.hypot(entity.getX() - originAnchorX, entity.getZ() - originAnchorZ);
        return EntityHologramTransitionRenderer.wrapIfActive(
                provider, matrices, state, captureWindow,
                entity.getId(),
                entity.getX() - originAnchorX,
                entity.getZ() - originAnchorZ,
                horizDist,
                cam.x, cam.y, cam.z,
                originAnchorX, originAnchorY, originAnchorZ
        );
    }

    public static VertexConsumerProvider unwrapEntityVertexConsumers(VertexConsumerProvider provider) {
        return EntityHologramTransitionRenderer.unwrap(provider);
    }

    public static void finishEntityHologramScope(MatrixStack matrices, VertexConsumerProvider provider) {
        EntityHologramTransitionRenderer.finishEntityScope(matrices, provider);
    }

    private static boolean isOwnSurrogateBody(Entity entity) {
        if (!(entity instanceof NeuralBodyEntity body)) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc != null
                && mc.player != null
                && body.getOwnerUuid().isPresent()
                && body.getOwnerUuid().get().equals(mc.player.getUuid())
                && !ClientProjectionState.isProjecting();
    }

    private static boolean isActiveRealityEntityTransition() {
        if (phase != Phase.PRE_DIVE_GRID && phase != Phase.EXIT_DISSOLVE) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc != null
                && mc.world != null
                && !VirtualSpaceRules.isVirtualSpaceDimension(mc.world.getRegistryKey().getValue());
    }

    public static long getPreExitElapsedMs() {
        return phase == Phase.PRE_EXIT_REVERSE ? Math.max(0L, System.currentTimeMillis() - phaseStartMs) : 0L;
    }

    public static long getPreExitDurationMs() {
        return preExitDurationMs;
    }

    public static long getPreExitTerrainElapsedMs() {
        if (phase != Phase.PRE_EXIT_REVERSE) {
            return 0L;
        }
        return VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(getPreExitElapsedMs(), activeDisassembly != null);
    }

    public static long getPreExitTerrainDurationMs() {
        return VirtualSpaceTransitionMath.computePreExitTerrainDurationMs();
    }

    public static float getRealityCyberBlend() {
        long now = System.currentTimeMillis();
        if (phase == Phase.PRE_DIVE_GRID) {
            return VirtualSpaceTransitionMath.computePreDiveAtmosphereBlend(now - phaseStartMs);
        }
        if (phase == Phase.EXIT_DISSOLVE) {
            return VirtualSpaceTransitionMath.computeExitAtmosphereBlend(now - phaseStartMs);
        }
        return 0.0f;
    }

    public static long getVirtualEntryFogElapsedMs() {
        if (phase == Phase.FLATTEN_TO_GRID) {
            return System.currentTimeMillis() - phaseStartMs;
        }
        return -1L;
    }

    public static void onRespawnPacketHead(boolean enteringVirtualSpace) {
        suppressLoadingScreens = true;
        respawnEnteringVirtual = enteringVirtualSpace;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.player != null) {
            preservedYaw = mc.player.getYaw();
            preservedPitch = mc.player.getPitch();
        }
        if (enteringVirtualSpace && phase == Phase.PRE_DIVE_GRID) {
            EntityHologramTransitionRenderer.promoteFrameSnapshot();
        }
        if (!enteringVirtualSpace && phase == Phase.PRE_DIVE_GRID) {
            CAPTURED_FACES.clear();
            EntityHologramTransitionRenderer.clearSnapshots();
        }
    }

    public static void onRespawnPacketEnd() {
        if (!suppressLoadingScreens) {
            return;
        }
        suppressLoadingScreens = false;
        MinecraftClient client = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();

        if (respawnEnteringVirtual) {
            phase = Phase.FLATTEN_TO_GRID;
            phaseStartMs = now;
            virtualEnterMs = now;
            virtualChunksReadyMs = -1L;

            VirtualSpaceRules.SpawnCoord aligned = VirtualSpaceRules.computeAlignedSpawnCoord(
                    activeSlotIndex, originAnchorX, originAnchorZ
            );
            virtualSpawnX = aligned.x();
            virtualSpawnZ = aligned.z();

            snapshotAnchorX = originAnchorX;
            snapshotAnchorY = originAnchorY;
            snapshotAnchorZ = originAnchorZ;

            if (client != null && client.player != null) {
                client.player.setPos(aligned.x(), aligned.y(), aligned.z());
                client.player.setYaw(preservedYaw);
                client.player.setPitch(preservedPitch);
                client.player.prevYaw = preservedYaw;
                client.player.prevPitch = preservedPitch;
            }
            lastSwapSyncMs = now;
            playSound(client, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 1.25f, 0.35f);
            playSound(client, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.40f, 0.22f);
        } else {
            CAPTURED_FACES.clear();
            EntityHologramTransitionRenderer.promoteLiveExitTrackersForDissolve();
            bakedShellIndex = 0;
            activeAssembly = null;
            pendingEntryAssembly = null;
            activeDisassembly = null;
            virtualEnterMs = -1L;
            virtualChunksReadyMs = -1L;
            phase = Phase.EXIT_DISSOLVE;
            phaseStartMs = now;
            lastRespawnExitMs = now;
            exitAnchorSynced = false;
            originAnchorX = snapshotAnchorX;
            originAnchorY = snapshotAnchorY;
            originAnchorZ = snapshotAnchorZ;
            if (client != null && client.player != null) {
                client.player.setYaw(preservedYaw);
                client.player.setPitch(preservedPitch);
                client.player.prevYaw = preservedYaw;
                client.player.prevPitch = preservedPitch;
            }
            lastSwapSyncMs = now;
            playSound(client, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.15f, 0.34f);
            playSound(client, SoundEvents.BLOCK_CONDUIT_DEACTIVATE, 0.72f, 0.34f);
        }
    }

    public static void onExitLiveEntitiesPacket(ExitLiveEntitiesPayload payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return;
        }
        EntityHologramTransitionRenderer.applyExitLiveEntitiesPacket(payload, client.world, System.currentTimeMillis());
    }

    public static void onTransitionPacket(
            byte kind,
            int slotIndex,
            boolean hasBuild,
            int buildOriginX,
            int buildOriginY,
            int buildOriginZ,
            int width,
            int height,
            int depth,
            long assemblyDurationMs
    ) {
        onTransitionPacket(
                kind, slotIndex, hasBuild, buildOriginX, buildOriginY, buildOriginZ,
                width, height, depth, assemblyDurationMs,
                false, 0.0, 0.0, 0.0
        );
    }

    public static void onTransitionPacket(
            byte kind,
            int slotIndex,
            boolean hasBuild,
            int buildOriginX,
            int buildOriginY,
            int buildOriginZ,
            int width,
            int height,
            int depth,
            long assemblyDurationMs,
            boolean hasTarget,
            double targetX,
            double targetY,
            double targetZ
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        if (slotIndex >= 0) {
            activeSlotIndex = slotIndex;
        }

        switch (kind) {
            case VirtualSpaceTransitionMath.PACKET_PRE_DIVE -> {
                if (client == null || client.player == null || client.world == null) {
                    return;
                }
                CAPTURED_FACES.clear();
                ENTRY_SNAPSHOT_FACES.clear();
                EntityHologramTransitionRenderer.clearSnapshots();
                pendingEntryAssembly = null;
                activeAssembly = null;
                activeDisassembly = null;
                preExitTerrainStarted = false;
                preDiveMidPulsePlayed = false;
                virtualEnterMs = -1L;
                virtualChunksReadyMs = -1L;
                originAnchorX = client.player.getX();
                originAnchorY = stabilizeGroundAnchorY(client.world, client.player);
                originAnchorZ = client.player.getZ();
                snapshotAnchorX = originAnchorX;
                snapshotAnchorY = originAnchorY;
                snapshotAnchorZ = originAnchorZ;
                preservedYaw = client.player.getYaw();
                preservedPitch = client.player.getPitch();
                bakedShellIndex = 0;
                phase = Phase.PRE_DIVE_GRID;
                phaseStartMs = now;
                bakeNextShell(client, SHELL_STEPS, 22.0f);
                playSound(client, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.10f, 0.38f);
                playSound(client, SoundEvents.BLOCK_SCULK_CATALYST_BLOOM, 1.20f, 0.42f);
                playSound(client, SoundEvents.BLOCK_CONDUIT_ACTIVATE, 0.65f, 0.30f);
            }
            case VirtualSpaceTransitionMath.PACKET_ABORT -> {
                if (phase == Phase.PRE_DIVE_GRID || phase == Phase.PRE_EXIT_REVERSE) {
                    reset();
                }
            }
            case VirtualSpaceTransitionMath.PACKET_ENTER_VIRTUAL -> {
                pendingEntryAssembly = hasBuild
                        ? new AssemblySpec(buildOriginX, buildOriginY, buildOriginZ, width, height, depth, Math.max(500L, assemblyDurationMs))
                        : null;
                if (phase != Phase.FLATTEN_TO_GRID && client != null && client.world != null
                        && VirtualSpaceRules.isVirtualSpaceDimension(client.world.getRegistryKey().getValue())) {
                    phase = Phase.FLATTEN_TO_GRID;
                    phaseStartMs = now;
                    virtualEnterMs = now;
                    virtualChunksReadyMs = -1L;
                    lastSwapSyncMs = now;
                    playSound(client, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 1.25f, 0.35f);
                    playSound(client, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.40f, 0.22f);
                }
            }
            case VirtualSpaceTransitionMath.PACKET_PRE_EXIT -> {
                if (client == null || client.player == null || client.world == null) {
                    return;
                }
                if (ENTRY_SNAPSHOT_FACES.isEmpty() && !CAPTURED_FACES.isEmpty()) {
                    ENTRY_SNAPSHOT_FACES.addAll(CAPTURED_FACES);
                }
                CAPTURED_FACES.clear();
                EntityHologramTransitionRenderer.archiveEntrySnapshotForExit();
                pendingEntryAssembly = null;
                activeAssembly = null;
                if (hasTarget) {
                    preExitTargetX = targetX;
                    preExitTargetY = targetY;
                    preExitTargetZ = targetZ;
                } else {
                    VirtualSpaceRules.SpawnCoord aligned = VirtualSpaceRules.computeLocalAlignedAnchor(
                            client.player.getX(), client.player.getZ(), snapshotAnchorX, snapshotAnchorZ
                    );
                    preExitTargetX = aligned.x();
                    preExitTargetY = aligned.y();
                    preExitTargetZ = aligned.z();
                }
                virtualSpawnX = preExitTargetX;
                virtualSpawnZ = preExitTargetZ;
                preExitDurationMs = assemblyDurationMs > 0L
                        ? assemblyDurationMs
                        : VirtualSpaceTransitionMath.computePreExitDurationMs(hasBuild);
                activeDisassembly = hasBuild
                        ? new AssemblySpec(buildOriginX, buildOriginY, buildOriginZ, width, height, depth, preExitDurationMs)
                        : null;
                preExitTerrainStarted = !hasBuild;
                phase = Phase.PRE_EXIT_REVERSE;
                phaseStartMs = now;
                playSound(client, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.90f, 0.42f);
                if (hasBuild) {
                    playSound(client, SoundEvents.BLOCK_SCULK_CATALYST_BLOOM, 0.95f, 0.40f);
                } else {
                    playSound(client, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.20f, 0.24f);
                }
            }
            case VirtualSpaceTransitionMath.PACKET_EXIT_VIRTUAL -> {
                if (phase == Phase.EXIT_DISSOLVE && lastRespawnExitMs > 0L && (now - lastRespawnExitMs) < 500L) {
                    if (hasTarget && client != null) {
                        originAnchorX = targetX;
                        originAnchorY = targetY;
                        originAnchorZ = targetZ;
                        exitAnchorSynced = true;
                        CAPTURED_FACES.clear();
                        bakedShellIndex = 0;
                        bakeExitAvailableShells(client);
                    }
                    return;
                }
                CAPTURED_FACES.clear();
                bakedShellIndex = 0;
                activeAssembly = null;
                pendingEntryAssembly = null;
                activeDisassembly = null;
                preExitTerrainStarted = false;
                preDiveMidPulsePlayed = false;
                virtualEnterMs = -1L;
                virtualChunksReadyMs = -1L;
                phase = Phase.EXIT_DISSOLVE;
                phaseStartMs = now;
                if (hasTarget) {
                    originAnchorX = targetX;
                    originAnchorY = targetY;
                    originAnchorZ = targetZ;
                    exitAnchorSynced = true;
                    bakeExitAvailableShells(client);
                } else if (client != null && client.player != null) {
                    originAnchorX = client.player.getX();
                    originAnchorY = client.player.getY();
                    originAnchorZ = client.player.getZ();
                    exitAnchorSynced = true;
                    bakeExitAvailableShells(client);
                }
            }
            case VirtualSpaceTransitionMath.PACKET_BUILD_ASSEMBLY -> {
                if (hasBuild) {
                    pendingEntryAssembly = null;
                    activeAssembly = new AssemblySpec(buildOriginX, buildOriginY, buildOriginZ, width, height, depth, Math.max(500L, assemblyDurationMs));
                    assemblyStartMs = now;
                    phase = Phase.ASSEMBLING_BUILD;
                    phaseStartMs = now;
                }
            }
            default -> {
            }
        }
    }

    public static void tick(MinecraftClient client) {
        if (client == null || client.world == null || client.player == null) {
            if (phase != Phase.NONE) {
                reset();
            }
            return;
        }

        long now = System.currentTimeMillis();
        long elapsed = now - phaseStartMs;

        switch (phase) {
            case PRE_DIVE_GRID -> {
                if (VirtualSpaceRules.isVirtualSpaceDimension(client.world.getRegistryKey().getValue())) {
                    phase = Phase.FLATTEN_TO_GRID;
                    phaseStartMs = now;
                    virtualEnterMs = now;
                    virtualChunksReadyMs = -1L;
                    return;
                }
                bakeNextShell(client, SHELL_STEPS, 22.0f);
                if (!preDiveMidPulsePlayed && elapsed >= 480L) {
                    preDiveMidPulsePlayed = true;
                    playSound(client, SoundEvents.BLOCK_SCULK_SENSOR_CLICKING, 1.45f, 0.24f);
                }
                if (elapsed > VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS + 1800L) {
                    reset();
                }
            }
            case FLATTEN_TO_GRID -> {
                updateVirtualChunksReady(client.world, now);
                if (pendingEntryAssembly != null && elapsed >= VirtualSpaceTransitionMath.ASSEMBLY_DELAY_AFTER_ENTER_MS) {
                    activeAssembly = pendingEntryAssembly;
                    pendingEntryAssembly = null;
                    assemblyStartMs = now;
                    playSound(client, SoundEvents.BLOCK_SCULK_CATALYST_BLOOM, 1.30f, 0.40f);
                }
                if (elapsed >= VirtualSpaceTransitionMath.FLATTEN_DURATION_MS) {
                    if (!CAPTURED_FACES.isEmpty()) {
                        ENTRY_SNAPSHOT_FACES.clear();
                        ENTRY_SNAPSHOT_FACES.addAll(CAPTURED_FACES);
                        CAPTURED_FACES.clear();
                    }
                    EntityHologramTransitionRenderer.archiveEntrySnapshotForExit();
                    if (activeAssembly != null) {
                        phase = Phase.ASSEMBLING_BUILD;
                        phaseStartMs = assemblyStartMs;
                    } else if (computeSafetyAlpha(now) <= 0.01f) {
                        virtualEnterMs = -1L;
                        phase = Phase.NONE;
                    }
                }
            }
            case ASSEMBLING_BUILD -> {
                updateVirtualChunksReady(client.world, now);
                if (activeAssembly == null || (now - assemblyStartMs) >= activeAssembly.durationMs()) {
                    activeAssembly = null;
                    if (computeSafetyAlpha(now) <= 0.01f) {
                        virtualEnterMs = -1L;
                        phase = Phase.NONE;
                    }
                    return;
                }
            }
            case PRE_EXIT_REVERSE -> {
                if (!VirtualSpaceRules.isVirtualSpaceDimension(client.world.getRegistryKey().getValue())) {
                    return;
                }
                client.player.setVelocity(Vec3d.ZERO);
                client.player.fallDistance = 0.0f;
                boolean hasBuild = activeDisassembly != null;
                long disDuration = VirtualSpaceTransitionMath.computePreExitDisassemblyDurationMs(hasBuild);
                long terrainStartMs = VirtualSpaceTransitionMath.computePreExitTerrainStartMs(hasBuild);
                if (hasBuild && elapsed < disDuration) {
                    // Build disassembly visuals rely on scan plane & top-down layer removal only
                } else if (elapsed >= terrainStartMs) {
                    if (!preExitTerrainStarted) {
                        preExitTerrainStarted = true;
                        if (hasBuild) {
                            playSound(client, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.78f, 0.28f);
                            playSound(client, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.20f, 0.24f);
                        }
                    }
                }
                if (elapsed > preExitDurationMs + 1800L) {
                    reset();
                }
            }
            case EXIT_DISSOLVE -> {
                if (!VirtualSpaceRules.isVirtualSpaceDimension(client.world.getRegistryKey().getValue())) {
                    if (!exitAnchorSynced
                            && (client.player.squaredDistanceTo(0.0, 0.0, 0.0) > 1.0 || client.player.age >= 2)) {
                        originAnchorX = client.player.getX();
                        originAnchorY = client.player.getY();
                        originAnchorZ = client.player.getZ();
                        exitAnchorSynced = true;
                        CAPTURED_FACES.clear();
                        bakedShellIndex = 0;
                    }
                    if (exitAnchorSynced && bakedShellIndex < SHELL_STEPS.length) {
                        bakeExitAvailableShells(client);
                    }
                }
                if (elapsed >= VirtualSpaceTransitionMath.EXIT_DURATION_MS) {
                    CAPTURED_FACES.clear();
                    ENTRY_SNAPSHOT_FACES.clear();
                    EntityHologramTransitionRenderer.clearSnapshots();
                    activeDisassembly = null;
                    exitAnchorSynced = false;
                    phase = Phase.NONE;
                }
            }
            case NONE -> {
            }
        }
    }

    public static void renderWorld(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || context.world() == null || phase == Phase.NONE) {
            return;
        }
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null) {
            return;
        }

        long now = System.currentTimeMillis();
        long elapsed = now - phaseStartMs;
        Vec3d cam = context.camera().getPos();

        switch (phase) {
            case PRE_DIVE_GRID -> {
                renderPreDiveRealityGrid(matrices, consumers, cam, elapsed);
                if (elapsed >= VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS - 150L) {
                    EntityHologramTransitionRenderer.commitFrameSnapshot();
                } else {
                    EntityHologramTransitionRenderer.discardLiveFrame();
                }
            }
            case FLATTEN_TO_GRID -> {
                updateVirtualChunksReady(context.world(), now);
                renderVirtualSpaceFlattenPass(matrices, consumers, cam, elapsed, computeSafetyAlpha(now));
                if (activeAssembly != null) {
                    renderAssemblyLaserPass(matrices, consumers, cam, activeAssembly, now - assemblyStartMs);
                }
            }
            case ASSEMBLING_BUILD -> {
                updateVirtualChunksReady(context.world(), now);
                float safetyAlpha = computeSafetyAlpha(now);
                if (safetyAlpha > 0.01f) {
                    renderSafetyFloorQuad(matrices, consumers, cam, safetyAlpha);
                }
                if (activeAssembly != null) {
                    renderAssemblyLaserPass(matrices, consumers, cam, activeAssembly, now - assemblyStartMs);
                }
            }
            case PRE_EXIT_REVERSE -> renderPreExitReversePass(matrices, consumers, cam, elapsed);
            case EXIT_DISSOLVE -> renderExitWorldDissolve(matrices, consumers, cam, elapsed);
            case NONE -> {
            }
        }
    }

    /**
     * Minimal, non-intrusive top-edge telemetry strip so center crosshair and world stay uncluttered.
     */
    public static void renderHud(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            int width,
            int height
    ) {
        if (client == null || client.player == null || client.options.debugEnabled || phase == Phase.NONE) {
            return;
        }

        long now = System.currentTimeMillis();
        long elapsed = now - phaseStartMs;
        float env;
        Text statusLabel;
        float barProgress;
        int accent = ArDrawHelper.COLOR_CYAN;

        switch (phase) {
            case PRE_DIVE_GRID -> {
                float p = VirtualSpaceTransitionMath.clamp01((float) elapsed / (float) VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS);
                env = VirtualSpaceTransitionMath.smoothstep(p / 0.18f);
                statusLabel = Text.translatable("hud.neurolink.dive_grid_sync", Math.round(p * 100.0f));
                barProgress = p;
            }
            case FLATTEN_TO_GRID -> {
                float p = VirtualSpaceTransitionMath.clamp01((float) elapsed / (float) VirtualSpaceTransitionMath.FLATTEN_DURATION_MS);
                if (activeAssembly != null) {
                    long aElapsed = Math.max(0L, now - assemblyStartMs);
                    float ap = VirtualSpaceTransitionMath.clamp01((float) aElapsed / (float) activeAssembly.durationMs());
                    env = 1.0f;
                    statusLabel = Text.translatable(
                            "hud.neurolink.virtual_materialize",
                            activeAssembly.width(), activeAssembly.height(), activeAssembly.depth(),
                            Math.round(ap * 100.0f)
                    );
                    barProgress = ap;
                    accent = ArDrawHelper.COLOR_AMETHYST_BRIGHT;
                } else {
                    env = 1.0f - VirtualSpaceTransitionMath.smoothstep((p - 0.55f) / 0.45f);
                    statusLabel = Text.translatable("hud.neurolink.dive_flattening");
                    barProgress = p;
                }
            }
            case ASSEMBLING_BUILD -> {
                if (activeAssembly == null) {
                    return;
                }
                long aElapsed = now - assemblyStartMs;
                float ap = VirtualSpaceTransitionMath.clamp01((float) aElapsed / (float) activeAssembly.durationMs());
                env = ap > 0.85f ? 1.0f - VirtualSpaceTransitionMath.smoothstep((ap - 0.85f) / 0.15f) : 1.0f;
                statusLabel = Text.translatable(
                        "hud.neurolink.virtual_materialize",
                        activeAssembly.width(), activeAssembly.height(), activeAssembly.depth(),
                        Math.round(ap * 100.0f)
                );
                barProgress = ap;
                accent = ArDrawHelper.COLOR_AMETHYST_BRIGHT;
            }
            case PRE_EXIT_REVERSE -> {
                boolean hasBuild = activeDisassembly != null;
                if (hasBuild && !VirtualSpaceTransitionMath.isPreExitInTerrainPhase(elapsed, true)) {
                    long disDuration = Math.max(1L, VirtualSpaceTransitionMath.computePreExitDisassemblyDurationMs(true));
                    float dp = VirtualSpaceTransitionMath.clamp01((float) elapsed / (float) disDuration);
                    env = VirtualSpaceTransitionMath.smoothstep(dp / 0.14f);
                    statusLabel = Text.translatable("hud.neurolink.dive_disassembling");
                    barProgress = 1.0f - dp;
                    accent = ArDrawHelper.COLOR_AMETHYST_BRIGHT;
                } else {
                    long terrainElapsed = VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(elapsed, hasBuild);
                    long terrainDuration = Math.max(1L, VirtualSpaceTransitionMath.computePreExitTerrainDurationMs());
                    float tp = VirtualSpaceTransitionMath.clamp01((float) terrainElapsed / (float) terrainDuration);
                    env = hasBuild ? 1.0f : VirtualSpaceTransitionMath.smoothstep(tp / 0.16f);
                    statusLabel = Text.translatable("hud.neurolink.dive_terrain_rebuilding");
                    barProgress = 1.0f - tp;
                    accent = ArDrawHelper.COLOR_CYAN_SOFT;
                }
            }
            case EXIT_DISSOLVE -> {
                env = VirtualSpaceTransitionMath.computeExitDissolveAlpha(elapsed);
                statusLabel = Text.translatable("hud.neurolink.dive_returning");
                barProgress = Math.max(0.0f, 0.35f * (1.0f - VirtualSpaceTransitionMath.clamp01((float) elapsed / (float) VirtualSpaceTransitionMath.EXIT_DURATION_MS)));
                accent = ArDrawHelper.COLOR_CYAN_SOFT;
            }
            default -> {
                return;
            }
        }

        if (env <= 0.01f) {
            return;
        }

        renderVisorAtmosphereOverlay(context, width, height, now, elapsed);

        float opacity = env * ArDrawHelper.getHudOpacity() * 0.78f;
        int cx = width / 2;
        int barW = 104;
        int barX = cx - barW / 2;
        int barY = 9;

        context.fill(barX, barY, barX + barW, barY + 2, ArDrawHelper.withAlpha(ArDrawHelper.COLOR_SEG_EMPTY, opacity));
        int filled = Math.max(1, Math.round(barW * barProgress));
        context.fill(barX, barY, barX + filled, barY + 2, ArDrawHelper.withAlpha(accent, opacity));

        int textW = tr.getWidth(statusLabel);
        context.drawText(
                tr,
                statusLabel,
                cx - textW / 2,
                barY + 5,
                ArDrawHelper.withAlpha(ArDrawHelper.COLOR_TEXT_MUTED, opacity * 0.90f),
                false
        );
    }

    private static void updateVirtualChunksReady(ClientWorld world, long now) {
        if (virtualEnterMs < 0L || virtualChunksReadyMs >= 0L
                || !VirtualSpaceRules.isVirtualSpaceDimension(world.getRegistryKey().getValue())) {
            return;
        }
        int centerCx = MathHelper.floor(virtualSpawnX) >> 4;
        int centerCz = MathHelper.floor(virtualSpawnZ) >> 4;
        BlockPos.Mutable probe = new BlockPos.Mutable();

        for (int dcx = -1; dcx <= 1; dcx++) {
            for (int dcz = -1; dcz <= 1; dcz++) {
                int cx = centerCx + dcx;
                int cz = centerCz + dcz;
                if (!world.isChunkLoaded(cx, cz)) {
                    return;
                }
                probe.set((cx << 4) + 8, VirtualSpaceRules.SURFACE_Y, (cz << 4) + 8);
                if (!world.getBlockState(probe).isOf(ModBlocks.SCULK_GRID_BLOCK)) {
                    return;
                }
            }
        }
        virtualChunksReadyMs = now;
    }

    private static float computeSafetyAlpha(long now) {
        if (virtualEnterMs < 0L) {
            return 0.0f;
        }
        long elapsedSinceEnter = now - virtualEnterMs;
        long elapsedSinceReady = virtualChunksReadyMs >= 0L ? (now - virtualChunksReadyMs) : 0L;
        return VirtualSpaceTransitionMath.computeChunkGatedSafetyFloorAlpha(
                virtualChunksReadyMs >= 0L,
                elapsedSinceEnter,
                elapsedSinceReady
        );
    }

    private static void renderSafetyFloorQuad(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            float floorAlpha
    ) {
        if (floorAlpha <= 0.01f) {
            return;
        }
        double flatFloorY = VirtualSpaceRules.SURFACE_Y + 1.001;
        double span = 58.0;
        MatrixStack.Entry entry = matrices.peek();
        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        int fa = MathHelper.clamp(Math.round(floorAlpha * 252.0f), 0, 255);
        double anchorX = Math.floor(virtualSpawnX);
        double anchorZ = Math.floor(virtualSpawnZ);

        emitQuad(
                gridConsumer, entry.getPositionMatrix(), entry.getNormalMatrix(), cam,
                anchorX - span, flatFloorY, anchorZ - span,
                anchorX - span, flatFloorY, anchorZ + span,
                anchorX + span, flatFloorY, anchorZ + span,
                anchorX + span, flatFloorY, anchorZ - span,
                0.0f, 0.0f, (float) (span * 2.0), (float) (span * 2.0),
                0.0f, 1.0f, 0.0f,
                255, 255, 255, fa
        );
        if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }
    }

    private static void renderPreDiveRealityGrid(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            long elapsed
    ) {
        if (CAPTURED_FACES.isEmpty()) {
            return;
        }
        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();

        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        boolean drewGrid = false;

        for (RelativeFace f : CAPTURED_FACES) {
            float intensity = f.isVegetation
                    ? VirtualSpaceTransitionMath.computePreDiveVegetationWaveIntensity(f.distance, elapsed)
                    : VirtualSpaceTransitionMath.computePreDiveWaveIntensity(f.distance, elapsed);
            if (intensity <= 0.01f) {
                continue;
            }
            float lift = VirtualSpaceTransitionMath.computePreDiveLowLiftFactor(f.distance, elapsed);
            int alpha = MathHelper.clamp(Math.round(intensity * (f.isVegetation ? 255.0f : (f.nonSolidOutline ? 250.0f : 255.0f))), 0, 255);
            if (emitLiftedGridFaceAndSkirt(
                    gridConsumer, posMat, normMat, cam,
                    originAnchorX, originAnchorY, originAnchorZ,
                    f, lift, alpha
            )) {
                drewGrid = true;
            }
        }
        if (drewGrid && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }

        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);
        boolean drewBorder = false;
        double delta = FRONTIER_NUDGE - GRID_FACE_NUDGE;

        for (RelativeFace f : CAPTURED_FACES) {
            float glow = VirtualSpaceTransitionMath.computePreDiveWaveFrontier(f.distance, elapsed);
            if (glow <= 0.04f) {
                continue;
            }
            float lift = VirtualSpaceTransitionMath.computePreDiveLowLiftFactor(f.distance, elapsed);
            int alpha = MathHelper.clamp(Math.round(glow * 225.0f), 0, 255);
            if (emitLiftedFrontierFace(
                    borderConsumer, posMat, normMat, cam,
                    originAnchorX, originAnchorY, originAnchorZ,
                    f, lift, delta, alpha
            )) {
                drewBorder = true;
            }
        }
        if (drewBorder && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }
    }

    private static void renderVirtualSpaceFlattenPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            long elapsed,
            float floorAlpha
    ) {
        double anchorX = virtualSpawnX;
        double anchorZ = virtualSpawnZ;
        double flatFloorY = VirtualSpaceRules.SURFACE_Y + 1.003;

        if (floorAlpha > 0.01f) {
            renderSafetyFloorQuad(matrices, consumers, cam, floorAlpha);
        }

        float snapAlpha = VirtualSpaceTransitionMath.computeFlattenSnapshotAlpha(elapsed);
        if ((CAPTURED_FACES.isEmpty() && !EntityHologramTransitionRenderer.hasSnapshot()) || snapAlpha <= 0.01f) {
            return;
        }

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();
        float heightScale = VirtualSpaceTransitionMath.computeFlattenHeightScale(elapsed);

        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        boolean drewSnap = false;
        int solidAlpha = MathHelper.clamp(Math.round(snapAlpha * 255.0f), 0, 255);
        int softAlpha = MathHelper.clamp(Math.round(snapAlpha * 246.0f), 0, 255);

        for (RelativeFace f : CAPTURED_FACES) {
            if (Math.max(Math.max(f.y1, f.y2), Math.max(f.y3, f.y4)) < -0.05f) {
                continue;
            }
            if (heightScale < 0.04f && Math.abs(f.ny) < 0.5f) {
                continue;
            }
            double y1 = flatFloorY + Math.max(0.0, f.y1 * heightScale);
            double y2 = flatFloorY + Math.max(0.0, f.y2 * heightScale);
            double y3 = flatFloorY + Math.max(0.0, f.y3 * heightScale);
            double y4 = flatFloorY + Math.max(0.0, f.y4 * heightScale);
            emitQuad(
                    gridConsumer, posMat, normMat, cam,
                    anchorX + f.x1, y1, anchorZ + f.z1,
                    anchorX + f.x2, y2, anchorZ + f.z2,
                    anchorX + f.x3, y3, anchorZ + f.z3,
                    anchorX + f.x4, y4, anchorZ + f.z4,
                    f.u0, f.v0, f.u1, f.v1,
                    f.nx, f.ny, f.nz,
                    255, 255, 255, f.nonSolidOutline ? softAlpha : solidAlpha
            );
            drewSnap = true;
        }
        if (drewSnap && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }

        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);
        boolean drewPulse = false;
        for (RelativeFace f : CAPTURED_FACES) {
            if (Math.max(Math.max(f.y1, f.y2), Math.max(f.y3, f.y4)) < -0.05f) {
                continue;
            }
            float glow = VirtualSpaceTransitionMath.computeFlattenWaveGlow(f.horizDist, elapsed);
            if (glow <= 0.04f || (heightScale < 0.04f && Math.abs(f.ny) < 0.5f)) {
                continue;
            }
            double y1 = flatFloorY + 0.005 + Math.max(0.0, f.y1 * heightScale);
            double y2 = flatFloorY + 0.005 + Math.max(0.0, f.y2 * heightScale);
            double y3 = flatFloorY + 0.005 + Math.max(0.0, f.y3 * heightScale);
            double y4 = flatFloorY + 0.005 + Math.max(0.0, f.y4 * heightScale);
            int pa = MathHelper.clamp(Math.round(glow * snapAlpha * 210.0f), 0, 255);
            emitQuad(
                    borderConsumer, posMat, normMat, cam,
                    anchorX + f.x1, y1, anchorZ + f.z1,
                    anchorX + f.x2, y2, anchorZ + f.z2,
                    anchorX + f.x3, y3, anchorZ + f.z3,
                    anchorX + f.x4, y4, anchorZ + f.z4,
                    f.u0, f.v0, f.u1, f.v1,
                    f.nx, f.ny, f.nz,
                    140, 245, 255, pa
            );
            drewPulse = true;
        }
        if (drewPulse && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }

        EntityHologramTransitionRenderer.renderFlattenedEntitiesPass(
                matrices, consumers, cam,
                anchorX, anchorZ, flatFloorY, heightScale, snapAlpha, elapsed
        );
    }

    private static void renderPreExitReversePass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            long elapsed
    ) {
        boolean hasBuild = activeDisassembly != null;
        long disDuration = VirtualSpaceTransitionMath.computePreExitDisassemblyDurationMs(hasBuild);
        if (hasBuild && elapsed < disDuration) {
            renderDisassemblyLaserPass(matrices, consumers, cam, activeDisassembly, elapsed, disDuration);
            return;
        }
        long terrainStartMs = VirtualSpaceTransitionMath.computePreExitTerrainStartMs(hasBuild);
        if (elapsed < terrainStartMs) {
            return;
        }
        long terrainElapsed = elapsed - terrainStartMs;
        long duration = Math.max(1L, VirtualSpaceTransitionMath.computePreExitTerrainDurationMs());

        float snapAlpha = VirtualSpaceTransitionMath.computeReverseSnapshotAlpha(terrainElapsed, duration);
        if ((ENTRY_SNAPSHOT_FACES.isEmpty() && !EntityHologramTransitionRenderer.hasExitSnapshot()) || snapAlpha <= 0.01f) {
            return;
        }

        double anchorX = preExitTargetX;
        double anchorZ = preExitTargetZ;
        double flatFloorY = VirtualSpaceRules.SURFACE_Y + 1.003;
        float heightScale = VirtualSpaceTransitionMath.computeReverseHeightScale(terrainElapsed, duration);
        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();

        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        boolean drewSnap = false;
        int solidAlpha = MathHelper.clamp(Math.round(snapAlpha * 255.0f), 0, 255);
        int softAlpha = MathHelper.clamp(Math.round(snapAlpha * 246.0f), 0, 255);

        for (RelativeFace f : ENTRY_SNAPSHOT_FACES) {
            if (Math.max(Math.max(f.y1, f.y2), Math.max(f.y3, f.y4)) < -0.05f) {
                continue;
            }
            if (heightScale < 0.04f && Math.abs(f.ny) < 0.5f) {
                continue;
            }
            double y1 = flatFloorY + Math.max(0.0, f.y1 * heightScale);
            double y2 = flatFloorY + Math.max(0.0, f.y2 * heightScale);
            double y3 = flatFloorY + Math.max(0.0, f.y3 * heightScale);
            double y4 = flatFloorY + Math.max(0.0, f.y4 * heightScale);
            emitQuad(
                    gridConsumer, posMat, normMat, cam,
                    anchorX + f.x1, y1, anchorZ + f.z1,
                    anchorX + f.x2, y2, anchorZ + f.z2,
                    anchorX + f.x3, y3, anchorZ + f.z3,
                    anchorX + f.x4, y4, anchorZ + f.z4,
                    f.u0, f.v0, f.u1, f.v1,
                    f.nx, f.ny, f.nz,
                    255, 255, 255, f.nonSolidOutline ? softAlpha : solidAlpha
            );
            drewSnap = true;
        }
        if (drewSnap && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }

        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);
        boolean drewPulse = false;
        for (RelativeFace f : ENTRY_SNAPSHOT_FACES) {
            if (Math.max(Math.max(f.y1, f.y2), Math.max(f.y3, f.y4)) < -0.05f) {
                continue;
            }
            float glow = VirtualSpaceTransitionMath.computeReverseWaveGlow(f.horizDist, terrainElapsed, duration);
            if (glow <= 0.04f || (heightScale < 0.04f && Math.abs(f.ny) < 0.5f)) {
                continue;
            }
            double y1 = flatFloorY + 0.005 + Math.max(0.0, f.y1 * heightScale);
            double y2 = flatFloorY + 0.005 + Math.max(0.0, f.y2 * heightScale);
            double y3 = flatFloorY + 0.005 + Math.max(0.0, f.y3 * heightScale);
            double y4 = flatFloorY + 0.005 + Math.max(0.0, f.y4 * heightScale);
            int pa = MathHelper.clamp(Math.round(glow * snapAlpha * 215.0f), 0, 255);
            emitQuad(
                    borderConsumer, posMat, normMat, cam,
                    anchorX + f.x1, y1, anchorZ + f.z1,
                    anchorX + f.x2, y2, anchorZ + f.z2,
                    anchorX + f.x3, y3, anchorZ + f.z3,
                    anchorX + f.x4, y4, anchorZ + f.z4,
                    f.u0, f.v0, f.u1, f.v1,
                    f.nx, f.ny, f.nz,
                    110, 245, 255, pa
            );
            drewPulse = true;
        }
        if (drewPulse && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }

        EntityHologramTransitionRenderer.renderPreExitReverseEntitiesPass(
                matrices, consumers, cam,
                anchorX, anchorZ, flatFloorY, heightScale, snapAlpha, terrainElapsed, duration
        );
    }

    private static void renderDisassemblyLaserPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            AssemblySpec spec,
            long elapsed,
            long durationMs
    ) {
        float beamAlpha = VirtualSpaceTransitionMath.computePreExitDisassemblyBeamAlpha(elapsed, durationMs);
        if (beamAlpha <= 0.01f) {
            return;
        }

        float normY = VirtualSpaceTransitionMath.computePreExitDisassemblyScanYNormalized(elapsed, durationMs);
        double minX = spec.originX - cam.x;
        double minY = spec.originY - cam.y;
        double minZ = spec.originZ - cam.z;
        double maxX = spec.originX + spec.width - cam.x;
        double maxZ = spec.originZ + spec.depth - cam.z;
        double beamY = minY + normY * spec.height;

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();
        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);

        double wMinX = spec.originX - 0.05;
        double wMaxX = spec.originX + spec.width + 0.05;
        double wMinZ = spec.originZ - 0.05;
        double wMaxZ = spec.originZ + spec.depth + 0.05;
        double wBeamY = spec.originY + normY * spec.height;
        float uScroll = ((1.0f - normY) * 2.0f) % 1.0f;
        int texAlpha = MathHelper.clamp(Math.round(beamAlpha * 185.0f), 0, 255);

        emitQuad(
                borderConsumer, posMat, normMat, cam,
                wMinX, wBeamY, wMinZ,
                wMinX, wBeamY, wMaxZ,
                wMaxX, wBeamY, wMaxZ,
                wMaxX, wBeamY, wMinZ,
                uScroll, 0.0f, uScroll + Math.max(1.0f, spec.width * 0.5f), Math.max(1.0f, spec.depth * 0.5f),
                0.0f, 1.0f, 0.0f,
                96, 248, 255, texAlpha
        );
        emitQuad(
                borderConsumer, posMat, normMat, cam,
                wMinX, wBeamY, wMaxZ,
                wMinX, wBeamY, wMinZ,
                wMaxX, wBeamY, wMinZ,
                wMaxX, wBeamY, wMaxZ,
                uScroll, Math.max(1.0f, spec.depth * 0.5f), uScroll + Math.max(1.0f, spec.width * 0.5f), 0.0f,
                0.0f, -1.0f, 0.0f,
                96, 248, 255, texAlpha
        );
        if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }

        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                minX - 0.06, beamY - 0.04, minZ - 0.06,
                maxX + 0.06, beamY + 0.04, maxZ + 0.06,
                0.17f, 0.96f, 0.90f, 0.25f * beamAlpha
        );
        double trailMaxY = Math.min(minY + spec.height, beamY + 0.50);
        if (trailMaxY - beamY > 0.02) {
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    minX, beamY, minZ,
                    maxX, trailMaxY, maxZ,
                    0.50f, 0.85f, 0.98f, 0.08f * beamAlpha
            );
        }

        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        if (beamY > minY + 0.02) {
            WorldRenderer.drawBox(
                    matrices, lineConsumer,
                    minX - 0.01, minY - 0.01, minZ - 0.01,
                    maxX + 0.01, beamY + 0.01, maxZ + 0.01,
                    0.70f, 0.56f, 0.98f, 0.55f * beamAlpha
            );
        }
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                minX - 0.07, beamY - 0.025, minZ - 0.07,
                maxX + 0.07, beamY + 0.025, maxZ + 0.07,
                0.35f, 1.0f, 0.94f, 0.95f * beamAlpha
        );
    }

    private static void renderAssemblyLaserPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            AssemblySpec spec,
            long elapsed
    ) {
        float beamAlpha = VirtualSpaceTransitionMath.computeAssemblyBeamAlpha(elapsed, spec.durationMs);
        if (beamAlpha <= 0.01f) {
            return;
        }

        float normY = VirtualSpaceTransitionMath.computeAssemblyScanYNormalized(elapsed, spec.durationMs);
        double minX = spec.originX - cam.x;
        double minY = spec.originY - cam.y;
        double minZ = spec.originZ - cam.z;
        double maxX = spec.originX + spec.width - cam.x;
        double maxY = spec.originY + spec.height - cam.y;
        double maxZ = spec.originZ + spec.depth - cam.z;
        double beamY = minY + normY * spec.height;

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();
        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);

        double wMinX = spec.originX - 0.05;
        double wMaxX = spec.originX + spec.width + 0.05;
        double wMinZ = spec.originZ - 0.05;
        double wMaxZ = spec.originZ + spec.depth + 0.05;
        double wBeamY = spec.originY + normY * spec.height;
        float uScroll = (normY * 2.0f) % 1.0f;
        int texAlpha = MathHelper.clamp(Math.round(beamAlpha * 185.0f), 0, 255);

        emitQuad(
                borderConsumer, posMat, normMat, cam,
                wMinX, wBeamY, wMinZ,
                wMinX, wBeamY, wMaxZ,
                wMaxX, wBeamY, wMaxZ,
                wMaxX, wBeamY, wMinZ,
                uScroll, 0.0f, uScroll + Math.max(1.0f, spec.width * 0.5f), Math.max(1.0f, spec.depth * 0.5f),
                0.0f, 1.0f, 0.0f,
                96, 248, 255, texAlpha
        );
        emitQuad(
                borderConsumer, posMat, normMat, cam,
                wMinX, wBeamY, wMaxZ,
                wMinX, wBeamY, wMinZ,
                wMaxX, wBeamY, wMinZ,
                wMaxX, wBeamY, wMaxZ,
                uScroll, Math.max(1.0f, spec.depth * 0.5f), uScroll + Math.max(1.0f, spec.width * 0.5f), 0.0f,
                0.0f, -1.0f, 0.0f,
                96, 248, 255, texAlpha
        );
        if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }

        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                minX - 0.06, beamY - 0.04, minZ - 0.06,
                maxX + 0.06, beamY + 0.04, maxZ + 0.06,
                0.17f, 0.96f, 0.90f, 0.25f * beamAlpha
        );
        double trailMinY = Math.max(minY, beamY - 0.50);
        if (beamY - trailMinY > 0.02) {
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    minX, trailMinY, minZ,
                    maxX, beamY, maxZ,
                    0.50f, 0.85f, 0.98f, 0.08f * beamAlpha
            );
        }

        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                minX - 0.01, minY - 0.01, minZ - 0.01,
                maxX + 0.01, maxY + 0.01, maxZ + 0.01,
                0.70f, 0.56f, 0.98f, 0.55f * beamAlpha
        );
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                minX - 0.07, beamY - 0.025, minZ - 0.07,
                maxX + 0.07, beamY + 0.025, maxZ + 0.07,
                0.35f, 1.0f, 0.94f, 0.95f * beamAlpha
        );
    }

    private static void renderExitWorldDissolve(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            long elapsed
    ) {
        if (elapsed >= VirtualSpaceTransitionMath.EXIT_DURATION_MS) {
            return;
        }
        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();
        float liveCoveredRadius = bakedShellIndex <= 0
                ? -1.0f
                : SHELL_STEPS[Math.min(bakedShellIndex, SHELL_STEPS.length) - 1];
        boolean useSnapshotFallback = !ENTRY_SNAPSHOT_FACES.isEmpty() && bakedShellIndex < SHELL_STEPS.length;

        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        boolean drewGrid = false;

        for (RelativeFace f : CAPTURED_FACES) {
            float intensity = f.isVegetation
                    ? VirtualSpaceTransitionMath.computeExitVegetationWaveIntensity(f.distance, elapsed)
                    : VirtualSpaceTransitionMath.computeExitWaveIntensity(f.distance, elapsed);
            if (intensity <= 0.01f) {
                continue;
            }
            float lift = VirtualSpaceTransitionMath.computeExitLowLiftFactor(f.distance, elapsed);
            int alpha = MathHelper.clamp(Math.round(intensity * (f.isVegetation ? 255.0f : (f.nonSolidOutline ? 250.0f : 255.0f))), 0, 255);
            if (emitLiftedGridFaceAndSkirt(
                    gridConsumer, posMat, normMat, cam,
                    originAnchorX, originAnchorY, originAnchorZ,
                    f, lift, alpha
            )) {
                drewGrid = true;
            }
        }
        if (useSnapshotFallback) {
            for (RelativeFace f : ENTRY_SNAPSHOT_FACES) {
                if (f.distance <= liveCoveredRadius) {
                    continue;
                }
                float intensity = f.isVegetation
                        ? VirtualSpaceTransitionMath.computeExitVegetationWaveIntensity(f.distance, elapsed)
                        : VirtualSpaceTransitionMath.computeExitWaveIntensity(f.distance, elapsed);
                if (intensity <= 0.01f) {
                    continue;
                }
                float lift = VirtualSpaceTransitionMath.computeExitLowLiftFactor(f.distance, elapsed);
                int alpha = MathHelper.clamp(Math.round(intensity * (f.isVegetation ? 255.0f : (f.nonSolidOutline ? 250.0f : 255.0f))), 0, 255);
                if (emitLiftedGridFaceAndSkirt(
                        gridConsumer, posMat, normMat, cam,
                        snapshotAnchorX, snapshotAnchorY, snapshotAnchorZ,
                        f, lift, alpha
                )) {
                    drewGrid = true;
                }
            }
        }
        if (drewGrid && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }

        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);
        boolean drewBorder = false;
        double delta = FRONTIER_NUDGE - GRID_FACE_NUDGE;

        for (RelativeFace f : CAPTURED_FACES) {
            float glow = VirtualSpaceTransitionMath.computeExitWaveFrontier(f.distance, elapsed);
            if (glow <= 0.04f) {
                continue;
            }
            float lift = VirtualSpaceTransitionMath.computeExitLowLiftFactor(f.distance, elapsed);
            int alpha = MathHelper.clamp(Math.round(glow * 225.0f), 0, 255);
            if (emitLiftedFrontierFace(
                    borderConsumer, posMat, normMat, cam,
                    originAnchorX, originAnchorY, originAnchorZ,
                    f, lift, delta, alpha
            )) {
                drewBorder = true;
            }
        }
        if (drewBorder && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.world != null) {
            EntityHologramTransitionRenderer.renderExitCrossfadeGhostsPass(
                    matrices, consumers, cam, mc.world, mc.player,
                    snapshotAnchorX, snapshotAnchorY, snapshotAnchorZ, elapsed
            );
        }
    }

    private static double stabilizeGroundAnchorY(
            ClientWorld world,
            net.minecraft.client.network.ClientPlayerEntity player
    ) {
        double py = player.getY();
        if (world == null || player.isOnGround() || player.isSubmergedInWater() || player.getAbilities().flying) {
            return py;
        }
        int bx = MathHelper.floor(player.getX());
        int bz = MathHelper.floor(player.getZ());
        if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
            return py;
        }
        int startY = MathHelper.floor(py);
        int minScanY = Math.max(world.getBottomY(), MathHelper.floor(py - 1.6));
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int y = startY; y >= minScanY; y--) {
            pos.set(bx, y, bz);
            VoxelShape col = world.getBlockState(pos).getCollisionShape(world, pos);
            if (!col.isEmpty()) {
                double topY = y + col.getMax(Direction.Axis.Y);
                if (topY <= py + 0.05 && (py - topY) <= 1.6) {
                    return topY;
                }
            }
        }
        return py;
    }

    private static boolean emitLiftedGridFaceAndSkirt(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            double ax, double ay, double az,
            RelativeFace f,
            float lift,
            int alpha
    ) {
        if (f.ny < -0.5f && f.y1 < -0.05f && lift > 0.1f) {
            return false;
        }

        boolean drawn = false;
        if (f.ny > 0.5f) {
            float liftedY = VirtualSpaceTransitionMath.computeLowLiftedY(f.y1, lift);
            double cy = ay + liftedY;
            double cx = ax + f.cx;
            double cz = az + f.cz;
            if (((cx - cam.x) * f.nx + (cy - cam.y) * f.ny + (cz - cam.z) * f.nz) < 0.08) {
                emitQuad(
                        consumer, posMat, normMat, cam,
                        ax + f.x1, cy, az + f.z1,
                        ax + f.x2, cy, az + f.z2,
                        ax + f.x3, cy, az + f.z3,
                        ax + f.x4, cy, az + f.z4,
                        f.u0, f.v0, f.u1, f.v1,
                        f.nx, f.ny, f.nz,
                        255, 255, 255, alpha
                );
                drawn = true;
            }
            if (f.y1 < -0.05f && lift > 0.01f && lift < 0.995f) {
                double skirtTop = cy - GRID_FACE_NUDGE;
                double skirtBot = ay + f.y1 - 1.05;
                if (skirtTop - skirtBot > 0.03) {
                    float xMin = Math.min(f.x1, f.x3);
                    float xMax = Math.max(f.x1, f.x3);
                    float zMin = Math.min(f.z1, f.z2);
                    float zMax = Math.max(f.z1, f.z2);
                    float midY = (float) ((skirtTop + skirtBot) * 0.5);
                    float midX = (xMin + xMax) * 0.5f;
                    float midZ = (zMin + zMax) * 0.5f;
                    float vSpan = (float) Math.min(4.0, Math.max(0.1, skirtTop - skirtBot));
                    float uSpan = Math.max(0.05f, Math.abs(f.u1 - f.u0));
                    float wSpan = Math.max(0.05f, Math.abs(f.v1 - f.v0));

                    if (((ax + midX - cam.x) * 0.0 + (midY - cam.y) * 0.0 + (az + zMin - cam.z) * -1.0) < 0.08) {
                        double z = az + zMin;
                        emitQuad(
                                consumer, posMat, normMat, cam,
                                ax + xMax, skirtTop, z, ax + xMax, skirtBot, z,
                                ax + xMin, skirtBot, z, ax + xMin, skirtTop, z,
                                0.0f, 0.0f, uSpan, vSpan, 0.0f, 0.0f, -1.0f,
                                235, 255, 255, alpha
                        );
                        drawn = true;
                    }
                    if (((ax + midX - cam.x) * 0.0 + (midY - cam.y) * 0.0 + (az + zMax - cam.z) * 1.0) < 0.08) {
                        double z = az + zMax;
                        emitQuad(
                                consumer, posMat, normMat, cam,
                                ax + xMin, skirtTop, z, ax + xMin, skirtBot, z,
                                ax + xMax, skirtBot, z, ax + xMax, skirtTop, z,
                                0.0f, 0.0f, uSpan, vSpan, 0.0f, 0.0f, 1.0f,
                                235, 255, 255, alpha
                        );
                        drawn = true;
                    }
                    if (((ax + xMin - cam.x) * -1.0 + (midY - cam.y) * 0.0 + (az + midZ - cam.z) * 0.0) < 0.08) {
                        double x = ax + xMin;
                        emitQuad(
                                consumer, posMat, normMat, cam,
                                x, skirtTop, az + zMin, x, skirtBot, az + zMin,
                                x, skirtBot, az + zMax, x, skirtTop, az + zMax,
                                0.0f, 0.0f, wSpan, vSpan, -1.0f, 0.0f, 0.0f,
                                235, 255, 255, alpha
                        );
                        drawn = true;
                    }
                    if (((ax + xMax - cam.x) * 1.0 + (midY - cam.y) * 0.0 + (az + midZ - cam.z) * 0.0) < 0.08) {
                        double x = ax + xMax;
                        emitQuad(
                                consumer, posMat, normMat, cam,
                                x, skirtTop, az + zMax, x, skirtBot, az + zMax,
                                x, skirtBot, az + zMin, x, skirtTop, az + zMin,
                                0.0f, 0.0f, wSpan, vSpan, 1.0f, 0.0f, 0.0f,
                                235, 255, 255, alpha
                        );
                        drawn = true;
                    }
                }
            }
            return drawn;
        }

        if (Math.abs(f.ny) < 0.5f) {
            float lyTop = VirtualSpaceTransitionMath.computeLowLiftedY(f.y1, lift);
            float lyBot = f.y2;
            double cy = ay + (lyTop + lyBot) * 0.5;
            double cx = ax + f.cx;
            double cz = az + f.cz;
            if (((cx - cam.x) * f.nx + (cy - cam.y) * f.ny + (cz - cam.z) * f.nz) >= 0.08) {
                return false;
            }
            float vTop = f.v0 - Math.max(0.0f, lyTop - f.y1);
            emitQuad(
                    consumer, posMat, normMat, cam,
                    ax + f.x1, ay + lyTop, az + f.z1,
                    ax + f.x2, ay + lyBot, az + f.z2,
                    ax + f.x3, ay + lyBot, az + f.z3,
                    ax + f.x4, ay + lyTop, az + f.z4,
                    f.u0, vTop, f.u1, f.v1,
                    f.nx, f.ny, f.nz,
                    255, 255, 255, alpha
            );
            return true;
        }

        double cx = ax + f.cx;
        double cy = ay + f.cy;
        double cz = az + f.cz;
        if (((cx - cam.x) * f.nx + (cy - cam.y) * f.ny + (cz - cam.z) * f.nz) >= 0.08) {
            return false;
        }
        emitQuad(
                consumer, posMat, normMat, cam,
                ax + f.x1, ay + f.y1, az + f.z1,
                ax + f.x2, ay + f.y2, az + f.z2,
                ax + f.x3, ay + f.y3, az + f.z3,
                ax + f.x4, ay + f.y4, az + f.z4,
                f.u0, f.v0, f.u1, f.v1,
                f.nx, f.ny, f.nz,
                255, 255, 255, alpha
        );
        return true;
    }

    private static boolean emitLiftedFrontierFace(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            double ax, double ay, double az,
            RelativeFace f,
            float lift,
            double delta,
            int alpha
    ) {
        if (f.ny < -0.5f && f.y1 < -0.05f && lift > 0.1f) {
            return false;
        }
        float ly1 = VirtualSpaceTransitionMath.computeLowLiftedY(f.y1, lift);
        float ly2 = Math.abs(f.ny) < 0.5f ? f.y2 : ly1;
        float ly3 = Math.abs(f.ny) < 0.5f ? f.y3 : ly1;
        float ly4 = ly1;
        double ox = f.nx * delta;
        double oy = f.ny * delta;
        double oz = f.nz * delta;
        double cx = ax + f.cx;
        double cy = ay + (ly1 + ly2) * 0.5;
        double cz = az + f.cz;
        if (((cx - cam.x) * f.nx + (cy - cam.y) * f.ny + (cz - cam.z) * f.nz) >= 0.08) {
            return false;
        }
        emitQuad(
                consumer, posMat, normMat, cam,
                ax + f.x1 + ox, ay + ly1 + oy, az + f.z1 + oz,
                ax + f.x2 + ox, ay + ly2 + oy, az + f.z2 + oz,
                ax + f.x3 + ox, ay + ly3 + oy, az + f.z3 + oz,
                ax + f.x4 + ox, ay + ly4 + oy, az + f.z4 + oz,
                f.u0, f.v0, f.u1, f.v1,
                f.nx, f.ny, f.nz,
                80, 245, 255, alpha
        );
        return true;
    }

    private static void bakeExitAvailableShells(MinecraftClient client) {
        if (client == null || client.world == null || client.player == null) {
            return;
        }
        if (VirtualSpaceRules.isVirtualSpaceDimension(client.world.getRegistryKey().getValue())) {
            return;
        }
        int ox = MathHelper.floor(originAnchorX);
        int oz = MathHelper.floor(originAnchorZ);
        if (!client.world.isChunkLoaded(ox >> 4, oz >> 4)) {
            return;
        }
        while (bakedShellIndex < SHELL_STEPS.length) {
            bakeNextShell(client, SHELL_STEPS, 22.0f);
        }
    }

    private static void bakeNextShell(MinecraftClient client, int[] steps, float skipDownDist) {
        if (client.world == null || bakedShellIndex >= steps.length || CAPTURED_FACES.size() >= MAX_CAPTURED_FACES) {
            return;
        }
        int prevR = bakedShellIndex == 0 ? 0 : steps[bakedShellIndex - 1];
        int nextR = steps[bakedShellIndex];
        bakedShellIndex++;

        ClientWorld world = client.world;
        int ox = MathHelper.floor(originAnchorX);
        int oy = MathHelper.floor(originAnchorY);
        int oz = MathHelper.floor(originAnchorZ);

        int worldMinY = world.getBottomY();
        int worldMaxY = world.getTopY() - 1;

        BlockPos.Mutable pos = new BlockPos.Mutable();
        BlockPos.Mutable npos = new BlockPos.Mutable();
        float prevSq = prevR * prevR;
        float nextSq = nextR * nextR;

        for (int dz = -nextR; dz <= nextR; dz++) {
            int z = oz + dz;
            int cz = z >> 4;
            for (int dx = -nextR; dx <= nextR; dx++) {
                float horizSq = dx * dx + dz * dz;
                if (horizSq > nextSq) {
                    continue;
                }
                int x = ox + dx;
                int cx = x >> 4;
                if (!world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                Chunk chunk = world.getChunk(cx, cz);
                int maxSpanY = MathHelper.floor(Math.sqrt(nextSq - horizSq));
                int colMinY = Math.max(worldMinY, oy - maxSpanY);
                int colMaxY = Math.min(worldMaxY, oy + maxSpanY);
                int secBottomY = colMinY & ~15;

                for (int sy = secBottomY; sy <= colMaxY; sy += 16) {
                    int secIdx = world.getSectionIndex(sy);
                    if (secIdx < 0 || secIdx >= chunk.getSectionArray().length) {
                        continue;
                    }
                    ChunkSection section = chunk.getSection(secIdx);
                    if (section == null || section.isEmpty()) {
                        continue;
                    }
                    int yStart = Math.max(colMinY, sy);
                    int yEnd = Math.min(colMaxY, sy + 15);
                    for (int y = yStart; y <= yEnd; y++) {
                        int dy = y - oy;
                        float distSq = horizSq + dy * dy;
                        if (distSq > nextSq || (prevR > 0 && distSq <= prevSq)) {
                            continue;
                        }
                        if (CAPTURED_FACES.size() >= MAX_CAPTURED_FACES) {
                            return;
                        }
                        pos.set(x, y, z);
                        BlockState state = world.getBlockState(pos);
                        boolean isVeg = isVegetationBlock(state);
                        if (state.isAir()
                                || (!state.getFluidState().isEmpty() && !(state.getBlock() instanceof SeagrassBlock || state.getBlock() instanceof TallSeagrassBlock))
                                || state.getRenderType() == BlockRenderType.INVISIBLE) {
                            continue;
                        }

                        boolean fullOpaque = state.isOpaqueFullCube(world, pos);
                        boolean fullShape = fullOpaque;
                        boolean nonSolidOutline = false;
                        Box bb;
                        if (fullOpaque) {
                            bb = FULL_BLOCK_BOX;
                        } else if (isVeg) {
                            VoxelShape outline = state.getOutlineShape(world, pos);
                            Box rawBb = outline.isEmpty() ? FULL_BLOCK_BOX : outline.getBoundingBox();
                            bb = computeEnclosingVegetationBox(world, pos, state, rawBb, npos);
                            fullShape = bb.minX >= -BOUNDARY_EPS && bb.maxX <= 1.0 + BOUNDARY_EPS
                                    && bb.minZ >= -BOUNDARY_EPS && bb.maxZ <= 1.0 + BOUNDARY_EPS
                                    && bb.minY >= -BOUNDARY_EPS && bb.maxY <= 1.0 + BOUNDARY_EPS;
                        } else {
                            VoxelShape outline = state.getOutlineShape(world, pos);
                            if (outline.isEmpty()) {
                                continue;
                            }
                            fullShape = Block.isShapeFullCube(outline);
                            nonSolidOutline = state.getCollisionShape(world, pos).isEmpty();
                            bb = outline.getBoundingBox();
                            if ((bb.maxX - bb.minX) < 0.05 || (bb.maxY - bb.minY) < 0.05 || (bb.maxZ - bb.minZ) < 0.05) {
                                continue;
                            }
                        }

                        float dist = (float) Math.sqrt(distSq);
                        float horizDist = (float) Math.sqrt(horizSq);
                        double rxBase = x - originAnchorX;
                        double ryBase = y - originAnchorY;
                        double rzBase = z - originAnchorZ;

                        for (Direction dir : Direction.values()) {
                            if (dist > skipDownDist && dir == Direction.DOWN) {
                                continue;
                            }
                            if (!isVeg && touchesBoundary(bb, dir, fullShape)) {
                                npos.set(x + dir.getOffsetX(), y + dir.getOffsetY(), z + dir.getOffsetZ());
                                if (isSolidOpaqueCell(world, npos)) {
                                    continue;
                                }
                            } else if (isVeg && dir == Direction.DOWN && touchesBoundary(bb, dir, fullShape)) {
                                npos.set(x, y - 1, z);
                                if (isSolidOpaqueCell(world, npos)) {
                                    continue;
                                }
                            }
                            CAPTURED_FACES.add(createRelativeFace(rxBase, ryBase, rzBase, bb, dir, dist, horizDist, nonSolidOutline, isVeg));
                        }
                    }
                }
            }
        }
    }

    private static Box computeEnclosingVegetationBox(
            ClientWorld world,
            BlockPos pos,
            BlockState state,
            Box rawBb,
            BlockPos.Mutable probe
    ) {
        Vec3d off = state.getModelOffset(world, pos);
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        boolean solidNegX = isSolidOpaqueCellAt(world, probe, x - 1, y, z)
                && (off.z >= -0.02 || isSolidOpaqueCellAt(world, probe, x - 1, y, z - 1))
                && (off.z <= 0.02 || isSolidOpaqueCellAt(world, probe, x - 1, y, z + 1));
        boolean solidPosX = isSolidOpaqueCellAt(world, probe, x + 1, y, z)
                && (off.z >= -0.02 || isSolidOpaqueCellAt(world, probe, x + 1, y, z - 1))
                && (off.z <= 0.02 || isSolidOpaqueCellAt(world, probe, x + 1, y, z + 1));
        boolean solidNegZ = isSolidOpaqueCellAt(world, probe, x, y, z - 1)
                && (off.x >= -0.02 || isSolidOpaqueCellAt(world, probe, x - 1, y, z - 1))
                && (off.x <= 0.02 || isSolidOpaqueCellAt(world, probe, x + 1, y, z - 1));
        boolean solidPosZ = isSolidOpaqueCellAt(world, probe, x, y, z + 1)
                && (off.x >= -0.02 || isSolidOpaqueCellAt(world, probe, x - 1, y, z + 1))
                && (off.x <= 0.02 || isSolidOpaqueCellAt(world, probe, x + 1, y, z + 1));

        boolean floorSolid = isSolidOpaqueCellAt(world, probe, x, y - 1, z);
        boolean ceilingSolid = isSolidOpaqueCellAt(world, probe, x, y + 1, z);

        double stagger = VirtualSpaceTransitionMath.computeVegetationMicroStagger(x, y, z);
        double minX = VirtualSpaceTransitionMath.computeVegetationLocalMinBound(off.x, solidNegX) - stagger;
        double maxX = VirtualSpaceTransitionMath.computeVegetationLocalMaxBound(off.x, solidPosX) + stagger;
        double minZ = VirtualSpaceTransitionMath.computeVegetationLocalMinBound(off.z, solidNegZ) - stagger;
        double maxZ = VirtualSpaceTransitionMath.computeVegetationLocalMaxBound(off.z, solidPosZ) + stagger;
        double minY = floorSolid ? 0.0 : Math.min(0.0, off.y - 0.02);
        double maxY = VirtualSpaceTransitionMath.computeVegetationLocalMaxY(rawBb.maxY, off.y, ceilingSolid)
                + (ceilingSolid ? 0.0 : stagger);

        return new Box(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static boolean isVegetationBlock(BlockState state) {
        if (state == null) {
            return false;
        }
        Block block = state.getBlock();
        return block instanceof PlantBlock
                || block instanceof SugarCaneBlock
                || block instanceof VineBlock
                || block instanceof BambooSaplingBlock;
    }

    private static boolean isSolidOpaqueCellAt(ClientWorld world, BlockPos.Mutable probe, int x, int y, int z) {
        probe.set(x, y, z);
        return isSolidOpaqueCell(world, probe);
    }

    private static boolean isSolidOpaqueCell(ClientWorld world, BlockPos pos) {
        if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
            return false;
        }
        BlockState state = world.getBlockState(pos);
        if (state.isAir()
                || !state.getFluidState().isEmpty()
                || state.getRenderType() == BlockRenderType.INVISIBLE
                || isVegetationBlock(state)) {
            return false;
        }
        return state.isOpaqueFullCube(world, pos);
    }

    private static boolean touchesBoundary(Box bb, Direction dir, boolean fullShape) {
        if (fullShape) {
            return true;
        }
        return switch (dir) {
            case DOWN -> bb.minY <= BOUNDARY_EPS && bb.minY >= -BOUNDARY_EPS;
            case UP -> bb.maxY >= 1.0 - BOUNDARY_EPS && bb.maxY <= 1.0 + BOUNDARY_EPS;
            case NORTH -> bb.minZ <= BOUNDARY_EPS && bb.minZ >= -BOUNDARY_EPS;
            case SOUTH -> bb.maxZ >= 1.0 - BOUNDARY_EPS && bb.maxZ <= 1.0 + BOUNDARY_EPS;
            case WEST -> bb.minX <= BOUNDARY_EPS && bb.minX >= -BOUNDARY_EPS;
            case EAST -> bb.maxX >= 1.0 - BOUNDARY_EPS && bb.maxX <= 1.0 + BOUNDARY_EPS;
        };
    }

    private static RelativeFace createRelativeFace(
            double rxBase, double ryBase, double rzBase,
            Box bb, Direction dir, float dist, float horizDist, boolean nonSolidOutline, boolean isVegetation
    ) {
        float x0 = (float) (rxBase + bb.minX);
        float y0 = (float) (ryBase + bb.minY);
        float z0 = (float) (rzBase + bb.minZ);
        float x1 = (float) (rxBase + bb.maxX);
        float y1 = (float) (ryBase + bb.maxY);
        float z1 = (float) (rzBase + bb.maxZ);

        return switch (dir) {
            case UP -> {
                float y = y1 + GRID_FACE_NUDGE;
                yield new RelativeFace(
                        x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0,
                        (float) bb.minX, (float) bb.minZ, (float) bb.maxX, (float) bb.maxZ,
                        0.0f, 1.0f, 0.0f,
                        (x0 + x1) * 0.5f, y, (z0 + z1) * 0.5f, dist, horizDist, nonSolidOutline, isVegetation
                );
            }
            case DOWN -> {
                float y = y0 - GRID_FACE_NUDGE;
                yield new RelativeFace(
                        x0, y, z1, x0, y, z0, x1, y, z0, x1, y, z1,
                        (float) bb.minX, (float) bb.minZ, (float) bb.maxX, (float) bb.maxZ,
                        0.0f, -1.0f, 0.0f,
                        (x0 + x1) * 0.5f, y, (z0 + z1) * 0.5f, dist, horizDist, nonSolidOutline, isVegetation
                );
            }
            case NORTH -> {
                float z = z0 - GRID_FACE_NUDGE;
                yield new RelativeFace(
                        x1, y1, z, x1, y0, z, x0, y0, z, x0, y1, z,
                        (float) (1.0 - bb.maxX), (float) (1.0 - bb.maxY), (float) (1.0 - bb.minX), (float) (1.0 - bb.minY),
                        0.0f, 0.0f, -1.0f,
                        (x0 + x1) * 0.5f, (y0 + y1) * 0.5f, z, dist, horizDist, nonSolidOutline, isVegetation
                );
            }
            case SOUTH -> {
                float z = z1 + GRID_FACE_NUDGE;
                yield new RelativeFace(
                        x0, y1, z, x0, y0, z, x1, y0, z, x1, y1, z,
                        (float) bb.minX, (float) (1.0 - bb.maxY), (float) bb.maxX, (float) (1.0 - bb.minY),
                        0.0f, 0.0f, 1.0f,
                        (x0 + x1) * 0.5f, (y0 + y1) * 0.5f, z, dist, horizDist, nonSolidOutline, isVegetation
                );
            }
            case WEST -> {
                float x = x0 - GRID_FACE_NUDGE;
                yield new RelativeFace(
                        x, y1, z0, x, y0, z0, x, y0, z1, x, y1, z1,
                        (float) bb.minZ, (float) (1.0 - bb.maxY), (float) bb.maxZ, (float) (1.0 - bb.minY),
                        -1.0f, 0.0f, 0.0f,
                        x, (y0 + y1) * 0.5f, (z0 + z1) * 0.5f, dist, horizDist, nonSolidOutline, isVegetation
                );
            }
            case EAST -> {
                float x = x1 + GRID_FACE_NUDGE;
                yield new RelativeFace(
                        x, y1, z1, x, y0, z1, x, y0, z0, x, y1, z0,
                        (float) (1.0 - bb.maxZ), (float) (1.0 - bb.maxY), (float) (1.0 - bb.minZ), (float) (1.0 - bb.minY),
                        1.0f, 0.0f, 0.0f,
                        x, (y0 + y1) * 0.5f, (z0 + z1) * 0.5f, dist, horizDist, nonSolidOutline, isVegetation
                );
            }
        };
    }

    private static void emitQuad(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double x3, double y3, double z3,
            double x4, double y4, double z4,
            float u0, float v0, float u1, float v1,
            float nx, float ny, float nz,
            int r, int g, int b, int a
    ) {
        consumer.vertex(posMat, (float) (x1 - cam.x), (float) (y1 - cam.y), (float) (z1 - cam.z))
                .color(r, g, b, a).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x2 - cam.x), (float) (y2 - cam.y), (float) (z2 - cam.z))
                .color(r, g, b, a).texture(u0, v1).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x3 - cam.x), (float) (y3 - cam.y), (float) (z3 - cam.z))
                .color(r, g, b, a).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x4 - cam.x), (float) (y4 - cam.y), (float) (z4 - cam.z))
                .color(r, g, b, a).texture(u1, v0).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
    }

    private static void renderVisorAtmosphereOverlay(
            DrawContext context,
            int width,
            int height,
            long now,
            long elapsed
    ) {
        float hudOpacity = ArDrawHelper.getHudOpacity();
        if (hudOpacity <= 0.01f || width <= 0 || height <= 0) {
            return;
        }

        float vigAlpha = 0.0f;
        float scanNormY = -1.0f;
        boolean showScanline = false;

        switch (phase) {
            case PRE_DIVE_GRID -> {
                float p = VirtualSpaceTransitionMath.clamp01((float) elapsed / (float) VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS);
                vigAlpha = VirtualSpaceTransitionMath.computeVisorVignetteAlpha(p, true);
                scanNormY = VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(p, true);
                showScanline = p > 0.02f && p < 0.98f;
            }
            case FLATTEN_TO_GRID -> {
                float p = VirtualSpaceTransitionMath.clamp01((float) elapsed / (float) VirtualSpaceTransitionMath.FLATTEN_DURATION_MS);
                vigAlpha = VirtualSpaceTransitionMath.computeVisorVignetteAlpha(p, false);
                scanNormY = VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(p, true);
                showScanline = p > 0.02f && p < 0.85f;
            }
            case PRE_EXIT_REVERSE -> {
                boolean hasBuild = activeDisassembly != null;
                if (VirtualSpaceTransitionMath.isPreExitInTerrainPhase(elapsed, hasBuild)) {
                    long tElapsed = VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(elapsed, hasBuild);
                    long tDur = Math.max(1L, VirtualSpaceTransitionMath.computePreExitTerrainDurationMs());
                    float tp = VirtualSpaceTransitionMath.clamp01((float) tElapsed / (float) tDur);
                    vigAlpha = VirtualSpaceTransitionMath.computeVisorVignetteAlpha(tp, true);
                    scanNormY = VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(tp, false);
                    showScanline = tp > 0.02f && tp < 0.98f;
                }
            }
            case EXIT_DISSOLVE -> {
                float p = VirtualSpaceTransitionMath.clamp01((float) elapsed / (float) VirtualSpaceTransitionMath.EXIT_DURATION_MS);
                vigAlpha = VirtualSpaceTransitionMath.computeVisorVignetteAlpha(p, false);
                scanNormY = VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(p, false);
                showScanline = p > 0.02f && p < 0.85f;
            }
            default -> {
            }
        }

        if (vigAlpha > 0.005f) {
            int maxA = Math.min(255, Math.round(vigAlpha * hudOpacity * 255.0f));
            if (maxA > 1) {
                int edgeCol = (maxA << 24) | 0x001824;
                int zeroCol = 0x001824;
                int bandH = Math.max(18, height / 6);
                int bandW = Math.max(20, width / 7);
                context.fillGradient(0, 0, width, bandH, edgeCol, zeroCol);
                context.fillGradient(0, height - bandH, width, height, zeroCol, edgeCol);

                int strips = 10;
                for (int i = 0; i < strips; i++) {
                    float t = 1.0f - (i + 0.5f) / strips;
                    int sa = Math.round(maxA * t * t * 0.85f);
                    if (sa <= 0) {
                        continue;
                    }
                    int col = (sa << 24) | 0x001824;
                    int x0 = (bandW * i) / strips;
                    int x1 = Math.max(x0 + 1, (bandW * (i + 1)) / strips);
                    context.fill(x0, 0, x1, height, col);
                    context.fill(width - x1, 0, width - x0, height, col);
                }
            }
        }

        if (showScanline) {
            int sy = Math.round(MathHelper.lerp(scanNormY, 0.0f, height - 1.0f));
            int lineCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_CYAN, 0.30f * hudOpacity);
            int glowCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_CYAN_SOFT, 0.11f * hudOpacity);
            context.fill(0, Math.max(0, sy - 2), width, Math.min(height, sy + 3), glowCol);
            context.fill(0, sy, width, sy + 1, lineCol);
        }

        if (lastSwapSyncMs > 0L) {
            float syncAlpha = VirtualSpaceTransitionMath.computeSwapSyncPulseAlpha(now - lastSwapSyncMs);
            if (syncAlpha > 0.004f) {
                int sa = Math.min(255, Math.round(syncAlpha * hudOpacity * 255.0f));
                if (sa > 0) {
                    context.fill(0, 0, width, height, (sa << 24) | 0x2CE6D8);
                }
            }
        }
    }

    private static void playSound(MinecraftClient client, SoundEvent sound, float pitch, float volume) {
        if (client != null && client.getSoundManager() != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(sound, pitch, volume));
        }
    }
}
