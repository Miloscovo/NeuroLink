package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.TelekinesisConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.List;
import java.util.Optional;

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

    public static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null
                || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            aimedItemEntity = null;
            return;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (comp.hasActiveTool() || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_PULL)) {
            aimedItemEntity = null;
            return;
        }

        double maxPullRange = TelekinesisConstants.getMaxPullRange();
        Vec3d start = client.player.getCameraPosVec(1.0f);
        Vec3d look = client.player.getRotationVec(1.0f).normalize();
        Vec3d maxEnd = start.add(look.multiply(maxPullRange));

        BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                start,
                maxEnd,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                client.player
        ));
        double maxDist = blockHit.getType() != HitResult.Type.MISS
                ? start.distanceTo(blockHit.getPos())
                : maxPullRange;

        Vec3d clampedEnd = start.add(look.multiply(maxDist));
        Box searchBox = client.player.getBoundingBox().stretch(look.multiply(maxDist)).expand(1.0);

        List<ItemEntity> candidates = client.world.getEntitiesByClass(
                ItemEntity.class,
                searchBox,
                e -> e.isAlive()
                        && e.getBoundingBox().getCenter().distanceTo(start) > TelekinesisConstants.ARRIVAL_DISTANCE
                        && e.getPos().distanceTo(client.player.getPos()) > TelekinesisConstants.ARRIVAL_DISTANCE
        );

        ItemEntity bestItem = null;
        double bestPerpSq = Double.MAX_VALUE;
        double bestEyeDistSq = Double.MAX_VALUE;

        for (ItemEntity candidate : candidates) {
            Box expanded = candidate.getBoundingBox().expand(TelekinesisConstants.RAY_EXPAND_MARGIN);
            Optional<Vec3d> hit = expanded.raycast(start, clampedEnd);
            if (hit.isEmpty()) {
                continue;
            }
            double eyeDistSq = start.squaredDistanceTo(hit.get());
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
