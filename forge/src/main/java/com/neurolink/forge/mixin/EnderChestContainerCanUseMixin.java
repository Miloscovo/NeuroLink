package com.neurolink.forge.mixin;

import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Split from {@link BlockEntityContainerCanUseMixin} because {@link EnderChestBlockEntity#stillValid(Player)}
 * has a distinct SRG name ({@code m_59282_}) from {@code Container#stillValid} ({@code m_6542_}).
 */
@Mixin(EnderChestBlockEntity.class)
public abstract class EnderChestContainerCanUseMixin {
    @Inject(method = "stillValid", at = @At("RETURN"), cancellable = true)
    private void neurolink$allowRemoteEnderChestUse(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || player == null || player.level().isClientSide) {
            return;
        }
        EnderChestBlockEntity blockEntity = (EnderChestBlockEntity) (Object) this;
        Level world = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        if (world != null
                && world.getBlockEntity(pos) == blockEntity
                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos)) {
            cir.setReturnValue(true);
        }
    }
}
