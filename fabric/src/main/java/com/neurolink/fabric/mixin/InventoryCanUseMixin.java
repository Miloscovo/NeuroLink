package com.neurolink.fabric.mixin;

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
 * Fabric-only interface mixin allowing authorized Remote Interact Chip sessions to keep
 * vanilla and modded BlockEntity containers open up to 24 blocks while preserving break checks.
 * (Forge uses concrete-class mixins because upstream Sponge Mixin 0.8.5 disallows interface injectors.)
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
