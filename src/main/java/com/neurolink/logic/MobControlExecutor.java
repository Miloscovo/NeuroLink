package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.logic.projection.MobAbilityDispatcher;
import com.neurolink.logic.projection.MobMovementController;
import com.neurolink.logic.projection.MobTransientStateHandler;
import com.neurolink.logic.projection.RaidDeepDarkAbilities;
import com.neurolink.mixin.BlazeEntityAccessor;
import com.neurolink.mixin.CreeperEntityAccessor;
import com.neurolink.mixin.GuardianEntityAccessor;
import com.neurolink.mixin.ShulkerEntityAccessor;
import com.neurolink.mixin.SpellcastingIllagerEntityAccessor;
import com.neurolink.mixin.VexEntityAccessor;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.EvokerEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.FoxEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.PufferfishEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.MathHelper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Facade coordinating possessed mob input buffering, lifecycle transitions, and per-tick delegation
 * to modular movement, transient-state, and ability handlers in {@code com.neurolink.logic.projection}.
 */
public final class MobControlExecutor {
    public static final int GOLEM_ATTACK_COOLDOWN_TICKS = 24;   // 1.2s
    public static final int CREEPER_CHARGE_MAX_TICKS = 30;      // 1.5s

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
     * Restores gravity and clears transient possessed poses/fuses/inflation states and module caches on disconnect.
     */
    public static void onEndControl(MobEntity mob) {
        if (mob == null) {
            return;
        }
        RaidDeepDarkAbilities.clearMobState(mob.getUuid());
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
            RaidDeepDarkAbilities.setEvokerFangsSpell(evoker, 0);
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
                RaidDeepDarkAbilities.setEvokerFangsSpell(evoker, 0);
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

        if (MobTransientStateHandler.handleTransientMobStates(player, comp, mob, raw)) {
            return;
        }

        if (mob instanceof CamelEntity camel
                && camel.isDashing()
                && camel.isOnGround()
                && comp.getAbilityCooldownTicks() <= profile.abilityCooldownTicks() - 8) {
            camel.setDashing(false);
        }

        MobMovementController.applyMovement(comp, mob, profile, raw);
        MobAbilityDispatcher.tickMobAbility(player, comp, mob, profile, raw);
    }
}
