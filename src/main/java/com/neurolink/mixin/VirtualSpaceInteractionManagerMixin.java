package com.neurolink.mixin;

import com.neurolink.logic.VirtualSpaceManager;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Routes block breaking and block interaction/placement inside Neural Network Space
 * through creative-like instant sandbox rules (no drops/durability loss, no inventory consumption,
 * active-zone bounds enforcement, and no container/GUI access).
 */
@Mixin(ServerPlayerInteractionManager.class)
public abstract class VirtualSpaceInteractionManagerMixin {
    @Shadow
    protected ServerWorld world;

    @Shadow
    @Final
    protected ServerPlayerEntity player;

    @Shadow
    public abstract void finishMining(BlockPos pos, int sequence, String reason);

    @Inject(method = "processBlockBreakingAction", at = @At("HEAD"), cancellable = true)
    private void neurolink$instantBreakInVirtualSpace(
            BlockPos pos,
            PlayerActionC2SPacket.Action action,
            Direction direction,
            int worldHeight,
            int sequence,
            CallbackInfo ci
    ) {
        if (!VirtualSpaceManager.isInVirtualSpace(this.world)) {
            return;
        }
        if (action == PlayerActionC2SPacket.Action.START_DESTROY_BLOCK) {
            if (this.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos))
                    <= ServerPlayNetworkHandler.MAX_BREAK_SQUARED_DISTANCE) {
                this.finishMining(pos, sequence, "virtual creative");
            }
            ci.cancel();
        } else if (action == PlayerActionC2SPacket.Action.ABORT_DESTROY_BLOCK
                || action == PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK) {
            ci.cancel();
        }
    }

    @Inject(method = "tryBreakBlock", at = @At("HEAD"), cancellable = true)
    private void neurolink$handleVirtualBreak(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (VirtualSpaceManager.isInVirtualSpace(this.world)) {
            cir.setReturnValue(VirtualSpaceManager.handleVirtualBreakBlock(this.world, this.player, pos));
        }
    }

    @Inject(method = "interactBlock", at = @At("HEAD"), cancellable = true)
    private void neurolink$handleVirtualInteract(
            ServerPlayerEntity player,
            World world,
            ItemStack stack,
            Hand hand,
            BlockHitResult hitResult,
            CallbackInfoReturnable<ActionResult> cir
    ) {
        if (VirtualSpaceManager.isInVirtualSpace(world) && world instanceof ServerWorld serverWorld) {
            cir.setReturnValue(VirtualSpaceManager.handleVirtualInteractBlock(
                    serverWorld, player, stack, hand, hitResult
            ));
        }
    }
}
