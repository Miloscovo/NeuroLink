package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.BlazeEntityAccessor;
import com.neurolink.mixin.CreeperEntityAccessor;
import com.neurolink.mixin.GuardianEntityAccessor;
import com.neurolink.mixin.IronGolemEntityAccessor;
import com.neurolink.mixin.ShulkerEntityAccessor;
import com.neurolink.mixin.SpellcastingIllagerEntityAccessor;
import com.neurolink.mixin.VexEntityAccessor;
import net.minecraft.block.BlockState;
import net.minecraft.block.Fertilizable;
import net.minecraft.entity.CrossbowUser;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.CaveSpiderEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.ElderGuardianEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.EndermiteEntity;
import net.minecraft.entity.mob.EvokerEntity;
import net.minecraft.entity.mob.EvokerFangsEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MagmaCubeEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.PiglinBruteEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.RavagerEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.SilverfishEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.SkeletonHorseEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.entity.mob.VindicatorEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.mob.WitherSkeletonEntity;
import net.minecraft.entity.mob.ZoglinEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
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
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.LlamaSpitEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ShulkerBulletEntity;
import net.minecraft.entity.projectile.SmallFireballEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.entity.projectile.thrown.PotionEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionUtil;
import net.minecraft.potion.Potions;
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
import net.minecraft.util.math.Direction;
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

    private static final Potion[] WITCH_ATTACK_POTIONS = {
            Potions.POISON,
            Potions.WEAKNESS,
            Potions.SLOWNESS,
            Potions.HARMING
    };

    private static final Map<UUID, ControlInput> LATEST_INPUTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> WITCH_POTION_CYCLE = new ConcurrentHashMap<>();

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
        if (mob instanceof CreeperEntity creeper) {
            creeper.setFuseSpeed(-1);
            CreeperEntityAccessor accessor = (CreeperEntityAccessor) creeper;
            accessor.neurolink$setCurrentFuseTime(0);
            accessor.neurolink$setLastFuseTime(0);
        } else if (mob instanceof BatEntity bat) {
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
        } else if (mob instanceof PiglinEntity piglin) {
            piglin.clearActiveItem();
            piglin.setCharging(false);
        } else if (mob instanceof BlazeEntity blaze) {
            ((BlazeEntityAccessor) blaze).neurolink$setFireActive(false);
        } else if (mob instanceof GhastEntity ghast) {
            ghast.setShooting(false);
        } else if (mob instanceof DrownedEntity drowned) {
            drowned.clearActiveItem();
            drowned.setAttacking(false);
        } else if (mob instanceof PillagerEntity pillager) {
            pillager.clearActiveItem();
            pillager.setCharging(false);
        } else if (mob instanceof VexEntity vex) {
            vex.setCharging(false);
            vex.noClip = false;
        } else if (mob instanceof EvokerEntity evoker) {
            setEvokerFangsSpell(evoker, 0);
        } else if (mob instanceof WitchEntity witch) {
            witch.setDrinking(false);
        } else if (mob instanceof GuardianEntity guardian) {
            ((GuardianEntityAccessor) guardian).neurolink$setBeamTarget(0);
            ((GuardianEntityAccessor) guardian).neurolink$setSpikesRetracted(true);
        } else if (mob instanceof ShulkerEntity shulker) {
            ((ShulkerEntityAccessor) shulker).neurolink$setPeekAmount(0);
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
        } else if (mob instanceof VexEntity vex) {
            VexEntityAccessor vexAcc = (VexEntityAccessor) vex;
            if (vexAcc.neurolink$isLifeCountdownActive() && vexAcc.neurolink$getLifeTicks() < 100) {
                vexAcc.neurolink$setLifeTicks(100);
            }
            if (comp.getAbilityCooldownTicks() <= 16 && vex.isCharging()) {
                vex.setCharging(false);
            }
        } else if (mob instanceof EvokerEntity evoker && evoker.isSpellcasting()) {
            SpellcastingIllagerEntityAccessor acc = (SpellcastingIllagerEntityAccessor) evoker;
            int nextSpell = acc.neurolink$getSpellTicks() - 1;
            if (nextSpell <= 0) {
                setEvokerFangsSpell(evoker, 0);
            } else {
                acc.neurolink$setSpellTicks(nextSpell);
            }
        } else if (mob instanceof WitchEntity witch && comp.getAbilityCooldownTicks() <= 90 && witch.isDrinking()) {
            witch.setDrinking(false);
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
                double chargeSlow = (mob instanceof GhastEntity && comp.getAbilityStateTicks() > 0) ? 0.55 : 1.0;
                double vertical = ((input.jump ? profile.verticalSpeed() : 0.0)
                        - (input.sneak ? profile.verticalSpeed() : 0.0)) * chargeSlow;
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
                    double vertical = ((input.jump ? profile.verticalSpeed() : 0.0)
                            - (input.sneak ? profile.verticalSpeed() : 0.0)) * beamSlow;
                    if (input.jump && !mob.isSubmergedInWater()) {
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
                    applyGroundVelocity(mob, moveDir, flopSpeed, flopJump, 0.0, input.jump, false);
                }
            }
            case AMPHIBIOUS_3D -> {
                double shellScale = (mob instanceof TurtleEntity && comp.getAbilityStateTicks() > 0) ? 0.45 : 1.0;
                double chargeScale = (mob instanceof DrownedEntity && comp.getAbilityStateTicks() > 0) ? 0.65 : 1.0;
                double moveScale = shellScale * chargeScale;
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
                    boolean drawingProjectile = (mob instanceof AbstractSkeletonEntity
                            || mob instanceof PiglinEntity
                            || mob instanceof PillagerEntity
                            || mob instanceof WardenEntity)
                            && comp.getAbilityStateTicks() > 0;
                    double drawSlow = drawingProjectile ? 0.45 : 1.0;
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed() * drawSlow, profile.jumpVelocity(), 0.0, input.jump, true);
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
                    applyGroundVelocity(mob, moveDir, profile.moveSpeed(), 0.0, 0.0, input.jump, false);
                }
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
        if (mob instanceof PiglinEntity piglin
                && (piglin.getMainHandStack().getItem() instanceof CrossbowItem
                || piglin.getOffHandStack().getItem() instanceof CrossbowItem)) {
            handleCrossbowUserControl(player, comp, piglin, piglin, SoundEvents.ENTITY_PIGLIN_ANGRY, input);
            return;
        }
        if (mob instanceof PillagerEntity pillager
                && (pillager.getMainHandStack().getItem() instanceof CrossbowItem
                || pillager.getOffHandStack().getItem() instanceof CrossbowItem)) {
            handleCrossbowUserControl(player, comp, pillager, pillager, SoundEvents.ENTITY_PILLAGER_HURT, input);
            return;
        }
        if (mob instanceof DrownedEntity drowned
                && (drowned.getMainHandStack().isOf(Items.TRIDENT)
                || drowned.getOffHandStack().isOf(Items.TRIDENT))) {
            handleDrownedTridentControl(player, comp, drowned, profile, input);
            return;
        }
        if (mob instanceof GuardianEntity guardian) {
            handleGuardianAbility(player, comp, guardian, profile, input);
            return;
        }
        if (mob instanceof ShulkerEntity shulker) {
            handleShulkerAbility(player, comp, shulker, profile, input);
            return;
        }
        if (mob instanceof WardenEntity warden) {
            handleWardenAbility(player, comp, warden, profile, input);
            return;
        }
        if (mob instanceof BlazeEntity blaze) {
            handleBlazeAbility(player, comp, blaze, profile, input);
            return;
        }
        if (mob instanceof GhastEntity ghast) {
            handleGhastAbility(comp, ghast, profile, input);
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
        } else if (mob instanceof SilverfishEntity silverfish) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performLungeAttack(player, silverfish, input, 0.85, 0.28, 1.9, SoundEvents.ENTITY_SILVERFISH_STEP);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(10);
                performMeleeStrike(player, silverfish, 1.8, 1.15, 0.25, SoundEvents.ENTITY_SILVERFISH_AMBIENT);
            }
        } else if (mob instanceof EndermiteEntity endermite) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(performTeleportBlink(player, endermite, input, 6.0, SoundEvents.ENTITY_ENDERMITE_STEP)
                        ? profile.abilityCooldownTicks()
                        : 4);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(10);
                performMeleeStrike(player, endermite, 1.8, 1.15, 0.25, SoundEvents.ENTITY_ENDERMITE_AMBIENT);
            }
        } else if (mob instanceof PillagerEntity pillager) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(34);
                performLungeAttack(player, pillager, input, 0.78, 0.24, 2.2, SoundEvents.ENTITY_PILLAGER_AMBIENT);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(14);
                performMeleeStrike(player, pillager, 2.1, 1.25, 0.40, SoundEvents.ENTITY_PILLAGER_HURT);
            }
        } else if (mob instanceof VindicatorEntity vindicator) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performAxeBreakerDash(player, vindicator, input, SoundEvents.ENTITY_VINDICATOR_AMBIENT);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(14);
                performMeleeStrike(player, vindicator, 2.3, 1.3, 0.50, SoundEvents.ENTITY_VINDICATOR_AMBIENT);
            }
        } else if (mob instanceof EvokerEntity evoker) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performEvokerFangsFan(evoker, input);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(24);
                performEvokerFangsLine(evoker, input);
            }
        } else if (mob instanceof VexEntity vex) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                vex.setCharging(true);
                performVexPhaseDash(player, vex, input);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(12);
                performMeleeStrike(player, vex, 2.1, 1.2, 0.36, SoundEvents.ENTITY_VEX_HURT);
            }
        } else if (mob instanceof WitchEntity witch) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performWitchSelfPotion(witch);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(22);
                performWitchThrowPotion(witch, input);
            }
        } else if (mob instanceof RavagerEntity ravager) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performRavagerRoar(player, ravager, input);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(16);
                performMeleeStrike(player, ravager, 2.8, 1.55, 0.78, SoundEvents.ENTITY_RAVAGER_ATTACK);
            }
        } else if (mob instanceof ZombifiedPiglinEntity pigZombie) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performLungeAttack(player, pigZombie, input, 0.84, 0.24, 2.4, SoundEvents.ENTITY_ZOMBIFIED_PIGLIN_ANGRY);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(14);
                performMeleeStrike(player, pigZombie, 2.2, 1.3, 0.42, SoundEvents.ENTITY_ZOMBIFIED_PIGLIN_ANGRY);
            }
        } else if (mob instanceof WitherSkeletonEntity witherSkeleton) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performWitherCleave(player, witherSkeleton, input);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(15);
                performMeleeStrike(player, witherSkeleton, 2.4, 1.35, 0.46, SoundEvents.ENTITY_WITHER_SKELETON_HURT);
            }
        } else if (mob instanceof PiglinBruteEntity brute) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performAxeBreakerDash(player, brute, input, SoundEvents.ENTITY_PIGLIN_BRUTE_ANGRY);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(16);
                performMeleeStrike(player, brute, 2.3, 1.35, 0.52, SoundEvents.ENTITY_PIGLIN_BRUTE_ANGRY);
            }
        } else if (mob instanceof PiglinEntity piglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(34);
                performLungeAttack(player, piglin, input, 0.78, 0.24, 2.2, SoundEvents.ENTITY_PIGLIN_ANGRY);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(14);
                performMeleeStrike(player, piglin, 2.1, 1.25, 0.40, SoundEvents.ENTITY_PIGLIN_ANGRY);
            }
        } else if (mob instanceof HoglinEntity hoglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performTuskCharge(player, hoglin, input, 0.96, 2.6, 0.46, 1.4, SoundEvents.ENTITY_HOGLIN_ATTACK);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(16);
                performMeleeStrike(player, hoglin, 2.4, 1.4, 0.56, SoundEvents.ENTITY_HOGLIN_ATTACK);
            }
        } else if (mob instanceof ZoglinEntity zoglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                performTuskCharge(player, zoglin, input, 1.02, 2.7, 0.52, 2.2, SoundEvents.ENTITY_ZOGLIN_ATTACK);
            } else if (input.attackPressed) {
                comp.setAbilityCooldownTicks(15);
                performMeleeStrike(player, zoglin, 2.4, 1.4, 0.62, SoundEvents.ENTITY_ZOGLIN_ATTACK);
            }
        } else if (mob instanceof DrownedEntity drowned) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(30);
                performAquaRush(player, drowned, input);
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
                comp.setAbilityCooldownTicks(performTeleportBlink(player, enderman, input, 16.0, SoundEvents.ENTITY_ENDERMAN_TELEPORT)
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
        } else if (ProjectionMobRegistry.isGenericFallbackProfile(profile) && input.attackPressed) {
            comp.setAbilityCooldownTicks(ProjectionMobRegistry.FALLBACK_MELEE_COOLDOWN_TICKS);
            performGenericFallbackMeleeStrike(player, mob);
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
        golem.swingHand(Hand.MAIN_HAND);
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
        performMeleeStrikeAndReturn(player, mob, reach, boxHalf, knockback, sound);
    }

    private static LivingEntity performMeleeStrikeAndReturn(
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
        return target;
    }

    private static void performGenericFallbackMeleeStrike(ServerPlayerEntity player, MobEntity mob) {
        mob.swingHand(Hand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, 2.2, 1.25);
        if (target != null) {
            boolean hasAtkAttr = mob.getAttributes().hasAttribute(EntityAttributes.GENERIC_ATTACK_DAMAGE)
                    && mob.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) > 0.0;
            if (hasAtkAttr) {
                mob.tryAttack(target);
            } else {
                target.damage(mob.getDamageSources().mobAttack(mob), 2.0f);
            }
            Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
            target.addVelocity(look.x * 0.36, 0.18, look.z * 0.36);
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                    SoundCategory.NEUTRAL, 0.65f, 1.0f);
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

    private static void handleDrownedTridentControl(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            DrownedEntity drowned,
            MobProfile profile,
            ControlInput input
    ) {
        Hand tridentHand = drowned.getMainHandStack().isOf(Items.TRIDENT) ? Hand.MAIN_HAND : Hand.OFF_HAND;
        ItemStack tridentStack = drowned.getStackInHand(tridentHand);

        if (input.attackPressed && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                drowned.clearActiveItem();
                drowned.setAttacking(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            performMeleeStrike(player, drowned, 2.3, 1.3, 0.44, SoundEvents.ENTITY_DROWNED_HURT);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!drowned.isUsingItem() || drowned.getActiveHand() != tridentHand) {
                drowned.setCurrentHand(tridentHand);
            }
            drowned.setAttacking(true);
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            drowned.clearActiveItem();
            drowned.setAttacking(false);
            comp.setAbilityStateTicks(0);
            if (drawTicks >= MobFirstPersonHandMath.TRIDENT_FULL_CHARGE_TICKS) {
                performDrownedTrident(drowned, tridentStack, input);
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            }
        }
    }

    private static void performDrownedTrident(DrownedEntity drowned, ItemStack tridentStack, ControlInput input) {
        if (!(drowned.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        drowned.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        TridentEntity trident = new TridentEntity(sw, drowned, tridentStack.copy());
        trident.pickupType = PersistentProjectileEntity.PickupPermission.CREATIVE_ONLY;
        trident.setPosition(
                drowned.getX() + look.x * 0.6,
                drowned.getEyeY() - 0.1,
                drowned.getZ() + look.z * 0.6
        );
        trident.setVelocity(look.x, look.y + 0.02, look.z, 2.5f, 0.8f);
        sw.spawnEntity(trident);
        sw.playSound(null, drowned.getBlockPos(), SoundEvents.ITEM_TRIDENT_THROW,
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

    private static boolean performTeleportBlink(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            double maxDistance,
            SoundEvent sound
    ) {
        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return false;
        }
        Vec3d start = mob.getEyePos();
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        Vec3d end = start.add(look.multiply(maxDistance));
        BlockHitResult hit = sw.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, mob
        ));
        Vec3d base = hit.getType() == HitResult.Type.MISS ? end : hit.getPos().subtract(look.multiply(0.65));

        int[] verticalOffsets = {0, 1, -1, 2, -2};
        for (int dy : verticalOffsets) {
            double tx = base.x;
            double ty = Math.floor(base.y) + dy;
            double tz = base.z;
            Box destBox = mob.getType().createSimpleBoundingBox(tx, ty, tz);
            if (sw.isSpaceEmpty(mob, destBox) && !sw.containsFluid(destBox)) {
                sw.spawnParticles(ParticleTypes.PORTAL, mob.getX(), mob.getY() + 0.6, mob.getZ(),
                        16, 0.35, 0.5, 0.35, 0.12);
                sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 1.0f, 1.0f);

                mob.teleport(tx, ty, tz, false);
                player.requestTeleport(tx, ty, tz);
                mob.fallDistance = 0.0f;
                mob.swingHand(Hand.MAIN_HAND);

                sw.spawnParticles(ParticleTypes.PORTAL, tx, ty + 0.6, tz,
                        20, 0.4, 0.55, 0.4, 0.12);
                sw.playSound(null, BlockPos.ofFloored(tx, ty, tz), sound, SoundCategory.HOSTILE, 1.0f, 1.05f);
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

    private static void handleCrossbowUserControl(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            MobEntity mob,
            CrossbowUser shooter,
            SoundEvent meleeHurtSound,
            ControlInput input
    ) {
        Hand crossbowHand = mob.getMainHandStack().getItem() instanceof CrossbowItem
                ? Hand.MAIN_HAND
                : Hand.OFF_HAND;
        ItemStack crossbowStack = mob.getStackInHand(crossbowHand);
        int pullTime = Math.max(10, CrossbowItem.getPullTime(crossbowStack));

        if (input.attackPressed && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                mob.clearActiveItem();
                shooter.setCharging(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            performMeleeStrike(player, mob, 2.1, 1.25, 0.42, meleeHurtSound);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!mob.isUsingItem() || mob.getActiveHand() != crossbowHand) {
                mob.setCurrentHand(crossbowHand);
            }
            shooter.setCharging(true);
            if (mob.getWorld() instanceof ServerWorld sw) {
                if (drawTicks == 0) {
                    sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_LOADING_START,
                            SoundCategory.HOSTILE, 0.9f, 1.0f);
                } else if (drawTicks == pullTime / 2) {
                    sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_LOADING_MIDDLE,
                            SoundCategory.HOSTILE, 0.9f, 1.0f);
                } else if (drawTicks == pullTime) {
                    sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_LOADING_END,
                            SoundCategory.HOSTILE, 1.0f, 1.0f);
                }
            }
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(drawTicks, 0.0f, pullTime);
            mob.clearActiveItem();
            shooter.setCharging(false);
            comp.setAbilityStateTicks(0);
            if (pull >= MobFirstPersonHandMath.CROSSBOW_MIN_RELEASE_PROGRESS) {
                performCrossbowBoltShot(mob, input, pull);
                comp.setAbilityCooldownTicks(8);
            }
        }
    }

    private static void performCrossbowBoltShot(
            MobEntity mob,
            ControlInput input,
            float pullProgress
    ) {
        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        ArrowEntity bolt = new ArrowEntity(sw, mob);
        bolt.pickupType = PersistentProjectileEntity.PickupPermission.DISALLOWED;
        bolt.setDamage(MobFirstPersonHandMath.computeCrossbowArrowDamage(pullProgress));
        bolt.setCritical(pullProgress >= 1.0f);
        bolt.setPosition(
                mob.getX() + look.x * 0.65,
                mob.getEyeY() - 0.1,
                mob.getZ() + look.z * 0.65
        );
        bolt.setVelocity(look.x, look.y + 0.02, look.z, MobFirstPersonHandMath.computeCrossbowArrowSpeed(pullProgress), 0.75f);
        sw.spawnEntity(bolt);
        sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_SHOOT,
                SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    private static void handleBlazeAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            BlazeEntity blaze,
            MobProfile profile,
            ControlInput input
    ) {
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            ((BlazeEntityAccessor) blaze).neurolink$setFireActive(next > 0);
            if (remaining == 7 || remaining == 2) {
                spawnBlazeFireball(blaze, input);
            }
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.abilityHeld) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(11);
            ((BlazeEntityAccessor) blaze).neurolink$setFireActive(true);
            spawnBlazeFireball(blaze, input);
        } else if (input.attackPressed) {
            comp.setAbilityCooldownTicks(14);
            LivingEntity hit = performMeleeStrikeAndReturn(player, blaze, 2.2, 1.3, 0.40, SoundEvents.ENTITY_BLAZE_SHOOT);
            if (hit != null) {
                hit.setOnFireFor(4);
            }
        }
    }

    private static void spawnBlazeFireball(BlazeEntity blaze, ControlInput input) {
        if (!(blaze.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        SmallFireballEntity fireball = new SmallFireballEntity(sw, blaze, look.x, look.y, look.z);
        fireball.setPosition(
                blaze.getX() + look.x * 0.75,
                blaze.getEyeY() - 0.1,
                blaze.getZ() + look.z * 0.75
        );
        fireball.powerX = look.x * 0.1;
        fireball.powerY = look.y * 0.1;
        fireball.powerZ = look.z * 0.1;
        fireball.setVelocity(look.multiply(1.15));
        sw.spawnEntity(fireball);
        sw.playSound(null, blaze.getBlockPos(), SoundEvents.ENTITY_BLAZE_SHOOT,
                SoundCategory.HOSTILE, 1.0f, 0.9f + sw.random.nextFloat() * 0.2f);
    }

    private static void handleGhastAbility(
            PlayerNeuralComponent comp,
            GhastEntity ghast,
            MobProfile profile,
            ControlInput input
    ) {
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            ghast.setShooting(next > 0);
            if (next == 0) {
                spawnGhastFireball(ghast, input, 1.55, 1.6);
            }
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.abilityHeld) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(14);
            ghast.setShooting(true);
            if (ghast.getWorld() instanceof ServerWorld sw) {
                sw.playSound(null, ghast.getBlockPos(), SoundEvents.ENTITY_GHAST_WARN,
                        SoundCategory.HOSTILE, 1.4f, 1.0f);
            }
        } else if (input.attackPressed) {
            comp.setAbilityCooldownTicks(30);
            spawnGhastFireball(ghast, input, 1.05, 1.0);
        }
    }

    private static void spawnGhastFireball(GhastEntity ghast, ControlInput input, double speed, double accelScale) {
        if (!(ghast.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        Vec3d center = new Vec3d(ghast.getX(), ghast.getBodyY(0.5), ghast.getZ());
        Vec3d desired = center.add(look.multiply(3.6));
        BlockHitResult hit = sw.raycast(new RaycastContext(
                center, desired, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, ghast
        ));
        Vec3d spawnPos = hit.getType() == HitResult.Type.MISS ? desired : hit.getPos().subtract(look.multiply(0.35));

        FireballEntity fireball = new FireballEntity(sw, ghast, look.x, look.y, look.z, 1);
        fireball.setPosition(spawnPos.x, spawnPos.y, spawnPos.z);
        fireball.powerX = look.x * 0.1 * accelScale;
        fireball.powerY = look.y * 0.1 * accelScale;
        fireball.powerZ = look.z * 0.1 * accelScale;
        fireball.setVelocity(look.multiply(speed));
        sw.spawnEntity(fireball);
        sw.playSound(null, ghast.getBlockPos(), SoundEvents.ENTITY_GHAST_SHOOT,
                SoundCategory.HOSTILE, 1.5f, 1.0f);
    }

    private static void performWitherCleave(
            ServerPlayerEntity player,
            WitherSkeletonEntity witherSkeleton,
            ControlInput input
    ) {
        witherSkeleton.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        witherSkeleton.setVelocity(look.x * 0.80, witherSkeleton.isOnGround() ? 0.24 : witherSkeleton.getVelocity().y, look.z * 0.80);
        witherSkeleton.velocityDirty = true;

        if (!(witherSkeleton.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d sweepCenter = witherSkeleton.getEyePos().add(look.multiply(1.8));
        Box cleaveBox = new Box(sweepCenter, sweepCenter).expand(1.65);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, cleaveBox,
                e -> isValidCombatTarget(player, witherSkeleton, e))) {
            witherSkeleton.tryAttack(target);
            target.addVelocity(look.x * 0.52, 0.22, look.z * 0.52);
            target.velocityDirty = true;
        }
        sw.spawnParticles(ParticleTypes.SMOKE, sweepCenter.x, sweepCenter.y - 0.3, sweepCenter.z,
                14, 0.55, 0.35, 0.55, 0.04);
        sw.playSound(null, witherSkeleton.getBlockPos(), SoundEvents.ENTITY_WITHER_SKELETON_AMBIENT,
                SoundCategory.HOSTILE, 1.0f, 0.9f);
    }

    private static void performAxeBreakerDash(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        mob.setVelocity(look.x * 0.86, mob.isOnGround() ? 0.26 : mob.getVelocity().y, look.z * 0.86);
        mob.velocityDirty = true;

        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d impactCenter = mob.getEyePos().add(look.multiply(1.65));
        Box slamBox = new Box(impactCenter, impactCenter).expand(1.6);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, slamBox,
                e -> isValidCombatTarget(player, mob, e))) {
            if (target instanceof PlayerEntity playerTarget && playerTarget.isBlocking()) {
                playerTarget.disableShield(true);
            }
            mob.tryAttack(target);
            target.addVelocity(look.x * 0.72, 0.30, look.z * 0.72);
            target.velocityDirty = true;
        }
        sw.spawnParticles(ParticleTypes.CRIT, impactCenter.x, impactCenter.y - 0.2, impactCenter.z,
                12, 0.5, 0.35, 0.5, 0.08);
        sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 1.0f, 0.95f);
    }

    private static void performEvokerFangsLine(EvokerEntity evoker, ControlInput input) {
        if (!(evoker.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        setEvokerFangsSpell(evoker, 16);
        float yawRad = input.yaw * ((float) Math.PI / 180.0f);
        Vec3d dir = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        for (int i = 1; i <= 5; i++) {
            double dist = 1.4 * i;
            spawnFangsAt(sw, evoker, evoker.getX() + dir.x * dist, evoker.getY(), evoker.getZ() + dir.z * dist, yawRad, (i - 1) * 2);
        }
        sw.playSound(null, evoker.getBlockPos(), SoundEvents.ENTITY_EVOKER_PREPARE_ATTACK, SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    private static void performEvokerFangsFan(EvokerEntity evoker, ControlInput input) {
        if (!(evoker.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        setEvokerFangsSpell(evoker, 20);
        for (int angleOffset : new int[]{-28, 0, 28}) {
            float yawDeg = input.yaw + angleOffset;
            float yawRad = yawDeg * ((float) Math.PI / 180.0f);
            Vec3d dir = Vec3d.fromPolar(0.0f, yawDeg).normalize();
            for (int step = 1; step <= 4; step++) {
                double dist = 1.5 * step;
                spawnFangsAt(sw, evoker, evoker.getX() + dir.x * dist, evoker.getY(), evoker.getZ() + dir.z * dist, yawRad, (step - 1) * 2);
            }
        }
        for (int i = 0; i < 6; i++) {
            double angle = i * (Math.PI * 2.0 / 6.0);
            spawnFangsAt(sw, evoker, evoker.getX() + Math.cos(angle) * 2.2, evoker.getY(), evoker.getZ() + Math.sin(angle) * 2.2, (float) angle, 3);
        }
        sw.playSound(null, evoker.getBlockPos(), SoundEvents.ENTITY_EVOKER_CAST_SPELL, SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    private static void setEvokerFangsSpell(EvokerEntity evoker, int durationTicks) {
        boolean active = durationTicks > 0;
        evoker.getDataTracker().set(SpellcastingIllagerEntityAccessor.neurolink$getSpellData(), active ? (byte) 2 : (byte) 0);
        ((SpellcastingIllagerEntityAccessor) evoker).neurolink$setSpellTicks(Math.max(0, durationTicks));
    }

    private static void spawnFangsAt(
            ServerWorld sw,
            EvokerEntity owner,
            double x,
            double refY,
            double z,
            float yawRad,
            int warmupTicks
    ) {
        double groundY = refY;
        BlockPos base = BlockPos.ofFloored(x, refY + 1.0, z);
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos check = base.up(dy);
            BlockPos below = check.down();
            if (sw.getBlockState(below).isSideSolidFullSquare(sw, below, Direction.UP)
                    && sw.getBlockState(check).getCollisionShape(sw, check).isEmpty()) {
                groundY = check.getY();
                break;
            }
        }
        sw.spawnEntity(new EvokerFangsEntity(sw, x, groundY, z, yawRad, warmupTicks, owner));
    }

    private static void performVexPhaseDash(ServerPlayerEntity player, VexEntity vex, ControlInput input) {
        vex.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        vex.setVelocity(look.multiply(1.12));
        vex.velocityDirty = true;

        LivingEntity hit = findClosestTargetInReach(player, vex, 2.3, 1.35);
        if (hit != null) {
            vex.tryAttack(hit);
            hit.addVelocity(look.x * 0.45, 0.20, look.z * 0.45);
            hit.velocityDirty = true;
        }
        if (vex.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, vex.getX(), vex.getBodyY(0.5), vex.getZ(),
                    10, 0.25, 0.25, 0.25, 0.03);
            sw.playSound(null, vex.getBlockPos(), SoundEvents.ENTITY_VEX_CHARGE, SoundCategory.HOSTILE, 1.0f, 1.05f);
        }
    }

    private static void performWitchThrowPotion(WitchEntity witch, ControlInput input) {
        if (!(witch.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        int idx = WITCH_POTION_CYCLE.compute(witch.getUuid(), (id, prev) -> prev == null ? 0 : (prev + 1) % WITCH_ATTACK_POTIONS.length);
        Potion chosen = WITCH_ATTACK_POTIONS[idx];

        witch.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        PotionEntity potionEntity = new PotionEntity(sw, witch);
        potionEntity.setItem(PotionUtil.setPotion(new ItemStack(Items.SPLASH_POTION), chosen));
        potionEntity.setPosition(witch.getX() + look.x * 0.6, witch.getEyeY() - 0.1, witch.getZ() + look.z * 0.6);
        potionEntity.setVelocity(look.x, look.y + 0.16, look.z, 0.85f, 2.0f);
        sw.spawnEntity(potionEntity);
        sw.playSound(null, witch.getBlockPos(), SoundEvents.ENTITY_WITCH_THROW, SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    private static void performWitchSelfPotion(WitchEntity witch) {
        witch.setDrinking(true);
        witch.heal(6.0f);
        witch.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 160, 1));
        witch.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 160, 0));
        if (witch.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.WITCH, witch.getX(), witch.getBodyY(0.6), witch.getZ(),
                    12, 0.35, 0.45, 0.35, 0.05);
            sw.playSound(null, witch.getBlockPos(), SoundEvents.ENTITY_WITCH_DRINK, SoundCategory.HOSTILE, 1.0f, 1.0f);
        }
    }

    private static void performRavagerRoar(ServerPlayerEntity player, RavagerEntity ravager, ControlInput input) {
        ravager.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        ravager.setVelocity(look.x * 0.62, ravager.getVelocity().y, look.z * 0.62);
        ravager.velocityDirty = true;

        if (!(ravager.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        sw.sendEntityStatus(ravager, (byte) 4);
        Box roarBox = ravager.getBoundingBox().expand(4.2, 2.0, 4.2);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, roarBox,
                e -> isValidCombatTarget(player, ravager, e))) {
            target.damage(ravager.getDamageSources().mobAttack(ravager), 8.0f);
            Vec3d push = target.getPos().subtract(ravager.getPos());
            Vec3d dir = push.lengthSquared() > 1.0E-4 ? push.normalize() : look;
            target.addVelocity(dir.x * 1.15, 0.48, dir.z * 1.15);
            target.velocityDirty = true;
        }
        sw.spawnParticles(ParticleTypes.EXPLOSION, ravager.getX(), ravager.getBodyY(0.5), ravager.getZ(),
                4, 1.4, 0.6, 1.4, 0.05);
        sw.playSound(null, ravager.getBlockPos(), SoundEvents.ENTITY_RAVAGER_ROAR, SoundCategory.HOSTILE, 1.2f, 1.0f);
    }

    private static void handleGuardianAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            GuardianEntity guardian,
            MobProfile profile,
            ControlInput input
    ) {
        GuardianEntityAccessor acc = (GuardianEntityAccessor) guardian;
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            acc.neurolink$setSpikesRetracted(false);

            LivingEntity beamTarget = findTargetAlongSight(player, guardian, 18.0, 1.6);
            acc.neurolink$setBeamTarget(beamTarget != null && next > 0 ? beamTarget.getId() : 0);

            if (next == 0) {
                fireGuardianLaser(player, guardian, beamTarget);
                acc.neurolink$setSpikesRetracted(true);
            }
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.abilityHeld) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(28);
            acc.neurolink$setSpikesRetracted(false);
            LivingEntity beamTarget = findTargetAlongSight(player, guardian, 18.0, 1.6);
            if (beamTarget != null) {
                acc.neurolink$setBeamTarget(beamTarget.getId());
            }
            if (guardian.getWorld() instanceof ServerWorld sw) {
                sw.playSound(null, guardian.getBlockPos(), SoundEvents.ENTITY_GUARDIAN_ATTACK, SoundCategory.HOSTILE, 1.0f, 0.9f);
            }
        } else if (input.attackPressed) {
            comp.setAbilityCooldownTicks(14);
            acc.neurolink$setSpikesRetracted(false);
            performMeleeStrike(player, guardian, 2.2, 1.35, 0.48, SoundEvents.ENTITY_GUARDIAN_HURT);
        }
    }

    private static void fireGuardianLaser(ServerPlayerEntity player, GuardianEntity guardian, LivingEntity lockedTarget) {
        if (!(guardian.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        boolean elder = guardian instanceof ElderGuardianEntity;
        float beamDmg = elder ? 11.0f : 8.0f;

        if (lockedTarget != null) {
            lockedTarget.damage(guardian.getDamageSources().indirectMagic(guardian, guardian), beamDmg);
            lockedTarget.damage(guardian.getDamageSources().mobAttack(guardian), 2.0f);
            sw.spawnParticles(ParticleTypes.BUBBLE_POP, lockedTarget.getX(), lockedTarget.getBodyY(0.5), lockedTarget.getZ(),
                    16, 0.4, 0.4, 0.4, 0.06);
        } else {
            Vec3d start = guardian.getEyePos();
            Vec3d look = Vec3d.fromPolar(guardian.getPitch(), guardian.getYaw()).normalize();
            for (int d = 2; d <= 16; d += 2) {
                Vec3d pt = start.add(look.multiply(d));
                sw.spawnParticles(ParticleTypes.CRIT, pt.x, pt.y, pt.z, 2, 0.1, 0.1, 0.1, 0.01);
            }
        }
        if (elder) {
            Box curseBox = guardian.getBoundingBox().expand(6.5);
            for (LivingEntity nearby : sw.getEntitiesByClass(LivingEntity.class, curseBox,
                    e -> isValidCombatTarget(player, guardian, e))) {
                nearby.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 1));
                nearby.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 160, 1));
            }
            sw.playSound(null, guardian.getBlockPos(), SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE, SoundCategory.HOSTILE, 0.9f, 1.1f);
        } else {
            sw.playSound(null, guardian.getBlockPos(), SoundEvents.ENTITY_GUARDIAN_ATTACK, SoundCategory.HOSTILE, 1.1f, 1.25f);
        }
    }

    private static void handleShulkerAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ShulkerEntity shulker,
            MobProfile profile,
            ControlInput input
    ) {
        ShulkerEntityAccessor acc = (ShulkerEntityAccessor) shulker;
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            acc.neurolink$setPeekAmount(next > 0 ? 100 : 0);
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.attackPressed) {
            comp.setAbilityCooldownTicks(24);
            comp.setAbilityStateTicks(14);
            acc.neurolink$setPeekAmount(100);
            fireShulkerBullet(player, shulker, input);
        } else if (input.abilityHeld) {
            boolean teleported = acc.neurolink$tryTeleport();
            if (teleported) {
                player.requestTeleport(shulker.getX(), shulker.getY(), shulker.getZ());
                if (shulker.getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.PORTAL, shulker.getX(), shulker.getBodyY(0.5), shulker.getZ(),
                            18, 0.45, 0.45, 0.45, 0.1);
                    sw.playSound(null, shulker.getBlockPos(), SoundEvents.ENTITY_SHULKER_TELEPORT, SoundCategory.HOSTILE, 1.0f, 1.0f);
                }
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            } else {
                comp.setAbilityCooldownTicks(8);
            }
        }
    }

    private static void fireShulkerBullet(ServerPlayerEntity player, ShulkerEntity shulker, ControlInput input) {
        if (!(shulker.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        LivingEntity locked = findTargetAlongSight(player, shulker, 22.0, 2.4);
        Direction.Axis axis = shulker.getAttachedFace() != null ? shulker.getAttachedFace().getAxis() : Direction.Axis.Y;
        ShulkerBulletEntity bullet = new ShulkerBulletEntity(sw, shulker, locked, axis);
        bullet.setPosition(
                shulker.getX() + look.x * 0.85,
                shulker.getBodyY(0.5) + look.y * 0.85,
                shulker.getZ() + look.z * 0.85
        );
        if (locked == null) {
            bullet.setNoGravity(true);
            bullet.setVelocity(look.multiply(0.58));
        }
        sw.spawnEntity(bullet);
        sw.playSound(null, shulker.getBlockPos(), SoundEvents.ENTITY_SHULKER_SHOOT, SoundCategory.HOSTILE, 1.1f, 1.0f);
    }

    private static void handleWardenAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            WardenEntity warden,
            MobProfile profile,
            ControlInput input
    ) {
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            if (next == 0) {
                performWardenSonicBoom(player, warden, input);
            }
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.abilityHeld) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(22);
            if (warden.getWorld() instanceof ServerWorld sw) {
                sw.sendEntityStatus(warden, (byte) 62);
                sw.playSound(null, warden.getBlockPos(), SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.HOSTILE, 1.5f, 1.0f);
            }
        } else if (input.attackPressed) {
            comp.setAbilityCooldownTicks(18);
            if (warden.getWorld() instanceof ServerWorld sw) {
                sw.sendEntityStatus(warden, (byte) 4);
            }
            performMeleeStrike(player, warden, 2.8, 1.5, 0.85, SoundEvents.ENTITY_WARDEN_ATTACK_IMPACT);
        }
    }

    private static void performWardenSonicBoom(ServerPlayerEntity player, WardenEntity warden, ControlInput input) {
        if (!(warden.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        warden.swingHand(Hand.MAIN_HAND);
        Vec3d start = warden.getEyePos();
        Vec3d look = Vec3d.fromPolar(input.pitch, input.yaw).normalize();
        for (int step = 1; step <= 18; step++) {
            Vec3d pt = start.add(look.multiply(step));
            sw.spawnParticles(ParticleTypes.SONIC_BOOM, pt.x, pt.y, pt.z, 1, 0.0, 0.0, 0.0, 0.0);
        }

        Box searchBox = new Box(start, start.add(look.multiply(18.0))).expand(1.8);
        for (LivingEntity candidate : sw.getEntitiesByClass(LivingEntity.class, searchBox,
                e -> isValidCombatTarget(player, warden, e))) {
            Vec3d bodyCenter = new Vec3d(candidate.getX(), candidate.getBodyY(0.5), candidate.getZ());
            Vec3d toTarget = bodyCenter.subtract(start);
            double proj = toTarget.dotProduct(look);
            if (proj >= -0.5 && proj <= 18.5) {
                double perpSq = toTarget.subtract(look.multiply(proj)).lengthSquared();
                if (perpSq <= 2.25) {
                    candidate.damage(warden.getDamageSources().sonicBoom(warden), 10.0f);
                    candidate.addVelocity(look.x * 1.15, 0.45, look.z * 1.15);
                    candidate.velocityDirty = true;
                }
            }
        }
        sw.playSound(null, warden.getBlockPos(), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.HOSTILE, 2.0f, 1.0f);
    }

    private static LivingEntity findTargetAlongSight(
            ServerPlayerEntity player,
            MobEntity mob,
            double maxRange,
            double coneRadius
    ) {
        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return null;
        }
        Vec3d start = mob.getEyePos();
        Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
        Box searchBox = new Box(start, start.add(look.multiply(maxRange))).expand(coneRadius);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity candidate : sw.getEntitiesByClass(LivingEntity.class, searchBox,
                e -> isValidCombatTarget(player, mob, e))) {
            Vec3d bodyCenter = new Vec3d(candidate.getX(), candidate.getBodyY(0.5), candidate.getZ());
            Vec3d delta = bodyCenter.subtract(start);
            double forward = delta.dotProduct(look);
            if (forward <= 0.5 || forward > maxRange) {
                continue;
            }
            double perpSq = delta.subtract(look.multiply(forward)).lengthSquared();
            if (perpSq <= coneRadius * coneRadius) {
                double score = perpSq * 4.0 + forward * 0.2;
                if (score < bestScore) {
                    bestScore = score;
                    best = candidate;
                }
            }
        }
        return best;
    }

    private static void performTuskCharge(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            double speed,
            double reach,
            double knockup,
            double aoeExpand,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        mob.setVelocity(look.x * speed, mob.isOnGround() ? 0.25 : mob.getVelocity().y, look.z * speed);
        mob.velocityDirty = true;

        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d impactCenter = mob.getPos().add(look.multiply(reach * 0.65)).add(0.0, 0.8, 0.0);
        Box rushBox = new Box(impactCenter, impactCenter).expand(aoeExpand);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, rushBox,
                e -> isValidCombatTarget(player, mob, e))) {
            mob.tryAttack(target);
            target.addVelocity(look.x * 0.85, knockup, look.z * 0.85);
            target.velocityDirty = true;
        }
        sw.spawnParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.4, mob.getZ(),
                8, 0.35, 0.2, 0.35, 0.04);
        sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 1.0f, 0.95f);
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
