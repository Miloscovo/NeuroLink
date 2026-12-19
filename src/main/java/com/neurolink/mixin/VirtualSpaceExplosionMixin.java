package com.neurolink.mixin;

import com.neurolink.registry.ModDimensions;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures explosions cannot destroy blocks inside Neural Network Space.
 */
@Mixin(Explosion.class)
public abstract class VirtualSpaceExplosionMixin {
    @Shadow
    @Final
    private World world;

    @Shadow
    @Final
    private ObjectArrayList<BlockPos> affectedBlocks;

    @Inject(method = "collectBlocksAndDamageEntities", at = @At("RETURN"))
    private void neurolink$clearExplosionBlocks(CallbackInfo ci) {
        if (this.world != null && this.world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            this.affectedBlocks.clear();
        }
    }
}
