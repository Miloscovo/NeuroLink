package com.neurolink.mixin;

import net.minecraft.world.entity.monster.Shulker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes ShulkerEntity shell peek animation and teleport relocation helpers.
 */
@Mixin(Shulker.class)
public interface ShulkerEntityAccessor {
    @Invoker("setRawPeekAmount")
    void neurolink$setPeekAmount(int peekAmount);

    @Invoker("teleportSomewhere")
    boolean neurolink$tryTeleport();
}
