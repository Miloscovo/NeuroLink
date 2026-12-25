package com.neurolink.mixin;

import com.neurolink.entity.NeuralBodyEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Allows hostile mobs targeting PlayerEntity to also acquire NeuralBodyEntity proxies.
 */
@Mixin(NearestAttackableTargetGoal.class)
public abstract class ActiveTargetGoalMixin<T extends LivingEntity> extends TargetGoal {
    @Shadow
    @Final
    protected Class<T> targetType;

    @Shadow
    protected LivingEntity target;

    @Shadow
    protected TargetingConditions targetConditions;

    @Shadow
    protected abstract AABB getTargetSearchArea(double distance);

    protected ActiveTargetGoalMixin(Mob mob, boolean checkVisibility) {
        super(mob, checkVisibility);
    }

    @Inject(method = "findTarget", at = @At("TAIL"))
    private void neurolink$findNeuralBodyTarget(CallbackInfo ci) {
        if (this.target != null || this.targetType != Player.class) {
            return;
        }
        List<NeuralBodyEntity> bodies = this.mob.level().getEntitiesOfClass(
                NeuralBodyEntity.class,
                this.getTargetSearchArea(this.getFollowDistance()),
                body -> body.isAlive() && !body.isOwnerProtected() && body.canBeSeenAsEnemy()
        );
        if (bodies.isEmpty()) {
            return;
        }
        this.target = this.mob.level().getNearestEntity(
                bodies,
                this.targetConditions,
                this.mob,
                this.mob.getX(),
                this.mob.getEyeY(),
                this.mob.getZ()
        );
    }
}
