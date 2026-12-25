package com.neurolink.mixin;

import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Creeper.class)
public interface CreeperEntityAccessor {
    @Accessor("swell")
    void neurolink$setCurrentFuseTime(int fuseTime);

    @Accessor("oldSwell")
    void neurolink$setLastFuseTime(int lastFuseTime);

    @Invoker("explodeCreeper")
    void neurolink$explode();
}
