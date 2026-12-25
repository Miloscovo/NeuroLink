package com.neurolink.mixin;

import net.minecraft.world.entity.monster.Blaze;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes BlazeEntity's package-private flame state toggle during controlled fireball bursts.
 */
@Mixin(Blaze.class)
public interface BlazeEntityAccessor {
    @Invoker("setCharged")
    void neurolink$setFireActive(boolean fireActive);
}
