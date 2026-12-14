package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.SpatialImprintRules.SelectionCheck;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

/**
 * Manages client-side 2-corner bounding box selection, live preview raycasting,
 * and imprint / virtual-build dispatch via Shift+V.
 */
public final class ClientSpatialImprintHandler {
    private static BlockPos cornerP1 = null;
    private static BlockPos cornerP2 = null;
    private static String selectionDim = null;
    private static BlockPos liveAimedBlock = null;

    private ClientSpatialImprintHandler() {
    }

    public static void reset() {
        clear();
        liveAimedBlock = null;
    }

    public static void clear() {
        cornerP1 = null;
        cornerP2 = null;
        selectionDim = null;
    }

    public static BlockPos getCornerP1() {
        return cornerP1;
    }

    public static BlockPos getCornerP2() {
        return cornerP2;
    }

    public static BlockPos getLiveAimedBlock() {
        return liveAimedBlock;
    }

    public static boolean hasActiveSelection() {
        return cornerP1 != null;
    }

    public static void tick(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null || client.player.isSpectator()) {
            reset();
            return;
        }
        if (ClientProjectionState.isProjecting() || ClientVirtualSpaceState.isInVirtualSpace(client)) {
            reset();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.SPATIAL_IMPRINT)) {
            reset();
            return;
        }

        String curDim = client.world.getRegistryKey().getValue().toString();
        if (selectionDim != null && !selectionDim.equals(curDim)) {
            clear();
        }

        HitResult hit = client.player.raycast(SpatialImprintRules.MAX_SELECTION_RANGE, 1.0f, false);
        liveAimedBlock = hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK
                ? bhr.getBlockPos().toImmutable()
                : null;
    }

    public static SelectionBox getPreviewBox() {
        if (cornerP1 == null) {
            return null;
        }
        BlockPos end = cornerP2 != null ? cornerP2 : liveAimedBlock;
        return end != null ? SelectionBox.fromCorners(cornerP1, end) : SelectionBox.fromCorners(cornerP1, cornerP1);
    }

    public static boolean isPreviewBoxValid(MinecraftClient client) {
        if (client == null || client.player == null || cornerP1 == null) {
            return true;
        }
        BlockPos end = cornerP2 != null ? cornerP2 : liveAimedBlock;
        if (end == null) {
            return true;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
        String curDim = client.world != null ? client.world.getRegistryKey().getValue().toString() : "";
        return SpatialImprintRules.validateSelection(equipped, cornerP1, end, selectionDim, curDim) == SelectionCheck.VALID;
    }

    public static void onSneakDiveKeyPressed(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null) {
            return;
        }
        if (ClientProjectionState.isProjecting() || client.player.isSpectator()) {
            return;
        }

        if (ClientVirtualSpaceState.isInVirtualSpace(client)) {
            ClientPlayNetworking.send(ModNetworking.VIRTUAL_SPACE_BUILD_ACTION_C2S, PacketByteBufs.empty());
            return;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface) || iface.getTier() < 2) {
            client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_t2"), true);
            return;
        }
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.SPATIAL_IMPRINT)) {
            client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_chip"), true);
            return;
        }

        String curDim = client.world.getRegistryKey().getValue().toString();
        String combo = KeybindLabelFormatter.getSneakDiveComboLabel();

        HitResult hit = client.player.raycast(SpatialImprintRules.MAX_SELECTION_RANGE, 1.0f, false);
        BlockPos hitPos = hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK
                ? bhr.getBlockPos().toImmutable()
                : null;

        if (hitPos != null) {
            // Setting corner P1 (initial or restart from completed selection)
            if (cornerP1 == null || cornerP2 != null || !curDim.equals(selectionDim)) {
                cornerP1 = hitPos;
                cornerP2 = null;
                selectionDim = curDim;
                playChime(client, 1.25f);
                client.player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_p1_set",
                        hitPos.getX(), hitPos.getY(), hitPos.getZ(), combo
                ), true);
                return;
            }

            // Setting corner P2
            SelectionCheck check = SpatialImprintRules.validateSelection(equipped, cornerP1, hitPos, selectionDim, curDim);
            if (check == SelectionCheck.EDGE_TOO_LONG) {
                client.player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_edge_too_large",
                        SpatialImprintRules.maxEdgeForTier(iface.getTier())
                ), true);
                return;
            }
            if (check == SelectionCheck.VOLUME_TOO_LARGE) {
                client.player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_volume_too_large",
                        SpatialImprintRules.maxVolumeForTier(iface.getTier())
                ), true);
                return;
            }
            if (check != SelectionCheck.VALID) {
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_invalid_bounds"), true);
                return;
            }

            cornerP2 = hitPos;
            SelectionBox box = SelectionBox.fromCorners(cornerP1, cornerP2);
            int nonAir = countClientNonAir(client, box);
            int cost = NeuralEnergyRules.scaleEnergyCost(
                    SpatialImprintRules.computeImprintEnergyCost(nonAir),
                    NeuroLinkConfigManager.getActive().energy().energyCostMultiplier()
            );
            playChime(client, 1.55f);
            client.player.sendMessage(Text.translatable(
                    "message.neurolink.imprint_p2_set",
                    box.width(), box.height(), box.depth(), nonAir, cost, combo
            ), true);
            return;
        }

        // Aiming at air: confirm imprint if P1 & P2 are both set
        if (cornerP1 != null && cornerP2 != null) {
            SelectionBox box = SelectionBox.fromCorners(cornerP1, cornerP2);
            int nonAir = countClientNonAir(client, box);
            if (nonAir <= 0) {
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_empty"), true);
                return;
            }
            int cost = NeuralEnergyRules.scaleEnergyCost(
                    SpatialImprintRules.computeImprintEnergyCost(nonAir),
                    NeuroLinkConfigManager.getActive().energy().energyCostMultiplier()
            );
            if (!client.player.isCreative() && NeuralInterfaceItem.getEnergy(equipped) < cost) {
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_no_energy", cost), true);
                return;
            }
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeBlockPos(cornerP1);
            buf.writeBlockPos(cornerP2);
            ClientPlayNetworking.send(ModNetworking.IMPRINT_REGION_C2S, buf);
            clear();
            return;
        }

        if (cornerP1 != null) {
            client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_p2", combo), true);
        } else {
            client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_p1", combo), true);
        }
    }

    private static int countClientNonAir(MinecraftClient client, SelectionBox box) {
        if (client.world == null) {
            return 0;
        }
        BlockPos min = box.min();
        BlockPos max = box.max();
        int count = 0;
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int y = min.getY(); y <= max.getY(); y++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                for (int x = min.getX(); x <= max.getX(); x++) {
                    pos.set(x, y, z);
                    BlockState state = client.world.getBlockState(pos);
                    if (!state.isAir() && !SpatialImprintRules.isExcludedBlockId(Registries.BLOCK.getId(state.getBlock()))) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    private static void playChime(MinecraftClient client, float pitch) {
        if (client.getSoundManager() != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(
                    SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, pitch, 0.45f
            ));
        }
    }
}
