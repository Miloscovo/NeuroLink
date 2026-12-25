package com.neurolink.logic.telekinesis;

import com.neurolink.logic.TelekineticOperationConstants;
import com.neurolink.logic.TelekineticStandbyPlacement;
import com.neurolink.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Resolves line-of-sight targets, standby spawn positions, working standoff coordinates,
 * and block-break protection checks for telekinetic tools.
 */
public final class TelekineticTargetResolver {
    private TelekineticTargetResolver() {
    }

    public static void assignTargetFromLook(
            ServerPlayer player,
            ServerLevel world,
            ItemStack toolStack,
            double maxRange,
            ToolSession session
    ) {
        session.targetBlockPos = null;
        session.lockedWorkPos = null;
        session.targetEntityUuid = null;
        session.hoeCropMode = false;

        Vec3 start = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f).normalize();
        Vec3 end = start.add(look.scale(maxRange));

        BlockHitResult blockHit = world.clip(new ClipContext(
                start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player
        ));
        double blockDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.distanceToSqr(blockHit.getLocation())
                : maxRange * maxRange;

        if (toolStack.getItem() instanceof ShearsItem) {
            Vec3 clampedEnd = start.add(look.scale(Math.sqrt(blockDistSq)));
            AABB box = player.getBoundingBox().expandTowards(look.scale(maxRange)).inflate(1.0);
            EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                    player,
                    start,
                    clampedEnd,
                    box,
                    e -> e instanceof Sheep sheep && sheep.isAlive() && sheep.readyForShearing(),
                    blockDistSq
            );
            if (entityHit != null) {
                session.targetEntityUuid = entityHit.getEntity().getUUID();
                return;
            }
        }

        if (blockHit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = blockHit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!state.isAir()) {
                if (!TelekineticOperationConstants.canToolModifyBlock(
                        world, player, player.gameMode.getGameModeForPlayer(), pos, state, toolStack)) {
                    player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
                    return;
                }
                session.targetBlockPos = pos.immutable();
                session.lockedWorkPos = computeStandoffPos(player.getEyePosition(), session.targetBlockPos);
                session.targetSide = blockHit.getDirection();
                session.hoeCropMode = state.getBlock() instanceof CropBlock;
            }
        }
    }

    public static boolean canBreakBlockViaEvents(
            ServerLevel world,
            ServerPlayer player,
            BlockPos pos,
            BlockState state
    ) {
        return Services.PLATFORM.fireBlockBreakBefore(world, player, pos, state);
    }

    public static Vec3 computeInitialSpawnPos(ServerPlayer player, ServerLevel world, ToolSession session) {
        TelekineticStandbyPlacement.StandbyDecision decision = TelekineticStandbyPlacement.resolveStandbyPosition(
                player.getEyePosition(),
                player.getViewVector(1.0f),
                player.getYRot(),
                0,
                0,
                TelekineticStandbyPlacement.createWorldClearanceProbe(world, player)
        );
        session.standbySlotIndex = decision.slotIndex();
        session.standbyRecoveryTicks = decision.recoveryTicks();
        return decision.position();
    }

    public static Vec3 computeStandoffPos(Vec3 ownerEye, BlockPos targetPos) {
        Vec3 center = Vec3.atCenterOf(targetPos);
        Vec3 dir = ownerEye.subtract(center);
        if (dir.lengthSqr() < 1.0E-4) {
            return center.add(0.0, 1.0, 0.0);
        }
        return center.add(dir.normalize().scale(TelekineticOperationConstants.WORKING_STANDOFF_DISTANCE));
    }
}
