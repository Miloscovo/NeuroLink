package com.neurolink.mixin;

import net.minecraft.entity.mob.CreeperEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(CreeperEntity.class)
public interface CreeperEntityAccessor {
    @Accessor("currentFuseTime")
    void neurolink$setCurrentFuseTime(int fuseTime);

    @Accessor("lastFuseTime")
    void neurolink$setLastFuseTime(int lastFuseTime);

    @Invoker("explode")
    void neurolink$explode();
}
