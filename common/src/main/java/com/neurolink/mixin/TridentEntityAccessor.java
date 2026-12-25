package com.neurolink.mixin;

import net.minecraft.world.entity.projectile.ThrownTrident;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@code dealtDamage} on thrown tridents so homing disengages cleanly after a hit.
 */
@Mixin(ThrownTrident.class)
public interface TridentEntityAccessor {
    @Accessor("dealtDamage")
    boolean neurolink$hasDealtDamage();
}
