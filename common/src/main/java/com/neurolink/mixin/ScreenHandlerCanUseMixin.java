package com.neurolink.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows authorized Remote Interact Chip sessions to keep non-BlockEntity workstations
 * (crafting tables, enchanting tables, stonecutters, beacons, etc.) open within 24 blocks.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class ScreenHandlerCanUseMixin {
    @Inject(
            method = "stillValid(Lnet/minecraft/world/inventory/ContainerLevelAccess;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/block/Block;)Z",
            at = @At("RETURN"),
            cancellable = true
    )
    private static void neurolink$allowRemoteWorkstationUse(
            ContainerLevelAccess context,
            Player player,
            Block block,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (cir.getReturnValueZ() || context == null || player == null || block == null || player.level().isClientSide) {
            return;
        }
        boolean authorized = context.evaluate((world, pos) ->
                        world.getBlockState(pos).is(block)
                                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos),
                false
        );
        if (authorized) {
            cir.setReturnValue(true);
        }
    }
}
