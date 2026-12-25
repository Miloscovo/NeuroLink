package com.neurolink.forge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.neurolink.logic.RemoteInteractManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Allows authorized Remote Interact Chip sessions to keep vanilla Lecterns open up to 24 blocks
 * while preserving {@code hasBook()} checks.
 */
@Mixin(targets = "net.minecraft.world.level.block.entity.LecternBlockEntity$1")
public abstract class LecternContainerCanUseMixin {
    @WrapOperation(
            method = "stillValid",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/Container;stillValidBlockEntity(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/player/Player;)Z"
            )
    )
    private boolean neurolink$allowRemoteLecternUse(
            BlockEntity blockEntity,
            Player player,
            Operation<Boolean> original
    ) {
        if (original.call(blockEntity, player)) {
            return true;
        }
        if (blockEntity == null || player == null || player.level().isClientSide) {
            return false;
        }
        Level world = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        return world != null
                && world.getBlockEntity(pos) == blockEntity
                && RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos);
    }
}
