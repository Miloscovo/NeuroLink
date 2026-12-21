package com.neurolink.mixin;

import net.minecraft.entity.projectile.PersistentProjectileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@code inGround} on persistent projectiles so guided arrows and tridents stop homing immediately upon impact.
 */
@Mixin(PersistentProjectileEntity.class)
public interface PersistentProjectileEntityAccessor {
    @Accessor("inGround")
    boolean neurolink$isInGround();
}
