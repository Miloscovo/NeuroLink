package com.neurolink.mixin;

import net.minecraft.entity.passive.IronGolemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(IronGolemEntity.class)
public interface IronGolemEntityAccessor {
    @Accessor("attackTicksLeft")
    void neurolink$setAttackTicksLeft(int ticks);
}
