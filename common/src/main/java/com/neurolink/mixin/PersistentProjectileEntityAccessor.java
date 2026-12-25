package com.neurolink.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@code inGround} on persistent projectiles so guided arrows and tridents stop homing immediately upon impact.
 */
@Mixin(AbstractArrow.class)
public interface PersistentProjectileEntityAccessor {
    @Accessor("inGround")
    boolean neurolink$isInGround();
}
