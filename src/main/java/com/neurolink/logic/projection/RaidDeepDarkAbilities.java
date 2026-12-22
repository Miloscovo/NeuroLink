package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.GuardianEntityAccessor;
import com.neurolink.mixin.SpellcastingIllagerEntityAccessor;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.ElderGuardianEntity;
import net.minecraft.entity.mob.EvokerEntity;
import net.minecraft.entity.mob.EvokerFangsEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.RavagerEntity;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.projectile.thrown.PotionEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionUtil;
import net.minecraft.potion.Potions;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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

    public static void performEvokerFangsLine(EvokerEntity evoker, ControlInput input) {
        if (!(evoker.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        setEvokerFangsSpell(evoker, 16);
        float yawRad = input.yaw() * ((float) Math.PI / 180.0f);
        Vec3d dir = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        for (int i = 1; i <= 5; i++) {
            double dist = 1.4 * i;
            spawnFangsAt(sw, evoker, evoker.getX() + dir.x * dist, evoker.getY(), evoker.getZ() + dir.z * dist, yawRad, (i - 1) * 2);
        }
        sw.playSound(null, evoker.getBlockPos(), SoundEvents.ENTITY_EVOKER_PREPARE_ATTACK, SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    public static void performEvokerFangsFan(EvokerEntity evoker, ControlInput input) {
        if (!(evoker.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        setEvokerFangsSpell(evoker, 20);
        for (int angleOffset : new int[]{-28, 0, 28}) {
            float yawDeg = input.yaw() + angleOffset;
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

    public static void setEvokerFangsSpell(EvokerEntity evoker, int durationTicks) {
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

    public static void performVexPhaseDash(ServerPlayerEntity player, VexEntity vex, ControlInput input) {
        vex.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        vex.setVelocity(look.multiply(1.12));
        vex.velocityDirty = true;

        LivingEntity hit = MobCombatHelper.findClosestTargetInReach(player, vex, 2.3, 1.35);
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

    public static void performWitchThrowPotion(WitchEntity witch, ControlInput input) {
        if (!(witch.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        int idx = WITCH_POTION_CYCLE.compute(witch.getUuid(), (id, prev) -> prev == null ? 0 : (prev + 1) % WITCH_ATTACK_POTIONS.length);
        Potion chosen = WITCH_ATTACK_POTIONS[idx];

        witch.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        PotionEntity potionEntity = new PotionEntity(sw, witch);
        potionEntity.setItem(PotionUtil.setPotion(new ItemStack(Items.SPLASH_POTION), chosen));
        potionEntity.setPosition(witch.getX() + look.x * 0.6, witch.getEyeY() - 0.1, witch.getZ() + look.z * 0.6);
        potionEntity.setVelocity(look.x, look.y + 0.16, look.z, 0.85f, 2.0f);
        sw.spawnEntity(potionEntity);
        sw.playSound(null, witch.getBlockPos(), SoundEvents.ENTITY_WITCH_THROW, SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    public static void performWitchSelfPotion(WitchEntity witch) {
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

    public static void performRavagerRoar(ServerPlayerEntity player, RavagerEntity ravager, ControlInput input) {
        ravager.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        ravager.setVelocity(look.x * 0.62, ravager.getVelocity().y, look.z * 0.62);
        ravager.velocityDirty = true;

        if (!(ravager.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        sw.sendEntityStatus(ravager, (byte) 4);
        Box roarBox = ravager.getBoundingBox().expand(4.2, 2.0, 4.2);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, roarBox,
                e -> MobCombatHelper.isValidCombatTarget(player, ravager, e))) {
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

    public static void handleGuardianAbility(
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
            if (guardian.getWorld() instanceof ServerWorld sw) {
                sw.playSound(null, guardian.getBlockPos(), SoundEvents.ENTITY_GUARDIAN_ATTACK, SoundCategory.HOSTILE, 1.0f, 0.9f);
            }
        } else if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(14);
            acc.neurolink$setSpikesRetracted(false);
            MobCombatHelper.performMeleeStrike(player, guardian, 2.2, 1.35, 0.48, SoundEvents.ENTITY_GUARDIAN_HURT);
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
                    e -> MobCombatHelper.isValidCombatTarget(player, guardian, e))) {
                nearby.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 1));
                nearby.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 160, 1));
            }
            sw.playSound(null, guardian.getBlockPos(), SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE, SoundCategory.HOSTILE, 0.9f, 1.1f);
        } else {
            sw.playSound(null, guardian.getBlockPos(), SoundEvents.ENTITY_GUARDIAN_ATTACK, SoundCategory.HOSTILE, 1.1f, 1.25f);
        }
    }

    public static void handleWardenAbility(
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
        if (input.abilityHeld()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(22);
            if (warden.getWorld() instanceof ServerWorld sw) {
                sw.sendEntityStatus(warden, (byte) 62);
                sw.playSound(null, warden.getBlockPos(), SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.HOSTILE, 1.5f, 1.0f);
            }
        } else if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(18);
            if (warden.getWorld() instanceof ServerWorld sw) {
                sw.sendEntityStatus(warden, (byte) 4);
            }
            MobCombatHelper.performMeleeStrike(player, warden, 2.8, 1.5, 0.85, SoundEvents.ENTITY_WARDEN_ATTACK_IMPACT);
        }
    }

    private static void performWardenSonicBoom(ServerPlayerEntity player, WardenEntity warden, ControlInput input) {
        if (!(warden.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        warden.swingHand(Hand.MAIN_HAND);
        Vec3d start = warden.getEyePos();
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        for (int step = 1; step <= 18; step++) {
            Vec3d pt = start.add(look.multiply(step));
            sw.spawnParticles(ParticleTypes.SONIC_BOOM, pt.x, pt.y, pt.z, 1, 0.0, 0.0, 0.0, 0.0);
        }

        Box searchBox = new Box(start, start.add(look.multiply(18.0))).expand(1.8);
        for (LivingEntity candidate : sw.getEntitiesByClass(LivingEntity.class, searchBox,
                e -> MobCombatHelper.isValidCombatTarget(player, warden, e))) {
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
}
