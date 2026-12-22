package com.neurolink.logic.telekinesis;

import com.neurolink.logic.TelekineticOperationConstants;
import com.neurolink.logic.TelekineticStandbyPlacement;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ShearsItem;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Resolves line-of-sight targets, standby spawn positions, working standoff coordinates,
 * and block-break protection checks for telekinetic tools.
 */
public final class TelekineticTargetResolver {
    private TelekineticTargetResolver() {
    }

    public static void assignTargetFromLook(
            ServerPlayerEntity player,
            ServerWorld world,
            ItemStack toolStack,
            double maxRange,
            ToolSession session
    ) {
        session.targetBlockPos = null;
        session.lockedWorkPos = null;
        session.targetEntityUuid = null;
        session.hoeCropMode = false;

        Vec3d start = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(maxRange));

        BlockHitResult blockHit = world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player
        ));
        double blockDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.squaredDistanceTo(blockHit.getPos())
                : maxRange * maxRange;

        if (toolStack.getItem() instanceof ShearsItem) {
            Vec3d clampedEnd = start.add(look.multiply(Math.sqrt(blockDistSq)));
            Box box = player.getBoundingBox().stretch(look.multiply(maxRange)).expand(1.0);
            EntityHitResult entityHit = ProjectileUtil.raycast(
                    player,
                    start,
                    clampedEnd,
                    box,
                    e -> e instanceof SheepEntity sheep && sheep.isAlive() && sheep.isShearable(),
                    blockDistSq
            );
            if (entityHit != null) {
                session.targetEntityUuid = entityHit.getEntity().getUuid();
                return;
            }
        }

        if (blockHit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = blockHit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!state.isAir()) {
                if (!TelekineticOperationConstants.canToolModifyBlock(
                        world, player, player.interactionManager.getGameMode(), pos, state, toolStack)) {
                    player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
                    return;
                }
                session.targetBlockPos = pos.toImmutable();
                session.lockedWorkPos = computeStandoffPos(player.getEyePos(), session.targetBlockPos);
                session.targetSide = blockHit.getSide();
                session.hoeCropMode = state.getBlock() instanceof CropBlock;
            }
        }
    }

    public static boolean canBreakBlockViaEvents(
            ServerWorld world,
            ServerPlayerEntity player,
            BlockPos pos,
            BlockState state
    ) {
        return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(
                world, player, pos, state, world.getBlockEntity(pos)
        );
    }

    public static Vec3d computeInitialSpawnPos(ServerPlayerEntity player, ServerWorld world, ToolSession session) {
        TelekineticStandbyPlacement.StandbyDecision decision = TelekineticStandbyPlacement.resolveStandbyPosition(
                player.getEyePos(),
                player.getRotationVec(1.0f),
                player.getYaw(),
                0,
                0,
                TelekineticStandbyPlacement.createWorldClearanceProbe(world, player)
        );
        session.standbySlotIndex = decision.slotIndex();
        session.standbyRecoveryTicks = decision.recoveryTicks();
        return decision.position();
    }

    public static Vec3d computeStandoffPos(Vec3d ownerEye, BlockPos targetPos) {
        Vec3d center = Vec3d.ofCenter(targetPos);
        Vec3d dir = ownerEye.subtract(center);
        if (dir.lengthSquared() < 1.0E-4) {
            return center.add(0.0, 1.0, 0.0);
        }
        return center.add(dir.normalize().multiply(TelekineticOperationConstants.WORKING_STANDOFF_DISTANCE));
    }
}
