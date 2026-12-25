package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.GuardianEntityAccessor;
import com.neurolink.mixin.SpellcastingIllagerEntityAccessor;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Active abilities for raid, monument, and deep dark mobs (Evoker, Vex, Witch, Ravager, Guardian, and Warden).
 */
public final class RaidDeepDarkAbilities {
    private static final Potion[] WITCH_ATTACK_POTIONS = {
            Potions.POISON,
            Potions.WEAKNESS,
            Potions.SLOWNESS,
            Potions.HARMING
    };

    private static final Map<UUID, Integer> WITCH_POTION_CYCLE = new ConcurrentHashMap<>();

    private RaidDeepDarkAbilities() {
    }

    public static void clearMobState(UUID mobUuid) {
        if (mobUuid != null) {
            WITCH_POTION_CYCLE.remove(mobUuid);
        }
    }

    public static void performEvokerFangsLine(Evoker evoker, ControlInput input) {
        if (!(evoker.level() instanceof ServerLevel sw)) {
            return;
        }
        setEvokerFangsSpell(evoker, 16);
        float yawRad = input.yaw() * ((float) Math.PI / 180.0f);
        Vec3 dir = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        for (int i = 1; i <= 5; i++) {
            double dist = 1.4 * i;
            spawnFangsAt(sw, evoker, evoker.getX() + dir.x * dist, evoker.getY(), evoker.getZ() + dir.z * dist, yawRad, (i - 1) * 2);
        }
        sw.playSound(null, evoker.blockPosition(), SoundEvents.EVOKER_PREPARE_ATTACK, SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    public static void performEvokerFangsFan(Evoker evoker, ControlInput input) {
        if (!(evoker.level() instanceof ServerLevel sw)) {
            return;
        }
        setEvokerFangsSpell(evoker, 20);
        for (int angleOffset : new int[]{-28, 0, 28}) {
            float yawDeg = input.yaw() + angleOffset;
            float yawRad = yawDeg * ((float) Math.PI / 180.0f);
            Vec3 dir = Vec3.directionFromRotation(0.0f, yawDeg).normalize();
            for (int step = 1; step <= 4; step++) {
                double dist = 1.5 * step;
                spawnFangsAt(sw, evoker, evoker.getX() + dir.x * dist, evoker.getY(), evoker.getZ() + dir.z * dist, yawRad, (step - 1) * 2);
            }
        }
        for (int i = 0; i < 6; i++) {
            double angle = i * (Math.PI * 2.0 / 6.0);
            spawnFangsAt(sw, evoker, evoker.getX() + Math.cos(angle) * 2.2, evoker.getY(), evoker.getZ() + Math.sin(angle) * 2.2, (float) angle, 3);
        }
        sw.playSound(null, evoker.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    public static void setEvokerFangsSpell(Evoker evoker, int durationTicks) {
        boolean active = durationTicks > 0;
        evoker.getEntityData().set(SpellcastingIllagerEntityAccessor.neurolink$getSpellData(), active ? (byte) 2 : (byte) 0);
        ((SpellcastingIllagerEntityAccessor) evoker).neurolink$setSpellTicks(Math.max(0, durationTicks));
    }

    private static void spawnFangsAt(
            ServerLevel sw,
            Evoker owner,
            double x,
            double refY,
            double z,
            float yawRad,
            int warmupTicks
    ) {
        double groundY = refY;
        BlockPos base = BlockPos.containing(x, refY + 1.0, z);
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos check = base.above(dy);
            BlockPos below = check.below();
            if (sw.getBlockState(below).isFaceSturdy(sw, below, Direction.UP)
                    && sw.getBlockState(check).getCollisionShape(sw, check).isEmpty()) {
                groundY = check.getY();
                break;
            }
        }
        sw.addFreshEntity(new EvokerFangs(sw, x, groundY, z, yawRad, warmupTicks, owner));
    }

    public static void performVexPhaseDash(ServerPlayer player, Vex vex, ControlInput input) {
        vex.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        vex.setDeltaMovement(look.scale(1.12));
        vex.hasImpulse = true;

        LivingEntity hit = MobCombatHelper.findClosestTargetInReach(player, vex, 2.3, 1.35);
        if (hit != null) {
            vex.doHurtTarget(hit);
            hit.push(look.x * 0.45, 0.20, look.z * 0.45);
            hit.hasImpulse = true;
        }
        if (vex.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, vex.getX(), vex.getY(0.5), vex.getZ(),
                    10, 0.25, 0.25, 0.25, 0.03);
            sw.playSound(null, vex.blockPosition(), SoundEvents.VEX_CHARGE, SoundSource.HOSTILE, 1.0f, 1.05f);
        }
    }

    public static void performWitchThrowPotion(Witch witch, ControlInput input) {
        if (!(witch.level() instanceof ServerLevel sw)) {
            return;
        }
        int idx = WITCH_POTION_CYCLE.compute(witch.getUUID(), (id, prev) -> prev == null ? 0 : (prev + 1) % WITCH_ATTACK_POTIONS.length);
        Potion chosen = WITCH_ATTACK_POTIONS[idx];

        witch.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        ThrownPotion potionEntity = new ThrownPotion(sw, witch);
        potionEntity.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), chosen));
        potionEntity.setPos(witch.getX() + look.x * 0.6, witch.getEyeY() - 0.1, witch.getZ() + look.z * 0.6);
        potionEntity.shoot(look.x, look.y + 0.16, look.z, 0.85f, 2.0f);
        sw.addFreshEntity(potionEntity);
        sw.playSound(null, witch.blockPosition(), SoundEvents.WITCH_THROW, SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    public static void performWitchSelfPotion(Witch witch) {
        witch.setUsingItem(true);
        witch.heal(6.0f);
        witch.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 160, 1));
        witch.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 160, 0));
        if (witch.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.WITCH, witch.getX(), witch.getY(0.6), witch.getZ(),
                    12, 0.35, 0.45, 0.35, 0.05);
            sw.playSound(null, witch.blockPosition(), SoundEvents.WITCH_DRINK, SoundSource.HOSTILE, 1.0f, 1.0f);
        }
    }

    public static void performRavagerRoar(ServerPlayer player, Ravager ravager, ControlInput input) {
        ravager.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        ravager.setDeltaMovement(look.x * 0.62, ravager.getDeltaMovement().y, look.z * 0.62);
        ravager.hasImpulse = true;

        if (!(ravager.level() instanceof ServerLevel sw)) {
            return;
        }
        sw.broadcastEntityEvent(ravager, (byte) 4);
        AABB roarBox = ravager.getBoundingBox().inflate(4.2, 2.0, 4.2);
        for (LivingEntity target : sw.getEntitiesOfClass(LivingEntity.class, roarBox,
                e -> MobCombatHelper.isValidCombatTarget(player, ravager, e))) {
            target.hurt(ravager.damageSources().mobAttack(ravager), 8.0f);
            Vec3 push = target.position().subtract(ravager.position());
            Vec3 dir = push.lengthSqr() > 1.0E-4 ? push.normalize() : look;
            target.push(dir.x * 1.15, 0.48, dir.z * 1.15);
            target.hasImpulse = true;
        }
        sw.sendParticles(ParticleTypes.EXPLOSION, ravager.getX(), ravager.getY(0.5), ravager.getZ(),
                4, 1.4, 0.6, 1.4, 0.05);
        sw.playSound(null, ravager.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.2f, 1.0f);
    }

    public static void handleGuardianAbility(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Guardian guardian,
            MobProfile profile,
            ControlInput input
    ) {
        GuardianEntityAccessor acc = (GuardianEntityAccessor) guardian;
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            acc.neurolink$setSpikesRetracted(false);

            LivingEntity beamTarget = MobCombatHelper.findTargetAlongSight(player, guardian, 18.0, 1.6);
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
        if (input.abilityHeld()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(28);
            acc.neurolink$setSpikesRetracted(false);
            LivingEntity beamTarget = MobCombatHelper.findTargetAlongSight(player, guardian, 18.0, 1.6);
            if (beamTarget != null) {
                acc.neurolink$setBeamTarget(beamTarget.getId());
            }
            if (guardian.level() instanceof ServerLevel sw) {
                sw.playSound(null, guardian.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 1.0f, 0.9f);
            }
        } else if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(14);
            acc.neurolink$setSpikesRetracted(false);
            MobCombatHelper.performMeleeStrike(player, guardian, 2.2, 1.35, 0.48, SoundEvents.GUARDIAN_HURT);
        }
    }

    private static void fireGuardianLaser(ServerPlayer player, Guardian guardian, LivingEntity lockedTarget) {
        if (!(guardian.level() instanceof ServerLevel sw)) {
            return;
        }
        boolean elder = guardian instanceof ElderGuardian;
        float beamDmg = elder ? 11.0f : 8.0f;

        if (lockedTarget != null) {
            lockedTarget.hurt(guardian.damageSources().indirectMagic(guardian, guardian), beamDmg);
            lockedTarget.hurt(guardian.damageSources().mobAttack(guardian), 2.0f);
            sw.sendParticles(ParticleTypes.BUBBLE_POP, lockedTarget.getX(), lockedTarget.getY(0.5), lockedTarget.getZ(),
                    16, 0.4, 0.4, 0.4, 0.06);
        } else {
            Vec3 start = guardian.getEyePosition();
            Vec3 look = Vec3.directionFromRotation(guardian.getXRot(), guardian.getYRot()).normalize();
            for (int d = 2; d <= 16; d += 2) {
                Vec3 pt = start.add(look.scale(d));
                sw.sendParticles(ParticleTypes.CRIT, pt.x, pt.y, pt.z, 2, 0.1, 0.1, 0.1, 0.01);
            }
        }
        if (elder) {
            AABB curseBox = guardian.getBoundingBox().inflate(6.5);
            for (LivingEntity nearby : sw.getEntitiesOfClass(LivingEntity.class, curseBox,
                    e -> MobCombatHelper.isValidCombatTarget(player, guardian, e))) {
                nearby.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
                nearby.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 160, 1));
            }
            sw.playSound(null, guardian.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.9f, 1.1f);
        } else {
            sw.playSound(null, guardian.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 1.1f, 1.25f);
        }
    }

    public static void handleWardenAbility(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Warden warden,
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
        if (input.abilityHeld()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(22);
            if (warden.level() instanceof ServerLevel sw) {
                sw.broadcastEntityEvent(warden, (byte) 62);
                sw.playSound(null, warden.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.5f, 1.0f);
            }
        } else if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(18);
            if (warden.level() instanceof ServerLevel sw) {
                sw.broadcastEntityEvent(warden, (byte) 4);
            }
            MobCombatHelper.performMeleeStrike(player, warden, 2.8, 1.5, 0.85, SoundEvents.WARDEN_ATTACK_IMPACT);
        }
    }

    private static void performWardenSonicBoom(ServerPlayer player, Warden warden, ControlInput input) {
        if (!(warden.level() instanceof ServerLevel sw)) {
            return;
        }
        warden.swing(InteractionHand.MAIN_HAND);
        Vec3 start = warden.getEyePosition();
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        for (int step = 1; step <= 18; step++) {
            Vec3 pt = start.add(look.scale(step));
            sw.sendParticles(ParticleTypes.SONIC_BOOM, pt.x, pt.y, pt.z, 1, 0.0, 0.0, 0.0, 0.0);
        }

        AABB searchBox = new AABB(start, start.add(look.scale(18.0))).inflate(1.8);
        for (LivingEntity candidate : sw.getEntitiesOfClass(LivingEntity.class, searchBox,
                e -> MobCombatHelper.isValidCombatTarget(player, warden, e))) {
            Vec3 bodyCenter = new Vec3(candidate.getX(), candidate.getY(0.5), candidate.getZ());
            Vec3 toTarget = bodyCenter.subtract(start);
            double proj = toTarget.dot(look);
            if (proj >= -0.5 && proj <= 18.5) {
                double perpSq = toTarget.subtract(look.scale(proj)).lengthSqr();
                if (perpSq <= 2.25) {
                    candidate.hurt(warden.damageSources().sonicBoom(warden), 10.0f);
                    candidate.push(look.x * 1.15, 0.45, look.z * 1.15);
                    candidate.hasImpulse = true;
                }
            }
        }
        sw.playSound(null, warden.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2.0f, 1.0f);
    }
}
