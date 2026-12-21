package com.neurolink.logic;

import net.minecraft.entity.Entity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.List;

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

    public record StandbyDecision(Vec3d position, int slotIndex, int recoveryTicks) {
    }

    @FunctionalInterface
    public interface ClearanceProbe {
        boolean isPositionClear(Vec3d ownerEye, Vec3d candidatePos);
    }

    public interface StepProbe {
        boolean isSpotSafe(Vec3d candidatePos);

        boolean isSegmentClear(Vec3d fromCenter, Vec3d toCenter);
    }

    private TelekineticStandbyPlacement() {
    }

    public static Vec3d computeHorizontalForward(float yawDegrees) {
        double yawRad = Math.toRadians(yawDegrees);
        return new Vec3d(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
    }

    public static Vec3d computeHorizontalRight(float yawDegrees) {
        Vec3d forward = computeHorizontalForward(yawDegrees);
        return new Vec3d(-forward.z, 0.0, forward.x);
    }

    public static Vec3d getVisualCenter(Vec3d entityPos) {
        return new Vec3d(entityPos.x, entityPos.y + TOOL_HEIGHT * 0.5, entityPos.z);
    }

    public static Box createCheckBox(Vec3d entityPos) {
        return new Box(
                entityPos.x - CHECK_HALF_WIDTH,
                entityPos.y - CLEARANCE_MARGIN_BOTTOM,
                entityPos.z - CHECK_HALF_WIDTH,
                entityPos.x + CHECK_HALF_WIDTH,
                entityPos.y + TOOL_HEIGHT + CLEARANCE_MARGIN_TOP,
                entityPos.z + CHECK_HALF_WIDTH
        );
    }

    public static Vec3d evaluateCandidate(Vec3d ownerEye, Vec3d lookDir, float yawDegrees, CandidateOffset offset) {
        Vec3d normalizedLook = lookDir.lengthSquared() > 1.0E-4 ? lookDir.normalize() : computeHorizontalForward(yawDegrees);
        Vec3d horizForward = computeHorizontalForward(yawDegrees);
        Vec3d right = computeHorizontalRight(yawDegrees);
        if (offset.horizontalForward()) {
            return ownerEye
                    .add(horizForward.multiply(offset.forward()))
                    .add(right.multiply(offset.right()))
                    .add(0.0, offset.up(), 0.0);
        }
        Vec3d rawUp = right.crossProduct(normalizedLook);
        Vec3d cameraUp = rawUp.lengthSquared() > 1.0E-4 ? rawUp.normalize() : new Vec3d(0.0, 1.0, 0.0);
        Vec3d visualCenter = ownerEye
                .add(normalizedLook.multiply(offset.forward()))
                .add(right.multiply(offset.right()))
                .add(cameraUp.multiply(offset.up()));
        return visualCenter.add(0.0, -RENDER_CENTER_Y_OFFSET, 0.0);
    }

    /**
     * Resolves an unobstructed standby hover coordinate using multi-candidate fallback and
     * anti-jitter slot retention.
     */
    public static StandbyDecision resolveStandbyPosition(
            Vec3d ownerEye,
            Vec3d lookDir,
            float yawDegrees,
            int currentSlotIndex,
            int currentRecoveryTicks,
            ClearanceProbe probe
    ) {
        int clampedSlot = Math.max(0, Math.min(CANDIDATES.size() - 1, currentSlotIndex));

        Vec3d primaryPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(0));
        if (probe.isPositionClear(ownerEye, primaryPos)) {
            if (clampedSlot == 0) {
                return new StandbyDecision(primaryPos, 0, 0);
            }
            int nextTicks = currentRecoveryTicks + 1;
            Vec3d heldPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
            if (nextTicks < PRIMARY_RECOVERY_TICKS && probe.isPositionClear(ownerEye, heldPos)) {
                return new StandbyDecision(heldPos, clampedSlot, nextTicks);
            }
            return new StandbyDecision(primaryPos, 0, 0);
        }

        if (clampedSlot > 0 && clampedSlot < PERIPHERAL_SLOT_LIMIT) {
            Vec3d heldPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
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
                Vec3d heldPos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
                if (probe.isPositionClear(ownerEye, heldPos)) {
                    return new StandbyDecision(heldPos, clampedSlot, nextTicks);
                }
                return new StandbyDecision(
                        evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(betterSideSlot)),
                        betterSideSlot,
                        0
                );
            }

            Vec3d heldEmergency = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(clampedSlot));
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
            Vec3d ownerEye,
            Vec3d lookDir,
            float yawDegrees,
            ClearanceProbe probe,
            int startInclusive,
            int endExclusive
    ) {
        for (int i = startInclusive; i < endExclusive; i++) {
            Vec3d pos = evaluateCandidate(ownerEye, lookDir, yawDegrees, CANDIDATES.get(i));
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
    public static Vec3d computeStandbyStep(Vec3d currentPos, Vec3d desiredPos, StepProbe probe) {
        Vec3d diff = desiredPos.subtract(currentPos);
        double distSq = diff.lengthSquared();
        if (distSq < 1.0E-6) {
            return desiredPos;
        }

        Vec3d delta = diff.multiply(STANDBY_LERP_FACTOR);
        Vec3d currentCenter = getVisualCenter(currentPos);
        Vec3d direct = currentPos.add(delta);
        if (probe.isSpotSafe(direct) && probe.isSegmentClear(currentCenter, getVisualCenter(direct))) {
            return direct;
        }

        Vec3d[] slideAxes = new Vec3d[]{
                currentPos.add(delta.x, 0.0, delta.z),
                currentPos.add(delta.x, delta.y, 0.0),
                currentPos.add(0.0, delta.y, delta.z),
                currentPos.add(delta.x, 0.0, 0.0),
                currentPos.add(0.0, delta.y, 0.0),
                currentPos.add(0.0, 0.0, delta.z)
        };

        Vec3d bestSlide = null;
        double bestDistSq = distSq - MIN_STEP_PROGRESS_EPS;
        for (Vec3d candidate : slideAxes) {
            if (!probe.isSpotSafe(candidate) || !probe.isSegmentClear(currentCenter, getVisualCenter(candidate))) {
                continue;
            }
            double candDistSq = candidate.squaredDistanceTo(desiredPos);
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
    public static boolean isWorldSpotSafe(World world, Vec3d entityPos) {
        Box box = createCheckBox(entityPos);
        for (VoxelShape shape : world.getBlockCollisions(null, box)) {
            if (!shape.isEmpty()) {
                return false;
            }
        }
        int minX = MathHelper.floor(box.minX);
        int minY = MathHelper.floor(box.minY);
        int minZ = MathHelper.floor(box.minZ);
        int maxX = MathHelper.floor(box.maxX);
        int maxY = MathHelper.floor(box.maxY);
        int maxZ = MathHelper.floor(box.maxZ);
        BlockPos.Mutable mutable = new BlockPos.Mutable();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    mutable.set(x, y, z);
                    if (world.getFluidState(mutable).isIn(FluidTags.LAVA)
                            || world.getBlockState(mutable).isIn(BlockTags.FIRE)) {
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
    public static boolean isWorldSegmentClear(World world, Entity raycastEntity, Vec3d fromCenter, Vec3d toCenter) {
        BlockHitResult hit = world.raycast(new RaycastContext(
                fromCenter,
                toCenter,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                raycastEntity
        ));
        if (hit.getType() != HitResult.Type.MISS) {
            return false;
        }
        BlockPos.Mutable mutable = new BlockPos.Mutable();
        for (int step = 1; step <= 4; step++) {
            double t = step * 0.25;
            Vec3d sample = fromCenter.lerp(toCenter, t);
            mutable.set(sample.x, sample.y, sample.z);
            if (world.getFluidState(mutable).isIn(FluidTags.LAVA)
                    || world.getBlockState(mutable).isIn(BlockTags.FIRE)) {
                return false;
            }
        }
        return true;
    }

    public static ClearanceProbe createWorldClearanceProbe(World world, Entity raycastEntity) {
        return (ownerEye, candidatePos) -> isWorldSpotSafe(world, candidatePos)
                && isWorldSegmentClear(world, raycastEntity, ownerEye, getVisualCenter(candidatePos));
    }

    public static StepProbe createWorldStepProbe(World world, Entity raycastEntity) {
        return new StepProbe() {
            @Override
            public boolean isSpotSafe(Vec3d candidatePos) {
                return isWorldSpotSafe(world, candidatePos);
            }

            @Override
            public boolean isSegmentClear(Vec3d fromCenter, Vec3d toCenter) {
                return isWorldSegmentClear(world, raycastEntity, fromCenter, toCenter);
            }
        };
    }
}
