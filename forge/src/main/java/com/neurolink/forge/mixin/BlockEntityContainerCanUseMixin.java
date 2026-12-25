package com.neurolink.forge.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Forge-compatible equivalent of Fabric's interface-level InventoryCanUseMixin for vanilla
 * {@link net.minecraft.world.Container} BlockEntities (upstream Mixin 0.8.5 disallows interface injectors).
 */
@Mixin({
        AbstractFurnaceBlockEntity.class,
        BrewingStandBlockEntity.class,
        ChiseledBookShelfBlockEntity.class,
        JukeboxBlockEntity.class,
        RandomizableContainerBlockEntity.class
})
public abstract class BlockEntityContainerCanUseMixin {
    @Inject(method = "stillValid", at = @At("RETURN"), cancellable = true)
    private void neurolink$allowRemoteContainerUse(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || player == null || player.level().isClientSide) {
            return;
        }
        if ((Object) this instanceof BlockEntity blockEntity) {
            Level world = blockEntity.getLevel();
            BlockPos pos = blockEntity.getBlockPos();
            if (world != null
                    && world.getBlockEntity(pos) == blockEntity
                    && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos)) {
                cir.setReturnValue(true);
            }
        }
    }
}
