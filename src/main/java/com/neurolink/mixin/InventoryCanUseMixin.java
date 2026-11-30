package com.neurolink.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows authorized Remote Interact Chip sessions to keep BlockEntity containers (chests, furnaces,
 * ender chests, shulker boxes, lecterns, etc.) open up to 24 blocks while preserving break checks.
 */
@Mixin(Inventory.class)
public interface InventoryCanUseMixin {
    @Inject(
            method = "canPlayerUse(Lnet/minecraft/block/entity/BlockEntity;Lnet/minecraft/entity/player/PlayerEntity;I)Z",
            at = @At("RETURN"),
            cancellable = true
    )
    private static void neurolink$allowRemoteContainerUse(
            BlockEntity blockEntity,
            PlayerEntity player,
            int range,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (cir.getReturnValueZ() || blockEntity == null || player == null || player.getWorld().isClient) {
            return;
        }
        World world = blockEntity.getWorld();
        BlockPos pos = blockEntity.getPos();
        if (world != null
                && world.getBlockEntity(pos) == blockEntity
                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos)) {
            cir.setReturnValue(true);
        }
    }
}
