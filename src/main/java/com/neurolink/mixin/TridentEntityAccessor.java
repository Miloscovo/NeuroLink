package com.neurolink.mixin;

import net.minecraft.entity.projectile.TridentEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@code dealtDamage} on thrown tridents so homing disengages cleanly after a hit.
 */
@Mixin(TridentEntity.class)
public interface TridentEntityAccessor {
    @Accessor("dealtDamage")
    boolean neurolink$hasDealtDamage();
}
