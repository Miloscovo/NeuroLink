package com.neurolink.mixin;

import net.minecraft.world.entity.monster.Guardian;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes GuardianEntity package-private beam targeting and spike retraction controls.
 */
@Mixin(Guardian.class)
public interface GuardianEntityAccessor {
    @Invoker("setActiveAttackTarget")
    void neurolink$setBeamTarget(int entityId);

    @Invoker("setMoving")
    void neurolink$setSpikesRetracted(boolean retracted);
}
