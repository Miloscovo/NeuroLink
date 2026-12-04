package com.neurolink.mixin;

import net.minecraft.entity.mob.ShulkerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes ShulkerEntity shell peek animation and teleport relocation helpers.
 */
@Mixin(ShulkerEntity.class)
public interface ShulkerEntityAccessor {
    @Invoker("setPeekAmount")
    void neurolink$setPeekAmount(int peekAmount);

    @Invoker("tryTeleport")
    boolean neurolink$tryTeleport();
}
