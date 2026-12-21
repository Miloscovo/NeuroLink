package com.neurolink.mixin;

import com.neurolink.entity.NeuralBodyEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.TargetPredicate;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.TrackTargetGoal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Allows hostile mobs targeting PlayerEntity to also acquire NeuralBodyEntity proxies.
 */
@Mixin(ActiveTargetGoal.class)
public abstract class ActiveTargetGoalMixin<T extends LivingEntity> extends TrackTargetGoal {
    @Shadow
    @Final
    protected Class<T> targetClass;

    @Shadow
    protected LivingEntity targetEntity;

    @Shadow
    protected TargetPredicate targetPredicate;

    @Shadow
    protected abstract Box getSearchBox(double distance);

    protected ActiveTargetGoalMixin(MobEntity mob, boolean checkVisibility) {
        super(mob, checkVisibility);
    }

    @Inject(method = "findClosestTarget", at = @At("TAIL"))
    private void neurolink$findNeuralBodyTarget(CallbackInfo ci) {
        if (this.targetEntity != null || this.targetClass != PlayerEntity.class) {
            return;
        }
        List<NeuralBodyEntity> bodies = this.mob.getWorld().getEntitiesByClass(
                NeuralBodyEntity.class,
                this.getSearchBox(this.getFollowRange()),
                body -> body.isAlive() && !body.isOwnerProtected() && body.canTakeDamage()
        );
        if (bodies.isEmpty()) {
            return;
        }
        this.targetEntity = this.mob.getWorld().getClosestEntity(
                bodies,
                this.targetPredicate,
                this.mob,
                this.mob.getX(),
                this.mob.getEyeY(),
                this.mob.getZ()
        );
    }
}
