package com.neurolink.client.mixin;

import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.client.compat.LitematicaCompat;
import com.neurolink.item.SpatialScannerItem;
import com.neurolink.logic.VirtualSpaceInteractionRules;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import net.minecraft.block.BlockState;
import net.minecraft.block.DragonEggBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.network.SequencedPacketCreator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mirrors vanilla Creative-mode instant block breaking (5-tick hold cooldown, zero mining cracks)
 * inside Neural Network Space while restricting edits strictly to the active reproduction zone.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class VirtualSpaceClientInteractionMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Shadow
    private int blockBreakingCooldown;

    @Shadow
    public abstract boolean breakBlock(BlockPos pos);

    @Shadow
    protected abstract void sendSequencedPacket(ClientWorld world, SequencedPacketCreator packetCreator);

    @Inject(method = "attackBlock", at = @At("HEAD"), cancellable = true)
    private void neurolink$instantBreakAttackBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (!ClientVirtualSpaceState.isInVirtualSpace(this.client)
                || this.client.world == null
                || this.client.player == null
                || this.client.player.isSpectator()) {
            return;
        }
        if (this.client.player.getMainHandStack().getItem() instanceof SpatialScannerItem
                || LitematicaCompat.isHoldingLitematicaTool(this.client.player)) {
            cir.setReturnValue(false);
            return;
        }
        ClientWorld world = this.client.world;
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || state.getHardness(world, pos) < 0.0f || state.getBlock() instanceof DragonEggBlock) {
            cir.setReturnValue(false);
            return;
        }
        BuildBounds active = ClientVirtualSpaceState.getActiveBuildBounds();
        int slot = Math.max(0, ClientVirtualSpaceState.getSlotIndex());
        if (!VirtualSpaceInteractionRules.isWithinActiveBuildBounds(active, pos, slot)) {
            this.client.player.sendMessage(Text.translatable(
                    active == null
                            ? "message.neurolink.virtual_space_no_active_zone"
                            : "message.neurolink.virtual_space_outside_zone"
            ), true);
            cir.setReturnValue(false);
            return;
        }
        this.blockBreakingCooldown = 5;
        this.client.getTutorialManager().onBlockBreaking(world, pos, state, 1.0f);
        this.sendSequencedPacket(world, sequence -> {
            this.breakBlock(pos);
            return new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, pos, direction, sequence);
        });
        cir.setReturnValue(true);
    }

    @Inject(method = "updateBlockBreakingProgress", at = @At("HEAD"), cancellable = true)
    private void neurolink$instantBreakHold(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (!ClientVirtualSpaceState.isInVirtualSpace(this.client)
                || this.client.world == null
                || this.client.player == null
                || this.client.player.isSpectator()) {
            return;
        }
        if (this.client.player.getMainHandStack().getItem() instanceof SpatialScannerItem
                || LitematicaCompat.isHoldingLitematicaTool(this.client.player)) {
            cir.setReturnValue(false);
            return;
        }
        if (this.blockBreakingCooldown > 0) {
            this.blockBreakingCooldown--;
            cir.setReturnValue(true);
            return;
        }
        ClientWorld world = this.client.world;
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || state.getHardness(world, pos) < 0.0f || state.getBlock() instanceof DragonEggBlock) {
            cir.setReturnValue(false);
            return;
        }
        BuildBounds active = ClientVirtualSpaceState.getActiveBuildBounds();
        int slot = Math.max(0, ClientVirtualSpaceState.getSlotIndex());
        if (!VirtualSpaceInteractionRules.isWithinActiveBuildBounds(active, pos, slot)) {
            cir.setReturnValue(false);
            return;
        }
        this.blockBreakingCooldown = 5;
        this.client.getTutorialManager().onBlockBreaking(world, pos, state, 1.0f);
        this.sendSequencedPacket(world, sequence -> {
            this.breakBlock(pos);
            return new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, pos, direction, sequence);
        });
        cir.setReturnValue(true);
    }
}
