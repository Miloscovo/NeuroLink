package com.neurolink.mixin;

import net.minecraft.entity.mob.BlazeEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes BlazeEntity's package-private flame state toggle during controlled fireball bursts.
 */
@Mixin(BlazeEntity.class)
public interface BlazeEntityAccessor {
    @Invoker("setFireActive")
    void neurolink$setFireActive(boolean fireActive);
}
