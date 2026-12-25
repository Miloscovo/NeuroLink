package com.neurolink.mixin;

import net.minecraft.world.entity.monster.Vex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes summoned VexEntity lifetime countdown fields so projected Vexes do not expire mid-control.
 */
@Mixin(Vex.class)
public interface VexEntityAccessor {
    @Accessor("hasLimitedLife")
    boolean neurolink$isLifeCountdownActive();

    @Accessor("limitedLifeTicks")
    int neurolink$getLifeTicks();

    @Accessor("limitedLifeTicks")
    void neurolink$setLifeTicks(int lifeTicks);
}
