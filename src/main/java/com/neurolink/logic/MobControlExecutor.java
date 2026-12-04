package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.CreeperEntityAccessor;
import com.neurolink.mixin.IronGolemEntityAccessor;
import net.minecraft.block.BlockState;
import net.minecraft.block.Fertilizable;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.CaveSpiderEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MagmaCubeEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.SkeletonHorseEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.entity.passive.BeeEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.DolphinEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.passive.FoxEntity;
import net.minecraft.entity.passive.FrogEntity;
import net.minecraft.entity.passive.GlowSquidEntity;
import net.minecraft.entity.passive.GoatEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.MooshroomEntity;
import net.minecraft.entity.passive.OcelotEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.PufferfishEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.SnowGolemEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.passive.StriderEntity;
import net.minecraft.entity.passive.TadpoleEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.LlamaSpitEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Executes direct movement, flight, aquatic swimming, lava traversal, and active abilities on possessed mobs
 * driven by {@link ProjectionMobRegistry} profiles and client input packets.
 */
public final class MobControlExecutor {
    public static final int GOLEM_ATTACK_COOLDOWN_TICKS = 24;   // 1.2s
    public static final int CREEPER_CHARGE_MAX_TICKS = 30;      // 1.5s
    private static final int AXOLOTL_PLAY_DEAD_TICKS = 50;      // 2.5s
    private static final int TURTLE_SHELL_TICKS = 60;           // 3.0s
    private static final int PUFFERFISH_PUFF_TICKS = 60;        // 3.0s
    private static final int SNIFFER_DIG_TICKS = 40;            // 2.0s
    private static final int PANDA_ROLL_TICKS = 40;             // 2.0s
    private static final int POLAR_BEAR_WARNING_TICKS = 20;     // 1.0s

    private static final SoundEvent[] PARROT_CHIRPS = {
            SoundEvents.ENTITY_PARROT_AMBIENT,
            SoundEvents.ENTITY_PARROT_IMITATE_CREEPER,
            SoundEvents.ENTITY_PARROT_IMITATE_SKELETON,
            SoundEvents.ENTITY_PARROT_IMITATE_ZOMBIE,
            SoundEvents.ENTITY_PARROT_IMITATE_PHANTOM
    };

    private static final Map<UUID, ControlInput> LATEST_INPUTS = new ConcurrentHashMap<>();

    private MobControlExecutor() {
    }

    public record ControlInput(
            float forward,
            float strafe,
            boolean jump,
            boolean sneak,
            float yaw,
            float pitch,
            boolean abilityHeld,
            boolean attackPressed
    ) {
        public static final ControlInput ZERO = new ControlInput(0, 0, false, false, 0, 0, false, false);
    }

    public static void acceptClientInput(ServerPlayerEntity player, ControlInput input) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.isProjecting()) {
            return;
        }
        ControlInput prev = LATEST_INPUTS.get(player.getUuid());
        boolean pendingAttack = input.attackPressed || (prev != null && prev.attackPressed);
        LATEST_INPUTS.put(player.getUuid(), new ControlInput(
                MathHelper.clamp(input.forward, -1.0f, 1.0f),
                MathHelper.clamp(input.strafe, -1.0f, 1.0f),
                input.jump,
                input.sneak,
                input.yaw,
                MathHelper.clamp(input.pitch, -90.0f, 90.0f),
                input.abilityHeld,
                pendingAttack
        ));
    }

    public static void clearInput(UUID playerUuid) {
        LATEST_INPUTS.remove(playerUuid);
    }

    /**
     * Normalizes resting/roosting/sitting mob poses upon entering consciousness projection.
     */
    public static void onStartControl(MobEntity mob) {
        if (mob instanceof BatEntity bat) {
            bat.setRoosting(false);
        } else if (mob instanceof CatEntity cat) {
            cat.setSitting(false);
            cat.setInSittingPose(false);
            cat.setInSleepingPose(false);
        } else if (mob instanceof WolfEntity wolf) {
            wolf.setSitting(false);
            wolf.setInSittingPose(false);
        } else if (mob instanceof ParrotEntity parrot) {
            parrot.setSitting(false);
            parrot.setInSittingPose(false);
        } else if (mob instanceof FoxEntity fox) {
            fox.setSitting(false);
        } else if (mob instanceof AxolotlEntity axolotl) {
            axolotl.setPlayingDead(false);
        } else if (mob instanceof SnifferEntity sniffer) {
            sniffer.startState(SnifferEntity.State.IDLING);
        } else if (mob instanceof CamelEntity camel) {
            if (camel.isSitting()) {
                camel.startStanding();
            }
        } else if (mob instanceof PandaEntity panda) {
            panda.setSitting(false);
            panda.setPlaying(false);
        } else if (mob instanceof PolarBearEntity polarBear) {
            polarBear.setWarning(false);
        } else if (mob instanceof VillagerEntity villager) {
            if (villager.isSleeping()) {
                villager.wakeUp();
            }
        }
    }

    /**
     * Restores gravity and clears transient possessed poses/fuses/inflation states on disconnect.
     */
    public static void onEndControl(MobEntity mob) {
        if (mob == null) {
            return;
        }
        mob.setNoGravity(false);
        if (mob instanceof CreeperEntity creeper) {
            creeper.setFuseSpeed(-1);
        } else if (mob instanceof AxolotlEntity axolotl) {
            axolotl.setPlayingDead(false);
        } else if (mob instanceof PufferfishEntity pufferfish) {
            pufferfish.setPuffState(0);
        } else if (mob instanceof SnifferEntity sniffer) {
            sniffer.startState(SnifferEntity.State.IDLING);
        } else if (mob instanceof CamelEntity camel) {
            camel.setDashing(false);
        } else if (mob instanceof PandaEntity panda) {
            panda.setPlaying(false);
        } else if (mob instanceof PolarBearEntity polarBear) {
            polarBear.setWarning(false);
        } else if (mob instanceof SpiderEntity spider) {
            spider.setClimbingWall(false);
        } else if (mob instanceof AbstractSkeletonEntity skeleton) {
            skeleton.clearActiveItem();
            skeleton.setAttacking(false);
        }
    }

    public static void tickMobControl(ServerPlayerEntity player, PlayerNeuralComponent comp, MobEntity mob) {
        ControlInput raw = LATEST_INPUTS.getOrDefault(player.getUuid(), ControlInput.ZERO);
        LATEST_INPUTS.put(player.getUuid(), new ControlInput(
                raw.forward, raw.strafe, raw.jump, raw.sneak, raw.yaw, raw.pitch, raw.abilityHeld, false
        ));

        mob.setYaw(raw.yaw);
        mob.setBodyYaw(raw.yaw);
        mob.setHeadYaw(raw.yaw);
        mob.setPitch(raw.pitch);
        mob.setSprinting(false);

        if (mob instanceof BatEntity bat && bat.isRoosting()) {
            bat.setRoosting(false);
        }

        int cooldown = comp.getAbilityCooldownTicks();
        if (cooldown > 0) {
            comp.setAbilityCooldownTicks(cooldown - 1);
        }

        MobProfile profile = ProjectionMobRegistry.findProfile(mob).orElse(null);
        if (profile == null) {
            return;
        }

        if (handleTransientMobStates(player, comp, mob, raw)) {
            return;
        }

        if (mob instanceof CamelEntity camel
                && camel.isDashing()
                && camel.isOnGround()
                && comp.getAbilityCooldownTicks() <= profile.abilityCooldownTicks() - 8) {
            camel.setDashing(false);
        }

        applyMovement(comp, mob, profile, raw);
        tickMobAbility(player, comp, mob, profile, raw);
    }

    private static boolean handleTransientMobStates(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            MobEntity mob,
            ControlInput input
    ) {
        if (mob instanceof AxolotlEntity axolotl && axolotl.isPlayingDead()) {
            int remaining = comp.getAbilityStateTicks();
            boolean tryingToMove = Math.abs(input.forward) > 0.1f || Math.abs(input.strafe) > 0.1f || input.jump;
            if (remaining <= 1 || tryingToMove) {
                axolotl.setPlayingDead(false);
                comp.setAbilityStateTicks(0);
                return false;
            }
            comp.setAbilityStateTicks(remaining - 1);
            axolotl.setNoGravity(axolotl.isTouchingWater());
            Vec3d vel = axolotl.getVelocity();
            axolotl.setVelocity(vel.x * 0.6, axolotl.isTouchingWater() ? 0.0 : vel.y, vel.z * 0.6);
            axolotl.velocityDirty = true;
            return true;
        }

        if (mob instanceof SnifferEntity sniffer && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            if (sniffer.getWorld() instanceof ServerWorld sw) {
                BlockPos belowPos = sniffer.getBlockPos().down();
                BlockState soilState = sw.getBlockState(belowPos);
                if (remaining % 5 == 0 && !soilState.isAir()) {
                    Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
                    sw.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, soilState),
                            sniffer.getX() + look.x * 0.9, sniffer.getY() + 0.15, sniffer.getZ() + look.z * 0.9,
                            5, 0.25, 0.08, 0.25, 0.05);
                }
                if (remaining == 1) {
                    completeSnifferDig(sw, sniffer, input);
                }
            }
            Vec3d vel = sniffer.getVelocity();
            sniffer.setVelocity(vel.x * 0.35, vel.y, vel.z * 0.35);
            sniffer.velocityDirty = true;
            return true;
        }

        if (mob instanceof TurtleEntity turtle && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            turtle.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6, 1, true, false));
        } else if (mob instanceof PufferfishEntity puffer) {
            int remaining = comp.getAbilityStateTicks();
            if (remaining > 0) {
                comp.setAbilityStateTicks(remaining - 1);
                puffer.setPuffState(2);
                if (remaining % 12 == 0 && puffer.getWorld() instanceof ServerWorld sw) {
                    applyPufferfishThorns(sw, puffer);
                }
                if (remaining == 1) {
                    puffer.setPuffState(0);
                    if (puffer.getWorld() instanceof ServerWorld sw) {
                        sw.playSound(null, puffer.getBlockPos(), SoundEvents.ENTITY_PUFFER_FISH_BLOW_OUT,
                                SoundCategory.NEUTRAL, 0.7f, 1.0f);
                    }
                }
            }
        } else if (mob instanceof PandaEntity panda && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            panda.setSitting(false);
            panda.setPlaying(remaining > 1);
            panda.fallDistance *= 0.6f;

            Vec3d forwardDir = Vec3d.fromPolar(0.0f, input.yaw).normalize();
            Vec3d vel = panda.getVelocity();
            double nextY = (input.jump && panda.isOnGround()) ? 0.40 : vel.y;
            panda.setVelocity(forwardDir.x * 0.56, nextY, forwardDir.z * 0.56);
            panda.velocityDirty = true;

            if (panda.getWorld() instanceof ServerWorld sw) {
                if (remaining % 4 == 0) {
                    sw.spawnParticles(ParticleTypes.CLOUD, panda.getX(), panda.getY() + 0.3, panda.getZ(),
                            3, 0.25, 0.15, 0.25, 0.02);
                }
                if (remaining % 8 == 0) {
                    applyPandaRollImpact(player, sw, panda, forwardDir);
                }
            }
            return true;
        } else if (mob instanceof PolarBearEntity polarBear && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            polarBear.setWarning(remaining > 1);
        }
        return false;
    }

    private static void completeSnifferDig(ServerWorld sw, SnifferEntity sniffer, ControlInput input) {
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d dropPos = sniffer.getPos().add(look.x * 1.1, 0.25, look.z * 1.1);
        ItemStack seed = sw.random.nextBoolean()
                ? new ItemStack(Items.TORCHFLOWER_SEEDS)
                : new ItemStack(Items.PITCHER_POD);
        ItemEntity itemEntity = new ItemEntity(sw, dropPos.x, dropPos.y, dropPos.z, seed);
        itemEntity.setToDefaultPickupDelay();
        sw.spawnEntity(itemEntity);
        sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_DIGGING_STOP,
                SoundCategory.NEUTRAL, 0.9f, 1.0f);
        sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_DROP_SEED,
                SoundCategory.NEUTRAL, 0.9f, 1.0f);
        sniffer.startState(SnifferEntity.State.IDLING);
    }

    private static void applyPufferfishThorns(ServerWorld sw, PufferfishEntity puffer) {
        Box spikeBox = puffer.getBoundingBox().expand(1.65);
        for (HostileEntity hostile : sw.getEntitiesByClass(HostileEntity.class, spikeBox, Entity::isAlive)) {
            hostile.damage(puffer.getDamageSources().mobAttack(puffer), 1.5f);
            hostile.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 60, 0));
            Vec3d push = hostile.getPos().subtract(puffer.getPos());
            if (push.lengthSquared() > 1.0E-4) {
                Vec3d dir = push.normalize();
                hostile.addVelocity(dir.x * 0.35, 0.16, dir.z * 0.35);
                hostile.velocityDirty = true;
            }
        }
    }

    private static void applyMovement(
            PlayerNeuralComponent comp,
            MobEntity mob,
            MobProfile profile,
            ControlInput input
    ) {
        Vec3d lookHorizontal = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d right = new Vec3d(-lookHorizontal.z, 0.0, lookHorizontal.x);
        Vec3d moveDir = lookHorizontal.multiply(input.forward).subtract(right.multiply(input.strafe));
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
                double vertical = (input.jump ? profile.verticalSpeed() : 0.0)
                        - (input.sneak ? profile.verticalSpeed() : 0.0);
                Vec3d targetVel = new Vec3d(
                        moveDir.x * profile.moveSpeed(),
                        vertical,
                        moveDir.z * profile.moveSpeed()
                );
                // Preserve momentum briefly during Phantom dive swoops so dives punch cleanly through the air.
                double lerpFactor = (mob instanceof PhantomEntity
                        && mob.getVelocity().lengthSquared() > profile.moveSpeed() * profile.moveSpeed() * 1.8)
                        ? 0.14
                        : 0.45;
                mob.setVelocity(mob.getVelocity().lerp(targetVel, lerpFactor));
            }
            case AQUATIC_3D -> {
                if (mob.isTouchingWater()) {
                    mob.setNoGravity(true);
                    mob.fallDistance = 0.0f;
                    double vertical = (input.jump ? profile.verticalSpeed() : 0.0)
                            - (input.sneak ? profile.verticalSpeed() : 0.0);
                    if (input.jump && !mob.isSubmergedInWater()) {
                        vertical = Math.max(vertical, profile.jumpVelocity());
                    }
                    Vec3d targetVel = new Vec3d(
                            moveDir.x * profile.moveSpeed(),
                            vertical,
                            moveDir.z * profile.moveSpeed()
                    );
                    mob.setVelocity(mob.getVelocity().lerp(targetVel, 0.45));
                } else {
                    mob.setNoGravity(false);
                    double flopSpeed = mob instanceof DolphinEntity ? 0.09 : 0.06;
                    double flopJump = mob instanceof DolphinEntity ? 0.34 : 0.22;
                    applyGroundVelocity(mob, moveDir, flopSpeed, flopJump, 0.0, input.jump, false);
                }
            }
            case AMPHIBIOUS_3D -> {
                double shellScale = (mob instanceof TurtleEntity && comp.getAbilityStateTicks() > 0) ? 0.45 : 1.0;
                if (mob.isTouchingWater()) {
                    mob.setNoGravity(true);
                    mob.fallDistance = 0.0f;
                    double vertical = (input.jump ? profile.verticalSpeed() : 0.0)
                            - (input.sneak ? profile.verticalSpeed() : 0.0);
                    if (input.jump && !mob.isSubmergedInWater()
                            && (mob instanceof FrogEntity || mob instanceof PolarBearEntity || mob instanceof DrownedEntity)) {
                        vertical = Math.max(vertical, profile.jumpVelocity() * 0.85);
                    }
                    Vec3d targetVel = new Vec3d(
                            moveDir.x * profile.moveSpeed() * shellScale,
                            vertical,
                            moveDir.z * profile.moveSpeed() * shellScale
                    );
                    mob.setVelocity(mob.getVelocity().lerp(targetVel, 0.45));
                } else {
                    mob.setNoGravity(false);
                    double landSpeed = (mob instanceof TurtleEntity ? 0.12
                            : (mob instanceof FrogEntity ? 0.25
                            : (mob instanceof PolarBearEntity ? 0.28 : 0.22))) * shellScale;
                    applyGroundVelocity(mob, moveDir, landSpeed, profile.jumpVelocity(), 0.0, input.jump,
                            mob instanceof FrogEntity || mob instanceof PolarBearEntity || mob instanceof DrownedEntity);
                }
            }
            case LAVA_STRIDER -> {
                mob.setNoGravity(false);
                if (mob instanceof MagmaCubeEntity magmaCube) {
                    boolean inLava = magmaCube.isInLava();
                    double speed = profile.moveSpeed() * slimeScale;
                    double jumpVel = (inLava ? 0.58 : profile.jumpVelocity()) * slimeScale;
                    boolean hasMove = Math.abs(input.forward) > 0.1f || Math.abs(input.strafe) > 0.1f;
                    boolean autoHop = magmaCube.isOnGround() && hasMove;
                    applyGroundVelocity(mob, moveDir, speed, jumpVel, 0.0, input.jump || autoHop, true);
                    if (inLava && input.jump) {
                        Vec3d vel = magmaCube.getVelocity();
                        magmaCube.setVelocity(vel.x, Math.max(vel.y, 0.36), vel.z);
                    }
                    if (autoHop) {
                        magmaCube.targetStretch = -0.35f;
                    }
                } else {
                    boolean warm = mob instanceof StriderEntity strider && !strider.isCold();
                    double striderSpeed = warm ? profile.moveSpeed() : 0.16;
                    applyGroundVelocity(mob, moveDir, striderSpeed, profile.jumpVelocity(), 0.0, input.jump, true);
                }
            }
            case GROUND_GLIDE -> {
                mob.setNoGravity(false);
                mob.fallDistance = 0.0f;
                applyGroundVelocity(mob, moveDir, profile.moveSpeed(), profile.jumpVelocity(), profile.verticalSpeed(), input.jump, true);
            }
            case GROUND_AGILE -> {
                mob.setNoGravity(false);
                if (mob instanceof SlimeEntity slime) {
                    boolean hasMove = Math.abs(input.forward) > 0.1f || Math.abs(input.strafe) > 0.1f;
                    boolean autoHop = slime.isOnGround() && hasMove;
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed() * slimeScale,
                            profile.jumpVelocity() * slimeScale, 0.0, input.jump || autoHop, true);
                    if (autoHop) {
                        slime.targetStretch = -0.35f;
                    }
                } else if (mob instanceof SpiderEntity spider) {
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed(), profile.jumpVelocity(), 0.0, input.jump, true);
                    boolean pushingWall = spider.horizontalCollision && (Math.abs(input.forward) > 0.1f || input.jump);
                    spider.setClimbingWall(pushingWall);
                    if (pushingWall) {
                        Vec3d vel = spider.getVelocity();
                        spider.setVelocity(vel.x, input.sneak ? -0.15 : 0.28, vel.z);
                    }
                } else {
                    double drawSlow = (mob instanceof AbstractSkeletonEntity && comp.getAbilityStateTicks() > 0) ? 0.45 : 1.0;
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed() * drawSlow, profile.jumpVelocity(), 0.0, input.jump, true);
                }
            }
            case GROUND_HEAVY -> {
                mob.setNoGravity(false);
                mob.setJumping(false);
                applyGroundVelocity(mob, moveDir, profile.moveSpeed(), 0.0, 0.0, input.jump, false);
            }
        }
        mob.velocityDirty = true;
    }

    private static void applyGroundVelocity(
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

    private static void tickMobAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            MobEntity mob,
            MobProfile profile,
            ControlInput input
    ) {
        if (mob instanceof AllayEntity allay) {
            tickAllayVacuum(allay, input);
            return;
        }
        if (mob instanceof CreeperEntity creeper) {
            tickCreeper(player, comp, creeper, input);
            return;
        }
        if (mob instanceof IronGolemEntity golem) {
            if (input.attackPressed && comp.getAbilityCooldownTicks() <= 0) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performGolemSlam(player, golem);
            }
            return;
        }
        if (mob instanceof AbstractSkeletonEntity skeleton
                && (skeleton instanceof SkeletonEntity || skeleton instanceof StrayEntity)
                && (skeleton.getMainHandStack().getItem() instanceof BowItem
                || skeleton.getOffHandStack().getItem() instanceof BowItem)) {
            handleSkeletonBowControl(player, comp, skeleton, input);
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }

        boolean rmbTriggered = input.abilityHeld;
        boolean actionTriggered = rmbTriggered || input.attackPressed;

        if (mob instanceof BeeEntity bee && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performBeePollination(bee);
        } else if (mob instanceof ParrotEntity parrot && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performParrotChirp(parrot);
        } else if (mob instanceof ChickenEntity chicken && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performChickenFlutter(chicken, input);
        } else if (mob instanceof CatEntity cat && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performCatDash(cat, input, SoundEvents.ENTITY_CAT_PURREOW);
        } else if (mob instanceof OcelotEntity ocelot && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performCatDash(ocelot, input, SoundEvents.ENTITY_OCELOT_AMBIENT);
        } else if (mob instanceof RabbitEntity rabbit && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performRabbitLeap(rabbit, input);
        } else if (mob instanceof FoxEntity fox && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performPredatorBitePounce(player, fox, input, 0.62, 0.54, SoundEvents.ENTITY_FOX_BITE);
        } else if (mob instanceof WolfEntity wolf && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performPredatorBitePounce(player, wolf, input, 0.68, 0.26, SoundEvents.ENTITY_WOLF_GROWL);
        } else if (mob instanceof LlamaEntity llama && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performLlamaSpit(llama, input);
        } else if (mob instanceof GoatEntity goat && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performGoatRam(player, goat, input);
        } else if (mob instanceof SnifferEntity sniffer && rmbTriggered) {
            tryStartSnifferDig(comp, sniffer, profile);
        } else if (mob instanceof StriderEntity strider && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performStriderStride(strider, input);
        } else if (mob instanceof FrogEntity frog && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performFrogTongue(player, frog, input);
        } else if (mob instanceof TurtleEntity turtle && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(TURTLE_SHELL_TICKS);
            if (turtle.getWorld() instanceof ServerWorld sw) {
                sw.playSound(null, turtle.getBlockPos(), SoundEvents.ENTITY_TURTLE_AMBIENT_LAND,
                        SoundCategory.NEUTRAL, 0.9f, 0.85f);
            }
        } else if (mob instanceof PufferfishEntity puffer && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(PUFFERFISH_PUFF_TICKS);
            puffer.setPuffState(2);
            if (puffer.getWorld() instanceof ServerWorld sw) {
                sw.playSound(null, puffer.getBlockPos(), SoundEvents.ENTITY_PUFFER_FISH_BLOW_UP,
                        SoundCategory.NEUTRAL, 0.95f, 1.0f);
            }
        } else if (mob instanceof SquidEntity squid && rmbTriggered && squid.isTouchingWater()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performSquidInkDash(squid, input);
        } else if (mob instanceof DolphinEntity dolphin && rmbTriggered && dolphin.isTouchingWater()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performWaterSurge(dolphin, input, 1.05, 14, SoundEvents.ENTITY_DOLPHIN_SPLASH);
        } else if (mob instanceof FishEntity fish && rmbTriggered && fish.isTouchingWater()) {
            // Covers TadpoleEntity, CodEntity, SalmonEntity, and TropicalFishEntity
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performWaterSurge(fish, input, 0.92, 8, SoundEvents.ENTITY_DOLPHIN_SWIM);
        } else if (mob instanceof AxolotlEntity axolotl && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performAxolotlPlayDead(comp, axolotl);
        } else if (mob instanceof CamelEntity camel && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performCamelDash(camel, input);
        } else if (mob instanceof SkeletonHorseEntity skeletonHorse && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performEquineLeap(
                    skeletonHorse,
                    input,
                    0.96,
                    0.56,
                    skeletonHorse.isTouchingWater()
                            ? SoundEvents.ENTITY_SKELETON_HORSE_JUMP_WATER
                            : SoundEvents.ENTITY_SKELETON_HORSE_AMBIENT
            );
        } else if (mob instanceof AbstractHorseEntity horse && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performEquineLeap(horse, input, 0.92, 0.62, SoundEvents.ENTITY_HORSE_JUMP);
        } else if (mob instanceof PandaEntity panda && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(PANDA_ROLL_TICKS);
            panda.setSitting(false);
            panda.setPlaying(true);
            Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
            panda.setVelocity(look.x * 0.56, Math.max(panda.getVelocity().y, 0.14), look.z * 0.56);
            panda.velocityDirty = true;
            if (panda.getWorld() instanceof ServerWorld sw) {
                sw.playSound(null, panda.getBlockPos(), SoundEvents.ENTITY_PANDA_PRE_SNEEZE,
                        SoundCategory.NEUTRAL, 0.95f, 1.0f);
            }
        } else if (mob instanceof PolarBearEntity polarBear && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(POLAR_BEAR_WARNING_TICKS);
            performPolarBearSlam(player, polarBear);
        } else if (mob instanceof SnowGolemEntity snowGolem && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performSnowGolemShoot(snowGolem, input);
        } else if (mob instanceof MooshroomEntity mooshroom && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performLivestockHop(mooshroom, input, SoundEvents.ENTITY_COW_AMBIENT, ParticleTypes.MYCELIUM, 1.15f);
        } else if (mob instanceof CowEntity cow && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performLivestockHop(cow, input, SoundEvents.ENTITY_COW_AMBIENT, ParticleTypes.CLOUD, 1.0f);
        } else if (mob instanceof SheepEntity sheep && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performLivestockHop(sheep, input, SoundEvents.ENTITY_SHEEP_AMBIENT, ParticleTypes.CLOUD, 1.05f);
        } else if (mob instanceof PigEntity pig && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performLivestockHop(pig, input, SoundEvents.ENTITY_PIG_AMBIENT, ParticleTypes.HAPPY_VILLAGER, 1.1f);
        } else if (mob instanceof MerchantEntity merchant && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            performVillagerGreet(merchant);
        } else if (mob instanceof DrownedEntity drowned) {
            if (rmbTriggered) {
                if (drowned.getMainHandStack().isOf(Items.TRIDENT)) {
                    comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                    performDrownedTrident(drowned, input);
                } else {
                    comp.setAbilityCooldownTicks(30);
                    performAquaRush(player, drowned, input);
                }
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(14);
                performMeleeStrike(player, drowned, 2.1, 1.2, 0.34, SoundEvents.ENTITY_DROWNED_HURT);
            }
        } else if (mob instanceof ZombieEntity zombie) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performLungeAttack(player, zombie, input, 0.72, 0.22, 2.2, SoundEvents.ENTITY_ZOMBIE_AMBIENT);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(15);
                performMeleeStrike(player, zombie, 2.1, 1.25, 0.36, SoundEvents.ENTITY_ZOMBIE_AMBIENT);
            }
        } else if (mob instanceof AbstractSkeletonEntity skeleton
                && (skeleton instanceof SkeletonEntity || skeleton instanceof StrayEntity)) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(24);
                performLungeAttack(player, skeleton, input, 0.68, 0.22, 2.1, SoundEvents.ENTITY_SKELETON_AMBIENT);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(14);
                performMeleeStrike(player, skeleton, 2.1, 1.25, 0.45, SoundEvents.ENTITY_SKELETON_HURT);
            }
        } else if (mob instanceof SpiderEntity spider) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performLungeAttack(player, spider, input, 0.86, 0.34, 2.2, SoundEvents.ENTITY_SPIDER_AMBIENT);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(12);
                performMeleeStrike(player, spider, 2.0, 1.2, 0.32, SoundEvents.ENTITY_SPIDER_AMBIENT);
            }
        } else if (mob instanceof SlimeEntity slime) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performSlimeHeavyStomp(player, slime, input);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(15);
                double sizeReach = 1.8 + slime.getSize() * 0.25;
                performSlimeCrush(player, slime, sizeReach, 1.1 + slime.getSize() * 0.22, false);
            }
        } else if (mob instanceof EndermanEntity enderman) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(performEndermanBlink(player, enderman, input)
                        ? profile.abilityCooldownTicks()
                        : 4);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(16);
                performMeleeStrike(player, enderman, 2.4, 1.35, 0.44, SoundEvents.ENTITY_ENDERMAN_AMBIENT);
            }
        } else if (mob instanceof PhantomEntity phantom) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performPhantomSwoop(player, phantom, input);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(14);
                performMeleeStrike(player, phantom, 2.2, 1.3, 0.35, SoundEvents.ENTITY_PHANTOM_BITE);
            }
        }
    }

    private static void tickAllayVacuum(AllayEntity allay, ControlInput input) {
        if (!input.abilityHeld || !(allay.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }
        Box vacuumBox = allay.getBoundingBox().expand(4.0);
        List<ItemEntity> items = serverWorld.getEntitiesByClass(ItemEntity.class, vacuumBox, Entity::isAlive);
        Vec3d anchor = allay.getPos().add(0.0, 0.25, 0.0);
        for (ItemEntity item : items) {
            Vec3d pull = anchor.subtract(item.getPos());
            double dist = pull.length();
            if (dist > 0.35) {
                Vec3d step = pull.normalize().multiply(Math.min(0.42, 0.16 + dist * 0.1));
                item.setVelocity(item.getVelocity().multiply(0.3).add(step));
                item.velocityDirty = true;
            }
            item.setPickupDelay(2);
        }
        if (allay.age % 5 == 0) {
            serverWorld.spawnParticles(ParticleTypes.SCULK_SOUL, anchor.x, anchor.y, anchor.z,
                    3, 0.8, 0.4, 0.8, 0.01);
        }
        if (allay.age % 12 == 0) {
            serverWorld.playSound(null, allay.getBlockPos(), SoundEvents.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM,
                    SoundCategory.PLAYERS, 0.55f, 1.35f);
        }
    }

    private static void performBeePollination(BeeEntity bee) {
        if (!(bee.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        BlockPos center = bee.getBlockPos();
        int grown = 0;
        for (BlockPos pos : BlockPos.iterate(center.add(-2, -2, -2), center.add(2, 1, 2))) {
            BlockState state = sw.getBlockState(pos);
            if (state.getBlock() instanceof Fertilizable fertilizable
                    && fertilizable.isFertilizable(sw, pos, state, false)
                    && fertilizable.canGrow(sw, sw.random, pos, state)) {
                fertilizable.grow(sw, sw.random, pos, state);
                sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER,
                        pos.getX() + 0.5, pos.getY() + 0.65, pos.getZ() + 0.5,
                        4, 0.25, 0.2, 0.25, 0.02);
                grown++;
                if (grown >= 3) {
                    break;
                }
            }
        }
        sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, bee.getX(), bee.getY() + 0.2, bee.getZ(),
                4, 0.35, 0.2, 0.35, 0.02);
        sw.playSound(null, center, SoundEvents.ENTITY_BEE_POLLINATE, SoundCategory.NEUTRAL, 0.8f, 1.1f);
    }

    private static void performParrotChirp(ParrotEntity parrot) {
        if (!(parrot.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        SoundEvent sound = PARROT_CHIRPS[sw.random.nextInt(PARROT_CHIRPS.length)];
        sw.playSound(null, parrot.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.9f, 1.15f);
        sw.spawnParticles(ParticleTypes.NOTE, parrot.getX(), parrot.getEyeY() + 0.2, parrot.getZ(),
                4, 0.3, 0.2, 0.3, 0.5);
    }

    private static void performChickenFlutter(ChickenEntity chicken, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d cur = chicken.getVelocity();
        chicken.setVelocity(cur.x + lookHoriz.x * 0.28, Math.max(cur.y, 0.46), cur.z + lookHoriz.z * 0.28);
        chicken.velocityDirty = true;
        chicken.fallDistance = 0.0f;
        if (chicken.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, chicken.getX(), chicken.getY() + 0.15, chicken.getZ(),
                    5, 0.22, 0.08, 0.22, 0.03);
            sw.playSound(null, chicken.getBlockPos(), SoundEvents.ENTITY_CHICKEN_AMBIENT,
                    SoundCategory.NEUTRAL, 0.85f, 1.3f);
        }
    }

    private static void performCatDash(MobEntity feline, ControlInput input, SoundEvent sound) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        feline.setVelocity(lookHoriz.x * 0.78, Math.max(feline.getVelocity().y, 0.28), lookHoriz.z * 0.78);
        feline.velocityDirty = true;
        feline.fallDistance = 0.0f;
        if (feline.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, feline.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, 1.15f);
        }
    }

    private static void performRabbitLeap(RabbitEntity rabbit, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        rabbit.setVelocity(lookHoriz.x * 0.56, Math.max(rabbit.getVelocity().y, 0.60), lookHoriz.z * 0.56);
        rabbit.velocityDirty = true;
        rabbit.startJump();
        if (rabbit.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, rabbit.getBlockPos(), SoundEvents.ENTITY_RABBIT_JUMP,
                    SoundCategory.NEUTRAL, 0.85f, 1.1f);
        }
    }

    private static void performPredatorBitePounce(
            ServerPlayerEntity player,
            MobEntity predator,
            ControlInput input,
            double fwdSpeed,
            double upVel,
            SoundEvent sound
    ) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        predator.setVelocity(lookHoriz.x * fwdSpeed, Math.max(predator.getVelocity().y, upVel), lookHoriz.z * fwdSpeed);
        predator.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, predator, 1.5, 1.15);
        if (target != null) {
            predator.tryAttack(target);
            target.addVelocity(lookHoriz.x * 0.35, 0.25, lookHoriz.z * 0.35);
            target.velocityDirty = true;
        }
        if (predator.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, predator.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, 1.1f);
        }
    }

    private static void performLlamaSpit(LlamaEntity llama, ControlInput input) {
        if (!(llama.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        LlamaSpitEntity spit = new LlamaSpitEntity(sw, llama);
        Vec3d muzzle = llama.getEyePos().add(look.multiply(0.8));
        spit.setPosition(muzzle.x, muzzle.y - 0.08, muzzle.z);
        spit.setVelocity(look.x, look.y, look.z, 1.5f, 3.0f);
        sw.spawnEntity(spit);
        sw.playSound(null, llama.getBlockPos(), SoundEvents.ENTITY_LLAMA_SPIT, SoundCategory.NEUTRAL, 1.0f, 1.0f);
    }

    private static void tryStartSnifferDig(PlayerNeuralComponent comp, SnifferEntity sniffer, MobProfile profile) {
        if (!(sniffer.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        BlockPos groundPos = sniffer.getBlockPos().down();
        if (!sw.getBlockState(groundPos).isIn(BlockTags.SNIFFER_DIGGABLE_BLOCK)) {
            comp.setAbilityCooldownTicks(15);
            sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_SNIFFING,
                    SoundCategory.NEUTRAL, 0.85f, 0.9f);
            return;
        }
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(SNIFFER_DIG_TICKS);
        sniffer.startState(SnifferEntity.State.DIGGING);
        sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_DIGGING,
                SoundCategory.NEUTRAL, 0.9f, 1.0f);
    }

    private static void performStriderStride(StriderEntity strider, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        double fwd = strider.isCold() ? 0.44 : 0.74;
        strider.setVelocity(lookHoriz.x * fwd, Math.max(strider.getVelocity().y, 0.24), lookHoriz.z * fwd);
        strider.velocityDirty = true;
        if (strider.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.LAVA, strider.getX(), strider.getY() + 0.1, strider.getZ(),
                    4, 0.25, 0.05, 0.25, 0.02);
            sw.playSound(null, strider.getBlockPos(), SoundEvents.ENTITY_STRIDER_HAPPY,
                    SoundCategory.NEUTRAL, 0.85f, 1.1f);
        }
    }

    private static void performFrogTongue(ServerPlayerEntity player, FrogEntity frog, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        frog.setVelocity(lookHoriz.x * 0.56, Math.max(frog.getVelocity().y, 0.46), lookHoriz.z * 0.56);
        frog.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, frog, 2.2, 1.3);
        if (frog.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, frog.getBlockPos(), SoundEvents.ENTITY_FROG_TONGUE, SoundCategory.NEUTRAL, 0.95f, 1.0f);
            if (target instanceof SlimeEntity slime && slime.getSize() == 1) {
                frog.tryAttack(slime);
                sw.playSound(null, frog.getBlockPos(), SoundEvents.ENTITY_FROG_EAT, SoundCategory.NEUTRAL, 1.0f, 1.0f);
            } else if (target != null) {
                target.damage(frog.getDamageSources().mobAttack(frog), 4.0f);
                Vec3d pull = frog.getEyePos().subtract(target.getPos());
                if (pull.lengthSquared() > 1.0E-4) {
                    Vec3d dir = pull.normalize();
                    target.addVelocity(dir.x * 0.38, 0.2, dir.z * 0.38);
                    target.velocityDirty = true;
                }
            }
        }
    }

    private static void performGoatRam(ServerPlayerEntity player, GoatEntity goat, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        goat.setVelocity(lookHoriz.x * 0.88, Math.max(goat.getVelocity().y, 0.18), lookHoriz.z * 0.88);
        goat.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, goat, 1.9, 1.35);
        if (goat.getWorld() instanceof ServerWorld sw) {
            if (target != null) {
                goat.tryAttack(target);
                target.addVelocity(lookHoriz.x * 0.95, 0.42, lookHoriz.z * 0.95);
                target.velocityDirty = true;
                sw.playSound(null, goat.getBlockPos(),
                        goat.isScreaming() ? SoundEvents.ENTITY_GOAT_SCREAMING_RAM_IMPACT : SoundEvents.ENTITY_GOAT_RAM_IMPACT,
                        SoundCategory.NEUTRAL, 1.0f, 1.0f);
            } else {
                sw.playSound(null, goat.getBlockPos(),
                        goat.isScreaming() ? SoundEvents.ENTITY_GOAT_SCREAMING_LONG_JUMP : SoundEvents.ENTITY_GOAT_LONG_JUMP,
                        SoundCategory.NEUTRAL, 0.9f, 1.0f);
            }
        }
    }

    private static void performSquidInkDash(SquidEntity squid, ControlInput input) {
        Vec3d look3d = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        squid.setVelocity(look3d.multiply(0.85));
        squid.velocityDirty = true;
        if (!(squid.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        boolean glow = squid instanceof GlowSquidEntity;
        ParticleEffect particle = glow ? ParticleTypes.GLOW_SQUID_INK : ParticleTypes.SQUID_INK;
        SoundEvent sound = glow ? SoundEvents.ENTITY_GLOW_SQUID_SQUIRT : SoundEvents.ENTITY_SQUID_SQUIRT;
        Vec3d inkOrigin = squid.getPos().subtract(look3d.multiply(0.5));
        sw.spawnParticles(particle, inkOrigin.x, inkOrigin.y + 0.3, inkOrigin.z, 18, 0.45, 0.35, 0.45, 0.08);
        sw.playSound(null, squid.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.95f, 1.0f);

        Box blindBox = squid.getBoundingBox().expand(3.5);
        for (HostileEntity hostile : sw.getEntitiesByClass(HostileEntity.class, blindBox, Entity::isAlive)) {
            hostile.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 40, 0));
        }
    }

    private static void performWaterSurge(
            MobEntity swimmer,
            ControlInput input,
            double surgeSpeed,
            int bubbleCount,
            SoundEvent sound
    ) {
        Vec3d look3d = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        swimmer.setVelocity(look3d.multiply(surgeSpeed));
        swimmer.velocityDirty = true;
        if (swimmer.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.BUBBLE, swimmer.getX(), swimmer.getY() + 0.25, swimmer.getZ(),
                    bubbleCount, 0.3, 0.22, 0.3, 0.05);
            sw.playSound(null, swimmer.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, 1.15f);
        }
    }

    private static void performAxolotlPlayDead(PlayerNeuralComponent comp, AxolotlEntity axolotl) {
        axolotl.setPlayingDead(true);
        comp.setAbilityStateTicks(AXOLOTL_PLAY_DEAD_TICKS);
        axolotl.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 60, 0));
        if (axolotl.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, axolotl.getBlockPos(), SoundEvents.ENTITY_AXOLOTL_IDLE_WATER,
                    SoundCategory.NEUTRAL, 0.9f, 1.0f);
        }
    }

    private static void performGolemSlam(ServerPlayerEntity player, IronGolemEntity golem) {
        if (!(golem.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(golem.getPitch(), golem.getYaw()).normalize();
        LivingEntity bestTarget = findClosestTargetInReach(player, golem, 2.1, 1.6);
        if (bestTarget != null) {
            golem.tryAttack(bestTarget);
            bestTarget.addVelocity(look.x * 0.45, 0.35, look.z * 0.45);
            bestTarget.velocityDirty = true;
        } else {
            ((IronGolemEntityAccessor) golem).neurolink$setAttackTicksLeft(10);
            serverWorld.sendEntityStatus(golem, EntityStatuses.PLAY_ATTACK_SOUND);
            serverWorld.playSound(null, golem.getBlockPos(), SoundEvents.ENTITY_IRON_GOLEM_ATTACK,
                    SoundCategory.NEUTRAL, 1.0f, 0.9f);
        }
    }

    private static void performCamelDash(CamelEntity camel, ControlInput input) {
        if (camel.isSitting()) {
            camel.startStanding();
        }
        camel.setDashing(true);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d vel = camel.getVelocity();
        double up = camel.isOnGround() ? 0.44 : Math.max(vel.y, 0.24);
        camel.setVelocity(look.x * 1.18, up, look.z * 1.18);
        camel.velocityDirty = true;
        if (camel.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, camel.getX(), camel.getY() + 0.3, camel.getZ(),
                    8, 0.35, 0.15, 0.35, 0.04);
            sw.playSound(null, camel.getBlockPos(), SoundEvents.ENTITY_CAMEL_DASH,
                    SoundCategory.NEUTRAL, 1.0f, 1.0f);
        }
    }

    private static void performEquineLeap(
            AbstractHorseEntity horse,
            ControlInput input,
            double horizBoost,
            double vertBoost,
            SoundEvent sound
    ) {
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d vel = horse.getVelocity();
        double up = (horse.isOnGround() || horse.isTouchingWater())
                ? vertBoost
                : Math.max(vel.y, vertBoost * 0.45);
        horse.setVelocity(look.x * horizBoost, up, look.z * horizBoost);
        horse.velocityDirty = true;
        if (horse.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, horse.getX(), horse.getY() + 0.25, horse.getZ(),
                    6, 0.28, 0.12, 0.28, 0.03);
            sw.playSound(null, horse.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.95f, 1.0f);
            sw.playSound(null, horse.getBlockPos(), SoundEvents.ENTITY_HORSE_GALLOP,
                    SoundCategory.NEUTRAL, 0.6f, 1.0f);
        }
    }

    private static void applyPandaRollImpact(
            ServerPlayerEntity player,
            ServerWorld sw,
            PandaEntity panda,
            Vec3d forwardDir
    ) {
        Box hitBox = panda.getBoundingBox().expand(0.65);
        boolean hitAny = false;
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, hitBox, Entity::isAlive)) {
            if (target == panda || target == player) {
                continue;
            }
            if (target instanceof NeuralBodyEntity body
                    && body.getOwnerUuid().map(u -> u.equals(player.getUuid())).orElse(false)) {
                continue;
            }
            target.damage(panda.getDamageSources().mobAttack(panda), 3.0f);
            target.addVelocity(forwardDir.x * 0.55, 0.26, forwardDir.z * 0.55);
            target.velocityDirty = true;
            hitAny = true;
        }
        if (hitAny) {
            sw.playSound(null, panda.getBlockPos(), SoundEvents.ENTITY_PANDA_BITE,
                    SoundCategory.NEUTRAL, 0.9f, 1.0f);
        }
    }

    private static void performPolarBearSlam(ServerPlayerEntity player, PolarBearEntity bear) {
        bear.setWarning(true);
        if (!(bear.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        sw.playSound(null, bear.getBlockPos(), SoundEvents.ENTITY_POLAR_BEAR_WARNING,
                SoundCategory.NEUTRAL, 1.0f, 0.95f);
        Vec3d look = Vec3d.fromPolar(bear.getPitch(), bear.getYaw()).normalize();
        Vec3d strikePos = bear.getEyePos().add(look.multiply(1.4));
        sw.spawnParticles(ParticleTypes.SNOWFLAKE, strikePos.x, strikePos.y - 0.3, strikePos.z,
                8, 0.35, 0.25, 0.35, 0.03);
        LivingEntity target = findClosestTargetInReach(player, bear, 2.0, 1.4);
        if (target != null) {
            bear.tryAttack(target);
            target.addVelocity(look.x * 0.40, 0.28, look.z * 0.40);
            target.velocityDirty = true;
        }
    }

    private static void performSnowGolemShoot(SnowGolemEntity golem, ControlInput input) {
        if (!(golem.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        SnowballEntity snowball = new SnowballEntity(sw, golem);
        snowball.setPosition(
                golem.getX() + look.x * 0.5,
                golem.getEyeY() - 0.1,
                golem.getZ() + look.z * 0.5
        );
        snowball.setVelocity(look.x, look.y + 0.04, look.z, 1.6f, 1.0f);
        sw.spawnEntity(snowball);
        sw.playSound(null, golem.getBlockPos(), SoundEvents.ENTITY_SNOW_GOLEM_SHOOT,
                SoundCategory.NEUTRAL, 1.0f, 0.9f + sw.random.nextFloat() * 0.2f);
    }

    private static void performLivestockHop(
            MobEntity mob,
            ControlInput input,
            SoundEvent sound,
            ParticleEffect particle,
            float pitch
    ) {
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d vel = mob.getVelocity();
        double up = mob.isOnGround() ? 0.34 : Math.max(vel.y, 0.18);
        mob.setVelocity(look.x * 0.52, up, look.z * 0.52);
        mob.velocityDirty = true;
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, pitch);
            sw.spawnParticles(particle, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    5, 0.25, 0.15, 0.25, 0.02);
        }
    }

    private static void performVillagerGreet(MerchantEntity merchant) {
        if (!(merchant.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        SoundEvent sound = merchant instanceof WanderingTraderEntity
                ? SoundEvents.ENTITY_WANDERING_TRADER_AMBIENT
                : SoundEvents.ENTITY_VILLAGER_AMBIENT;
        sw.playSound(null, merchant.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.95f, 1.0f);
        sw.spawnParticles(ParticleTypes.NOTE, merchant.getX(), merchant.getEyeY() + 0.35, merchant.getZ(),
                3, 0.22, 0.12, 0.22, 0.05);
    }

    private static void performMeleeStrike(
            ServerPlayerEntity player,
            MobEntity mob,
            double reach,
            double boxHalf,
            double knockback,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, reach, boxHalf);
        if (target != null) {
            mob.tryAttack(target);
            Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
            target.addVelocity(look.x * knockback, 0.18, look.z * knockback);
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 0.85f, 1.0f);
        }
    }

    private static void performLungeAttack(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            double horizSpeed,
            double vertLift,
            double reach,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d vel = mob.getVelocity();
        double nextY = mob.isOnGround() ? vertLift : Math.max(vel.y, vertLift * 0.6);
        mob.setVelocity(look.x * horizSpeed, nextY, look.z * horizSpeed);
        mob.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, mob, reach, 1.35);
        if (target != null) {
            mob.tryAttack(target);
            target.addVelocity(look.x * 0.48, 0.24, look.z * 0.48);
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 0.95f, 1.0f);
            sw.spawnParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    6, 0.25, 0.12, 0.25, 0.03);
        }
    }

    private static void performDrownedTrident(DrownedEntity drowned, ControlInput input) {
        if (!(drowned.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        drowned.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        TridentEntity trident = new TridentEntity(sw, drowned, drowned.getMainHandStack().copy());
        trident.pickupType = PersistentProjectileEntity.PickupPermission.CREATIVE_ONLY;
        trident.setPosition(
                drowned.getX() + look.x * 0.6,
                drowned.getEyeY() - 0.1,
                drowned.getZ() + look.z * 0.6
        );
        trident.setVelocity(look.x, look.y + 0.02, look.z, 2.2f, 1.0f);
        sw.spawnEntity(trident);
        sw.playSound(null, drowned.getBlockPos(), SoundEvents.ENTITY_DROWNED_SHOOT,
                SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    private static void performAquaRush(ServerPlayerEntity player, DrownedEntity drowned, ControlInput input) {
        drowned.swingHand(Hand.MAIN_HAND);
        Vec3d look = drowned.isTouchingWater()
                ? Vec3d.fromPolar(input.pitch, input.yaw).normalize()
                : Vec3d.fromPolar(0.0f, input.yaw).normalize();
        double speed = drowned.isTouchingWater() ? 0.95 : 0.72;
        double vy = drowned.isTouchingWater() ? look.y * speed : (drowned.isOnGround() ? 0.24 : Math.max(drowned.getVelocity().y, 0.14));
        drowned.setVelocity(look.x * speed, vy, look.z * speed);
        drowned.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, drowned, 2.2, 1.3);
        if (target != null) {
            drowned.tryAttack(target);
            target.addVelocity(look.x * 0.45, 0.22, look.z * 0.45);
            target.velocityDirty = true;
        }
        if (drowned.getWorld() instanceof ServerWorld sw) {
            ParticleEffect particle = drowned.isTouchingWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH;
            sw.spawnParticles(particle, drowned.getX(), drowned.getEyeY() * 0.5 + drowned.getY() * 0.5, drowned.getZ(),
                    10, 0.35, 0.25, 0.35, 0.05);
            sw.playSound(null, drowned.getBlockPos(), SoundEvents.ENTITY_DROWNED_AMBIENT_WATER,
                    SoundCategory.HOSTILE, 0.95f, 1.15f);
        }
    }

    private static void handleSkeletonBowControl(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            AbstractSkeletonEntity skeleton,
            ControlInput input
    ) {
        Hand bowHand = skeleton.getMainHandStack().getItem() instanceof BowItem ? Hand.MAIN_HAND : Hand.OFF_HAND;

        if (input.attackPressed && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                skeleton.clearActiveItem();
                skeleton.setAttacking(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            performMeleeStrike(player, skeleton, 2.1, 1.25, 0.48, SoundEvents.ENTITY_SKELETON_HURT);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!skeleton.isUsingItem() || skeleton.getActiveHand() != bowHand) {
                skeleton.setCurrentHand(bowHand);
            }
            skeleton.setAttacking(true);
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, 0.0f);
            skeleton.clearActiveItem();
            skeleton.setAttacking(false);
            comp.setAbilityStateTicks(0);
            if (pull >= MobFirstPersonHandMath.BOW_MIN_RELEASE_PROGRESS) {
                performSkeletonBowShot(skeleton, input, pull);
                comp.setAbilityCooldownTicks(7);
            }
        }
    }

    private static void performSkeletonBowShot(
            AbstractSkeletonEntity skeleton,
            ControlInput input,
            float pullProgress
    ) {
        if (!(skeleton.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        skeleton.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        ArrowEntity arrow = new ArrowEntity(sw, skeleton);
        arrow.pickupType = PersistentProjectileEntity.PickupPermission.DISALLOWED;
        arrow.setDamage(MobFirstPersonHandMath.computeBowArrowDamage(pullProgress));
        arrow.setCritical(pullProgress >= 1.0f);
        if (skeleton instanceof StrayEntity) {
            arrow.addEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 600, 0));
        }
        arrow.setPosition(
                skeleton.getX() + look.x * 0.6,
                skeleton.getEyeY() - 0.1,
                skeleton.getZ() + look.z * 0.6
        );
        float speed = MobFirstPersonHandMath.computeBowArrowSpeed(pullProgress);
        arrow.setVelocity(look.x, look.y + 0.03, look.z, speed, 1.0f);
        sw.spawnEntity(arrow);
        float pitch = 1.0f / (sw.getRandom().nextFloat() * 0.4f + 1.2f) + pullProgress * 0.5f;
        sw.playSound(null, skeleton.getBlockPos(), SoundEvents.ENTITY_SKELETON_SHOOT,
                SoundCategory.HOSTILE, 1.0f, pitch);
    }

    private static void performSlimeCrush(
            ServerPlayerEntity player,
            SlimeEntity slime,
            double reach,
            double boxHalf,
            boolean heavyAoe
    ) {
        if (!(slime.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        int size = MathHelper.clamp(slime.getSize(), 1, 4);
        float dmg = (slime instanceof MagmaCubeEntity ? (size + 2.0f) : Math.max(1.5f, size + 1.0f)) * (heavyAoe ? 1.35f : 1.0f);
        Vec3d look = Vec3d.fromPolar(0.0f, slime.getYaw()).normalize();

        if (heavyAoe) {
            Box aoeBox = slime.getBoundingBox().expand(0.9 + size * 0.35);
            for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, aoeBox,
                    e -> isValidCombatTarget(player, slime, e))) {
                target.damage(slime.getDamageSources().mobAttack(slime), dmg);
                Vec3d push = target.getPos().subtract(slime.getPos());
                Vec3d dir = push.lengthSquared() > 1.0E-4 ? push.normalize() : look;
                target.addVelocity(dir.x * (0.42 + size * 0.08), 0.28 + size * 0.04, dir.z * (0.42 + size * 0.08));
                target.velocityDirty = true;
            }
        } else {
            LivingEntity target = findClosestTargetInReach(player, slime, reach, boxHalf);
            if (target != null) {
                target.damage(slime.getDamageSources().mobAttack(slime), dmg);
                target.addVelocity(look.x * (0.35 + size * 0.06), 0.22, look.z * (0.35 + size * 0.06));
                target.velocityDirty = true;
            }
        }

        boolean magma = slime instanceof MagmaCubeEntity;
        SoundEvent sound = magma ? SoundEvents.ENTITY_MAGMA_CUBE_SQUISH : SoundEvents.ENTITY_SLIME_ATTACK;
        ParticleEffect particle = magma ? ParticleTypes.FLAME : ParticleTypes.ITEM_SLIME;
        sw.playSound(null, slime.getBlockPos(), sound, SoundCategory.HOSTILE, 0.95f, 1.0f);
        sw.spawnParticles(particle, slime.getX(), slime.getY() + 0.25, slime.getZ(),
                heavyAoe ? 12 : 6, 0.35 + size * 0.1, 0.15, 0.35 + size * 0.1, 0.04);
    }

    private static void performSlimeHeavyStomp(ServerPlayerEntity player, SlimeEntity slime, ControlInput input) {
        int size = MathHelper.clamp(slime.getSize(), 1, 4);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        double boost = 0.56 + size * 0.08;
        slime.setVelocity(look.x * boost, slime.isOnGround() || slime.isInLava() ? 0.52 + size * 0.06 : slime.getVelocity().y, look.z * boost);
        slime.targetStretch = 1.0f;
        slime.velocityDirty = true;
        performSlimeCrush(player, slime, 2.0, 1.2, true);
    }

    private static boolean performEndermanBlink(ServerPlayerEntity player, EndermanEntity enderman, ControlInput input) {
        if (!(enderman.getWorld() instanceof ServerWorld sw)) {
            return false;
        }
        Vec3d start = enderman.getEyePos();
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        Vec3d end = start.add(look.multiply(16.0));
        BlockHitResult hit = sw.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, enderman
        ));
        Vec3d base = hit.getType() == HitResult.Type.MISS ? end : hit.getPos().subtract(look.multiply(0.65));

        int[] verticalOffsets = {0, 1, -1, 2, -2};
        for (int dy : verticalOffsets) {
            double tx = base.x;
            double ty = Math.floor(base.y) + dy;
            double tz = base.z;
            Box destBox = enderman.getType().createSimpleBoundingBox(tx, ty, tz);
            if (sw.isSpaceEmpty(enderman, destBox) && !sw.containsFluid(destBox)) {
                sw.spawnParticles(ParticleTypes.PORTAL, enderman.getX(), enderman.getY() + 1.2, enderman.getZ(),
                        18, 0.4, 0.8, 0.4, 0.15);
                sw.playSound(null, enderman.getBlockPos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                        SoundCategory.HOSTILE, 1.0f, 1.0f);

                enderman.teleport(tx, ty, tz, false);
                player.requestTeleport(tx, ty, tz);
                enderman.fallDistance = 0.0f;
                enderman.swingHand(Hand.MAIN_HAND);

                sw.spawnParticles(ParticleTypes.PORTAL, tx, ty + 1.2, tz,
                        22, 0.45, 0.85, 0.45, 0.15);
                sw.playSound(null, BlockPos.ofFloored(tx, ty, tz), SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                        SoundCategory.HOSTILE, 1.0f, 1.05f);
                return true;
            }
        }
        return false;
    }

    private static void performPhantomSwoop(ServerPlayerEntity player, PhantomEntity phantom, ControlInput input) {
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        phantom.setVelocity(look.multiply(1.18));
        phantom.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, phantom, 2.5, 1.45);
        if (target != null) {
            phantom.tryAttack(target);
            target.addVelocity(look.x * 0.55, 0.30, look.z * 0.55);
            target.velocityDirty = true;
        }
        if (phantom.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, phantom.getX(), phantom.getY() + 0.25, phantom.getZ(),
                    8, 0.3, 0.2, 0.3, 0.04);
            sw.playSound(null, phantom.getBlockPos(), SoundEvents.ENTITY_PHANTOM_SWOOP,
                    SoundCategory.HOSTILE, 1.0f, 1.0f);
        }
    }

    private static boolean isValidCombatTarget(ServerPlayerEntity player, MobEntity mob, LivingEntity candidate) {
        if (!candidate.isAlive() || candidate == mob || candidate == player) {
            return false;
        }
        return !(candidate instanceof NeuralBodyEntity body
                && body.getOwnerUuid().map(u -> u.equals(player.getUuid())).orElse(false));
    }

    private static LivingEntity findClosestTargetInReach(
            ServerPlayerEntity player,
            MobEntity mob,
            double reachDistance,
            double boxHalfExtent
    ) {
        if (!(mob.getWorld() instanceof ServerWorld serverWorld)) {
            return null;
        }
        Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
        Vec3d reachCenter = mob.getEyePos().add(look.multiply(reachDistance));
        Box hitBox = new Box(
                reachCenter.subtract(boxHalfExtent, boxHalfExtent, boxHalfExtent),
                reachCenter.add(boxHalfExtent, boxHalfExtent, boxHalfExtent)
        );
        LivingEntity bestTarget = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity candidate : serverWorld.getEntitiesByClass(LivingEntity.class, hitBox,
                e -> isValidCombatTarget(player, mob, e))) {
            double distSq = candidate.squaredDistanceTo(reachCenter);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                bestTarget = candidate;
            }
        }
        return bestTarget;
    }

    private static void tickCreeper(ServerPlayerEntity player, PlayerNeuralComponent comp, CreeperEntity creeper, ControlInput input) {
        CreeperEntityAccessor accessor = (CreeperEntityAccessor) creeper;
        if (input.abilityHeld) {
            int charge = comp.getCreeperChargeTicks() + 1;
            comp.setCreeperChargeTicks(charge);
            creeper.setFuseSpeed(1);
            accessor.neurolink$setCurrentFuseTime(Math.min(charge, CREEPER_CHARGE_MAX_TICKS - 1));
            accessor.neurolink$setLastFuseTime(Math.max(0, charge - 1));
            if (charge == 1) {
                creeper.playSound(SoundEvents.ENTITY_CREEPER_PRIMED, 1.0f, 0.5f);
            }
            if (charge >= CREEPER_CHARGE_MAX_TICKS) {
                comp.setCreeperChargeTicks(0);
                accessor.neurolink$explode();
                NeuralProjectionManager.disconnectProjection(player, true);
            }
        } else {
            if (comp.getCreeperChargeTicks() > 0) {
                comp.setCreeperChargeTicks(0);
            }
            creeper.setFuseSpeed(-1);
            accessor.neurolink$setCurrentFuseTime(0);
            accessor.neurolink$setLastFuseTime(0);
        }
    }
}
