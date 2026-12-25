package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;

/**
 * Handles movement kinematics across aerial, aquatic, amphibious, lava, glide, agile, and heavy mob profiles.
 */
public final class MobMovementController {
    private MobMovementController() {
    }

    public static void applyMovement(
            PlayerNeuralComponent comp,
            Mob mob,
            MobProfile profile,
            ControlInput input
    ) {
        Vec3 lookHorizontal = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 right = new Vec3(-lookHorizontal.z, 0.0, lookHorizontal.x);
        Vec3 moveDir = lookHorizontal.scale(input.forward()).subtract(right.scale(input.strafe()));
        if (moveDir.lengthSqr() > 1.0E-4) {
            moveDir = moveDir.normalize();
        }

        if (profile.immuneToFallDamage()) {
            mob.fallDistance = 0.0f;
        } else if (mob instanceof Goat) {
            mob.fallDistance *= 0.4f;
        } else if (mob instanceof Frog) {
            mob.fallDistance *= 0.35f;
        } else if (mob instanceof Spider) {
            mob.fallDistance *= 0.55f;
        }

        double slimeScale = (mob instanceof Slime slime)
                ? (0.80 + 0.12 * Mth.clamp(slime.getSize(), 1, 4))
                : 1.0;

        switch (profile.movementKind()) {
            case AERIAL_3D -> {
                mob.setNoGravity(true);
                mob.fallDistance = 0.0f;
                double chargeSlow = (mob instanceof Ghast && comp.getAbilityStateTicks() > 0) ? 0.55 : 1.0;
                double vertical = ((input.jump() ? profile.verticalSpeed() : 0.0)
                        - (input.sneak() ? profile.verticalSpeed() : 0.0)) * chargeSlow;
                Vec3 targetVel = new Vec3(
                        moveDir.x * profile.moveSpeed() * chargeSlow,
                        vertical,
                        moveDir.z * profile.moveSpeed() * chargeSlow
                );
                // Preserve momentum briefly during Phantom dive swoops so dives punch cleanly through the air.
                double lerpFactor = (mob instanceof Phantom
                        && mob.getDeltaMovement().lengthSqr() > profile.moveSpeed() * profile.moveSpeed() * 1.8)
                        ? 0.14
                        : 0.45;
                mob.setDeltaMovement(mob.getDeltaMovement().lerp(targetVel, lerpFactor));
            }
            case AQUATIC_3D -> {
                double beamSlow = (mob instanceof Guardian && comp.getAbilityStateTicks() > 0) ? 0.55 : 1.0;
                if (mob.isInWater()) {
                    mob.setNoGravity(true);
                    mob.fallDistance = 0.0f;
                    double vertical = ((input.jump() ? profile.verticalSpeed() : 0.0)
                            - (input.sneak() ? profile.verticalSpeed() : 0.0)) * beamSlow;
                    if (input.jump() && !mob.isUnderWater()) {
                        vertical = Math.max(vertical, profile.jumpVelocity());
                    }
                    Vec3 targetVel = new Vec3(
                            moveDir.x * profile.moveSpeed() * beamSlow,
                            vertical,
                            moveDir.z * profile.moveSpeed() * beamSlow
                    );
                    mob.setDeltaMovement(mob.getDeltaMovement().lerp(targetVel, 0.45));
                } else {
                    mob.setNoGravity(false);
                    double flopSpeed = mob instanceof Dolphin ? 0.09 : (mob instanceof Guardian ? 0.08 : 0.06);
                    double flopJump = mob instanceof Dolphin ? 0.34 : (mob instanceof Guardian ? 0.28 : 0.22);
                    applyGroundVelocity(mob, moveDir, flopSpeed, flopJump, 0.0, input.jump(), false);
                }
            }
            case AMPHIBIOUS_3D -> {
                double shellScale = (mob instanceof Turtle && comp.getAbilityStateTicks() > 0) ? 0.45 : 1.0;
                double chargeScale = (mob instanceof Drowned && comp.getAbilityStateTicks() > 0) ? 0.65 : 1.0;
                double moveScale = shellScale * chargeScale;
                if (mob.isInWater()) {
                    mob.setNoGravity(true);
                    mob.fallDistance = 0.0f;
                    double vertical = (input.jump() ? profile.verticalSpeed() : 0.0)
                            - (input.sneak() ? profile.verticalSpeed() : 0.0);
                    if (input.jump() && !mob.isUnderWater()
                            && (mob instanceof Frog || mob instanceof PolarBear || mob instanceof Drowned)) {
                        vertical = Math.max(vertical, profile.jumpVelocity() * 0.85);
                    }
                    Vec3 targetVel = new Vec3(
                            moveDir.x * profile.moveSpeed() * moveScale,
                            vertical,
                            moveDir.z * profile.moveSpeed() * moveScale
                    );
                    mob.setDeltaMovement(mob.getDeltaMovement().lerp(targetVel, 0.45));
                } else {
                    mob.setNoGravity(false);
                    double landSpeed = (mob instanceof Turtle ? 0.12
                            : (mob instanceof Frog ? 0.25
                            : (mob instanceof PolarBear ? 0.28 : 0.22))) * moveScale;
                    applyGroundVelocity(mob, moveDir, landSpeed, profile.jumpVelocity(), 0.0, input.jump(),
                            mob instanceof Frog || mob instanceof PolarBear || mob instanceof Drowned);
                }
            }
            case LAVA_STRIDER -> {
                mob.setNoGravity(false);
                if (mob instanceof MagmaCube magmaCube) {
                    boolean inLava = magmaCube.isInLava();
                    double speed = profile.moveSpeed() * slimeScale;
                    double jumpVel = (inLava ? 0.58 : profile.jumpVelocity()) * slimeScale;
                    boolean hasMove = Math.abs(input.forward()) > 0.1f || Math.abs(input.strafe()) > 0.1f;
                    boolean autoHop = magmaCube.onGround() && hasMove;
                    applyGroundVelocity(mob, moveDir, speed, jumpVel, 0.0, input.jump() || autoHop, true);
                    if (inLava && input.jump()) {
                        Vec3 vel = magmaCube.getDeltaMovement();
                        magmaCube.setDeltaMovement(vel.x, Math.max(vel.y, 0.36), vel.z);
                    }
                    if (autoHop) {
                        magmaCube.targetSquish = -0.35f;
                    }
                } else {
                    boolean warm = mob instanceof Strider strider && !strider.isSuffocating();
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
                if (mob instanceof Slime slime) {
                    boolean hasMove = Math.abs(input.forward()) > 0.1f || Math.abs(input.strafe()) > 0.1f;
                    boolean autoHop = slime.onGround() && hasMove;
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed() * slimeScale,
                            profile.jumpVelocity() * slimeScale, 0.0, input.jump() || autoHop, true);
                    if (autoHop) {
                        slime.targetSquish = -0.35f;
                    }
                } else if (mob instanceof Spider spider) {
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed(), profile.jumpVelocity(), 0.0, input.jump(), true);
                    boolean pushingWall = spider.horizontalCollision && (Math.abs(input.forward()) > 0.1f || input.jump());
                    spider.setClimbing(pushingWall);
                    if (pushingWall) {
                        Vec3 vel = spider.getDeltaMovement();
                        spider.setDeltaMovement(vel.x, input.sneak() ? -0.15 : 0.28, vel.z);
                    }
                } else {
                    boolean drawingProjectile = (mob instanceof AbstractSkeleton
                            || mob instanceof Piglin
                            || mob instanceof Pillager
                            || mob instanceof Warden)
                            && comp.getAbilityStateTicks() > 0;
                    double drawSlow = drawingProjectile ? 0.45 : 1.0;
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed() * drawSlow, profile.jumpVelocity(), 0.0, input.jump(), true);
                }
            }
            case GROUND_HEAVY -> {
                if (mob instanceof Shulker) {
                    mob.setNoGravity(false);
                    mob.setJumping(false);
                    mob.setDeltaMovement(Vec3.ZERO);
                } else {
                    mob.setNoGravity(false);
                    mob.setJumping(false);
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed(), 0.0, 0.0, input.jump(), false);
                }
            }
        }
        mob.hasImpulse = true;
    }

    public static void applyGroundVelocity(
            Mob mob,
            Vec3 moveDir,
            double groundSpeed,
            double jumpVel,
            double maxGlideFallSpeed,
            boolean jumpPressed,
            boolean allowGroundJumpAnim
    ) {
        mob.setJumping(allowGroundJumpAnim && jumpPressed && mob.onGround());
        Vec3 vel = mob.getDeltaMovement();
        double nextY = vel.y;
        // Skeleton horses walk naturally along riverbeds without forced buoyancy unless the pilot jumps.
        if (mob instanceof SkeletonHorse && mob.isInWater()) {
            if (jumpPressed) {
                nextY = mob.onGround() ? Math.max(vel.y, jumpVel * 0.72) : Math.max(vel.y, 0.20);
            } else {
                nextY = Math.min(vel.y, 0.02);
            }
        } else if (jumpPressed) {
            if (mob.isInWater() || mob.isInLava()) {
                nextY = Math.max(vel.y, 0.14);
            } else if (jumpVel > 0.0 && mob.onGround()) {
                nextY = jumpVel;
            }
        }
        if (maxGlideFallSpeed > 0.0 && !mob.onGround() && nextY < -maxGlideFallSpeed) {
            nextY = -maxGlideFallSpeed;
        }

        double targetX = moveDir.x * groundSpeed;
        double targetZ = moveDir.z * groundSpeed;
        double horizSq = vel.x * vel.x + vel.z * vel.z;
        // Preserve momentum above walk speed so pounces, rams, and leaps glide cleanly across ticks.
        if (horizSq > groundSpeed * groundSpeed * 1.35) {
            double keep = mob.onGround() ? 0.78 : 0.90;
            mob.setDeltaMovement(
                    Mth.lerp(1.0 - keep, vel.x, targetX),
                    nextY,
                    Mth.lerp(1.0 - keep, vel.z, targetZ)
            );
        } else {
            mob.setDeltaMovement(targetX, nextY, targetZ);
        }
    }
}
