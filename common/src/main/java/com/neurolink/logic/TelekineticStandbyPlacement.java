package com.neurolink.logic;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Pure standby placement, anti-jitter slot hysteresis, obstacle clearance probing,
 * and sliding movement math for floating TelekineticToolEntity instances.
 */
public final class TelekineticStandbyPlacement {
    public static final double TOOL_HALF_WIDTH = 0.275;
    public static final double TOOL_HEIGHT = 0.55;
    public static final double RENDER_CENTER_Y_OFFSET = 0.35;
    public static final double CLEARANCE_MARGIN_XZ = 0.14;
    public static final double CLEARANCE_MARGIN_BOTTOM = 0.05;
    public static final double CLEARANCE_MARGIN_TOP = 0.10;
    public static final double CHECK_HALF_WIDTH = TOOL_HALF_WIDTH + CLEARANCE_MARGIN_XZ;

    public static final int PRIMARY_RECOVERY_TICKS = 8;
    public static final int SIDE_RECOVERY_TICKS = 4;
    public static final int PERIPHERAL_SLOT_LIMIT = 10;

    public static final double STANDBY_LERP_FACTOR = 0.42;
    public static final double STUCK_REPOSITION_DISTANCE_SQ = 3.5 * 3.5;

    private static final double MIN_STEP_PROGRESS_EPS = 1.0E-5;

    public record CandidateOffset(double forward, double right, double up, boolean horizontalForward) {
    }

    public static final List<CandidateOffset> CANDIDATES = List.of(
            new CandidateOffset(1.18, 0.98, 0.56, false),   // 0: outer top-right viewport corner
            new CandidateOffset(1.05, 0.88, 0.06, false),   // 1: low-ceiling right outer edge
            new CandidateOffset(1.18, -0.98, 0.56, false),  // 2: mirror outer top-left corner
            new CandidateOffset(1.05, -0.88, 0.06, false),  // 3: low-ceiling left outer edge
            new CandidateOffset(0.92, 0.72, 0.32, false),   // 4: tighter top-right
            new CandidateOffset(0.92, -0.72, 0.32, false),  // 5: tighter top-left
            new CandidateOffset(0.88, 0.68, 0.04, false),   // 6: tighter low-ceiling right
            new CandidateOffset(0.88, -0.68, 0.04, false),  // 7: tighter low-ceiling left
            new CandidateOffset(0.78, 0.68, -0.25, true),   // 8: horizontal right-front fallback
            new CandidateOffset(0.78, -0.68, -0.25, true),  // 9: horizontal left-front fallback
            new CandidateOffset(-0.78, 0.00, -0.38, true),  // 10: 1x2 corridor behind-back
            new CandidateOffset(-0.55, 0.00, 0.30, true),   // 11: rear-overhead
            new CandidateOffset(0.00, 0.00, 0.42, true),    // 12: directly overhead airspace
            new CandidateOffset(0.65, 0.00, -0.55, true),   // 13: chest-front last resort
            new CandidateOffset(0.45, 0.00, -0.55, true),   // 14: tight chest-front fallback
            new CandidateOffset(0.00, 0.00, -0.45, true)    // 15: player torso column fallback
    );

    public record StandbyDecision(Vec3 position, int slotIndex, int recoveryTicks) {
    }

    @FunctionalInterface
    public interface ClearanceProbe {
        boolean isPositionClear(Vec3 ownerEye, Vec3 candidatePos);
    }

    public interface StepProbe {
        boolean isSpotSafe(Vec3 candidatePos);

        boolean isSegmentClear(Vec3 fromCenter, Vec3 toCenter);
    }

    private TelekineticStandbyPlacement() {
    }

    public static Vec3 computeHorizontalForward(float yawDegrees) {
        double yawRad = Math.toRadians(yawDegrees);
        return new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
    }

    public static Vec3 computeHorizontalRight(float yawDegrees) {
        Vec3 forward = computeHorizontalForward(yawDegrees);
        return new Vec3(-forward.z, 0.0, forward.x);
    }

    public static Vec3 getVisualCenter(Vec3 entityPos) {
        return new Vec3(entityPos.x, entityPos.y + TOOL_HEIGHT * 0.5, entityPos.z);
    }

    public static AABB createCheckBox(Vec3 entityPos) {
        return new AABB(
                entityPos.x - CHECK_HALF_WIDTH,
                entityPos.y - CLEARANCE_MARGIN_BOTTOM,
                entityPos.z - CHECK_HALF_WIDTH,
                entityPos.x + CHECK_HALF_WIDTH,
                entityPos.y + TOOL_HEIGHT + CLEARANCE_MARGIN_TOP,
                entityPos.z + CHECK_HALF_WIDTH
        );
    }

    public static Vec3 evaluateCandidate(Vec3 ownerEye, Vec3 lookDir, float yawDegrees, CandidateOffset offset) {
        Vec3 normalizedLook = lookDir.lengthSqr() > 1.0E-4 ? lookDir.normalize() : computeHorizontalForward(yawDegrees);
        Vec3 horizForward = computeHorizontalForward(yawDegrees);
        Vec3 right = computeHorizontalRight(yawDegrees);
        if (offset.horizontalForward()) {
            return ownerEye
                    .add(horizForward.scale(offset.forward()))
                    .add(right.scale(offset.right()))
                    .add(0.0, offset.up(), 0.0);
        }
        Vec3 rawUp = right.cross(normalizedLook);
        Vec3 cameraUp = rawUp.lengthSqr() > 1.0E-4 ? rawUp.normalize() : new Vec3(0.0, 1.0, 0.0);
        Vec3 visualCenter = ownerEye
                .add(normalizedLook.scale(offset.forward()))
                .add(right.scale(offset.right()))
                .add(cameraUp.scale(offset.up()));
        return visualCenter.add(0.0, -RENDER_CENTER_Y_OFFSET, 0.0);
    }

    /**
     * Resolves an unobstructed standby hover coordinate using multi-candidate fallback and
     * anti-jitter slot retention.
     */
    public static StandbyDecision resolveStandbyPosition(
            Vec3 ownerEye,
            Vec3 lookDir,
            float yawDegrees,
            int currentSlotIndex,
            int currentRecoveryTicks,
            ClearanceProbe probe
    ) {
        int clampedSlot = Math.max(0, Math.min(CANDIDATES.size() - 1, currentSlotIndex));

        Vec3 primaryPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(0));
        if (probe.isPositionClear(ownerEye, primaryPos)) {
            if (clampedSlot == 0) {
                return new StandbyDecision(primaryPos, 0, 0);
            }
            int nextTicks = currentRecoveryTicks + 1;
            Vec3 heldPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
            if (nextTicks < PRIMARY_RECOVERY_TICKS && probe.isPositionClear(ownerEye, heldPos)) {
                return new StandbyDecision(heldPos, clampedSlot, nextTicks);
            }
            return new StandbyDecision(primaryPos, 0, 0);
        }

        if (clampedSlot > 0 && clampedSlot < PERIPHERAL_SLOT_LIMIT) {
            Vec3 heldPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
            if (probe.isPositionClear(ownerEye, heldPos)) {
                return new StandbyDecision(heldPos, clampedSlot, 0);
            }
        }

        if (clampedSlot >= PERIPHERAL_SLOT_LIMIT) {
            int betterSideSlot = findFirstClearSlot(ownerEye, lookDir, yawDegrees, probe, 1, PERIPHERAL_SLOT_LIMIT);
            if (betterSideSlot >= 0) {
                int nextTicks = currentRecoveryTicks + 1;
                if (nextTicks >= SIDE_RECOVERY_TICKS) {
                    return new StandbyDecision(
                            evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(betterSideSlot)),
                            betterSideSlot,
                            0
                    );
                }
                Vec3 heldPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
                if (probe.isPositionClear(ownerEye, heldPos)) {
                    return new StandbyDecision(heldPos, clampedSlot, nextTicks);
                }
                return new StandbyDecision(
                        evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(betterSideSlot)),
                        betterSideSlot,
                        0
                );
            }

            Vec3 heldEmergency = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
            if (probe.isPositionClear(ownerEye, heldEmergency)) {
                return new StandbyDecision(heldEmergency, clampedSlot, 0);
            }
        }

        int chosen = findFirstClearSlot(ownerEye, lookDir, yawDegrees, probe, 1, CANDIDATES.size());
        if (chosen >= 0) {
            return new StandbyDecision(
                    evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(chosen)),
                    chosen,
                    0
            );
        }

        int fallbackIdx = CANDIDATES.size() - 1;
        return new StandbyDecision(
                evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(fallbackIdx)),
                fallbackIdx,
                0
        );
    }

    private static int findFirstClearSlot(
            Vec3 ownerEye,
            Vec3 lookDir,
            float yawDegrees,
            ClearanceProbe probe,
            int startInclusive,
            int endExclusive
    ) {
        for (int i = startInclusive; i < endExclusive; i++) {
            Vec3 pos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(i));
            if (probe.isPositionClear(ownerEye, pos)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Computes a collision-free standby step toward {@code desiredPos}, sliding along open axes
     * around obstacles instead of slicing straight through blocks.
     */
    public static Vec3 computeStandbyStep(Vec3 currentPos, Vec3 desiredPos, StepProbe probe) {
        Vec3 diff = desiredPos.subtract(currentPos);
        double distSq = diff.lengthSqr();
        if (distSq < 1.0E-6) {
            return desiredPos;
        }

        Vec3 delta = diff.scale(STANDBY_LERP_FACTOR);
        Vec3 currentCenter = getVisualCenter(currentPos);
        Vec3 direct = currentPos.add(delta);
        if (probe.isSpotSafe(direct) && probe.isSegmentClear(currentCenter, getVisualCenter(direct))) {
            return direct;
        }

        Vec3[] slideAxes = new Vec3[]{
                currentPos.add(delta.x, 0.0, delta.z),
                currentPos.add(delta.x, delta.y, 0.0),
                currentPos.add(0.0, delta.y, delta.z),
                currentPos.add(delta.x, 0.0, 0.0),
                currentPos.add(0.0, delta.y, 0.0),
                currentPos.add(0.0, 0.0, delta.z)
        };

        Vec3 bestSlide = null;
        double bestDistSq = distSq - MIN_STEP_PROGRESS_EPS;
        for (Vec3 candidate : slideAxes) {
            if (!probe.isSpotSafe(candidate) || !probe.isSegmentClear(currentCenter, getVisualCenter(candidate))) {
                continue;
            }
            double candDistSq = candidate.distanceToSqr(desiredPos);
            if (candDistSq < bestDistSq) {
                bestDistSq = candDistSq;
                bestSlide = candidate;
            }
        }
        if (bestSlide != null) {
            return bestSlide;
        }

        boolean stuckInsideBlock = !probe.isSpotSafe(currentPos);
        if ((stuckInsideBlock || distSq > STUCK_REPOSITION_DISTANCE_SQ) && probe.isSpotSafe(desiredPos)) {
            return desiredPos;
        }
        return currentPos;
    }

    /**
     * Returns true when a world position is free of solid block collisions and lava/fire hazards.
     */
    public static boolean isWorldSpotSafe(Level world, Vec3 entityPos) {
        AABB box = createCheckBox(entityPos);
        for (VoxelShape shape : world.getBlockCollisions(null, box)) {
            if (!shape.isEmpty()) {
                return false;
            }
        }
        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    mutable.set(x, y, z);
                    if (world.getFluidState(mutable).is(FluidTags.LAVA)
                            || world.getBlockState(mutable).is(BlockTags.FIRE)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Returns true when the segment between two centers is free of collider blocks and lava/fire hazards.
     */
    public static boolean isWorldSegmentClear(Level world, Entity raycastEntity, Vec3 fromCenter, Vec3 toCenter) {
        BlockHitResult hit = world.clip(new ClipContext(
                fromCenter,
                toCenter,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                raycastEntity
        ));
        if (hit.getType() != HitResult.Type.MISS) {
            return false;
        }
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (int step = 1; step <= 4; step++) {
            double t = step * 0.25;
            Vec3 sample = fromCenter.lerp(toCenter, t);
            mutable.set(sample.x, sample.y, sample.z);
            if (world.getFluidState(mutable).is(FluidTags.LAVA)
                    || world.getBlockState(mutable).is(BlockTags.FIRE)) {
                return false;
            }
        }
        return true;
    }

    public static ClearanceProbe createWorldClearanceProbe(Level world, Entity raycastEntity) {
        return (ownerEye, candidatePos) -> isWorldSpotSafe(world, candidatePos)
                && isWorldSegmentClear(world, raycastEntity, ownerEye, getVisualCenter(candidatePos));
    }

    public static StepProbe createWorldStepProbe(Level world, Entity raycastEntity) {
        return new StepProbe() {
            @Override
            public boolean isSpotSafe(Vec3 candidatePos) {
                return isWorldSpotSafe(world, candidatePos);
            }

            @Override
            public boolean isSegmentClear(Vec3 fromCenter, Vec3 toCenter) {
                return isWorldSegmentClear(world, raycastEntity, fromCenter, toCenter);
            }
        };
    }
}
