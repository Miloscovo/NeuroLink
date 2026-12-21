package com.neurolink.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.block.Block;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows authorized Remote Interact Chip sessions to keep non-BlockEntity workstations
 * (crafting tables, enchanting tables, stonecutters, beacons, etc.) open within 24 blocks.
 */
@Mixin(ScreenHandler.class)
public abstract class ScreenHandlerCanUseMixin {
    @Inject(
            method = "canUse(Lnet/minecraft/screen/ScreenHandlerContext;Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/block/Block;)Z",
            at = @At("RETURN"),
            cancellable = true
    )
    private static void neurolink$allowRemoteWorkstationUse(
            ScreenHandlerContext context,
            PlayerEntity player,
            Block block,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (cir.getReturnValueZ() || context == null || player == null || block == null || player.getWorld().isClient) {
            return;
        }
        boolean authorized = context.get((world, pos) ->
                        world.getBlockState(pos).isOf(block)
                                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos),
                false
        );
        if (authorized) {
            cir.setReturnValue(true);
        }
    }
}
