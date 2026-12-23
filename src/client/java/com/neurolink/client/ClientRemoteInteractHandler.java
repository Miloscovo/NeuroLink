package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.RemoteInteractRules;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Client-side 24-block scanner for the Remote Interact Chip, caching the targeted
 * container, workstation, functional block, or redstone switch for AR HUD display and [R] dispatch.
 */
public final class ClientRemoteInteractHandler {
    private static BlockPos aimedBlockPos;
    private static Text aimedBlockName;

    private ClientRemoteInteractHandler() {
    }

    public static BlockPos getAimedBlockPos() {
        return aimedBlockPos;
    }

    public static Text getAimedBlockName() {
        return aimedBlockName;
    }

    public static boolean hasValidTarget() {
        return aimedBlockPos != null && aimedBlockName != null;
    }

    public static void reset() {
        aimedBlockPos = null;
        aimedBlockName = null;
    }

    public static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null || client.player.isSpectator()
                || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            reset();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            reset();
            return;
        }

        Vec3d start = client.player.getCameraPosVec(1.0f);
        Vec3d look = client.player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(RemoteInteractRules.getMaxInteractRange()));

        BlockHitResult hit = client.world.raycast(new RaycastContext(
                start,
                end,
                RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE,
                client.player
        ));
        if (hit.getType() != HitResult.Type.BLOCK) {
            reset();
            return;
        }

        BlockPos pos = hit.getBlockPos().toImmutable();
        if (!client.world.canPlayerModifyAt(client.player, pos)) {
            reset();
            return;
        }
        BlockState state = client.world.getBlockState(pos);
        if (!RemoteInteractRules.isRemoteInteractableBlock(client.world, pos, state)) {
            reset();
            return;
        }

        aimedBlockPos = pos;
        aimedBlockName = state.getBlock().getName();
    }
}
