package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.item.SpatialScannerItem;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.SpatialImprintRules.ScannerAction;
import com.neurolink.logic.SpatialImprintRules.ScannerCheck;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.SpatialImprintRules.SelectionCheck;
import com.neurolink.logic.VirtualSpaceInteractionRules;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.logic.VirtualSpaceInteractionRules.ResizeFace;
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
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

/**
 * Manages client-side 2-corner bounding box selection using the Spatial Scanner item in the main hand:
 * - LMB: Set P1 on block within 24 blocks
 * - RMB: Set/update P2 on block or in air (with mouse-wheel depth control in 1–24m)
 * - Shift+RMB: Confirm Spatial Imprint
 * - Shift+LMB: Two-stage undo (unlock P2 inheriting distance, then clear selection)
 * Switching away from the scanner preserves P1/P2 memory in a dimmed passive state until re-equipped.
 */
public final class ClientSpatialImprintHandler {
    private static BlockPos cornerP1 = null;
    private static BlockPos cornerP2 = null;
    private static String selectionDim = null;
    private static BlockPos liveAimedBlock = null;
    private static double airSelectionDistance = SpatialImprintRules.DEFAULT_AIR_SELECTION_DISTANCE;
    private static boolean liveAimedInAir = false;
    private static boolean resizeModeActive = false;
    private static BuildBounds resizePreviewBounds = null;
    private static ResizeFace resizeSelectedFace = ResizeFace.SOUTH;

    private ClientSpatialImprintHandler() {
    }

    public static void reset() {
        clear();
        cancelResizeMode();
        liveAimedBlock = null;
    }

    public static void cancelResizeMode() {
        resizeModeActive = false;
        resizePreviewBounds = null;
        resizeSelectedFace = ResizeFace.SOUTH;
    }

    public static boolean isResizeModeActive(MinecraftClient client) {
        return resizeModeActive
                && client != null
                && client.player != null
                && ClientVirtualSpaceState.isInVirtualSpace(client)
                && isHoldingScannerInMainHand(client)
                && resizePreviewBounds != null;
    }

    public static BuildBounds getResizePreviewBounds() {
        return resizePreviewBounds;
    }

    public static ResizeFace getResizeSelectedFace() {
        return resizeSelectedFace;
    }

    public static void clear() {
        cornerP1 = null;
        cornerP2 = null;
        selectionDim = null;
        airSelectionDistance = SpatialImprintRules.DEFAULT_AIR_SELECTION_DISTANCE;
        liveAimedInAir = false;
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

    public static boolean isLiveAimedInAir() {
        return liveAimedInAir;
    }

    public static double getAirSelectionDistance() {
        return airSelectionDistance;
    }

    public static boolean isHoldingScannerInMainHand(MinecraftClient client) {
        return client != null
                && client.player != null
                && client.player.getMainHandStack().getItem() instanceof SpatialScannerItem;
    }

    public static boolean isScannerEditActive(MinecraftClient client) {
        return canKeepSelectionMemory(client) && isHoldingScannerInMainHand(client);
    }

    public static double getCurrentTargetDistanceMeters(MinecraftClient client) {
        if (client == null || client.player == null || cornerP1 == null) {
            return 0.0;
        }
        if (cornerP2 != null) {
            return SpatialImprintRules.computeSelectionDistanceMeters(client.player.getEyePos(), cornerP2);
        }
        if (liveAimedInAir) {
            return airSelectionDistance;
        }
        if (liveAimedBlock != null) {
            return SpatialImprintRules.computeSelectionDistanceMeters(client.player.getEyePos(), liveAimedBlock);
        }
        return 0.0;
    }

    public static int getActiveInterfaceTier(MinecraftClient client) {
        if (client == null || client.player == null) {
            return 0;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
        return equipped.getItem() instanceof NeuralInterfaceItem iface ? iface.getTier() : 0;
    }

    private static boolean canKeepSelectionMemory(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null || client.player.isSpectator()) {
            return false;
        }
        if (ClientProjectionState.isProjecting() || ClientVirtualSpaceState.isInVirtualSpace(client)) {
            return false;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
        return !equipped.isEmpty()
                && equipped.getItem() instanceof NeuralInterfaceItem iface
                && iface.getTier() >= 2
                && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.SPATIAL_IMPRINT);
    }

    public static void tick(MinecraftClient client) {
        if (client != null && client.player != null && ClientVirtualSpaceState.isInVirtualSpace(client)) {
            clear();
            liveAimedBlock = null;
            liveAimedInAir = false;
            if (resizeModeActive) {
                if (!isHoldingScannerInMainHand(client)
                        || ClientProjectionState.isProjecting()
                        || client.player.isSpectator()
                        || ClientVirtualSpaceTransition.isBusyTransitioning()
                        || ClientVirtualSpaceState.getActiveBuildBounds() == null) {
                    cancelResizeMode();
                } else {
                    resizeSelectedFace = VirtualSpaceInteractionRules.resolveResizeFace(
                            client.player.getYaw(), client.player.getPitch()
                    );
                }
            }
            return;
        }
        cancelResizeMode();

        if (!canKeepSelectionMemory(client)) {
            reset();
            return;
        }

        String curDim = client.world.getRegistryKey().getValue().toString();
        if (selectionDim != null && !selectionDim.equals(curDim)) {
            clear();
        }

        if (isHoldingScannerInMainHand(client)) {
            updateLiveTarget(client, curDim);
        } else {
            liveAimedBlock = null;
            liveAimedInAir = false;
        }
    }

    private static void updateLiveTarget(MinecraftClient client, String curDim) {
        HitResult hit = client.player.raycast(SpatialImprintRules.MAX_SELECTION_RANGE, 1.0f, false);
        BlockPos hitBlock = hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK
                ? bhr.getBlockPos().toImmutable()
                : null;
        if (hitBlock != null) {
            liveAimedBlock = hitBlock;
            liveAimedInAir = false;
        } else if (cornerP1 != null && cornerP2 == null && curDim.equals(selectionDim)) {
            liveAimedInAir = true;
            liveAimedBlock = resolveAirSecondCorner(client);
        } else {
            liveAimedBlock = null;
            liveAimedInAir = false;
        }
    }

    public static boolean shouldInterceptScroll(MinecraftClient client) {
        if (isResizeModeActive(client)) {
            return true;
        }
        if (!isScannerEditActive(client) || cornerP1 == null || cornerP2 != null || !liveAimedInAir) {
            return false;
        }
        String curDim = client.world.getRegistryKey().getValue().toString();
        return curDim.equals(selectionDim);
    }

    public static void onAirDistanceScroll(MinecraftClient client, int scrollSteps) {
        if (scrollSteps == 0 || !shouldInterceptScroll(client)) {
            return;
        }
        if (isResizeModeActive(client)) {
            int slot = Math.max(0, ClientVirtualSpaceState.getSlotIndex());
            BuildBounds next = VirtualSpaceInteractionRules.resizeSingleFace(
                    resizePreviewBounds, resizeSelectedFace, scrollSteps, slot
            );
            if (next != null && !next.equals(resizePreviewBounds)) {
                resizePreviewBounds = next;
                if (client.getSoundManager() != null) {
                    float pitch = scrollSteps > 0 ? 1.35f : 0.95f;
                    client.getSoundManager().play(PositionedSoundInstance.master(
                            SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.18f
                    ));
                }
            }
            return;
        }
        double next = SpatialImprintRules.adjustAirSelectionDistance(airSelectionDistance, scrollSteps);
        if (Double.compare(next, airSelectionDistance) == 0) {
            return;
        }
        airSelectionDistance = next;
        liveAimedBlock = resolveAirSecondCorner(client);
        if (client.getSoundManager() != null) {
            float ratio = (float) ((airSelectionDistance - SpatialImprintRules.MIN_FREE_AIR_SELECTION_DISTANCE)
                    / (SpatialImprintRules.MAX_FREE_AIR_SELECTION_DISTANCE - SpatialImprintRules.MIN_FREE_AIR_SELECTION_DISTANCE));
            float pitch = 1.15f + ratio * 0.45f;
            client.getSoundManager().play(PositionedSoundInstance.master(
                    SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.16f
            ));
        }
    }

    public static boolean handleScannerAttackClick(MinecraftClient client) {
        return handleScannerClick(client, false);
    }

    public static boolean handleScannerUseClick(MinecraftClient client) {
        return handleScannerClick(client, true);
    }

    private static boolean handleScannerClick(MinecraftClient client, boolean rightClick) {
        if (client == null || client.player == null || client.world == null) {
            return false;
        }
        boolean holdingScanner = isHoldingScannerInMainHand(client);
        boolean inVirtualSpace = ClientVirtualSpaceState.isInVirtualSpace(client);
        if (inVirtualSpace) {
            if (!holdingScanner
                    || ClientProjectionState.isProjecting()
                    || client.player.isSpectator()
                    || ClientVirtualSpaceTransition.isBusyTransitioning()) {
                return false;
            }
            if (resizeModeActive) {
                if (rightClick) {
                    if (resizePreviewBounds != null) {
                        PacketByteBuf buf = PacketByteBufs.create();
                        buf.writeInt(resizePreviewBounds.originX());
                        buf.writeInt(resizePreviewBounds.originY());
                        buf.writeInt(resizePreviewBounds.originZ());
                        buf.writeInt(resizePreviewBounds.width());
                        buf.writeInt(resizePreviewBounds.height());
                        buf.writeInt(resizePreviewBounds.depth());
                        ClientPlayNetworking.send(ModNetworking.VIRTUAL_SPACE_RESIZE_C2S, buf);
                    }
                    client.player.swingHand(Hand.MAIN_HAND);
                    playChime(client, 1.55f);
                    cancelResizeMode();
                } else {
                    cancelResizeMode();
                    client.player.swingHand(Hand.MAIN_HAND);
                    playChime(client, 0.72f);
                    client.player.sendMessage(Text.translatable("message.neurolink.virtual_space_resize_cancelled"), true);
                }
                return true;
            }
            if (!rightClick) {
                return false;
            }
            if (NeuroLinkClient.isSneakModifierPressed(client)) {
                BuildBounds active = ClientVirtualSpaceState.getActiveBuildBounds();
                if (active == null) {
                    client.player.sendMessage(Text.translatable("message.neurolink.virtual_space_no_active_zone"), true);
                    return true;
                }
                resizeModeActive = true;
                resizePreviewBounds = active;
                resizeSelectedFace = VirtualSpaceInteractionRules.resolveResizeFace(
                        client.player.getYaw(), client.player.getPitch()
                );
                client.player.swingHand(Hand.MAIN_HAND);
                playChime(client, 1.25f);
                return true;
            }
            client.player.swingHand(Hand.MAIN_HAND);
            ClientPlayNetworking.send(ModNetworking.VIRTUAL_SPACE_BUILD_ACTION_C2S, PacketByteBufs.empty());
            return true;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        int tier = equipped.getItem() instanceof NeuralInterfaceItem iface ? iface.getTier() : 0;
        boolean hasChip = !equipped.isEmpty() && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.SPATIAL_IMPRINT);

        ScannerCheck ctx = SpatialImprintRules.evaluateScannerContext(
                holdingScanner,
                ClientProjectionState.isProjecting(),
                client.player.isSpectator(),
                false,
                tier,
                hasChip
        );
        switch (ctx) {
            case NOT_HOLDING_SCANNER, UNAVAILABLE -> {
                return false;
            }
            case MISSING_INTERFACE_OR_TIER -> {
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_t2"), true);
                return true;
            }
            case MISSING_CHIP -> {
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_chip"), true);
                return true;
            }
            case READY -> {
            }
        }

        String curDim = client.world.getRegistryKey().getValue().toString();
        if (selectionDim != null && !selectionDim.equals(curDim)) {
            clear();
        }

        HitResult hit = client.player.raycast(SpatialImprintRules.MAX_SELECTION_RANGE, 1.0f, false);
        BlockPos hitBlock = hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK
                ? bhr.getBlockPos().toImmutable()
                : null;

        boolean sneaking = NeuroLinkClient.isSneakModifierPressed(client);
        ScannerAction action = SpatialImprintRules.resolveScannerClick(
                rightClick, sneaking, cornerP1 != null, cornerP2 != null, hitBlock != null
        );

        String attackKey = KeybindLabelFormatter.getAttackKeyLabel();
        String useKey = KeybindLabelFormatter.getUseKeyLabel();
        String sneakUseCombo = KeybindLabelFormatter.getSneakUseComboLabel();

        switch (action) {
            case SET_P1 -> {
                cornerP1 = hitBlock;
                cornerP2 = null;
                selectionDim = curDim;
                liveAimedBlock = hitBlock;
                liveAimedInAir = false;
                airSelectionDistance = SpatialImprintRules.DEFAULT_AIR_SELECTION_DISTANCE;
                client.player.swingHand(Hand.MAIN_HAND);
                playChime(client, 1.25f);
                client.player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_p1_set",
                        hitBlock.getX(), hitBlock.getY(), hitBlock.getZ(), useKey
                ), true);
            }
            case NEED_P1_TARGET, NEED_P1_FOR_RIGHT_CLICK -> {
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_p1", attackKey), true);
            }
            case SET_P2 -> {
                BlockPos targetP2 = hitBlock != null ? hitBlock : resolveAirSecondCorner(client);
                if (targetP2 == null) {
                    client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_p2", useKey), true);
                    return true;
                }
                SelectionCheck check = SpatialImprintRules.validateSelection(equipped, cornerP1, targetP2, selectionDim, curDim);
                if (check == SelectionCheck.EDGE_TOO_LONG) {
                    client.player.sendMessage(Text.translatable(
                            "message.neurolink.imprint_edge_too_large",
                            SpatialImprintRules.maxEdgeForTier(tier)
                    ), true);
                    return true;
                }
                if (check == SelectionCheck.VOLUME_TOO_LARGE) {
                    client.player.sendMessage(Text.translatable(
                            "message.neurolink.imprint_volume_too_large",
                            SpatialImprintRules.maxVolumeForTier(tier)
                    ), true);
                    return true;
                }
                if (check != SelectionCheck.VALID) {
                    client.player.sendMessage(Text.translatable("message.neurolink.imprint_invalid_bounds"), true);
                    return true;
                }
                cornerP2 = targetP2;
                liveAimedBlock = null;
                liveAimedInAir = false;
                SelectionBox box = SelectionBox.fromCorners(cornerP1, cornerP2);
                int nonAir = countClientNonAir(client, box);
                int cost = NeuralEnergyRules.scaleEnergyCost(
                        SpatialImprintRules.computeImprintEnergyCost(nonAir),
                        NeuroLinkConfigManager.getActive().energy().energyCostMultiplier()
                );
                client.player.swingHand(Hand.MAIN_HAND);
                playChime(client, 1.55f);
                client.player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_p2_set",
                        box.width(), box.height(), box.depth(), nonAir, cost, sneakUseCombo
                ), true);
            }
            case NEED_P2_BEFORE_IMPRINT -> {
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_need_p2", useKey), true);
            }
            case CONFIRM_IMPRINT -> {
                client.player.swingHand(Hand.MAIN_HAND);
                confirmImprint(client, equipped);
            }
            case UNLOCK_P2 -> {
                BlockPos previousP2 = cornerP2;
                cornerP2 = null;
                airSelectionDistance = SpatialImprintRules.inheritAirSelectionDistance(client.player.getEyePos(), previousP2);
                updateLiveTarget(client, curDim);
                client.player.swingHand(Hand.MAIN_HAND);
                playChime(client, 0.95f);
                client.player.sendMessage(Text.translatable(
                        "message.neurolink.imprint_p2_unlocked",
                        useKey
                ), true);
            }
            case CANCEL_SELECTION -> {
                reset();
                client.player.swingHand(Hand.MAIN_HAND);
                playChime(client, 0.72f);
                client.player.sendMessage(Text.translatable("message.neurolink.imprint_cancelled"), true);
            }
            case PASS -> {
            }
        }
        return true;
    }

    public static SelectionBox getPreviewBox() {
        if (cornerP1 == null) {
            return null;
        }
        BlockPos end = cornerP2 != null ? cornerP2 : liveAimedBlock;
        return end != null ? SelectionBox.fromCorners(cornerP1, end) : SelectionBox.fromCorners(cornerP1, cornerP1);
    }

    public static SelectionCheck getPreviewValidationCheck(MinecraftClient client) {
        if (client == null || client.player == null || cornerP1 == null) {
            return SelectionCheck.VALID;
        }
        BlockPos end = cornerP2 != null ? cornerP2 : liveAimedBlock;
        if (end == null) {
            return SelectionCheck.VALID;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
        String curDim = client.world != null ? client.world.getRegistryKey().getValue().toString() : "";
        return SpatialImprintRules.validateSelection(equipped, cornerP1, end, selectionDim, curDim);
    }

    public static boolean isPreviewBoxValid(MinecraftClient client) {
        return getPreviewValidationCheck(client) == SelectionCheck.VALID;
    }

    private static BlockPos resolveAirSecondCorner(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null || cornerP1 == null) {
            return null;
        }
        return SpatialImprintRules.resolveFreeAirSecondCorner(
                client.player.getEyePos(),
                client.player.getRotationVec(1.0f),
                airSelectionDistance,
                client.world.getBottomY(),
                client.world.getTopY() - 1
        );
    }

    private static void confirmImprint(MinecraftClient client, ItemStack equipped) {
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
