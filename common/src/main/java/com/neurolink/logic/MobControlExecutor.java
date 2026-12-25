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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.npc.Villager;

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

    public static void acceptClientInput(ServerPlayer player, ControlInput input) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (!comp.isProjecting()) {
            return;
        }
        ControlInput prev = LATEST_INPUTS.get(player.getUUID());
        boolean pendingAttack = input.attackPressed || (prev != null && prev.attackPressed);
        LATEST_INPUTS.put(player.getUUID(), new ControlInput(
                Mth.clamp(input.forward, -1.0f, 1.0f),
                Mth.clamp(input.strafe, -1.0f, 1.0f),
                input.jump,
                input.sneak,
                input.yaw,
                Mth.clamp(input.pitch, -90.0f, 90.0f),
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
    public static void onStartControl(Mob mob) {
        if (mob instanceof Creeper creeper) {
            creeper.setSwellDir(-1);
            CreeperEntityAccessor accessor = (CreeperEntityAccessor) creeper;
            accessor.neurolink$setCurrentFuseTime(0);
            accessor.neurolink$setLastFuseTime(0);
        } else if (mob instanceof Bat bat) {
            bat.setResting(false);
        } else if (mob instanceof Cat cat) {
            cat.setOrderedToSit(false);
            cat.setInSittingPose(false);
            cat.setLying(false);
        } else if (mob instanceof Wolf wolf) {
            wolf.setOrderedToSit(false);
            wolf.setInSittingPose(false);
        } else if (mob instanceof Parrot parrot) {
            parrot.setOrderedToSit(false);
            parrot.setInSittingPose(false);
        } else if (mob instanceof Fox fox) {
            fox.setSitting(false);
        } else if (mob instanceof Axolotl axolotl) {
            axolotl.setPlayingDead(false);
        } else if (mob instanceof Sniffer sniffer) {
            sniffer.transitionTo(Sniffer.State.IDLING);
        } else if (mob instanceof Camel camel) {
            if (camel.isCamelSitting()) {
                camel.standUp();
            }
        } else if (mob instanceof Panda panda) {
            panda.sit(false);
            panda.roll(false);
        } else if (mob instanceof PolarBear polarBear) {
            polarBear.setStanding(false);
        } else if (mob instanceof Villager villager) {
            if (villager.isSleeping()) {
                villager.stopSleeping();
            }
        }
    }

    /**
     * Restores gravity and clears transient possessed poses/fuses/inflation states and module caches on disconnect.
     */
    public static void onEndControl(Mob mob) {
        if (mob == null) {
            return;
        }
        RaidDeepDarkAbilities.clearMobState(mob.getUUID());
        mob.setNoGravity(false);
        if (mob instanceof Creeper creeper) {
            creeper.setSwellDir(-1);
        } else if (mob instanceof Axolotl axolotl) {
            axolotl.setPlayingDead(false);
        } else if (mob instanceof Pufferfish pufferfish) {
            pufferfish.setPuffState(0);
        } else if (mob instanceof Sniffer sniffer) {
            sniffer.transitionTo(Sniffer.State.IDLING);
        } else if (mob instanceof Camel camel) {
            camel.setDashing(false);
        } else if (mob instanceof Panda panda) {
            panda.roll(false);
        } else if (mob instanceof PolarBear polarBear) {
            polarBear.setStanding(false);
        } else if (mob instanceof Spider spider) {
            spider.setClimbing(false);
        } else if (mob instanceof AbstractSkeleton skeleton) {
            skeleton.stopUsingItem();
            skeleton.setAggressive(false);
        } else if (mob instanceof Piglin piglin) {
            piglin.stopUsingItem();
            piglin.setChargingCrossbow(false);
        } else if (mob instanceof Blaze blaze) {
            ((BlazeEntityAccessor) blaze).neurolink$setFireActive(false);
        } else if (mob instanceof Ghast ghast) {
            ghast.setCharging(false);
        } else if (mob instanceof Drowned drowned) {
            drowned.stopUsingItem();
            drowned.setAggressive(false);
        } else if (mob instanceof Pillager pillager) {
            pillager.stopUsingItem();
            pillager.setChargingCrossbow(false);
        } else if (mob instanceof Vex vex) {
            vex.setIsCharging(false);
            vex.noPhysics = false;
        } else if (mob instanceof Evoker evoker) {
            RaidDeepDarkAbilities.setEvokerFangsSpell(evoker, 0);
        } else if (mob instanceof Witch witch) {
            witch.setUsingItem(false);
        } else if (mob instanceof Guardian guardian) {
            ((GuardianEntityAccessor) guardian).neurolink$setBeamTarget(0);
            ((GuardianEntityAccessor) guardian).neurolink$setSpikesRetracted(true);
        } else if (mob instanceof Shulker shulker) {
            ((ShulkerEntityAccessor) shulker).neurolink$setPeekAmount(0);
        }
    }

    public static void tickMobControl(ServerPlayer player, PlayerNeuralComponent comp, Mob mob) {
        ControlInput raw = LATEST_INPUTS.getOrDefault(player.getUUID(), ControlInput.ZERO);
        LATEST_INPUTS.put(player.getUUID(), new ControlInput(
                raw.forward, raw.strafe, raw.jump, raw.sneak, raw.yaw, raw.pitch, raw.abilityHeld, false
        ));

        mob.setYRot(raw.yaw);
        mob.setYBodyRot(raw.yaw);
        mob.setYHeadRot(raw.yaw);
        mob.setXRot(raw.pitch);
        mob.setSprinting(false);

        if (mob instanceof Bat bat && bat.isResting()) {
            bat.setResting(false);
        } else if (mob instanceof Vex vex) {
            VexEntityAccessor vexAcc = (VexEntityAccessor) vex;
            if (vexAcc.neurolink$isLifeCountdownActive() && vexAcc.neurolink$getLifeTicks() < 100) {
                vexAcc.neurolink$setLifeTicks(100);
            }
            if (comp.getAbilityCooldownTicks() <= 16 && vex.isCharging()) {
                vex.setIsCharging(false);
            }
        } else if (mob instanceof Evoker evoker && evoker.isCastingSpell()) {
            SpellcastingIllagerEntityAccessor acc = (SpellcastingIllagerEntityAccessor) evoker;
            int nextSpell = acc.neurolink$getSpellTicks() - 1;
            if (nextSpell <= 0) {
                RaidDeepDarkAbilities.setEvokerFangsSpell(evoker, 0);
            } else {
                acc.neurolink$setSpellTicks(nextSpell);
            }
        } else if (mob instanceof Witch witch && comp.getAbilityCooldownTicks() <= 90 && witch.isDrinkingPotion()) {
            witch.setUsingItem(false);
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

        if (mob instanceof Camel camel
                && camel.isDashing()
                && camel.onGround()
                && comp.getAbilityCooldownTicks() <= profile.abilityCooldownTicks() - 8) {
            camel.setDashing(false);
        }

        MobMovementController.applyMovement(comp, mob, profile, raw);
        MobAbilityDispatcher.tickMobAbility(player, comp, mob, profile, raw);
    }
}
