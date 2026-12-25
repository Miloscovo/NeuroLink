package com.neurolink.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows authorized Remote Interact Chip sessions to keep BlockEntity containers (chests, furnaces,
 * ender chests, shulker boxes, lecterns, etc.) open up to 24 blocks while preserving break checks.
 */
@Mixin(Container.class)
public interface InventoryCanUseMixin {
    @Inject(
            method = "stillValidBlockEntity(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/player/Player;I)Z",
            at = @At("RETURN"),
            cancellable = true
    )
    private static void neurolink$allowRemoteContainerUse(
            BlockEntity blockEntity,
            Player player,
            int range,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (cir.getReturnValueZ() || blockEntity == null || player == null || player.level().isClientSide) {
            return;
        }
        Level world = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        if (world != null
                && world.getBlockEntity(pos) == blockEntity
                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos)) {
            cir.setReturnValue(true);
        }
    }
}
