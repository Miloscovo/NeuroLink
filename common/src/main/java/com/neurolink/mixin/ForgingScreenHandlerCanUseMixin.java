package com.neurolink.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows authorized Remote Interact Chip sessions to keep Anvil and Smithing Table screens open within 24 blocks.
 */
@Mixin(ItemCombinerMenu.class)
public abstract class ForgingScreenHandlerCanUseMixin {
    @Shadow
    @Final
    protected ContainerLevelAccess access;

    @Shadow
    protected abstract boolean isValidBlock(BlockState state);

    @Inject(
            method = "stillValid(Lnet/minecraft/world/entity/player/Player;)Z",
            at = @At("RETURN"),
            cancellable = true
    )
    private void neurolink$allowRemoteForgingUse(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || this.access == null || player == null || player.level().isClientSide) {
            return;
        }
        boolean authorized = this.access.evaluate((world, pos) ->
                        this.isValidBlock(world.getBlockState(pos))
                                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos),
                false
        );
        if (authorized) {
            cir.setReturnValue(true);
        }
    }
}
