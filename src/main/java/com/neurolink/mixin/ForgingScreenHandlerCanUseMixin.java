package com.neurolink.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ForgingScreenHandler;
import net.minecraft.screen.ScreenHandlerContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows authorized Remote Interact Chip sessions to keep Anvil and Smithing Table screens open within 24 blocks.
 */
@Mixin(ForgingScreenHandler.class)
public abstract class ForgingScreenHandlerCanUseMixin {
    @Shadow
    @Final
    protected ScreenHandlerContext context;

    @Shadow
    protected abstract boolean canUse(BlockState state);

    @Inject(
            method = "canUse(Lnet/minecraft/entity/player/PlayerEntity;)Z",
            at = @At("RETURN"),
            cancellable = true
    )
    private void neurolink$allowRemoteForgingUse(PlayerEntity player, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || this.context == null || player == null || player.getWorld().isClient) {
            return;
        }
        boolean authorized = this.context.get((world, pos) ->
                        this.canUse(world.getBlockState(pos))
                                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos),
                false
        );
        if (authorized) {
            cir.setReturnValue(true);
        }
    }
}
