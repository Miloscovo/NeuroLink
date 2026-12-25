package com.neurolink.client;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.NeuralProjectionRules;
import com.neurolink.logic.NeuralProjectionRules.TargetCheckResult;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Tracks the single unobstructed controllable mob under the player's crosshair within 4.5 blocks,
 * driving local purple outline highlighting, [Shift+R] close-range projection, and stealth right-click takeover.
 */
public final class ClientProjectionTargetHandler {
    private static Mob aimedControllableMob;

    private ClientProjectionTargetHandler() {
    }

    public static void reset() {
        aimedControllableMob = null;
    }

    public static Mob getAimedControllableMob() {
        return aimedControllableMob != null && aimedControllableMob.isAlive() ? aimedControllableMob : null;
    }

    public static boolean isHighlightedTarget(Entity entity) {
        Mob current = getAimedControllableMob();
        return current != null && entity != null && entity.getId() == current.getId();
    }

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null
                || ClientProjectionState.isProjecting() || ClientStealthState.isPlayingBack()) {
            aimedControllableMob = null;
            return;
        }
        LivingEntity living = scanLivingTarget(client, NeuralProjectionRules.LOCK_ON_RANGE, 1.0f);
        if (living instanceof Mob mob && isTargetHijackable(client, mob)) {
            aimedControllableMob = mob;
        } else {
            aimedControllableMob = null;
        }
    }

    public static boolean isTargetHijackable(Minecraft client, LivingEntity target) {
        if (client.player == null || ClientProjectionState.isProjecting()
                || ClientStealthState.isPlayingBack() || !(target instanceof Mob mob)) {
            return false;
        }
        PlayerNeuralComponent playerComp = ModComponents.getPlayerNeural(client.player);
        ItemStack equipped = playerComp.getEquippedInterface();
        MobNeuralComponent mobComp = ModComponents.getMobNeural(mob);
        return NeuralProjectionRules.evaluateMobTarget(
                equipped,
                mob,
                client.player.getUUID(),
                mobComp.isControlledByPlayer(),
                mobComp.getOwnerUuid()
        ) == TargetCheckResult.VALID;
    }

    public static LivingEntity scanLivingTarget(Minecraft client, double range, float tickDelta) {
        Entity cam = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
        if (cam == null || client.level == null) {
            return null;
        }
        Vec3 start = cam.getEyePosition(tickDelta);
        Vec3 look = cam.getViewVector(tickDelta);
        Vec3 end = start.add(look.scale(range));

        BlockHitResult blockHit = client.level.clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cam
        ));
        double maxDistSq = range * range;
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxDistSq = blockHit.getLocation().distanceToSqr(start);
        }

        Vec3 clampedEnd = start.add(look.scale(Math.sqrt(maxDistSq)));
        AABB box = cam.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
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
