package com.neurolink.mixin;

import net.minecraft.entity.mob.VexEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes summoned VexEntity lifetime countdown fields so projected Vexes do not expire mid-control.
 */
@Mixin(VexEntity.class)
public interface VexEntityAccessor {
    @Accessor("alive")
    boolean neurolink$isLifeCountdownActive();

    @Accessor("lifeTicks")
    int neurolink$getLifeTicks();

    @Accessor("lifeTicks")
    void neurolink$setLifeTicks(int lifeTicks);
}
