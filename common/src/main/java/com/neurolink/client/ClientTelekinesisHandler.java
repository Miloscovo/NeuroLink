package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.TelekinesisConstants;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side per-tick raycast scanner for the Telekinetic Pull Chip.
 * Locks onto at most one unobstructed ItemEntity within 20 blocks without touching server glowing state.
 */
public final class ClientTelekinesisHandler {
    private static ItemEntity aimedItemEntity;

    private ClientTelekinesisHandler() {
    }

    public static ItemEntity getAimedItemEntity() {
        return aimedItemEntity != null && aimedItemEntity.isAlive() ? aimedItemEntity : null;
    }

    public static boolean isAimedEntity(Entity entity) {
        ItemEntity current = getAimedItemEntity();
        return current != null && entity != null && entity.getId() == current.getId();
    }

    public static void reset() {
        aimedItemEntity = null;
    }

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null
                || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            aimedItemEntity = null;
            return;
        }

        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (comp.hasActiveTool() || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_PULL)) {
            aimedItemEntity = null;
            return;
        }

        double maxPullRange = TelekinesisConstants.getMaxPullRange();
        Vec3 start = client.player.getEyePosition(1.0f);
        Vec3 look = client.player.getViewVector(1.0f).normalize();
        Vec3 maxEnd = start.add(look.scale(maxPullRange));

        BlockHitResult blockHit = client.level.clip(new ClipContext(
                start,
                maxEnd,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                client.player
        ));
        double maxDist = blockHit.getType() != HitResult.Type.MISS
                ? start.distanceTo(blockHit.getLocation())
                : maxPullRange;

        Vec3 clampedEnd = start.add(look.scale(maxDist));
        AABB searchBox = client.player.getBoundingBox().expandTowards(look.scale(maxDist)).inflate(1.0);

        List<ItemEntity> candidates = client.level.getEntitiesOfClass(
                ItemEntity.class,
                searchBox,
                e -> e.isAlive()
                        && e.getBoundingBox().getCenter().distanceTo(start) > TelekinesisConstants.ARRIVAL_DISTANCE
                        && e.position().distanceTo(client.player.position()) > TelekinesisConstants.ARRIVAL_DISTANCE
        );

        ItemEntity bestItem = null;
        double bestPerpSq = Double.MAX_VALUE;
        double bestEyeDistSq = Double.MAX_VALUE;

        for (ItemEntity candidate : candidates) {
            AABB expanded = candidate.getBoundingBox().inflate(TelekinesisConstants.RAY_EXPAND_MARGIN);
            Optional<Vec3> hit = expanded.clip(start, clampedEnd);
            if (hit.isEmpty()) {
                continue;
            }
            double eyeDistSq = start.distanceToSqr(hit.get());
            if (eyeDistSq > maxDist * maxDist) {
                continue;
            }
            double perpSq = TelekinesisConstants.perpendicularDistanceSqToRay(
                    start,
                    look,
                    candidate.getBoundingBox().getCenter()
            );
            if (perpSq < bestPerpSq - 1.0E-4
                    || (Math.abs(perpSq - bestPerpSq) <= 1.0E-4 && eyeDistSq < bestEyeDistSq)) {
                bestPerpSq = perpSq;
                bestEyeDistSq = eyeDistSq;
                bestItem = candidate;
            }
        }

        aimedItemEntity = bestItem;
    }
}
