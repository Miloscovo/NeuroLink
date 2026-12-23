package com.neurolink.client;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.NeuralProjectionRules;
import com.neurolink.logic.NeuralProjectionRules.TargetCheckResult;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Tracks the single unobstructed controllable mob under the player's crosshair within 24 blocks,
 * driving both local purple outline highlighting and remote [Shift+R] consciousness projection.
 */
public final class ClientProjectionTargetHandler {
    private static MobEntity aimedControllableMob;

    private ClientProjectionTargetHandler() {
    }

    public static void reset() {
        aimedControllableMob = null;
    }

    public static MobEntity getAimedControllableMob() {
        return aimedControllableMob != null && aimedControllableMob.isAlive() ? aimedControllableMob : null;
    }

    public static boolean isHighlightedTarget(Entity entity) {
        MobEntity current = getAimedControllableMob();
        return current != null && entity != null && entity.getId() == current.getId();
    }

    public static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null
                || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            aimedControllableMob = null;
            return;
        }
        LivingEntity living = scanLivingTarget(client, NeuralProjectionRules.LOCK_ON_RANGE, 1.0f);
        if (living instanceof MobEntity mob && isTargetHijackable(client, mob)) {
            aimedControllableMob = mob;
        } else {
            aimedControllableMob = null;
        }
    }

    public static boolean isTargetHijackable(MinecraftClient client, LivingEntity target) {
        if (client.player == null || ClientProjectionState.isProjecting()
                || ClientStealthState.isStealthingOrPlayingBack() || !(target instanceof MobEntity mob)) {
            return false;
        }
        PlayerNeuralComponent playerComp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = playerComp.getEquippedInterface();
        MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
        return NeuralProjectionRules.evaluateMobTarget(
                equipped,
                mob,
                client.player.getUuid(),
                mobComp.isControlledByPlayer(),
                mobComp.getOwnerUuid()
        ) == TargetCheckResult.VALID;
    }

    public static LivingEntity scanLivingTarget(MinecraftClient client, double range, float tickDelta) {
        Entity cam = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
        if (cam == null || client.world == null) {
            return null;
        }
        Vec3d start = cam.getCameraPosVec(tickDelta);
        Vec3d look = cam.getRotationVec(tickDelta);
        Vec3d end = start.add(look.multiply(range));

        BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, cam
        ));
        double maxDistSq = range * range;
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxDistSq = blockHit.getPos().squaredDistanceTo(start);
        }

        Vec3d clampedEnd = start.add(look.multiply(Math.sqrt(maxDistSq)));
        Box box = cam.getBoundingBox().stretch(look.multiply(range)).expand(1.0);
        EntityHitResult entityHit = ProjectileUtil.raycast(
                cam,
                start,
                clampedEnd,
                box,
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()
                        && e != cam && e != client.player && !(e instanceof NeuralBodyEntity),
                maxDistSq
        );
        return (entityHit != null && entityHit.getEntity() instanceof LivingEntity living) ? living : null;
    }
}
