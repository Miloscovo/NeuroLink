package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.MagmaCubeEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.SkeletonHorseEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.passive.DolphinEntity;
import net.minecraft.entity.passive.FrogEntity;
import net.minecraft.entity.passive.GoatEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.StriderEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Handles movement kinematics across aerial, aquatic, amphibious, lava, glide, agile, and heavy mob profiles.
 */
public final class MobMovementController {
    private MobMovementController() {
    }

    public static void applyMovement(
            PlayerNeuralComponent comp,
            MobEntity mob,
            MobProfile profile,
            ControlInput input
    ) {
        Vec3d lookHorizontal = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d right = new Vec3d(-lookHorizontal.z, 0.0, lookHorizontal.x);
        Vec3d moveDir = lookHorizontal.multiply(input.forward()).subtract(right.multiply(input.strafe()));
        if (moveDir.lengthSquared() > 1.0E-4) {
            moveDir = moveDir.normalize();
        }

        if (profile.immuneToFallDamage()) {
            mob.fallDistance = 0.0f;
        } else if (mob instanceof GoatEntity) {
            mob.fallDistance *= 0.4f;
        } else if (mob instanceof FrogEntity) {
            mob.fallDistance *= 0.35f;
        } else if (mob instanceof SpiderEntity) {
            mob.fallDistance *= 0.55f;
        }

        double slimeScale = (mob instanceof SlimeEntity slime)
                ? (0.80 + 0.12 * MathHelper.clamp(slime.getSize(), 1, 4))
                : 1.0;

        switch (profile.movementKind()) {
            case AERIAL_3D -> {
                mob.setNoGravity(true);
                mob.fallDistance = 0.0f;
                double chargeSlow = (mob instanceof GhastEntity && comp.getAbilityStateTicks() > 0) ? 0.55 : 1.0;
                double vertical = ((input.jump() ? profile.verticalSpeed() : 0.0)
                        - (input.sneak() ? profile.verticalSpeed() : 0.0)) * chargeSlow;
                Vec3d targetVel = new Vec3d(
                        moveDir.x * profile.moveSpeed() * chargeSlow,
                        vertical,
                        moveDir.z * profile.moveSpeed() * chargeSlow
                );
                // Preserve momentum briefly during Phantom dive swoops so dives punch cleanly through the air.
                double lerpFactor = (mob instanceof PhantomEntity
                        && mob.getVelocity().lengthSquared() > profile.moveSpeed() * profile.moveSpeed() * 1.8)
                        ? 0.14
                        : 0.45;
                mob.setVelocity(mob.getVelocity().lerp(targetVel, lerpFactor));
            }
            case AQUATIC_3D -> {
                double beamSlow = (mob instanceof GuardianEntity && comp.getAbilityStateTicks() > 0) ? 0.55 : 1.0;
                if (mob.isTouchingWater()) {
                    mob.setNoGravity(true);
                    mob.fallDistance = 0.0f;
                    double vertical = ((input.jump() ? profile.verticalSpeed() : 0.0)
                            - (input.sneak() ? profile.verticalSpeed() : 0.0)) * beamSlow;
                    if (input.jump() && !mob.isSubmergedInWater()) {
                        vertical = Math.max(vertical, profile.jumpVelocity());
                    }
                    Vec3d targetVel = new Vec3d(
                            moveDir.x * profile.moveSpeed() * beamSlow,
                            vertical,
                            moveDir.z * profile.moveSpeed() * beamSlow
                    );
                    mob.setVelocity(mob.getVelocity().lerp(targetVel, 0.45));
                } else {
                    mob.setNoGravity(false);
                    double flopSpeed = mob instanceof DolphinEntity ? 0.09 : (mob instanceof GuardianEntity ? 0.08 : 0.06);
                    double flopJump = mob instanceof DolphinEntity ? 0.34 : (mob instanceof GuardianEntity ? 0.28 : 0.22);
                    applyGroundVelocity(mob, moveDir, flopSpeed, flopJump, 0.0, input.jump(), false);
                }
            }
            case AMPHIBIOUS_3D -> {
                double shellScale = (mob instanceof TurtleEntity && comp.getAbilityStateTicks() > 0) ? 0.45 : 1.0;
                double chargeScale = (mob instanceof DrownedEntity && comp.getAbilityStateTicks() > 0) ? 0.65 : 1.0;
                double moveScale = shellScale * chargeScale;
                if (mob.isTouchingWater()) {
                    mob.setNoGravity(true);
                    mob.fallDistance = 0.0f;
                    double vertical = (input.jump() ? profile.verticalSpeed() : 0.0)
                            - (input.sneak() ? profile.verticalSpeed() : 0.0);
                    if (input.jump() && !mob.isSubmergedInWater()
                            && (mob instanceof FrogEntity || mob instanceof PolarBearEntity || mob instanceof DrownedEntity)) {
                        vertical = Math.max(vertical, profile.jumpVelocity() * 0.85);
                    }
                    Vec3d targetVel = new Vec3d(
                            moveDir.x * profile.moveSpeed() * moveScale,
                            vertical,
                            moveDir.z * profile.moveSpeed() * moveScale
                    );
                    mob.setVelocity(mob.getVelocity().lerp(targetVel, 0.45));
                } else {
                    mob.setNoGravity(false);
                    double landSpeed = (mob instanceof TurtleEntity ? 0.12
                            : (mob instanceof FrogEntity ? 0.25
                            : (mob instanceof PolarBearEntity ? 0.28 : 0.22))) * moveScale;
                    applyGroundVelocity(mob, moveDir, landSpeed, profile.jumpVelocity(), 0.0, input.jump(),
                            mob instanceof FrogEntity || mob instanceof PolarBearEntity || mob instanceof DrownedEntity);
                }
            }
            case LAVA_STRIDER -> {
                mob.setNoGravity(false);
                if (mob instanceof MagmaCubeEntity magmaCube) {
                    boolean inLava = magmaCube.isInLava();
                    double speed = profile.moveSpeed() * slimeScale;
                    double jumpVel = (inLava ? 0.58 : profile.jumpVelocity()) * slimeScale;
                    boolean hasMove = Math.abs(input.forward()) > 0.1f || Math.abs(input.strafe()) > 0.1f;
                    boolean autoHop = magmaCube.isOnGround() && hasMove;
                    applyGroundVelocity(mob, moveDir, speed, jumpVel, 0.0, input.jump() || autoHop, true);
                    if (inLava && input.jump()) {
                        Vec3d vel = magmaCube.getVelocity();
                        magmaCube.setVelocity(vel.x, Math.max(vel.y, 0.36), vel.z);
                    }
                    if (autoHop) {
                        magmaCube.targetStretch = -0.35f;
                    }
                } else {
                    boolean warm = mob instanceof StriderEntity strider && !strider.isCold();
                    double striderSpeed = warm ? profile.moveSpeed() : 0.16;
                    applyGroundVelocity(mob, moveDir, striderSpeed, profile.jumpVelocity(), 0.0, input.jump(), true);
                }
            }
            case GROUND_GLIDE -> {
                mob.setNoGravity(false);
                mob.fallDistance = 0.0f;
                applyGroundVelocity(mob, moveDir, profile.moveSpeed(), profile.jumpVelocity(), profile.verticalSpeed(), input.jump(), true);
            }
            case GROUND_AGILE -> {
                mob.setNoGravity(false);
                if (mob instanceof SlimeEntity slime) {
                    boolean hasMove = Math.abs(input.forward()) > 0.1f || Math.abs(input.strafe()) > 0.1f;
                    boolean autoHop = slime.isOnGround() && hasMove;
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed() * slimeScale,
                            profile.jumpVelocity() * slimeScale, 0.0, input.jump() || autoHop, true);
                    if (autoHop) {
                        slime.targetStretch = -0.35f;
                    }
                } else if (mob instanceof SpiderEntity spider) {
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed(), profile.jumpVelocity(), 0.0, input.jump(), true);
                    boolean pushingWall = spider.horizontalCollision && (Math.abs(input.forward()) > 0.1f || input.jump());
                    spider.setClimbingWall(pushingWall);
                    if (pushingWall) {
                        Vec3d vel = spider.getVelocity();
                        spider.setVelocity(vel.x, input.sneak() ? -0.15 : 0.28, vel.z);
                    }
                } else {
                    boolean drawingProjectile = (mob instanceof AbstractSkeletonEntity
                            || mob instanceof PiglinEntity
                            || mob instanceof PillagerEntity
                            || mob instanceof WardenEntity)
                            && comp.getAbilityStateTicks() > 0;
                    double drawSlow = drawingProjectile ? 0.45 : 1.0;
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed() * drawSlow, profile.jumpVelocity(), 0.0, input.jump(), true);
                }
            }
            case GROUND_HEAVY -> {
                if (mob instanceof ShulkerEntity) {
                    mob.setNoGravity(false);
                    mob.setJumping(false);
                    mob.setVelocity(Vec3d.ZERO);
                } else {
                    mob.setNoGravity(false);
                    mob.setJumping(false);
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed(), 0.0, 0.0, input.jump(), false);
                }
            }
        }
        mob.velocityDirty = true;
    }

    public static void applyGroundVelocity(
            MobEntity mob,
            Vec3d moveDir,
            double groundSpeed,
            double jumpVel,
            double maxGlideFallSpeed,
            boolean jumpPressed,
            boolean allowGroundJumpAnim
    ) {
        mob.setJumping(allowGroundJumpAnim && jumpPressed && mob.isOnGround());
        Vec3d vel = mob.getVelocity();
        double nextY = vel.y;
        // Skeleton horses walk naturally along riverbeds without forced buoyancy unless the pilot jumps.
        if (mob instanceof SkeletonHorseEntity && mob.isTouchingWater()) {
            if (jumpPressed) {
                nextY = mob.isOnGround() ? Math.max(vel.y, jumpVel * 0.72) : Math.max(vel.y, 0.20);
            } else {
                nextY = Math.min(vel.y, 0.02);
            }
        } else if (jumpPressed) {
            if (mob.isTouchingWater() || mob.isInLava()) {
                nextY = Math.max(vel.y, 0.14);
            } else if (jumpVel > 0.0 && mob.isOnGround()) {
                nextY = jumpVel;
            }
        }
        if (maxGlideFallSpeed > 0.0 && !mob.isOnGround() && nextY < -maxGlideFallSpeed) {
            nextY = -maxGlideFallSpeed;
        }

        double targetX = moveDir.x * groundSpeed;
        double targetZ = moveDir.z * groundSpeed;
        double horizSq = vel.x * vel.x + vel.z * vel.z;
        // Preserve momentum above walk speed so pounces, rams, and leaps glide cleanly across ticks.
        if (horizSq > groundSpeed * groundSpeed * 1.35) {
            double keep = mob.isOnGround() ? 0.78 : 0.90;
            mob.setVelocity(
                    MathHelper.lerp(1.0 - keep, vel.x, targetX),
                    nextY,
                    MathHelper.lerp(1.0 - keep, vel.z, targetZ)
            );
        } else {
            mob.setVelocity(targetX, nextY, targetZ);
        }
    }
}
