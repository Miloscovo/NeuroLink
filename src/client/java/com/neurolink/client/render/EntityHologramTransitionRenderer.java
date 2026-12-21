package com.neurolink.client.render;

import com.neurolink.client.ClientVirtualSpaceTransition;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.VirtualSpaceExitSyncRules;
import com.neurolink.logic.VirtualSpaceTransitionMath;
import com.neurolink.network.ModNetworking;
import com.neurolink.network.ModNetworking.ExitEntityAppearance;
import com.neurolink.network.ModNetworking.ExitLiveEntitiesPayload;
import com.neurolink.network.ModNetworking.ExitLiveEntityEntry;
import com.neurolink.registry.ModEntities;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OutlineVertexConsumerProvider;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerData;
import net.minecraft.village.VillagerDataContainer;
import net.minecraft.village.VillagerProfession;
import net.minecraft.village.VillagerType;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Coordinates smooth holographic conversion, scan-ring sweeps, low-terrain height synchronization,
 * and cross-dimension vertical flattening for all surrounding visible entities during Neural Network Space transitions.
 */
public final class EntityHologramTransitionRenderer {
    private static final int MAX_SNAPSHOT_FACES = 12000;
    private static final int FAR_TIER_FACE_CAP = 5500;
    private static final int MID_TIER_FACE_CAP = 9000;
    private static final int MAX_FACES_PER_ENTITY = 700;
    private static final float COAT_NORMAL_NUDGE = 0.0045f;
    private static final float RING_NORMAL_NUDGE = 0.0075f;
    private static final float TRIPLANAR_UV_SCALE = 2.0f;

    /**
     * Compact world-aligned quad captured relative to the dive anchor for cross-dimension flattening.
     */
    public record CapturedEntityFace(
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float x4, float y4, float z4,
            float u1, float v1,
            float u2, float v2,
            float u3, float v3,
            float u4, float v4,
            float nx, float ny, float nz,
            float horizDist
    ) {
    }

    /**
     * Per-entity snapshot cluster retaining relative position and identity for exit re-emergence
     * and stationary reality deduplication.
     */
    public record EntitySnapshotCluster(
            int entityId,
            float relX,
            float relZ,
            float horizDist,
            List<CapturedEntityFace> faces
    ) {
    }

    /**
     * Per-entity visual transition parameters computed at EntityRenderDispatcher entry.
     */
    public record EntityTransitionState(
            boolean suppressAll,
            boolean hideExtras,
            float liftDelta,
            float holoMix,
            float visibility,
            float scanGlow,
            float scanNormY,
            float minRelCamY,
            float maxRelCamY
    ) {
        public static final EntityTransitionState NONE = new EntityTransitionState(
                false, false, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f
        );

        public boolean needsHologramWrap() {
            return !suppressAll && (holoMix > 0.01f || visibility < 0.99f || scanGlow > 0.03f);
        }
    }

    private record ScratchQuad(
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float x4, float y4, float z4,
            float u1, float v1,
            float u2, float v2,
            float u3, float v3,
            float u4, float v4,
            float nx, float ny, float nz
    ) {
    }

    private static final Map<RenderLayer, Optional<Identifier>> LAYER_TEXTURE_CACHE = new IdentityHashMap<>(128);
    private static final List<EntitySnapshotCluster> LIVE_FRAME_CLUSTERS = new ArrayList<>(64);
    private static int liveFrameFaceCount = 0;
    private static final List<EntitySnapshotCluster> READY_ENTITY_CLUSTERS = new ArrayList<>(64);
    private static final List<EntitySnapshotCluster> EXIT_ENTITY_CLUSTERS = new ArrayList<>(64);

    private static final Map<Integer, ExitLiveProxy> LIVE_EXIT_PROXIES = new HashMap<>(64);
    private static final List<TrackedSpot> EXIT_TRACKED_SPOTS = new ArrayList<>(64);
    private static boolean hasReceivedLiveExitSync = false;

    private record TrackedSpot(int entityId, double relX, double relZ) {
    }

    private static final class ExitLiveProxy {
        private final int entityId;
        private final Entity proxyEntity;
        private final float width;
        private final float height;
        private final boolean smallArmorStand;
        private double prevRelX;
        private double prevRelY;
        private double prevRelZ;
        private double targetRelX;
        private double targetRelY;
        private double targetRelZ;
        private float prevBodyYaw;
        private float targetBodyYaw;
        private float prevHeadYaw;
        private float targetHeadYaw;
        private float prevPitch;
        private float targetPitch;
        private long lastUpdateMs;
        private long lastLimbStepMs;
        private float walkSpeedHint;

        private ExitLiveProxy(
                int entityId,
                Entity proxyEntity,
                float width,
                float height,
                boolean smallArmorStand,
                double relX, double relY, double relZ,
                float bodyYaw, float headYaw, float pitch,
                long now
        ) {
            this.entityId = entityId;
            this.proxyEntity = proxyEntity;
            this.width = Math.max(0.25f, width);
            this.height = Math.max(0.25f, height);
            this.smallArmorStand = smallArmorStand;
            this.prevRelX = relX;
            this.prevRelY = relY;
            this.prevRelZ = relZ;
            this.targetRelX = relX;
            this.targetRelY = relY;
            this.targetRelZ = relZ;
            this.prevBodyYaw = bodyYaw;
            this.targetBodyYaw = bodyYaw;
            this.prevHeadYaw = headYaw;
            this.targetHeadYaw = headYaw;
            this.prevPitch = pitch;
            this.targetPitch = pitch;
            this.lastUpdateMs = now;
            this.lastLimbStepMs = now;
            this.walkSpeedHint = 0.0f;
        }
    }

    private EntityHologramTransitionRenderer() {
    }

    public static void clearSnapshots() {
        LIVE_FRAME_CLUSTERS.clear();
        liveFrameFaceCount = 0;
        READY_ENTITY_CLUSTERS.clear();
        EXIT_ENTITY_CLUSTERS.clear();
        LIVE_EXIT_PROXIES.clear();
        EXIT_TRACKED_SPOTS.clear();
        hasReceivedLiveExitSync = false;
    }

    /**
     * Clears only the live and entry-flatten buffers while preserving archived exit snapshots
     * needed for Stage 2 reality crossfade.
     */
    public static void clearLiveAndFlattenSnapshots() {
        LIVE_FRAME_CLUSTERS.clear();
        liveFrameFaceCount = 0;
        READY_ENTITY_CLUSTERS.clear();
    }

    /**
     * Retains lightweight tracked IDs & final positions from live exit proxies when leaving
     * Neural Network Space for Stage 2 seamless handoff, releasing offscreen proxy entities.
     */
    public static void promoteLiveExitTrackersForDissolve() {
        clearLiveAndFlattenSnapshots();
        if (hasReceivedLiveExitSync) {
            EXIT_TRACKED_SPOTS.clear();
            long now = System.currentTimeMillis();
            for (ExitLiveProxy p : LIVE_EXIT_PROXIES.values()) {
                float alpha = VirtualSpaceExitSyncRules.computeInterpolationAlpha(
                        now - p.lastUpdateMs, VirtualSpaceExitSyncRules.INTERPOLATION_WINDOW_MS
                );
                double rx = VirtualSpaceExitSyncRules.lerpCoord(p.prevRelX, p.targetRelX, alpha);
                double rz = VirtualSpaceExitSyncRules.lerpCoord(p.prevRelZ, p.targetRelZ, alpha);
                EXIT_TRACKED_SPOTS.add(new TrackedSpot(p.entityId, rx, rz));
            }
            EXIT_ENTITY_CLUSTERS.clear();
        }
        LIVE_EXIT_PROXIES.clear();
    }

    public static void applyExitLiveEntitiesPacket(ExitLiveEntitiesPayload payload, ClientWorld world, long now) {
        if (payload == null) {
            return;
        }
        hasReceivedLiveExitSync = true;
        if (payload.replaceAll()) {
            LIVE_EXIT_PROXIES.clear();
        }
        Set<Integer> activeIds = new HashSet<>(payload.entries().size() * 2 + 1);
        for (ExitLiveEntityEntry e : payload.entries()) {
            activeIds.add(e.entityId());
            ExitLiveProxy existing = LIVE_EXIT_PROXIES.get(e.entityId());
            if (existing != null) {
                float alpha = VirtualSpaceExitSyncRules.computeInterpolationAlpha(
                        now - existing.lastUpdateMs, VirtualSpaceExitSyncRules.INTERPOLATION_WINDOW_MS
                );
                existing.prevRelX = VirtualSpaceExitSyncRules.lerpCoord(existing.prevRelX, existing.targetRelX, alpha);
                existing.prevRelY = VirtualSpaceExitSyncRules.lerpCoord(existing.prevRelY, existing.targetRelY, alpha);
                existing.prevRelZ = VirtualSpaceExitSyncRules.lerpCoord(existing.prevRelZ, existing.targetRelZ, alpha);
                existing.prevBodyYaw = VirtualSpaceExitSyncRules.lerpAngleDegrees(existing.prevBodyYaw, existing.targetBodyYaw, alpha);
                existing.prevHeadYaw = VirtualSpaceExitSyncRules.lerpAngleDegrees(existing.prevHeadYaw, existing.targetHeadYaw, alpha);
                existing.prevPitch = VirtualSpaceExitSyncRules.lerpAngleDegrees(existing.prevPitch, existing.targetPitch, alpha);

                double step = Math.hypot(e.relX() - existing.targetRelX, e.relZ() - existing.targetRelZ);
                existing.targetRelX = e.relX();
                existing.targetRelY = e.relY();
                existing.targetRelZ = e.relZ();
                existing.targetBodyYaw = e.bodyYaw();
                existing.targetHeadYaw = e.headYaw();
                existing.targetPitch = e.pitch();
                existing.lastUpdateMs = now;
                existing.walkSpeedHint = (float) Math.min(1.0, step * 2.4);
            } else if (e.includeAppearance() && e.appearance() != null) {
                ExitEntityAppearance app = e.appearance();
                Entity proxy = world != null ? createClientProxyEntity(world, app) : null;
                boolean smallStand = app.appearanceKind() == VirtualSpaceExitSyncRules.APPEARANCE_ARMOR_STAND
                        && app.variantMeta() == 1;
                LIVE_EXIT_PROXIES.put(e.entityId(), new ExitLiveProxy(
                        e.entityId(), proxy, app.width(), app.height(), smallStand,
                        e.relX(), e.relY(), e.relZ(),
                        e.bodyYaw(), e.headYaw(), e.pitch(), now
                ));
            }
        }
        LIVE_EXIT_PROXIES.keySet().retainAll(activeIds);
    }

    /**
     * Replaces the flattening snapshot unconditionally at the end of a capture-window world frame
     * so looking away drops stale offscreen silhouettes cleanly.
     */
    public static void commitFrameSnapshot() {
        READY_ENTITY_CLUSTERS.clear();
        READY_ENTITY_CLUSTERS.addAll(LIVE_FRAME_CLUSTERS);
        LIVE_FRAME_CLUSTERS.clear();
        liveFrameFaceCount = 0;
    }

    /**
     * Promotes any newly captured quads recorded right before dimension unload.
     */
    public static void promoteFrameSnapshot() {
        if (!LIVE_FRAME_CLUSTERS.isEmpty()) {
            commitFrameSnapshot();
        }
    }

    /**
     * Archives the entry entity flatten snapshot so Stage 1 reverse exit can lift entities symmetrically
     * out of the Neural Network Space floor before handing off to reality.
     */
    public static void archiveEntrySnapshotForExit() {
        if (!READY_ENTITY_CLUSTERS.isEmpty()) {
            EXIT_ENTITY_CLUSTERS.clear();
            EXIT_ENTITY_CLUSTERS.addAll(READY_ENTITY_CLUSTERS);
            READY_ENTITY_CLUSTERS.clear();
        }
    }

    public static void discardLiveFrame() {
        LIVE_FRAME_CLUSTERS.clear();
        liveFrameFaceCount = 0;
    }

    public static boolean hasSnapshot() {
        return !READY_ENTITY_CLUSTERS.isEmpty();
    }

    public static boolean hasExitSnapshot() {
        return !EXIT_ENTITY_CLUSTERS.isEmpty() || !LIVE_EXIT_PROXIES.isEmpty();
    }

    /**
     * Evaluates visual style, overlap fade, scan ring, and terrain lift for an entity in reality transition.
     */
    public static EntityTransitionState evaluateEntityState(
            Entity entity,
            boolean entering,
            boolean activeTransition,
            long elapsedMs,
            double anchorX,
            double anchorY,
            double anchorZ,
            double snapshotX,
            double snapshotZ,
            boolean ownSurrogateSuppressed
    ) {
        if (entity == null) {
            return EntityTransitionState.NONE;
        }
        if (ownSurrogateSuppressed) {
            return new EntityTransitionState(true, true, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f);
        }
        if (!activeTransition) {
            return EntityTransitionState.NONE;
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || entity == mc.player || entity == mc.cameraEntity) {
            return EntityTransitionState.NONE;
        }

        Vec3d camPos = mc.gameRenderer.getCamera().getPos();
        Box eb = entity.getBoundingBox();

        double corePad = VirtualSpaceTransitionMath.ENTITY_CAMERA_CORE_CLIP_RADIUS;
        boolean inCameraCore = VirtualSpaceTransitionMath.isPointWithinExpandedBounds(
                eb.minX, eb.minY, eb.minZ, eb.maxX, eb.maxY, eb.maxZ,
                camPos.x, camPos.y, camPos.z, corePad
        ) || eb.intersects(mc.player.getBoundingBox().expand(0.18));

        double cameraDist = distanceToBox(eb, camPos.x, camPos.y, camPos.z);
        double playerDist = distanceToBox(eb, mc.player.getX(), mc.player.getY() + 0.8, mc.player.getZ());
        double nearDist = Math.min(cameraDist, playerDist);

        float horizDist = (float) Math.hypot(entity.getX() - anchorX, entity.getZ() - anchorZ);
        boolean matchedStationarySnapshot;
        if (entering) {
            matchedStationarySnapshot = true;
        } else if (hasReceivedLiveExitSync) {
            matchedStationarySnapshot = EXIT_TRACKED_SPOTS.isEmpty()
                    || isLiveEntityMatchedToSyncedTrackers(entity, anchorX, anchorZ);
        } else {
            matchedStationarySnapshot = EXIT_ENTITY_CLUSTERS.isEmpty()
                    || isLiveEntityMatchedToExitSnapshot(entity, snapshotX, snapshotZ);
        }
        float visibility = entering
                ? VirtualSpaceTransitionMath.computePreDiveEntityVisibility(horizDist, nearDist, inCameraCore, elapsedMs)
                : VirtualSpaceTransitionMath.computeExitEntityVisibility(
                        horizDist, nearDist, inCameraCore, elapsedMs, matchedStationarySnapshot
                );

        if (visibility <= 0.01f) {
            return new EntityTransitionState(true, true, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f);
        }

        float holoMix = entering
                ? VirtualSpaceTransitionMath.computePreDiveEntityHologramMix(horizDist, elapsedMs)
                : VirtualSpaceTransitionMath.computeExitEntityHologramMix(horizDist, elapsedMs);

        float liftDelta = VirtualSpaceTransitionMath.computeEntityLowLiftDelta(
                entity.getY(), anchorY, horizDist, elapsedMs, entering
        );
        float scanGlow = VirtualSpaceTransitionMath.computeEntityScanRingIntensity(horizDist, elapsedMs, entering);
        float scanNormY = VirtualSpaceTransitionMath.computeEntityScanRingNormY(horizDist, elapsedMs, entering);
        boolean hideExtras = holoMix > 0.18f || visibility < 0.78f;

        float minCamY = (float) (eb.minY + liftDelta - camPos.y);
        float maxCamY = (float) (Math.max(eb.minY + 0.35, eb.maxY) + liftDelta - camPos.y);

        return new EntityTransitionState(
                false, hideExtras, liftDelta, holoMix, visibility, scanGlow, scanNormY, minCamY, maxCamY
        );
    }

    /**
     * Wraps {@code vertexConsumers} when holographic conversion, fade, or capture is active.
     */
    public static VertexConsumerProvider wrapIfActive(
            VertexConsumerProvider delegate,
            MatrixStack matrices,
            EntityTransitionState state,
            boolean captureSnapshot,
            int entityId,
            double relEntityX,
            double relEntityZ,
            double horizDist,
            double camX, double camY, double camZ,
            double anchorX, double anchorY, double anchorZ
    ) {
        if (delegate == null || state.suppressAll() || delegate instanceof OutlineVertexConsumerProvider || delegate instanceof HologramVertexConsumerProvider) {
            return delegate;
        }
        boolean allowCapture = captureSnapshot && horizDist <= VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS;
        if (!state.needsHologramWrap() && !allowCapture) {
            return delegate;
        }
        Matrix4f invViewMat = new Matrix4f(matrices.peek().getPositionMatrix());
        if (Math.abs(invViewMat.determinant()) > 1e-6f) {
            invViewMat.invert();
        } else {
            invViewMat.identity();
        }
        Matrix3f invNormMat = new Matrix3f(matrices.peek().getNormalMatrix());
        if (Math.abs(invNormMat.determinant()) > 1e-6f) {
            invNormMat.invert();
        } else {
            invNormMat.identity();
        }
        return new HologramVertexConsumerProvider(
                delegate, state, allowCapture, entityId,
                (float) relEntityX, (float) relEntityZ, (float) horizDist,
                invViewMat, invNormMat,
                camX, camY, camZ, anchorX, anchorY, anchorZ
        );
    }

    public static VertexConsumerProvider unwrap(VertexConsumerProvider provider) {
        return provider instanceof HologramVertexConsumerProvider wrapped ? wrapped.delegate : provider;
    }

    /**
     * Emits the conformed sculk-grid cyber coat and vertical scan pulse ring after the entity renderer finishes,
     * and records transformed quads into the cross-dimension flattening snapshot when inside the capture window.
     */
    public static void finishEntityScope(MatrixStack matrices, VertexConsumerProvider provider) {
        if (!(provider instanceof HologramVertexConsumerProvider scope) || scope.quads.isEmpty()) {
            return;
        }

        EntityTransitionState st = scope.state;
        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();

        if (st.holoMix > 0.02f) {
            int coatAlpha = MathHelper.clamp(Math.round(st.holoMix * st.visibility * 215.0f), 0, 255);
            if (coatAlpha > 2) {
                RenderLayer gridLayer = RenderLayer.getEntityTranslucent(ClientVirtualSpaceTransition.SCULK_GRID_TEXTURE, false);
                VertexConsumer gridConsumer = scope.delegate.getBuffer(gridLayer);
                for (ScratchQuad q : scope.quads) {
                    emitWorldRelQuad(
                            gridConsumer, posMat, normMat, q,
                            COAT_NORMAL_NUDGE, 225, 255, 255, coatAlpha
                    );
                }
            }
        }

        if (st.scanGlow > 0.03f) {
            float heightSpan = Math.max(0.35f, st.maxRelCamY - st.minRelCamY);
            RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(ClientVirtualSpaceTransition.SCULK_GRID_BORDER_TEXTURE, false);
            VertexConsumer borderConsumer = scope.delegate.getBuffer(borderLayer);
            for (ScratchQuad q : scope.quads) {
                float avgCamY = (q.y1 + q.y2 + q.y3 + q.y4) * 0.25f;
                float normY = VirtualSpaceTransitionMath.clamp01((avgCamY - st.minRelCamY) / heightSpan);
                float bandDist = Math.abs(normY - st.scanNormY) / VirtualSpaceTransitionMath.ENTITY_SCAN_RING_HALF_BAND;
                if (bandDist >= 1.0f) {
                    continue;
                }
                float bandWeight = (1.0f - bandDist);
                int ringAlpha = MathHelper.clamp(
                        Math.round(st.scanGlow * bandWeight * bandWeight * st.visibility * 240.0f), 0, 255
                );
                if (ringAlpha > 3) {
                    emitWorldRelQuad(
                            borderConsumer, posMat, normMat, q,
                            RING_NORMAL_NUDGE, 105, 250, 255, ringAlpha
                    );
                }
            }
        }

        if (scope.captureSnapshot) {
            int cap = scope.horizDist > 32.0f
                    ? FAR_TIER_FACE_CAP
                    : (scope.horizDist > 16.0f ? MID_TIER_FACE_CAP : MAX_SNAPSHOT_FACES);
            if (liveFrameFaceCount < cap) {
                double dx = scope.camX - scope.anchorX;
                double dy = scope.camY - scope.anchorY;
                double dz = scope.camZ - scope.anchorZ;
                int limit = Math.min(scope.quads.size(), Math.min(MAX_FACES_PER_ENTITY, cap - liveFrameFaceCount));
                if (limit > 0) {
                    List<CapturedEntityFace> clusterFaces = new ArrayList<>(limit);
                    for (int i = 0; i < limit; i++) {
                        ScratchQuad q = scope.quads.get(i);
                        clusterFaces.add(new CapturedEntityFace(
                                (float) (q.x1 + dx), (float) (q.y1 + dy), (float) (q.z1 + dz),
                                (float) (q.x2 + dx), (float) (q.y2 + dy), (float) (q.z2 + dz),
                                (float) (q.x3 + dx), (float) (q.y3 + dy), (float) (q.z3 + dz),
                                (float) (q.x4 + dx), (float) (q.y4 + dy), (float) (q.z4 + dz),
                                q.u1, q.v1, q.u2, q.v2, q.u3, q.v3, q.u4, q.v4,
                                q.nx, q.ny, q.nz, scope.horizDist
                        ));
                    }
                    LIVE_FRAME_CLUSTERS.add(new EntitySnapshotCluster(
                            scope.entityId, scope.relEntityX, scope.relEntityZ, scope.horizDist, clusterFaces
                    ));
                    liveFrameFaceCount += limit;
                }
            }
        }
    }

    /**
     * Flattens captured surrounding entities onto the Neural Network Space superflat floor
     * in lockstep with surrounding terrain during FLATTEN_TO_GRID.
     */
    public static void renderFlattenedEntitiesPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            double anchorX,
            double anchorZ,
            double flatFloorY,
            float heightScale,
            float snapAlpha,
            long elapsedMs
    ) {
        renderSnapshotClustersPass(
                READY_ENTITY_CLUSTERS, matrices, consumers, cam,
                anchorX, anchorZ, flatFloorY, heightScale, snapAlpha, elapsedMs, 0L, false
        );
    }

    /**
     * Re-emerges live updated surrounding entities out of the Neural Network Space floor in lockstep
     * with rising terrain during Stage 1 PRE_EXIT_REVERSE, falling back to entry snapshot clusters if unsynced.
     */
    public static void renderPreExitReverseEntitiesPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            double anchorX,
            double anchorZ,
            double flatFloorY,
            float heightScale,
            float snapAlpha,
            long elapsedMs,
            long durationMs
    ) {
        if (hasReceivedLiveExitSync) {
            renderLiveExitProxiesPass(
                    matrices, consumers, cam,
                    anchorX, anchorZ, flatFloorY, heightScale, snapAlpha, elapsedMs, durationMs
            );
            return;
        }
        renderSnapshotClustersPass(
                EXIT_ENTITY_CLUSTERS, matrices, consumers, cam,
                anchorX, anchorZ, flatFloorY, heightScale, snapAlpha, elapsedMs, durationMs, true
        );
    }

    /**
     * Smoothly dissolves displaced or vanished snapshot ghosts over the first {@code EXIT_ENTITY_CROSSFADE_MS}
     * back in reality while stationary entities hand off immediately without ghost duplication.
     */
    public static void renderExitCrossfadeGhostsPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            ClientWorld world,
            Entity excludePlayer,
            double anchorX,
            double anchorY,
            double anchorZ,
            long elapsedMs
    ) {
        if (hasReceivedLiveExitSync || EXIT_ENTITY_CLUSTERS.isEmpty() || world == null
                || elapsedMs >= VirtualSpaceTransitionMath.EXIT_ENTITY_CROSSFADE_MS) {
            return;
        }
        float ghostAlpha = VirtualSpaceTransitionMath.computeExitStaleGhostAlpha(elapsedMs);
        if (ghostAlpha <= 0.01f) {
            return;
        }
        int coatAlpha = MathHelper.clamp(Math.round(ghostAlpha * 215.0f), 0, 255);
        if (coatAlpha <= 2) {
            return;
        }

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();
        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(ClientVirtualSpaceTransition.SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        boolean drewAny = false;

        for (EntitySnapshotCluster cluster : EXIT_ENTITY_CLUSTERS) {
            if (isClusterMatchedByLiveEntity(cluster, world, excludePlayer, anchorX, anchorY, anchorZ)) {
                continue;
            }
            for (CapturedEntityFace f : cluster.faces) {
                emitFlattenedFace(
                        gridConsumer, posMat, normMat, cam,
                        anchorX, anchorZ, anchorY, f, 1.0f,
                        225, 255, 255, coatAlpha, 0.002f
                );
                drewAny = true;
            }
        }
        if (drewAny && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }
    }

    private static void renderLiveExitProxiesPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            double anchorX,
            double anchorZ,
            double flatFloorY,
            float heightScale,
            float snapAlpha,
            long elapsedMs,
            long durationMs
    ) {
        if (LIVE_EXIT_PROXIES.isEmpty() || snapAlpha <= 0.01f || heightScale < 0.04f) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.getCamera() == null) {
            return;
        }
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        long now = System.currentTimeMillis();
        float tickDelta = mc.getTickDelta();
        int playerAge = mc.player != null ? mc.player.age : (int) (elapsedMs / 50L);
        Vec3d camPos = mc.gameRenderer.getCamera().getPos();
        double corePad = VirtualSpaceTransitionMath.ENTITY_CAMERA_CORE_CLIP_RADIUS;
        float safeScaleY = VirtualSpaceExitSyncRules.computeSafeScaleY(heightScale);
        float progress = durationMs > 0L
                ? VirtualSpaceTransitionMath.clamp01((float) elapsedMs / (float) durationMs)
                : 1.0f;

        for (ExitLiveProxy p : LIVE_EXIT_PROXIES.values()) {
            float interp = VirtualSpaceExitSyncRules.computeInterpolationAlpha(
                    now - p.lastUpdateMs, VirtualSpaceExitSyncRules.INTERPOLATION_WINDOW_MS
            );
            double rx = VirtualSpaceExitSyncRules.lerpCoord(p.prevRelX, p.targetRelX, interp);
            double ry = VirtualSpaceExitSyncRules.lerpCoord(p.prevRelY, p.targetRelY, interp);
            double rz = VirtualSpaceExitSyncRules.lerpCoord(p.prevRelZ, p.targetRelZ, interp);
            float bodyYaw = VirtualSpaceExitSyncRules.lerpAngleDegrees(p.prevBodyYaw, p.targetBodyYaw, interp);
            float headYaw = VirtualSpaceExitSyncRules.lerpAngleDegrees(p.prevHeadYaw, p.targetHeadYaw, interp);
            float pitch = VirtualSpaceExitSyncRules.lerpAngleDegrees(p.prevPitch, p.targetPitch, interp);

            double wx = anchorX + rx;
            double wy = flatFloorY + VirtualSpaceExitSyncRules.computeProxyLiftRelY(ry, heightScale);
            double wz = anchorZ + rz;

            Box proxyBox = new Box(
                    wx - p.width * 0.5, wy, wz - p.width * 0.5,
                    wx + p.width * 0.5, wy + Math.max(0.25, p.height * safeScaleY), wz + p.width * 0.5
            );
            boolean inCore = VirtualSpaceTransitionMath.isPointWithinExpandedBounds(
                    proxyBox.minX, proxyBox.minY, proxyBox.minZ,
                    proxyBox.maxX, proxyBox.maxY, proxyBox.maxZ,
                    camPos.x, camPos.y, camPos.z, corePad
            );
            double camDist = distanceToBox(proxyBox, camPos.x, camPos.y, camPos.z);
            float nearFade;
            if (inCore || camDist <= corePad) {
                nearFade = 0.0f;
            } else if (camDist >= VirtualSpaceTransitionMath.ENTITY_OVERLAP_DEADZONE_RADIUS) {
                nearFade = 1.0f;
            } else {
                nearFade = VirtualSpaceTransitionMath.smoothstep((float) (
                        (camDist - corePad) / (VirtualSpaceTransitionMath.ENTITY_OVERLAP_DEADZONE_RADIUS - corePad)
                ));
            }

            float entityAlpha = snapAlpha * nearFade;
            if (entityAlpha <= 0.02f) {
                continue;
            }

            float horizDist = (float) Math.hypot(rx, rz);
            float glow = VirtualSpaceTransitionMath.computeReverseWaveGlow(horizDist, elapsedMs, durationMs);
            float entityHeight = Math.max(0.35f, p.height * safeScaleY);
            EntityTransitionState state = new EntityTransitionState(
                    false, true, 0.0f, 1.0f, entityAlpha, glow, progress,
                    (float) (wy - cam.y), (float) (wy + entityHeight - cam.y)
            );

            Entity proxy = p.proxyEntity;
            if (proxy != null) {
                proxy.setPos(0.0, 0.0, 0.0);
                float primaryYaw = (proxy instanceof LivingEntity) ? headYaw : bodyYaw;
                proxy.setYaw(primaryYaw);
                proxy.prevYaw = primaryYaw;
                proxy.setPitch(pitch);
                proxy.prevPitch = pitch;
                proxy.age = playerAge;
                if (proxy instanceof LivingEntity living) {
                    living.bodyYaw = bodyYaw;
                    living.prevBodyYaw = bodyYaw;
                    living.headYaw = headYaw;
                    living.prevHeadYaw = headYaw;
                    if (now - p.lastLimbStepMs >= 50L) {
                        p.lastLimbStepMs = now;
                        if (p.walkSpeedHint > 0.01f) {
                            living.limbAnimator.updateLimbs(p.walkSpeedHint, 0.35f);
                        } else {
                            living.limbAnimator.updateLimbs(0.0f, 0.2f);
                        }
                    }
                }

                VertexConsumerProvider wrapped = wrapIfActive(
                        consumers, matrices, state, false,
                        p.entityId, rx, rz, horizDist,
                        cam.x, cam.y, cam.z,
                        anchorX, flatFloorY, anchorZ
                );
                float xzScale = p.smallArmorStand ? 0.5f : 1.0f;
                float yScale = p.smallArmorStand ? 0.5f * safeScaleY : safeScaleY;

                boolean renderedModel = false;
                boolean pushed = false;
                try {
                    EntityRenderer<? super Entity> renderer = dispatcher.getRenderer(proxy);
                    Vec3d offset = renderer.getPositionOffset(proxy, tickDelta);
                    matrices.push();
                    pushed = true;
                    matrices.translate(wx + offset.x - cam.x, wy + offset.y - cam.y, wz + offset.z - cam.z);
                    matrices.scale(xzScale, yScale, xzScale);
                    renderer.render(
                            proxy, primaryYaw, tickDelta, matrices,
                            wrapped, LightmapTextureManager.MAX_LIGHT_COORDINATE
                    );
                    matrices.pop();
                    pushed = false;
                    finishEntityScope(matrices, wrapped);
                    renderedModel = true;
                } catch (Throwable ignored) {
                    if (pushed) {
                        matrices.pop();
                    }
                }
                if (renderedModel) {
                    continue;
                }
            }

            renderFallbackProxyBox(
                    matrices, consumers, cam,
                    wx, wy, wz, p.width, entityHeight,
                    entityAlpha, glow
            );
        }

        if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw();
        }
    }

    private static void renderFallbackProxyBox(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            double wx,
            double wy,
            double wz,
            float width,
            float height,
            float alpha,
            float glow
    ) {
        double hw = Math.max(0.15, width * 0.5);
        double minX = wx - hw;
        double maxX = wx + hw;
        double minY = wy;
        double maxY = wy + Math.max(0.25, height);
        double minZ = wz - hw;
        double maxZ = wz + hw;

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();
        int a = MathHelper.clamp(Math.round(alpha * 225.0f), 0, 255);
        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(ClientVirtualSpaceTransition.SCULK_GRID_TEXTURE, false);
        VertexConsumer consumer = consumers.getBuffer(gridLayer);
        float uvW = (float) Math.max(0.3, width * TRIPLANAR_UV_SCALE);
        float uvH = (float) Math.max(0.3, height * TRIPLANAR_UV_SCALE);

        emitBoxFace(consumer, posMat, normMat, cam, minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, uvW, uvW, 0, 1, 0, a);
        emitBoxFace(consumer, posMat, normMat, cam, minX, minY, maxZ, minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, uvW, uvW, 0, -1, 0, a);
        emitBoxFace(consumer, posMat, normMat, cam, maxX, maxY, minZ, maxX, minY, minZ, minX, minY, minZ, minX, maxY, minZ, uvW, uvH, 0, 0, -1, a);
        emitBoxFace(consumer, posMat, normMat, cam, minX, maxY, maxZ, minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, uvW, uvH, 0, 0, 1, a);
        emitBoxFace(consumer, posMat, normMat, cam, minX, maxY, minZ, minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, uvW, uvH, -1, 0, 0, a);
        emitBoxFace(consumer, posMat, normMat, cam, maxX, maxY, maxZ, maxX, minY, maxZ, maxX, minY, minZ, maxX, maxY, minZ, uvW, uvH, 1, 0, 0, a);

        if (glow > 0.04f) {
            int pa = MathHelper.clamp(Math.round(glow * alpha * 220.0f), 0, 255);
            RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(ClientVirtualSpaceTransition.SCULK_GRID_BORDER_TEXTURE, false);
            VertexConsumer border = consumers.getBuffer(borderLayer);
            emitBoxFace(border, posMat, normMat, cam, minX - 0.004, maxY + 0.004, minZ - 0.004, minX - 0.004, maxY + 0.004, maxZ + 0.004, maxX + 0.004, maxY + 0.004, maxZ + 0.004, maxX + 0.004, maxY + 0.004, minZ - 0.004, uvW, uvW, 0, 1, 0, pa);
        }
    }

    private static void emitBoxFace(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double x3, double y3, double z3,
            double x4, double y4, double z4,
            float uMax, float vMax,
            float nx, float ny, float nz,
            int alpha
    ) {
        consumer.vertex(posMat, (float) (x1 - cam.x), (float) (y1 - cam.y), (float) (z1 - cam.z))
                .color(225, 255, 255, alpha).texture(0.0f, 0.0f).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x2 - cam.x), (float) (y2 - cam.y), (float) (z2 - cam.z))
                .color(225, 255, 255, alpha).texture(0.0f, vMax).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x3 - cam.x), (float) (y3 - cam.y), (float) (z3 - cam.z))
                .color(225, 255, 255, alpha).texture(uMax, vMax).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x4 - cam.x), (float) (y4 - cam.y), (float) (z4 - cam.z))
                .color(225, 255, 255, alpha).texture(uMax, 0.0f).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
    }

    private static Entity createClientProxyEntity(ClientWorld world, ExitEntityAppearance app) {
        try {
            Entity entity;
            if (app.appearanceKind() == VirtualSpaceExitSyncRules.APPEARANCE_PLAYER) {
                NeuralBodyEntity playerProxy = new NeuralBodyEntity(ModEntities.NEURAL_BODY, world);
                playerProxy.setOwnerUuid(app.uuid());
                entity = playerProxy;
            } else {
                Optional<EntityType<?>> optType = Registries.ENTITY_TYPE.getOrEmpty(app.entityTypeId());
                if (optType.isEmpty()) {
                    return null;
                }
                entity = optType.get().create(world);
                if (entity == null) {
                    return null;
                }
            }

            if (entity instanceof MobEntity mob) {
                mob.setBaby(app.isBaby());
            }
            switch (app.appearanceKind()) {
                case VirtualSpaceExitSyncRules.APPEARANCE_SHEEP -> {
                    if (entity instanceof SheepEntity sheep) {
                        sheep.setColor(DyeColor.byId(VirtualSpaceExitSyncRules.unpackSheepWoolId(app.variantMeta())));
                        sheep.setSheared(VirtualSpaceExitSyncRules.unpackSheepSheared(app.variantMeta()));
                    }
                }
                case VirtualSpaceExitSyncRules.APPEARANCE_SLIME -> {
                    if (entity instanceof SlimeEntity slime) {
                        slime.setSize(Math.max(1, app.variantMeta()), false);
                    }
                }
                case VirtualSpaceExitSyncRules.APPEARANCE_PHANTOM -> {
                    if (entity instanceof PhantomEntity phantom) {
                        phantom.setPhantomSize(Math.max(0, app.variantMeta()));
                    }
                }
                case VirtualSpaceExitSyncRules.APPEARANCE_WOLF -> {
                    if (entity instanceof WolfEntity wolf && app.variantMeta() >= 0) {
                        wolf.setTamed(true);
                        wolf.setCollarColor(DyeColor.byId(app.variantMeta()));
                    }
                }
                case VirtualSpaceExitSyncRules.APPEARANCE_VILLAGER -> {
                    if (entity instanceof VillagerDataContainer vdc) {
                        VillagerType vt = Registries.VILLAGER_TYPE.get(
                                VirtualSpaceExitSyncRules.unpackVillagerTypeId(app.variantMeta())
                        );
                        VillagerProfession vp = Registries.VILLAGER_PROFESSION.get(
                                VirtualSpaceExitSyncRules.unpackVillagerProfId(app.variantMeta())
                        );
                        if (vt != null && vp != null) {
                            vdc.setVillagerData(new VillagerData(
                                    vt, vp, VirtualSpaceExitSyncRules.unpackVillagerLevel(app.variantMeta())
                            ));
                        }
                    }
                }
                case VirtualSpaceExitSyncRules.APPEARANCE_ITEM -> {
                    if (entity instanceof ItemEntity itemEntity && app.droppedItem() != null) {
                        itemEntity.setStack(app.droppedItem().copy());
                    }
                }
                default -> {
                }
            }

            if (entity instanceof LivingEntity living && app.equipment() != null) {
                for (int i = 0; i < ModNetworking.EXIT_EQUIPMENT_SLOTS.length && i < app.equipment().length; i++) {
                    EquipmentSlot slot = ModNetworking.EXIT_EQUIPMENT_SLOTS[i];
                    if (app.equipment()[i] != null && !app.equipment()[i].isEmpty()) {
                        living.equipStack(slot, app.equipment()[i].copy());
                    }
                }
            }
            return entity;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isLiveEntityMatchedToSyncedTrackers(Entity liveEntity, double anchorX, double anchorZ) {
        double r = VirtualSpaceTransitionMath.EXIT_ENTITY_MATCH_RADIUS;
        double rSq = r * r;
        int id = liveEntity.getId();
        double lx = liveEntity.getX();
        double lz = liveEntity.getZ();
        for (TrackedSpot spot : EXIT_TRACKED_SPOTS) {
            if (spot.entityId == id) {
                return true;
            }
            double wx = anchorX + spot.relX;
            double wz = anchorZ + spot.relZ;
            double dx = lx - wx;
            double dz = lz - wz;
            if (dx * dx + dz * dz <= rSq) {
                return true;
            }
        }
        return false;
    }

    private static void renderSnapshotClustersPass(
            List<EntitySnapshotCluster> clusters,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            double anchorX,
            double anchorZ,
            double flatFloorY,
            float heightScale,
            float snapAlpha,
            long elapsedMs,
            long durationMs,
            boolean reverseExit
    ) {
        if (clusters.isEmpty() || snapAlpha <= 0.01f) {
            return;
        }
        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();

        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(ClientVirtualSpaceTransition.SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        int coatAlpha = MathHelper.clamp(Math.round(snapAlpha * 225.0f), 0, 255);
        for (EntitySnapshotCluster cluster : clusters) {
            for (CapturedEntityFace f : cluster.faces) {
                emitFlattenedFace(
                        gridConsumer, posMat, normMat, cam,
                        anchorX, anchorZ, flatFloorY, f, heightScale,
                        225, 255, 255, coatAlpha, 0.002f
                );
            }
        }
        if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }

        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(ClientVirtualSpaceTransition.SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);
        boolean drewPulse = false;
        int pr = reverseExit ? 110 : 135;
        for (EntitySnapshotCluster cluster : clusters) {
            for (CapturedEntityFace f : cluster.faces) {
                float glow = reverseExit
                        ? VirtualSpaceTransitionMath.computeReverseWaveGlow(f.horizDist, elapsedMs, durationMs)
                        : VirtualSpaceTransitionMath.computeFlattenWaveGlow(f.horizDist, elapsedMs);
                if (glow <= 0.04f) {
                    continue;
                }
                int pulseAlpha = MathHelper.clamp(Math.round(glow * snapAlpha * 220.0f), 0, 255);
                emitFlattenedFace(
                        borderConsumer, posMat, normMat, cam,
                        anchorX, anchorZ, flatFloorY, f, heightScale,
                        pr, 248, 255, pulseAlpha, 0.006f
                );
                drewPulse = true;
            }
        }
        if (drewPulse && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }
    }

    private static boolean isLiveEntityMatchedToExitSnapshot(Entity liveEntity, double anchorX, double anchorZ) {
        double r = VirtualSpaceTransitionMath.EXIT_ENTITY_MATCH_RADIUS;
        double rSq = r * r;
        double lx = liveEntity.getX();
        double lz = liveEntity.getZ();
        for (EntitySnapshotCluster cluster : EXIT_ENTITY_CLUSTERS) {
            double wx = anchorX + cluster.relX;
            double wz = anchorZ + cluster.relZ;
            double dx = lx - wx;
            double dz = lz - wz;
            if (dx * dx + dz * dz <= rSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean isClusterMatchedByLiveEntity(
            EntitySnapshotCluster cluster,
            ClientWorld world,
            Entity excludePlayer,
            double anchorX,
            double anchorY,
            double anchorZ
    ) {
        double r = VirtualSpaceTransitionMath.EXIT_ENTITY_MATCH_RADIUS;
        double rSq = r * r;
        double wx = anchorX + cluster.relX;
        double wz = anchorZ + cluster.relZ;

        Entity byId = world.getEntityById(cluster.entityId);
        if (byId != null && byId != excludePlayer && byId.isAlive() && !byId.isRemoved()) {
            double dx = byId.getX() - wx;
            double dz = byId.getZ() - wz;
            if (dx * dx + dz * dz <= rSq) {
                return true;
            }
        }

        Box probe = new Box(wx - r, anchorY - 12.0, wz - r, wx + r, anchorY + 12.0, wz + r);
        for (Entity other : world.getOtherEntities(excludePlayer, probe)) {
            double dx = other.getX() - wx;
            double dz = other.getZ() - wz;
            if (dx * dx + dz * dz <= rSq) {
                return true;
            }
        }
        return false;
    }

    private static void emitWorldRelQuad(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            ScratchQuad q,
            float normalNudge,
            int r, int g, int b, int a
    ) {
        float ox = q.nx * normalNudge;
        float oy = q.ny * normalNudge;
        float oz = q.nz * normalNudge;
        consumer.vertex(posMat, q.x1 + ox, q.y1 + oy, q.z1 + oz)
                .color(r, g, b, a).texture(q.u1, q.v1).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, q.nx, q.ny, q.nz).next();
        consumer.vertex(posMat, q.x2 + ox, q.y2 + oy, q.z2 + oz)
                .color(r, g, b, a).texture(q.u2, q.v2).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, q.nx, q.ny, q.nz).next();
        consumer.vertex(posMat, q.x3 + ox, q.y3 + oy, q.z3 + oz)
                .color(r, g, b, a).texture(q.u3, q.v3).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, q.nx, q.ny, q.nz).next();
        consumer.vertex(posMat, q.x4 + ox, q.y4 + oy, q.z4 + oz)
                .color(r, g, b, a).texture(q.u4, q.v4).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, q.nx, q.ny, q.nz).next();
    }

    private static void emitFlattenedFace(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            double anchorX,
            double anchorZ,
            double flatFloorY,
            CapturedEntityFace f,
            float heightScale,
            int r, int g, int b, int a,
            float yOffset
    ) {
        double y1 = flatFloorY + yOffset + Math.max(0.0, f.y1 * heightScale);
        double y2 = flatFloorY + yOffset + Math.max(0.0, f.y2 * heightScale);
        double y3 = flatFloorY + yOffset + Math.max(0.0, f.y3 * heightScale);
        double y4 = flatFloorY + yOffset + Math.max(0.0, f.y4 * heightScale);
        consumer.vertex(posMat, (float) (anchorX + f.x1 - cam.x), (float) (y1 - cam.y), (float) (anchorZ + f.z1 - cam.z))
                .color(r, g, b, a).texture(f.u1, f.v1).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, f.nx, f.ny, f.nz).next();
        consumer.vertex(posMat, (float) (anchorX + f.x2 - cam.x), (float) (y2 - cam.y), (float) (anchorZ + f.z2 - cam.z))
                .color(r, g, b, a).texture(f.u2, f.v2).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, f.nx, f.ny, f.nz).next();
        consumer.vertex(posMat, (float) (anchorX + f.x3 - cam.x), (float) (y3 - cam.y), (float) (anchorZ + f.z3 - cam.z))
                .color(r, g, b, a).texture(f.u3, f.v3).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, f.nx, f.ny, f.nz).next();
        consumer.vertex(posMat, (float) (anchorX + f.x4 - cam.x), (float) (y4 - cam.y), (float) (anchorZ + f.z4 - cam.z))
                .color(r, g, b, a).texture(f.u4, f.v4).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, f.nx, f.ny, f.nz).next();
    }

    private static Optional<Identifier> extractTextureId(RenderLayer layer) {
        if (layer == null) {
            return Optional.empty();
        }
        Optional<Identifier> cached = LAYER_TEXTURE_CACHE.get(layer);
        if (cached != null) {
            return cached;
        }
        Optional<Identifier> resolved = Optional.empty();
        if (layer instanceof RenderLayer.MultiPhase multiPhase) {
            RenderLayer.MultiPhaseParameters params = multiPhase.getPhases();
            if (params != null && params.texture != null) {
                resolved = params.texture.getId();
            }
        }
        if (LAYER_TEXTURE_CACHE.size() > 512) {
            LAYER_TEXTURE_CACHE.clear();
        }
        LAYER_TEXTURE_CACHE.put(layer, resolved);
        return resolved;
    }

    private static double distanceToBox(Box box, double x, double y, double z) {
        double dx = Math.max(0.0, Math.max(box.minX - x, x - box.maxX));
        double dy = Math.max(0.0, Math.max(box.minY - y, y - box.maxY));
        double dz = Math.max(0.0, Math.max(box.minZ - z, z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static final class HologramVertexConsumerProvider implements VertexConsumerProvider {
        private final VertexConsumerProvider delegate;
        private final EntityTransitionState state;
        private final boolean captureSnapshot;
        private final int entityId;
        private final float relEntityX;
        private final float relEntityZ;
        private final float horizDist;
        private final Matrix4f invViewMat;
        private final Matrix3f invNormMat;
        private final double camX;
        private final double camY;
        private final double camZ;
        private final double anchorX;
        private final double anchorY;
        private final double anchorZ;
        private final List<ScratchQuad> quads = new ArrayList<>(128);

        private HologramVertexConsumerProvider(
                VertexConsumerProvider delegate,
                EntityTransitionState state,
                boolean captureSnapshot,
                int entityId,
                float relEntityX,
                float relEntityZ,
                float horizDist,
                Matrix4f invViewMat,
                Matrix3f invNormMat,
                double camX, double camY, double camZ,
                double anchorX, double anchorY, double anchorZ
        ) {
            this.delegate = delegate;
            this.state = state;
            this.captureSnapshot = captureSnapshot;
            this.entityId = entityId;
            this.relEntityX = relEntityX;
            this.relEntityZ = relEntityZ;
            this.horizDist = horizDist;
            this.invViewMat = invViewMat;
            this.invNormMat = invNormMat;
            this.camX = camX;
            this.camY = camY;
            this.camZ = camZ;
            this.anchorX = anchorX;
            this.anchorY = anchorY;
            this.anchorZ = anchorZ;
        }

        @Override
        public VertexConsumer getBuffer(RenderLayer layer) {
            boolean isQuad = layer.getDrawMode() == VertexFormat.DrawMode.QUADS;
            VertexFormat fmt = layer.getVertexFormat();
            String name = layer.toString();
            boolean isGlint = name.contains("glint");
            boolean isShadow = name.contains("shadow");

            if (!isGlint && !isShadow && isQuad
                    && (fmt == VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL
                    || fmt == VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL)) {
                Optional<Identifier> texId = extractTextureId(layer);
                if (texId.isPresent()) {
                    RenderLayer rewritten = RenderLayer.getEntityTranslucent(texId.get(), false);
                    VertexConsumer target = delegate.getBuffer(rewritten);
                    boolean collectQuads = quads.size() < MAX_FACES_PER_ENTITY;
                    return new CanonicalHologramVertexConsumer(this, target, collectQuads);
                }
            }
            VertexConsumer rawTarget = delegate.getBuffer(layer);
            float alphaFactor = isGlint
                    ? (1.0f - state.holoMix) * state.visibility
                    : MathHelper.lerp(state.holoMix, 1.0f, 0.32f) * state.visibility;
            return new TintPassthroughVertexConsumer(rawTarget, state.holoMix, alphaFactor);
        }
    }

    private static final class CanonicalHologramVertexConsumer implements VertexConsumer {
        private final HologramVertexConsumerProvider scope;
        private final VertexConsumer delegate;
        private final boolean collectQuads;

        private float x;
        private float y;
        private float z;
        private int r = 255;
        private int g = 255;
        private int b = 255;
        private int a = 255;
        private float u;
        private float v;
        private int overlay = OverlayTexture.DEFAULT_UV;
        private int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        private float nx;
        private float ny = 1.0f;
        private float nz;

        private boolean fixedColor;
        private int fixedR = 255;
        private int fixedG = 255;
        private int fixedB = 255;
        private int fixedA = 255;

        private int quadIdx = 0;
        private final float[] qx = new float[4];
        private final float[] qy = new float[4];
        private final float[] qz = new float[4];
        private final float[] qnx = new float[4];
        private final float[] qny = new float[4];
        private final float[] qnz = new float[4];

        private final Vector4f tmpPos = new Vector4f();
        private final Vector3f tmpNorm = new Vector3f();

        private CanonicalHologramVertexConsumer(
                HologramVertexConsumerProvider scope,
                VertexConsumer delegate,
                boolean collectQuads
        ) {
            this.scope = scope;
            this.delegate = delegate;
            this.collectQuads = collectQuads;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.x = (float) x;
            this.y = (float) y;
            this.z = (float) z;
            this.r = fixedColor ? fixedR : 255;
            this.g = fixedColor ? fixedG : 255;
            this.b = fixedColor ? fixedB : 255;
            this.a = fixedColor ? fixedA : 255;
            this.overlay = OverlayTexture.DEFAULT_UV;
            this.light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
            this.nx = 0.0f;
            this.ny = 1.0f;
            this.nz = 0.0f;
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            if (!fixedColor) {
                this.r = red;
                this.g = green;
                this.b = blue;
                this.a = alpha;
            }
            return this;
        }

        @Override
        public VertexConsumer texture(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer overlay(int u, int v) {
            this.overlay = (u & 0xFFFF) | ((v & 0xFFFF) << 16);
            return this;
        }

        @Override
        public VertexConsumer light(int u, int v) {
            this.light = (u & 0xFFFF) | ((v & 0xFFFF) << 16);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            this.nx = x;
            this.ny = y;
            this.nz = z;
            return this;
        }

        @Override
        public void next() {
            emitStyledVertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
        }

        @Override
        public void vertex(
                float x, float y, float z,
                float red, float green, float blue, float alpha,
                float u, float v,
                int overlay, int light,
                float normalX, float normalY, float normalZ
        ) {
            int cr = fixedColor ? fixedR : MathHelper.clamp(Math.round(red * 255.0f), 0, 255);
            int cg = fixedColor ? fixedG : MathHelper.clamp(Math.round(green * 255.0f), 0, 255);
            int cb = fixedColor ? fixedB : MathHelper.clamp(Math.round(blue * 255.0f), 0, 255);
            int ca = fixedColor ? fixedA : MathHelper.clamp(Math.round(alpha * 255.0f), 0, 255);
            emitStyledVertex(x, y, z, cr, cg, cb, ca, u, v, overlay, light, normalX, normalY, normalZ);
        }

        private void emitStyledVertex(
                float vx, float vy, float vz,
                int cr, int cg, int cb, int ca,
                float tu, float tv,
                int ov, int lt,
                float nnx, float nny, float nnz
        ) {
            EntityTransitionState st = scope.state;
            float mix = st.holoMix;

            float tr = VirtualSpaceTransitionMath.lerp(mix * 0.85f, cr / 255.0f, Math.min(1.0f, (cr / 255.0f) * 0.35f + 0.34f));
            float tg = VirtualSpaceTransitionMath.lerp(mix * 0.85f, cg / 255.0f, Math.min(1.0f, (cg / 255.0f) * 0.35f + 0.88f));
            float tb = VirtualSpaceTransitionMath.lerp(mix * 0.85f, cb / 255.0f, Math.min(1.0f, (cb / 255.0f) * 0.35f + 0.96f));
            float alphaScale = MathHelper.lerp(mix, 1.0f, 0.32f) * st.visibility;
            float ta = VirtualSpaceTransitionMath.clamp01((ca / 255.0f) * alphaScale);

            int blendedLight = blendLight(lt, mix * 0.88f);
            delegate.vertex(vx, vy, vz, tr, tg, tb, ta, tu, tv, ov, blendedLight, nnx, nny, nnz);

            if (collectQuads && scope.quads.size() < MAX_FACES_PER_ENTITY) {
                tmpPos.set(vx, vy, vz, 1.0f);
                scope.invViewMat.transform(tmpPos);
                tmpNorm.set(nnx, nny, nnz);
                scope.invNormMat.transform(tmpNorm);

                qx[quadIdx] = tmpPos.x();
                qy[quadIdx] = tmpPos.y();
                qz[quadIdx] = tmpPos.z();
                qnx[quadIdx] = tmpNorm.x();
                qny[quadIdx] = tmpNorm.y();
                qnz[quadIdx] = tmpNorm.z();
                quadIdx++;

                if (quadIdx == 4) {
                    pushQuad();
                    quadIdx = 0;
                }
            }
        }

        private void pushQuad() {
            float ax = qx[1] - qx[0];
            float ay = qy[1] - qy[0];
            float az = qz[1] - qz[0];
            float bx = qx[2] - qx[0];
            float by = qy[2] - qy[0];
            float bz = qz[2] - qz[0];
            float cx = ay * bz - az * by;
            float cy = az * bx - ax * bz;
            float cz = ax * by - ay * bx;
            float areaSq = cx * cx + cy * cy + cz * cz;
            if (areaSq < 1e-8f) {
                return;
            }

            float nx = (qnx[0] + qnx[1] + qnx[2] + qnx[3]) * 0.25f;
            float ny = (qny[0] + qny[1] + qny[2] + qny[3]) * 0.25f;
            float nz = (qnz[0] + qnz[1] + qnz[2] + qnz[3]) * 0.25f;
            float nLen = MathHelper.sqrt(nx * nx + ny * ny + nz * nz);
            if (nLen < 1e-4f) {
                float cLen = MathHelper.sqrt(areaSq);
                nx = cx / cLen;
                ny = cy / cLen;
                nz = cz / cLen;
            } else {
                nx /= nLen;
                ny /= nLen;
                nz /= nLen;
            }

            float anx = Math.abs(nx);
            float any = Math.abs(ny);
            float anz = Math.abs(nz);
            float[] uv0 = triplanarUv(qx[0], qy[0], qz[0], anx, any, anz);
            float[] uv1 = triplanarUv(qx[1], qy[1], qz[1], anx, any, anz);
            float[] uv2 = triplanarUv(qx[2], qy[2], qz[2], anx, any, anz);
            float[] uv3 = triplanarUv(qx[3], qy[3], qz[3], anx, any, anz);

            scope.quads.add(new ScratchQuad(
                    qx[0], qy[0], qz[0],
                    qx[1], qy[1], qz[1],
                    qx[2], qy[2], qz[2],
                    qx[3], qy[3], qz[3],
                    uv0[0], uv0[1], uv1[0], uv1[1], uv2[0], uv2[1], uv3[0], uv3[1],
                    nx, ny, nz
            ));
        }

        private float[] triplanarUv(float wxRelCam, float wyRelCam, float wzRelCam, float anx, float any, float anz) {
            float wx = (float) (wxRelCam + scope.camX);
            float wy = (float) (wyRelCam + scope.camY);
            float wz = (float) (wzRelCam + scope.camZ);
            if (any >= anx && any >= anz) {
                return new float[]{wx * TRIPLANAR_UV_SCALE, wz * TRIPLANAR_UV_SCALE};
            }
            if (anx >= anz) {
                return new float[]{wz * TRIPLANAR_UV_SCALE, -wy * TRIPLANAR_UV_SCALE};
            }
            return new float[]{wx * TRIPLANAR_UV_SCALE, -wy * TRIPLANAR_UV_SCALE};
        }

        @Override
        public void fixedColor(int red, int green, int blue, int alpha) {
            this.fixedColor = true;
            this.fixedR = red;
            this.fixedG = green;
            this.fixedB = blue;
            this.fixedA = alpha;
        }

        @Override
        public void unfixColor() {
            this.fixedColor = false;
        }
    }

    private static final class TintPassthroughVertexConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float holoMix;
        private final float alphaScale;

        private TintPassthroughVertexConsumer(VertexConsumer delegate, float holoMix, float alphaScale) {
            this.delegate = delegate;
            this.holoMix = holoMix;
            this.alphaScale = alphaScale;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            int cr = Math.round(VirtualSpaceTransitionMath.lerp(holoMix * 0.75f, red, Math.min(255, Math.round(red * 0.4f + 85))));
            int cg = Math.round(VirtualSpaceTransitionMath.lerp(holoMix * 0.75f, green, Math.min(255, Math.round(green * 0.4f + 225))));
            int cb = Math.round(VirtualSpaceTransitionMath.lerp(holoMix * 0.75f, blue, Math.min(255, Math.round(blue * 0.4f + 245))));
            int ca = MathHelper.clamp(Math.round(alpha * alphaScale), 0, 255);
            delegate.color(cr, cg, cb, ca);
            return this;
        }

        @Override
        public VertexConsumer texture(float u, float v) {
            delegate.texture(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlay(int u, int v) {
            delegate.overlay(u, v);
            return this;
        }

        @Override
        public VertexConsumer light(int u, int v) {
            delegate.light(blendLight((u & 0xFFFF) | ((v & 0xFFFF) << 16), holoMix * 0.75f));
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void next() {
            delegate.next();
        }

        @Override
        public void fixedColor(int red, int green, int blue, int alpha) {
            delegate.fixedColor(red, green, blue, MathHelper.clamp(Math.round(alpha * alphaScale), 0, 255));
        }

        @Override
        public void unfixColor() {
            delegate.unfixColor();
        }
    }

    private static int blendLight(int packedLight, float boost) {
        if (boost <= 0.01f) {
            return packedLight;
        }
        int block = LightmapTextureManager.getBlockLightCoordinates(packedLight);
        int sky = LightmapTextureManager.getSkyLightCoordinates(packedLight);
        int targetBlock = MathHelper.clamp(Math.round(VirtualSpaceTransitionMath.lerp(boost, block, 15.0f)), 0, 15);
        int targetSky = MathHelper.clamp(Math.round(VirtualSpaceTransitionMath.lerp(boost, sky, 15.0f)), 0, 15);
        return LightmapTextureManager.pack(targetBlock, targetSky);
    }
}
