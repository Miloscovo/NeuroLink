package com.neurolink.mixin;

import net.minecraft.entity.mob.GuardianEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes GuardianEntity package-private beam targeting and spike retraction controls.
 */
@Mixin(GuardianEntity.class)
public interface GuardianEntityAccessor {
    @Invoker("setBeamTarget")
    void neurolink$setBeamTarget(int entityId);

    @Invoker("setSpikesRetracted")
    void neurolink$setSpikesRetracted(boolean retracted);
}
