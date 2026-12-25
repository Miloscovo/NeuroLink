package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.RemoteInteractRules;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side 24-block scanner for the Remote Interact Chip, caching the targeted
 * container, workstation, functional block, or redstone switch for AR HUD display and [R] dispatch.
 */
public final class ClientRemoteInteractHandler {
    private static BlockPos aimedBlockPos;
    private static Component aimedBlockName;

    private ClientRemoteInteractHandler() {
    }

    public static BlockPos getAimedBlockPos() {
        return aimedBlockPos;
    }

    public static Component getAimedBlockName() {
        return aimedBlockName;
    }

    public static boolean hasValidTarget() {
        return aimedBlockPos != null && aimedBlockName != null;
    }

    public static void reset() {
        aimedBlockPos = null;
        aimedBlockName = null;
    }

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.player.isSpectator()
                || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            reset();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            reset();
            return;
        }

        Vec3 start = client.player.getEyePosition(1.0f);
        Vec3 look = client.player.getViewVector(1.0f).normalize();
        Vec3 end = start.add(look.scale(RemoteInteractRules.getMaxInteractRange()));

        BlockHitResult hit = client.level.clip(new ClipContext(
                start,
                end,
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                client.player
        ));
        if (hit.getType() != HitResult.Type.BLOCK) {
            reset();
            return;
        }

        BlockPos pos = hit.getBlockPos().immutable();
        if (!client.level.mayInteract(client.player, pos)) {
            reset();
            return;
        }
        BlockState state = client.level.getBlockState(pos);
        if (!RemoteInteractRules.isRemoteInteractableBlock(client.level, pos, state)) {
            reset();
            return;
        }

        aimedBlockPos = pos;
        aimedBlockName = state.getBlock().getName();
    }
}
